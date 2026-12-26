#!/usr/bin/env bash
set -euo pipefail

APK="${1:?usage: verify-apk.sh <apk>}"
TMP="$(mktemp -d)"
trap 'rm -rf "$TMP"' EXIT

unzip -l "$APK" > "$TMP/entries.txt"
if ! grep -q 'lib/arm64-v8a/libhacam_jni.so' "$TMP/entries.txt"; then
  echo "error: APK has no arm64-v8a/libhacam_jni.so" >&2
  exit 1
fi

unzip -q "$APK" 'lib/arm64-v8a/libhacam_jni.so' -d "$TMP"
SO="$TMP/lib/arm64-v8a/libhacam_jni.so"

if ! readelf -lW "$SO" | awk '$1=="LOAD" { if (strtonum($NF) < 0x4000) bad=1 } END { exit bad }'; then
  echo "error: libhacam_jni.so has a LOAD segment aligned below 16 KB" >&2
  readelf -lW "$SO" | grep LOAD >&2
  exit 1
fi

if ! readelf -lW "$SO" | awk '
  $1=="LOAD" { n++; start[n]=strtonum($3); end[n]=start[n]+strtonum($6) }
  $1=="GNU_RELRO" { rel_va=strtonum($3); rel_sz=strtonum($6) }
  END {
    if (rel_sz == 0) exit 0
    rel_end=rel_va+rel_sz
    if (rel_end % 0x4000 == 0) exit 0
    # GNU_RELRO is compliant when its containing LOAD ends at RELRO.
    for (i=1; i<=n; i++) {
      if (rel_va >= start[i] && rel_va < end[i]) {
        if (end[i] > rel_end) exit 1
        exit 0
      }
    }
    exit 0
  }'; then
  echo "error: libhacam_jni.so GNU_RELRO is not 16 KB compatible" >&2
  readelf -lW "$SO" | grep -E 'LOAD|GNU_RELRO' >&2
  exit 1
fi

DEXDUMP="$(find -L "${ANDROID_HOME:?ANDROID_HOME is required}/build-tools" -name dexdump | sort -V | tail -n1)"
unzip -p "$APK" classes.dex > "$TMP/classes.dex"
"$DEXDUMP" "$TMP/classes.dex" > "$TMP/dexdump.txt"
if ! awk '
  /Class descriptor/ && /Lcl\/frabarz\/hacam\/camera\/NativeFrame;/ { inclass=1; next }
  inclass && /Class descriptor/ { exit }
  inclass && /name *: .<init>./ { ctor=1 }
  inclass && /type *: .\(\[BII\)V./ { sig=1 }
  END { exit !(ctor && sig) }
' "$TMP/dexdump.txt"; then
  echo "error: R8 stripped or renamed NativeFrame([BII)V required by JNI" >&2
  exit 1
fi

ZIPALIGN="$(find -L "${ANDROID_HOME:?ANDROID_HOME is required}/build-tools" -name zipalign | sort -V | tail -n1)"
"$ZIPALIGN" -c -P 16 -v 4 "$APK" | tail -n 3
echo "APK verification successful"
