# Release Workflow and Licensing Design

**Date:** 2026-12-26
**Status:** Awaiting approval

## Intent

Publish HaCam releases from GitHub Actions so a tagged version can be built,
tested, signed with a project release key, verified, and attached to a GitHub
Release without manual APK handling. Add a full copyleft license now so F-Droid
inclusion is possible later.

## Goals

- Add `GPL-3.0-or-later` as the HaCam application license without removing or
  conflicting with the existing third-party notices.
- Build release APKs from version tags in GitHub Actions using the same Nix
  toolchain as local development.
- Sign release APKs with a dedicated project keystore stored only in GitHub
  Actions secrets.
- Refuse to publish an unsigned, debug-signed, misaligned, misnamed, or
  version-mismatched APK.
- Publish the signed APK and a SHA-256 checksum as a GitHub Release, and keep a
  manual workflow dry run that builds and verifies without publishing.
- Document the keystore setup, tag procedure, and F-Droid checklist.

## Non-goals

- Submitting HaCam to F-Droid or maintaining `fdroiddata` metadata in this
  change. The license, release tags, and signing fingerprint are prerequisites
  for that follow-up.
- Reproducible-build comparison against an F-Droid build server.
- Play Store/AAB publication.
- Fixing the existing `ci.yml` emulator job unless the release workflow reveals
  a shared blocker.

## Approaches

### Release trigger

- **Tag-triggered automatic release (chosen):** pushing `vX.Y.Z` runs the
  verification and publishes the GitHub Release. A `workflow_dispatch` input
  builds and verifies the selected ref without publishing by default.
- **Draft-only release:** every tag creates a draft that must be published by
  hand. Safer against accidental tags, but adds a manual step without improving
  artifact verification.

### Signing

- **Gradle signing from environment variables (chosen):** the release build
  reads the keystore path and credentials from the workflow environment. No
  third-party signing action and no secret material in the repository.
- **Post-build `apksigner` step:** build unsigned and sign outside Gradle. It
  separates signing from the build, but local builds and CI would use different
  signing paths and unsigned intermediates risk leaking into artifacts.
- **Third-party signing Action:** convenient, but adds an external action to
  the release trust path.

### F-Droid path

- **GPL license and tag discipline now, metadata and submission later
  (chosen):** add the license, keep `versionName`/`versionCode` in the Gradle
  file, and use `vX.Y.Z` tags matching `versionName`. Add Fastlane metadata and
  a `fdroiddata` recipe as a follow-up.
- **Reproducible builds immediately:** verify GitHub-built APKs against
  F-Droid-built APKs with `diffoscope`. Valuable later, but NDK/Rust
  reproducibility needs its own investigation.

## Design

### License

- Add the canonical GNU GPL v3 text as `LICENSE`.
- State `GPL-3.0-or-later` in `README.md` and keep `THIRD_PARTY_NOTICES.md` for
  the MIT, Apache-2.0, and BSD-2-Clause components.
- Record a copyright line for HaCam contributors; the repository owner can
  replace the holder name later without changing the license grant.

### Gradle release signing

- `app/build.gradle.kts` reads optional environment variables:
  `HACAM_KEYSTORE_FILE`, `HACAM_KEYSTORE_PASSWORD`, `HACAM_KEY_ALIAS`, and
  `HACAM_KEY_PASSWORD`.
- When all four are present, the release build type uses a `release` signing
  configuration created from them.
- Local `assembleRelease` keeps the existing debug-signing fallback when the
  variables are absent, so the documented build command still works.
- Passing `-PrequireReleaseSigning=true` fails Gradle before building if the
  release signing configuration is unavailable. The workflow always passes it.
- Keystore credentials are never printed by Gradle or the workflow.

### Release verification script

Add `scripts/verify-release-apk.sh <apk> [expected-version] [expected-cert-sha256]`:

- Runs `scripts/verify-apk.sh` for the existing 16 KB alignment, JNI library,
  and R8 `NativeFrame` checks.
- Runs `apksigner verify --verbose --print-certs` and fails on any signature
  verification error.
- Checks the manifest package is `cl.frabarz.hacam` and, when provided, checks
  `versionName` matches the release tag without `v`.
- When an expected SHA-256 certificate digest is provided, compares it with the
  APK signer certificate digest.
- Prints the signer digest and APK SHA-256 for release logs.

### GitHub Actions release workflow

Add `.github/workflows/release.yml`:

- Triggers on `push` tags `v*` and on `workflow_dispatch` with an optional
  `tag` input and a `publish` boolean (default false).
- Runs on `ubuntu-latest` with `permissions: contents: write`, no cancel of
  in-progress releases, and the same Nix setup used by CI.
- Checks out the selected tag/ref with full history, validates that the
  version name in `app/build.gradle.kts` matches the `vX.Y.Z` tag, and requires
  a tag for publishing.
- Decodes the `HACAM_KEYSTORE_BASE64` secret into `$RUNNER_TEMP`, sets the
  signing environment variables, and runs:
  `nix develop -c gradle clean test lint assembleRelease -PrequireReleaseSigning=true`.
- Runs `scripts/verify-release-apk.sh` with the tag version and the expected
  certificate digest derived from the configured keystore.
- Copies the APK to a consistent asset name (`HaCam-vX.Y.Z.apk`) and writes
  `SHA256SUMS.txt`.
- Uploads the APK and checksum as a workflow artifact for dry runs and audits.
- For tag pushes or `publish: true`, creates the GitHub Release with `gh`, using
  the built-in `GITHUB_TOKEN`, `--verify-tag`, generated release notes, and the
  APK plus checksum assets. Prerelease tags containing `-` are marked
  prerelease.

### Documentation and verification

- Add `docs/releasing.md` covering keystore creation and backup, GitHub secret
  names, version bump and tag steps, manual dry run, release checks, and the
  F-Droid follow-up checklist.
- Update `README.md` with the license and release workflow pointer.
- Verify locally with a temporary throwaway keystore:
  - signed release build succeeds with `-PrequireReleaseSigning=true`;
  - the verifier passes for the matching version/certificate and fails for a
    wrong version or wrong certificate;
  - the release build fails without signing variables when required;
  - `gradle test lint assembleDebug assembleRelease` and
    `scripts/verify-apk.sh` still pass with the normal local workflow.
- To activate real publishing, the repository owner adds the four repository
  secrets. The end-to-end GitHub check is: run the manual dry run, push the
  first `v0.1.0` tag, confirm the Release workflow publishes the APK and
  checksum, then download and install that APK on the phone.
