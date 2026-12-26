{
  description = "HaCam - Android app boilerplate (Kotlin + Jetpack Compose, Android 10+)";

  inputs = {
    nixpkgs.url = "github:NixOS/nixpkgs/nixos-26.05";
  };

  outputs = { self, nixpkgs }:
    let
      systems = [ "x86_64-linux" "aarch64-linux" "x86_64-darwin" "aarch64-darwin" ];
      forAllSystems = nixpkgs.lib.genAttrs systems;

      # The Gradle version the project's own wrapper pins, read from the
      # wrapper rather than restated here.
      wrapperGradleVersion =
        let
          properties = builtins.readFile ./gradle/wrapper/gradle-wrapper.properties;
          distributionUrl = builtins.head (builtins.filter
            (line: builtins.isString line && builtins.match ".*distributionUrl=.*" line != null)
            (builtins.split "\n" properties));
        in
        builtins.head (builtins.match ".*gradle-([0-9.]+)-bin.zip.*" distributionUrl);

      # The build-tools version, read from the Gradle version catalog so the
      # SDK and the build cannot disagree about it.
      buildToolsVersion =
        let
          catalog = builtins.readFile ./gradle/libs.versions.toml;
          entry = builtins.head (builtins.filter
            (line: builtins.isString line && builtins.match ".*buildTools = .*" line != null)
            (builtins.split "\n" catalog));
        in
        builtins.head (builtins.match ".*buildTools = \"([0-9.]+)\".*" entry);

      mkPkgs = system:
        import nixpkgs {
          inherit system;
          config = {
            allowUnfree = true;
            android_sdk.accept_license = true;
          };
        };

      androidConfig = {
        cmdLineToolsVersion = "latest";
        toolsVersion = "latest";
        platformToolsVersion = "latest";
        buildToolsVersions = [ buildToolsVersion ];
        platformVersions = [ "36" ];
        includeEmulator = false;
        includeSystemImages = false;
        includeNDK = true;
        ndkVersion = "29.0.14206865";
        includeCmake = false;
      };

      mkAndroidEnv = pkgs: pkgs.androidenv.composeAndroidPackages androidConfig;

      mkDevShell = pkgs:
        let
          androidSdk = mkAndroidEnv pkgs;
        in
        pkgs.mkShell {
          name = "hacam-android";

          packages = with pkgs; [
            jdk17
            gradle_8
            git
            rustup
            cargo-ndk
            binutils
            unzip
            androidSdk.androidsdk
          ];

          shellHook = ''
            export JAVA_HOME=${pkgs.jdk17.home}
            export ANDROID_HOME=${androidSdk.androidsdk}/libexec/android-sdk
            export ANDROID_SDK_ROOT=$ANDROID_HOME
            export ANDROID_NDK_HOME=$(ls -d "$ANDROID_HOME"/ndk/* | head -n1)
            export ANDROID_NDK_ROOT=$ANDROID_NDK_HOME
            export RUSTUP_HOME=''${RUSTUP_HOME:-$HOME/.rustup}
            if ! rustup toolchain list 2>/dev/null | grep -q '^1.95.0'; then
              rustup toolchain install 1.95.0 --profile minimal --target aarch64-linux-android
            fi
            rustup default 1.95.0 >/dev/null 2>&1 || true
            export PATH=$JAVA_HOME/bin:$ANDROID_HOME/cmdline-tools/latest/bin:$ANDROID_HOME/emulator:$PATH

            cat <<'EOF'
            HaCam Android dev shell

              gradle assembleDebug   build the debug APK
              gradle test             run the JVM unit tests (includes Robolectric)
              gradle connectedCheck   run the instrumented tests (needs a device)
              gradle lint             run Android lint
              adb devices             list connected devices
            EOF
          '';
        };

      mkGradleDerivation = pkgs: { name, tasks, install, robolectric ? false }:
        let
          androidSdk = mkAndroidEnv pkgs;

          # Robolectric resolves its `android-all` runtimes over the network at
          # test time, with no hash check. A stalled download fails the check
          # with "Unable to locate dependency" or "No compose hierarchies
          # found" - both of which point at the test code rather than at the
          # network. Fetching them here gives the build content-addressed,
          # cached artifacts, and a clear error if the fetch itself fails.
          #
          # The runtimes are named by the API level and Robolectric's own build
          # id, so a Robolectric upgrade means new names and new hashes here.
          # Robolectric asks for a missing one by name, which makes the
          # breakage obvious rather than silent.
          androidAll = api: hash: pkgs.fetchurl {
            url = "https://repo1.maven.org/maven2/org/robolectric/android-all-instrumented/"
              + "android-all-instrumented-${api}.jar";
            inherit hash;
          };
          robolectricRuntimes = pkgs.runCommand "robolectric-runtimes" { } ''
            mkdir -p $out
            cp ${androidAll "10-robolectric-5803371-i7" "sha256-cA+zu4j/NGlpuVUkG4bS9V05VIi/XfHo7d+9ADmAx4o="} \
              $out/android-all-instrumented-10-robolectric-5803371-i7.jar
            cp ${androidAll "15-robolectric-13954326-i7" "sha256-BsTIYC1tt0hiZqmCvFWDTtbf69YqC4jayiBBOezxQss="} \
              $out/android-all-instrumented-15-robolectric-13954326-i7.jar
          '';

          # An allowlist of what the Gradle build actually reads.
          #
          # A denylist would be shorter, but it has to be maintained: a
          # developer's local.properties carries a personal sdk.dir, and AGP
          # resolves that before ANDROID_HOME, so letting it into the build
          # silently swaps the pinned SDK for whatever is on their machine.
          # An allowlist cannot leak anything by being forgotten.
          regular = file: file.type == "regular";
          src = nixpkgs.lib.fileset.toSource {
            root = ./.;
            fileset = nixpkgs.lib.fileset.unions [
              (nixpkgs.lib.fileset.fileFilter regular ./gradle)
              (nixpkgs.lib.fileset.fileFilter regular ./app/src)
              (nixpkgs.lib.fileset.fileFilter regular ./app/build.gradle.kts)
              (nixpkgs.lib.fileset.fileFilter regular ./app/proguard-rules.pro)
              (nixpkgs.lib.fileset.fileFilter regular ./build.gradle.kts)
              (nixpkgs.lib.fileset.fileFilter regular ./settings.gradle.kts)
              (nixpkgs.lib.fileset.fileFilter regular ./gradle.properties)
              (nixpkgs.lib.fileset.fileFilter regular ./gradlew)
              (nixpkgs.lib.fileset.fileFilter regular ./scripts)
              (nixpkgs.lib.fileset.fileFilter regular ./rust)
            ];
          };
        in
        # The dev shell and the CI builds both use nixpkgs' Gradle, and the
        # project's wrapper pins its own. If those two ever disagree, a
        # failure in the shell stops reproducing in CI. Fail the evaluation
        # instead of letting them drift apart quietly.
        assert pkgs.gradle_8.version == wrapperGradleVersion;
        pkgs.stdenvNoCC.mkDerivation {
          inherit name src;
          nativeBuildInputs = [ pkgs.jdk17 pkgs.gradle_8 pkgs.rustup pkgs.cargo-ndk pkgs.binutils pkgs.unzip androidSdk.androidsdk ]
            ++ nixpkgs.lib.optional robolectric robolectricRuntimes;
          dontConfigure = true;
          dontFix = true;
          buildPhase = ''
            export JAVA_HOME=${pkgs.jdk17.home}
            export ANDROID_HOME=${androidSdk.androidsdk}/libexec/android-sdk
            export ANDROID_SDK_ROOT=$ANDROID_HOME
            export ANDROID_NDK_HOME=$(ls -d "$ANDROID_HOME"/ndk/* | head -n1)
            export ANDROID_NDK_ROOT=$ANDROID_NDK_HOME
            export CARGO_HOME=$TMPDIR/cargo-home
            export RUSTUP_HOME=$TMPDIR/rustup
            rustup toolchain install 1.95.0 --profile minimal --target aarch64-linux-android
            rustup default 1.95.0
            export HOME=$TMPDIR/home
            export ANDROID_PREFS_ROOT=$HOME/.android
            export GRADLE_USER_HOME=$TMPDIR/gradle-home
            export JAVA_TOOL_OPTIONS="-Duser.home=$HOME"
            mkdir -p $HOME/.m2/repository
            ${nixpkgs.lib.optionalString robolectric ''
              export ROBOLECTRIC_DEPENDENCY_DIR=${robolectricRuntimes}
            ''}
            gradle --no-daemon --stacktrace ${nixpkgs.lib.escapeShellArgs tasks}
          '';
          installPhase = install;
          __noChroot = true;
        };
    in
    {
      devShells = forAllSystems (system: {
        default = mkDevShell (mkPkgs system);
      });

      packages = forAllSystems (system:
        let
          pkgs = mkPkgs system;
          debugApk = mkGradleDerivation pkgs {
            name = "hacam-debug-apk";
            tasks = [ "assembleDebug" ];
            install = ''
              mkdir -p $out
              cp app/build/outputs/apk/debug/*.apk $out/
            '';
          };
        in
        {
          default = debugApk;
          debug-apk = debugApk;
        });

      checks = forAllSystems (system:
        let
          pkgs = mkPkgs system;

          # The gates `nix flake check` runs. `gradle test` alone was not
          # enough: lint is configured to abort on error and the release
          # build runs R8, and neither was exercised by anything.
          #
          # `robolectric` says whether the check runs the JVM tests, and so
          # needs Robolectric's runtimes pre-fetched.
          mkCheck = name: tasks: install: robolectric: mkGradleDerivation pkgs {
            name = "hacam-${name}";
            inherit tasks install robolectric;
          };
        in
        {
          # The reports are installed next to the check, so a failure can be
          # read without reproducing it locally. A missing report is an
          # error rather than an empty directory: the task always produces one.
          unit-tests = mkCheck "unit-tests" [ "test" ] ''
            mkdir -p $out
            cp -r app/build/reports/tests $out/reports
            cp -r app/build/test-results $out/test-results
          '' true;
          lint = mkCheck "lint" [ "lint" ] ''
            mkdir -p $out
            cp -r app/build/reports/lint-results-debug.html $out/
            cp -r app/build/reports/lint-results-debug.xml $out/
          '' false;
          release-build = mkCheck "release-build" [ "assembleRelease" ] ''
            mkdir -p $out
            cp app/build/outputs/apk/release/app-release.apk $out/
            ./scripts/verify-apk.sh $out/app-release.apk
          '' false;
        });

      formatter = forAllSystems (system: (mkPkgs system).nixpkgs-fmt);
    };
}
