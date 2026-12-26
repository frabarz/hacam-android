#!/usr/bin/env bash
set -euo pipefail

APK="${1:?usage: verify-release-apk.sh <apk> [expected-version] [expected-cert-sha256]}"
EXPECTED_VERSION="${2:-}"
EXPECTED_CERT="${3:-}"

if [[ ! -f "$APK" ]]; then
  echo "error: APK not found: $APK" >&2
  exit 1
fi

SCRIPT_DIR="$(cd "$(dirname "${BASH_SOURCE[0]}")" && pwd)"
"$SCRIPT_DIR/verify-apk.sh" "$APK"

BUILD_TOOLS="${ANDROID_HOME:?ANDROID_HOME is required}/build-tools"
APKSIGNER="$(find -L "$BUILD_TOOLS" -name apksigner | sort -V | tail -n1)"
AAPT2="$(find -L "$BUILD_TOOLS" -name aapt2 | sort -V | tail -n1)"

if ! SIGN_OUTPUT="$("$APKSIGNER" verify --verbose --print-certs "$APK" 2>&1)"; then
  echo "error: apksigner verification failed" >&2
  printf '%s\n' "$SIGN_OUTPUT" >&2
  exit 1
fi
if ! grep -qx 'Verifies' <<<"$SIGN_OUTPUT"; then
  echo "error: apksigner did not report a verified APK" >&2
  printf '%s\n' "$SIGN_OUTPUT" >&2
  exit 1
fi

mapfile -t SIGNERS < <(sed -n 's/^Signer #1 certificate SHA-256 digest: //p' <<<"$SIGN_OUTPUT")
if [[ "${#SIGNERS[@]}" -ne 1 || -z "${SIGNERS[0]}" ]]; then
  echo "error: expected exactly one signer certificate SHA-256 digest" >&2
  printf '%s\n' "$SIGN_OUTPUT" >&2
  exit 1
fi
SIGNER="${SIGNERS[0],,}"

if ! BADGING="$("$AAPT2" dump badging "$APK" 2>&1)"; then
  echo "error: aapt2 could not read the APK manifest" >&2
  printf '%s\n' "$BADGING" >&2
  exit 1
fi
PACKAGE="$(sed -n "s/^package: name='\([^']*\)'.*/\1/p" <<<"$BADGING" | head -n1)"
VERSION="$(sed -n "s/^package: name='[^']*'.*versionName='\([^']*\)'.*/\1/p" <<<"$BADGING" | head -n1)"
if [[ -z "$PACKAGE" || -z "$VERSION" ]]; then
  echo "error: could not read package name and versionName from APK" >&2
  exit 1
fi
if [[ "$PACKAGE" != "cl.frabarz.hacam" ]]; then
  echo "error: expected package cl.frabarz.hacam, got $PACKAGE" >&2
  exit 1
fi
if [[ -n "$EXPECTED_VERSION" && "$VERSION" != "$EXPECTED_VERSION" ]]; then
  echo "error: versionName mismatch: expected $EXPECTED_VERSION, got $VERSION" >&2
  exit 1
fi
if [[ -n "$EXPECTED_CERT" ]]; then
  EXPECTED_CERT="${EXPECTED_CERT,,}"
  if [[ "$SIGNER" != "$EXPECTED_CERT" ]]; then
    echo "error: signer certificate SHA-256 mismatch: expected $EXPECTED_CERT, got $SIGNER" >&2
    exit 1
  fi
fi

APK_SHA="$(sha256sum "$APK" | awk '{print $1}')"
echo "package: $PACKAGE"
echo "versionName: $VERSION"
echo "signer sha256: $SIGNER"
echo "apk sha256: $APK_SHA"
