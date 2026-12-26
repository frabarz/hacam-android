# Release Workflow Implementation Plan

> **For agentic workers:** REQUIRED SUB-SKILL: Use superpowers:subagent-driven-development (recommended) or superpowers:executing-plans to implement this plan task-by-task. Steps use checkbox (`- [ ]`) syntax for tracking.

**Goal:** Add a tag-triggered GitHub Actions release workflow that builds, tests, signs, verifies, and publishes HaCam APKs, and license the app under GPL-3.0-or-later.

**Architecture:** Gradle reads release keystore settings from environment variables and refuses a real release build without them when `-PrequireReleaseSigning=true` is set. A release verification script checks the APK's existing packaging rules, signature, package ID, version, and certificate digest. A GitHub Actions workflow decodes the keystore secret, runs the Nix-pinned Gradle build, verifies the APK, and publishes it with the preinstalled `gh` CLI.

**Tech Stack:** Kotlin/Gradle 8.14.4, Nix flake, Bash, `apksigner`/`aapt2` from Android build-tools 36.0.0, GitHub Actions, GitHub CLI.

**Spec:** `docs/superpowers/specs/2026-12-26-release-workflow-design.md`

## Global Constraints

- Application license: `GPL-3.0-or-later`.
- Application ID: `cl.frabarz.hacam`; debug ID stays `cl.frabarz.hacam.debug`.
- Signing environment variables: `HACAM_KEYSTORE_FILE`, `HACAM_KEYSTORE_PASSWORD`, `HACAM_KEY_ALIAS`, `HACAM_KEY_PASSWORD`.
- GitHub secrets: `HACAM_KEYSTORE_BASE64`, `HACAM_KEYSTORE_PASSWORD`, `HACAM_KEY_ALIAS`, `HACAM_KEY_PASSWORD`.
- Release tags: `vX.Y.Z`, matching `versionName = "X.Y.Z"` in `app/build.gradle.kts`.
- Local `assembleRelease` keeps debug signing when signing variables are absent; `-PrequireReleaseSigning=true` requires the real release signing configuration.
- Keystore files and passwords never enter git or workflow logs.
- F-Droid submission and reproducible-build comparison are follow-ups, not part of this plan.
- Existing `scripts/verify-apk.sh` checks stay intact.

## Review Focus

- **Missing or partial signing secrets:** workflow must fail with a clear missing-secret error and never fall back to debug signing. Task 2 and Task 4 check this.
- **Wrong tag or version:** a tag that does not match `versionName`, or a manual publish without a tag, must fail before publishing. Task 4 checks this.
- **Wrong signing key:** a valid APK signed by an unexpected certificate must fail verification. Task 3 tests this with an explicit expected certificate digest.
- **Local builds without secrets:** `gradle assembleRelease` must still work for developers using the debug key, while CI never uses that fallback. Task 2 tests both paths.
- **Malformed or unsigned APK:** packaging, 16 KB alignment, JNI class retention, and signature checks must fail the release job before upload. Task 3 verifies the verifier rejects a bad version/certificate and Task 6 runs it on a real signed APK.

---

### Task 1: Add GPL-3.0-or-later application license

**Files:**
- Create: `LICENSE`
- Modify: `README.md`
- Modify: `THIRD_PARTY_NOTICES.md`

**Interfaces:**
- Consumes: none.
- Produces: `LICENSE` containing the canonical GNU GPL v3 text; README and notices name `GPL-3.0-or-later` as the HaCam application license.

- [ ] **Step 1: Add the canonical license text**

Run:
```bash
curl -fsSL https://www.gnu.org/licenses/gpl-3.0.txt -o LICENSE
head -n 2 LICENSE
grep -q 'GNU GENERAL PUBLIC LICENSE' LICENSE
grep -q 'Version 3, 29 June 2007' LICENSE
```
Expected: `LICENSE` starts with the GNU GPL v3 heading and both greps succeed.

- [ ] **Step 2: Update `README.md` license wording**

In `## Credits and licences`, replace:
```markdown
- HaCam application code has no licence file in this repository yet.
```
with:
```markdown
- HaCam application code: GPL-3.0-or-later. See [LICENSE](LICENSE).
```
Add one sentence before the list if needed so the license applies to the app source while the listed third-party components retain their own licenses.

