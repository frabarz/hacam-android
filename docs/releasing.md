# Releasing HaCam

Releases are built by the `Release` workflow in `.github/workflows/release.yml`.
Pushing a `vX.Y.Z` tag runs the tests and lint, builds a signed release APK,
verifies its signature and manifest, and creates a GitHub Release containing
`HaCam-vX.Y.Z.apk` and `SHA256SUMS.txt`.

The same workflow can be started manually from the Actions tab. A manual run is
a dry run unless `publish` is enabled: it builds and verifies the selected ref
and uploads the APK and checksum as workflow artifacts.

## Release key

The release key identifies HaCam updates. Back up `hacam-release.p12` and its
passwords offline. Losing the key prevents publishing updates with the same
signature, and anyone who obtains the key can sign APKs as HaCam. Never commit
the keystore, its base64 form, or its passwords.

Generate a PKCS12 keystore from a machine with a JDK:

```console
$ keytool -genkeypair -v \
    -keystore hacam-release.p12 \
    -storetype PKCS12 \
    -alias hacam \
    -keyalg RSA -keysize 4096 -validity 10000
```

Answer the certificate prompts and choose strong passwords. Keep the keystore
outside the repository. Encode it for the GitHub secret:

```console
$ base64 < hacam-release.p12 | tr -d '\n' > hacam-release.b64
```

## GitHub Actions secrets

Add these repository secrets under **Settings → Secrets and variables → Actions**:

- `HACAM_KEYSTORE_BASE64`: contents of `hacam-release.b64`.
- `HACAM_KEYSTORE_PASSWORD`: keystore password.
- `HACAM_KEY_ALIAS`: the alias chosen with `keytool`, for example `hacam`.
- `HACAM_KEY_PASSWORD`: key password. For PKCS12 this is usually the same as the
  keystore password.

With the GitHub CLI installed and authenticated:

```console
$ gh secret set HACAM_KEYSTORE_BASE64 < hacam-release.b64
$ gh secret set HACAM_KEY_ALIAS --body hacam
$ gh secret set HACAM_KEYSTORE_PASSWORD
$ gh secret set HACAM_KEY_PASSWORD
```

The last two commands prompt for the values so passwords do not end up in shell
history.

## Local signed build

Set the signing environment variables and pass `-PrequireReleaseSigning=true`:

```console
$ export HACAM_KEYSTORE_FILE="$PWD/hacam-release.p12"
$ export HACAM_KEYSTORE_PASSWORD='your-keystore-password'
$ export HACAM_KEY_ALIAS='hacam'
$ export HACAM_KEY_PASSWORD='your-key-password'
$ nix develop -c gradle assembleRelease -PrequireReleaseSigning=true
```

Without those variables, `gradle assembleRelease` still builds with the Android
debug key for local development. Debug-signed APKs are not valid GitHub
releases and should not be distributed.

## Making a release

1. Increase `versionCode` in `app/build.gradle.kts`. Keep `versionCode`
   monotonically increasing for Android updates.
2. Set `versionName` to the new version without a `v`, for example `"0.1.0"`.
3. Commit the version bump.
4. Create a tag whose name is `v` plus `versionName`, for example `v0.1.0`.
   The workflow rejects tags that do not match `versionName`.
5. Push the commit and the tag:

```console
$ git push origin main
$ git push origin v0.1.0
```

The `Release` workflow builds, tests, lints, signs, verifies, and publishes the
GitHub Release. Prerelease tags containing a hyphen are marked as prereleases.

## Manual dry run

In GitHub, open **Actions → Release → Run workflow**. Leave `publish` off.
Optionally enter an existing tag in `tag`; leaving it blank builds the current
branch. After the run finishes, download the APK and `SHA256SUMS.txt` from the
workflow run artifacts.

Only a `v*` tag push or a manual run with `publish` enabled and a valid tag
creates a GitHub Release.

## Verify a downloaded release

Download `HaCam-vX.Y.Z.apk` and `SHA256SUMS.txt` into the same directory, then
run:

```console
$ sha256sum -c SHA256SUMS.txt
$ apksigner verify --verbose --print-certs HaCam-vX.Y.Z.apk
$ aapt2 dump badging HaCam-vX.Y.Z.apk | head -n 3
$ adb install -r HaCam-vX.Y.Z.apk
```

`apksigner` and `aapt2` are in the Android SDK build-tools directory. Check that
the package is `cl.frabarz.hacam`, the version matches the tag, and the signer
sha256 matches the project certificate. The workflow logs print the same
certificate digest.

## F-Droid follow-up

HaCam is licensed under GPL-3.0-or-later, and `LICENSE` is present. Before
submitting to F-Droid:

- Add Fastlane metadata under `fastlane/metadata/android/en-US/`:
  - `short_description.txt` (under 80 characters, no trailing period)
  - `full_description.txt`
  - `images/icon.png`
  - `images/phoneScreenshots/1.png`, `2.png`, and any additional screenshots
  - `changelogs/<versionCode>.txt` (under 500 characters)
- Keep every release tag matching `versionName` so F-Droid auto-update can find
  new versions.
- Submit a `fdroiddata` metadata recipe. HaCam builds native Rust code with
  NDK 29 and `cargo-ndk`; the recipe may need prebuild steps to install the
  pinned Rust toolchain and `cargo-ndk`.
- Decide whether to offer F-Droid-signed builds or verify reproducible builds
  with the upstream-signed APK using `Binaries` and `AllowedAPKSigningKeys`.