- [ ] **Step 3: Update `THIRD_PARTY_NOTICES.md`**

Add at the top, under the title:
```markdown
HaCam application code is licensed under GPL-3.0-or-later. The components
below remain under their own licenses and are compatible with GPL-3.0-or-later.

Copyright (C) 2026 HaCam contributors
```
Add `Copyright (C) 2026 HaCam contributors` to the README license bullet too so the holder is visible in both places and can be renamed later.

- [ ] **Step 4: Verify license references**

Run:
```bash
git diff --check
grep -n 'GPL-3.0-or-later' README.md THIRD_PARTY_NOTICES.md
test -s LICENSE
```
Expected: no whitespace errors, both references present, license file exists.

- [ ] **Step 5: Commit**

```bash
git add LICENSE README.md THIRD_PARTY_NOTICES.md
git commit -m "docs: license HaCam under GPL-3.0-or-later"
```

---

### Task 2: Add environment-driven release signing to Gradle

**Files:**
- Modify: `app/build.gradle.kts`

**Interfaces:**
- Consumes: environment variables `HACAM_KEYSTORE_FILE`, `HACAM_KEYSTORE_PASSWORD`, `HACAM_KEY_ALIAS`, `HACAM_KEY_PASSWORD`; Gradle property `-PrequireReleaseSigning=true`.
- Produces: `signingConfigs.release` when all four variables are non-blank and the keystore file exists; `release` uses it when present, otherwise keeps the debug signing config; Gradle evaluation fails with a clear message when `requireReleaseSigning=true` and the configuration is incomplete.

- [ ] **Step 1: Record current missing behavior**

Run:
```bash
nix develop -c gradle help -PrequireReleaseSigning=true --console=plain
```
Expected now: command succeeds because the flag is not implemented yet.

- [ ] **Step 2: Implement signing configuration in `app/build.gradle.kts`**

Before the `android { ... }` block, resolve the four environment variables and compute `hasReleaseSigning`. Treat absent or blank values as missing. If `hasReleaseSigning` is true but the keystore file does not exist, fail configuration with a message naming `HACAM_KEYSTORE_FILE`. If `requireReleaseSigning=true` and `hasReleaseSigning` is false, fail configuration with a message naming all four required variables.

Inside `android { ... }`:
```kotlin
signingConfigs {
    if (hasReleaseSigning) {
        create("release") {
            storeFile = file(releaseKeystoreFile)
            storePassword = releaseKeystorePassword
            keyAlias = releaseKeyAlias
            keyPassword = releaseKeyPassword
        }
    }
}
```
Keep the existing `debug` build type. In the `release` build type replace the debug-only signing line with:
```kotlin
signingConfig = signingConfigs.findByName("release") ?: signingConfigs.getByName("debug")
```
Keep all existing release minify/resource-shrink/proguard settings.

- [ ] **Step 3: Verify the missing-secret guard fails**

Run:
```bash
nix develop -c gradle help -PrequireReleaseSigning=true --console=plain
```
Expected: fails during configuration with a Gradle message naming the four `HACAM_` variables.

- [ ] **Step 4: Verify a real signed release build succeeds**

Create a throwaway keystore in `/tmp/opencode/hacam-sign-probe` and build:
```bash
mkdir -p /tmp/opencode/hacam-sign-probe
nix develop -c keytool -genkeypair -v \
  -keystore /tmp/opencode/hacam-sign-probe/test.p12 -storetype PKCS12 \
  -alias hacam-test -keyalg RSA -keysize 2048 -validity 1 \
  -storepass test-pass -keypass test-pass \
  -dname 'CN=HaCam Test, O=Test, C=CL'
```
Run the build with:
```bash
nix develop -c env \
  HACAM_KEYSTORE_FILE=/tmp/opencode/hacam-sign-probe/test.p12 \
  HACAM_KEYSTORE_PASSWORD=test-pass \
  HACAM_KEY_ALIAS=hacam-test \
  HACAM_KEY_PASSWORD=test-pass \
  gradle clean assembleRelease -PrequireReleaseSigning=true --console=plain
```
Expected: build succeeds. Check the signer digest with `apksigner verify --verbose --print-certs app/build/outputs/apk/release/app-release.apk` and compare it with:
```bash
nix develop -c env HACAM_KEYSTORE_PASSWORD=test-pass bash -c \
  'keytool -exportcert -alias hacam-test -keystore /tmp/opencode/hacam-sign-probe/test.p12 -storepass:env HACAM_KEYSTORE_PASSWORD | sha256sum'
```
Expected: the APK signer SHA-256 matches the keystore certificate SHA-256.

- [ ] **Step 5: Verify local debug-signing fallback still works**

Run:
```bash
nix develop -c gradle clean assembleRelease --console=plain
```
Expected: succeeds with the debug key and still produces `app/build/outputs/apk/release/app-release.apk`.

- [ ] **Step 6: Commit**

```bash
git add app/build.gradle.kts
git commit -m "build: sign release builds from environment"
```

---

### Task 3: Add release APK verifier

**Files:**
- Create: `scripts/verify-release-apk.sh` (executable)
- Test: manual positive/negative invocations against the signed and debug APKs

**Interfaces:**
- Consumes: `scripts/verify-apk.sh`; environment `ANDROID_HOME`; args `<apk> [expected-version] [expected-cert-sha256]`.
- Produces: exit 0 only when the APK passes `verify-apk.sh`, `apksigner verify`, has package `cl.frabarz.hacam`, matches the supplied version when given, and matches the supplied SHA-256 certificate digest when given. Prints package, version, signer SHA-256, and APK SHA-256.

- [ ] **Step 1: Confirm the target script does not exist yet**

Run:
```bash
test ! -e scripts/verify-release-apk.sh && echo missing
```
Expected: `missing`.

- [ ] **Step 2: Implement `scripts/verify-release-apk.sh`**

Use `#!/usr/bin/env bash` and `set -euo pipefail`. The script must:
1. Require `ANDROID_HOME` and an APK path; accept optional expected version and expected certificate digest.
2. Run `scripts/verify-apk.sh "$APK"` using the script's directory path.
3. Find the newest `apksigner` and `aapt2` under `$ANDROID_HOME/build-tools` using the same `find -L ... | sort -V | tail -n1` pattern as `scripts/verify-apk.sh`.
4. Run `apksigner verify --verbose --print-certs "$APK"`, require a `Verifies` line, and extract exactly one `Signer #1 certificate SHA-256 digest:` value.
5. Run `aapt2 dump badging "$APK"`, extract the package name and `versionName`, and require package `cl.frabarz.hacam`.
6. Compare lowercased signer digest to lowercased expected digest when provided, and compare `versionName` to expected version when provided.
7. Print `package`, `versionName`, `signer sha256`, and `apk sha256` lines and exit 0 on success, or a clear error to stderr and exit 1.

- [ ] **Step 3: Test positive path with the throwaway-signed release APK**

Rebuild with the test keystore if needed, then run:
```bash
nix develop -c bash -c '
  expected=$(keytool -exportcert -alias hacam-test \
    -keystore /tmp/opencode/hacam-sign-probe/test.p12 \
    -storepass:env HACAM_KEYSTORE_PASSWORD | sha256sum | cut -d" " -f1)
  scripts/verify-release-apk.sh app/build/outputs/apk/release/app-release.apk 0.1.0 "$expected"
'
```
with `HACAM_KEYSTORE_PASSWORD=test-pass` exported for the keytool call.
Expected: succeeds and prints package `cl.frabarz.hacam`, version `0.1.0`, signer SHA-256, and APK SHA-256.

- [ ] **Step 4: Test failure paths**

Run:
```bash
nix develop -c bash -c 'scripts/verify-release-apk.sh app/build/outputs/apk/release/app-release.apk 9.9.9' && exit 1 || true
nix develop -c bash -c 'scripts/verify-release-apk.sh app/build/outputs/apk/release/app-release.apk 0.1.0 0000000000000000000000000000000000000000000000000000000000000000' && exit 1 || true
```
Expected: first fails with a version mismatch; second fails with a certificate digest mismatch. Also run the script on `app-debug.apk` and confirm it fails because the package is `cl.frabarz.hacam.debug`.

- [ ] **Step 5: Check syntax and commit**

```bash
bash -n scripts/verify-release-apk.sh
chmod +x scripts/verify-release-apk.sh
git add scripts/verify-release-apk.sh
git commit -m "scripts: verify signed release APKs"
```

---

### Task 4: Add GitHub Actions release workflow

**Files:**
- Create: `.github/workflows/release.yml`

**Interfaces:**
- Consumes: GitHub secrets `HACAM_KEYSTORE_BASE64`, `HACAM_KEYSTORE_PASSWORD`, `HACAM_KEY_ALIAS`, `HACAM_KEY_PASSWORD`; `scripts/verify-release-apk.sh`; Nix flake dev shell; Gradle signing env vars and `-PrequireReleaseSigning=true`; `gh` CLI.
- Produces: on `v*` tag pushes, a published GitHub Release with `HaCam-vX.Y.Z.apk` and `SHA256SUMS.txt`; on `workflow_dispatch`, a workflow artifact containing the APK and checksum, publishing only when `publish` is true and a tag is supplied.

- [ ] **Step 1: Create `.github/workflows/release.yml`**

Use `on: push: tags: ['v*']` and `workflow_dispatch` inputs `tag` (optional string) and `publish` (boolean, default false). Set `permissions: contents: write` and a non-cancelling concurrency group. Configure the job to:
1. Check out `ref: ${{ inputs.tag || github.ref }}` with `fetch-depth: 0`.
2. Resolve metadata in a shell step: for `push`, tag is `github.ref_name` and publish is `true`; for `workflow_dispatch`, use the optional input and boolean. Read `versionName` from `app/build.gradle.kts`; fail if a tag is present and is not exactly `v${versionName}`; fail if publishing without a tag; fail if a supplied tag does not exist or does not point at `HEAD`. Emit `tag`, `version`, `asset` (`HaCam-${tag}.apk` or `HaCam-${version}-dry-run.apk`), and `publish` to `GITHUB_OUTPUT`.
3. Check all four secret environment variables are non-empty, decode `HACAM_KEYSTORE_BASE64` to `$RUNNER_TEMP/release.keystore` with `base64 --decode`, set `umask 077`, and fail if the file is empty.
4. Install Nix with `cachix/install-nix-action@v31` using the same `accept-flake-config = true` and `sandbox = false` setup as `.github/workflows/ci.yml`.
5. Run `nix develop -c gradle clean test lint assembleRelease -PrequireReleaseSigning=true --console=plain` with the four `HACAM_` signing env vars and `HACAM_KEYSTORE_FILE: ${{ runner.temp }}/release.keystore`.
6. Copy the APK to `dist/$ASSET`, compute the expected keystore certificate SHA-256 inside `nix develop` using `keytool -exportcert` with `-storepass:env HACAM_KEYSTORE_PASSWORD`, and run `scripts/verify-release-apk.sh "dist/$ASSET" "$VERSION" "$expected_cert"` inside `nix develop`.
7. Write `dist/SHA256SUMS.txt` using `(cd dist && sha256sum "$ASSET" > SHA256SUMS.txt)` and print the checksum.
8. Upload `dist/` with `actions/upload-artifact@v4` and fail if no files are found.
9. Only when `publish == 'true'`, run `gh release create "$TAG" dist/*.apk dist/SHA256SUMS.txt --title "HaCam $TAG" --generate-notes --verify-tag` with `GH_TOKEN: ${{ github.token }}`; add `--prerelease` when the tag contains `-`.

Keep all secret values in step `env:` blocks, never interpolated directly into shell command strings.

- [ ] **Step 2: Validate workflow syntax and secret hygiene**

Run:
```bash
git diff --check
grep -n 'HACAM_KEYSTORE_BASE64\|HACAM_KEYSTORE_PASSWORD\|HACAM_KEY_ALIAS\|HACAM_KEY_PASSWORD' .github/workflows/release.yml
grep -n 'base64 --decode\|verify-release-apk.sh\|gh release create\|contents: write' .github/workflows/release.yml
```
Expected: all expected references present, no secret value is interpolated inside `run:` lines, and `git diff --check` is clean. If `actionlint` is available (`command -v actionlint`), run `actionlint .github/workflows/release.yml`; no errors.

- [ ] **Step 3: Commit**

```bash
git add .github/workflows/release.yml
git commit -m "ci: add signed release workflow"
```

---

### Task 5: Document releases, signing, and F-Droid follow-up

**Files:**
- Create: `docs/releasing.md`
- Modify: `README.md`

**Interfaces:**
- Consumes: Task 1-4 filenames, secrets, commands, and tag rules.
- Produces: user/maintainer documentation for keystore setup, GitHub secrets, local signed builds, dry-run, release publishing, APK verification, and F-Droid prerequisites.

- [ ] **Step 1: Create `docs/releasing.md`**

Document:
1. Warning that the release keystore and passwords must be backed up offline and never committed; losing the key prevents updates with the same signature.
2. Keystore generation with `keytool -genkeypair -v -keystore hacam-release.p12 -storetype PKCS12 -alias hacam -keyalg RSA -keysize 4096 -validity 10000`, and base64 export for `HACAM_KEYSTORE_BASE64` (use `base64 < hacam-release.p12 | tr -d '\n'` on Linux).
3. The four required GitHub Actions secrets with exact names and `gh secret set` example commands.
4. Local signed build environment variables and `nix develop -c gradle assembleRelease -PrequireReleaseSigning=true`.
5. Version bump steps in `app/build.gradle.kts` (`versionCode` increases monotonically; `versionName` matches tag without `v`), commit, tag `vX.Y.Z`, push tag.
6. How to run the workflow manually as a dry run (`tag` optional, `publish` false), and that only `v*` pushes or `publish: true` create a GitHub Release.
7. Post-release verification commands: download `HaCam-vX.Y.Z.apk` and `SHA256SUMS.txt`, run `sha256sum -c SHA256SUMS.txt`, `apksigner verify --verbose --print-certs`, `aapt2 dump badging`, and install with `adb install -r`.
8. F-Droid follow-up checklist: GPL license is now present; add `fastlane/metadata/android/en-US/` short/full descriptions, icon, phone screenshots, and version-code changelog; submit a `fdroiddata` metadata recipe; keep tags matching `versionName`; decide whether to add reproducible-build `Binaries`/`AllowedAPKSigningKeys` later.

- [ ] **Step 2: Update `README.md`**

- Update the release-signing paragraph in `## Status` to say local release builds use debug signing unless the `HACAM_*` signing variables are set, and GitHub Releases are signed by the release workflow documented in `docs/releasing.md`.
- Add `docs/releasing.md` to the `## Documentation` list.
- Keep the GPL-3.0-or-later wording from Task 1.

- [ ] **Step 3: Check documentation and commit**

Run:
```bash
git diff --check
test -f docs/releasing.md
grep -n 'docs/releasing.md\|GPL-3.0-or-later' README.md
```
Expected: checks pass.

```bash
git add docs/releasing.md README.md
git commit -m "docs: document signed release process"
```

---

### Task 6: End-to-end local verification

**Files:**
- No committed source changes; fix issues in the owning task if verification fails.

**Interfaces:**
- Consumes: all files from Tasks 1-5.
- Produces: verified local evidence for signed build, verifier success/failure, local fallback build, all existing gates, and the exact commands the workflow runs.

- [ ] **Step 1: Run the complete signed local workflow equivalent**

Use a fresh keystore in `/tmp/opencode/hacam-sign-probe`, run `nix develop -c gradle clean test lint assembleRelease -PrequireReleaseSigning=true`, run `scripts/verify-release-apk.sh` with the expected version and expected certificate digest, write `SHA256SUMS.txt`, and confirm the digest matches the APK.

- [ ] **Step 2: Run negative checks**

Confirm `-PrequireReleaseSigning=true` without signing variables fails, and `verify-release-apk.sh` fails with a wrong version and with a wrong certificate digest.

- [ ] **Step 3: Run the normal developer gates**

Run:
```bash
nix develop -c gradle test lint assembleDebug assembleRelease --console=plain
nix develop -c scripts/verify-apk.sh app/build/outputs/apk/release/app-release.apk
git diff --check
```
Expected: `BUILD SUCCESSFUL` and `APK verification successful`.

- [ ] **Step 4: Review git state and report activation steps**

Run:
```bash
git status --short --branch
git log --oneline -5
```
Expected: clean tree and five scoped commits for the release work. Report that real end-to-end GitHub verification requires the repository owner to add the four secrets, run the manual dry run, then push `v0.1.0`; do not create or publish a tag during implementation.
