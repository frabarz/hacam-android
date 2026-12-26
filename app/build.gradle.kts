import com.android.build.api.variant.HasHostTestsBuilder
import com.android.build.api.variant.HostTestBuilder
import org.jetbrains.kotlin.gradle.dsl.JvmTarget

plugins {
    alias(libs.plugins.android.application)
    alias(libs.plugins.kotlin.android)
    alias(libs.plugins.kotlin.compose)
}

val releaseKeystoreFile = providers.environmentVariable("HACAM_KEYSTORE_FILE").orNull?.takeIf { it.isNotBlank() }
val releaseKeystorePassword = providers.environmentVariable("HACAM_KEYSTORE_PASSWORD").orNull?.takeIf { it.isNotBlank() }
val releaseKeyAlias = providers.environmentVariable("HACAM_KEY_ALIAS").orNull?.takeIf { it.isNotBlank() }
val releaseKeyPassword = providers.environmentVariable("HACAM_KEY_PASSWORD").orNull?.takeIf { it.isNotBlank() }
val releaseSigningEnv = linkedMapOf(
    "HACAM_KEYSTORE_FILE" to releaseKeystoreFile,
    "HACAM_KEYSTORE_PASSWORD" to releaseKeystorePassword,
    "HACAM_KEY_ALIAS" to releaseKeyAlias,
    "HACAM_KEY_PASSWORD" to releaseKeyPassword,
)
val missingReleaseSigning = releaseSigningEnv.filterValues { it == null }.keys
val hasAnyReleaseSigning = missingReleaseSigning.size < releaseSigningEnv.size
val hasReleaseSigning = missingReleaseSigning.isEmpty()
val requireReleaseSigning = providers.gradleProperty("requireReleaseSigning")
    .orNull
    ?.let { it.equals("true", ignoreCase = true) || it.isEmpty() }
    ?: false

if (hasAnyReleaseSigning && !hasReleaseSigning) {
    throw GradleException(
        "Incomplete release signing environment; missing: ${missingReleaseSigning.joinToString(", ")}",
    )
}
if (hasReleaseSigning && !file(requireNotNull(releaseKeystoreFile)).isFile) {
    throw GradleException("HACAM_KEYSTORE_FILE does not exist: $releaseKeystoreFile")
}
if (requireReleaseSigning && !hasReleaseSigning) {
    throw GradleException(
        "Release signing requires HACAM_KEYSTORE_FILE, HACAM_KEYSTORE_PASSWORD, " +
            "HACAM_KEY_ALIAS, and HACAM_KEY_PASSWORD",
    )
}

android {
    namespace = "cl.frabarz.hacam"
    compileSdk = libs.versions.compileSdk.get().toInt()

    // Load-bearing, do not remove. AGP 8.13 defaults to build-tools 35.0.0,
    // which is not the version the Nix flake installs - the build would
    // download it at build time instead of using the pinned one. The flake
    // reads this version from libs.versions.toml, so there is only one place
    // to change it.
    buildToolsVersion = libs.versions.buildTools.get()

    defaultConfig {
        applicationId = "cl.frabarz.hacam"
        minSdk = libs.versions.minSdk.get().toInt()
        targetSdk = libs.versions.targetSdk.get().toInt()
        versionCode = 1
        versionName = "0.1.0"

        testInstrumentationRunner = "androidx.test.runner.AndroidJUnitRunner"
    }

    signingConfigs {
        if (hasReleaseSigning) {
            create("release") {
                storeFile = file(requireNotNull(releaseKeystoreFile))
                storePassword = releaseKeystorePassword
                keyAlias = releaseKeyAlias
                keyPassword = releaseKeyPassword
            }
        }
    }

    buildTypes {
        debug {
            applicationIdSuffix = ".debug"
            versionNameSuffix = "-debug"
        }
        release {
            isMinifyEnabled = true
            isShrinkResources = true
            proguardFiles(
                getDefaultProguardFile("proguard-android-optimize.txt"),
                "proguard-rules.pro",
            )
            // Debug signing keeps local `assembleRelease` usable out of the box.
            // Release builds in CI pass -PrequireReleaseSigning=true and sign
            // with HACAM_* environment variables.
            signingConfig = signingConfigs.findByName("release") ?: signingConfigs.getByName("debug")
        }
    }

    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }

    buildFeatures {
        compose = true
    }

    sourceSets {
        getByName("main") {
            jniLibs.srcDir(layout.buildDirectory.dir("generated/jniLibs"))
        }
    }

    packaging {
        resources {
            excludes += "/META-INF/{AL2.0,LGPL2.1}"
        }
    }

    testOptions {
        unitTests {
            // Required for Robolectric to read the merged manifest and resources.
            isIncludeAndroidResources = true

            all { test ->
                // Robolectric downloads its `android-all` runtimes at test time.
                // The Nix build pre-fetches them into the store and points
                // Robolectric at them, so the checks do not depend on the
                // network. Outside Nix the variable is unset and Robolectric
                // resolves the runtimes as usual.
                providers.environmentVariable("ROBOLECTRIC_DEPENDENCY_DIR").orNull?.let { dir ->
                    test.systemProperty("robolectric.offline", "true")
                    test.systemProperty("robolectric.dependency.dir", dir)
                }
            }
        }
    }

    lint {
        abortOnError = true
        checkDependencies = true
        warningsAsErrors = false
    }
}

kotlin {
    compilerOptions {
        jvmTarget.set(JvmTarget.JVM_17)
    }
}

dependencies {
    implementation(libs.androidx.core.ktx)
    implementation(libs.androidx.exifinterface)
    implementation(libs.androidx.activity.compose)
    implementation(libs.androidx.lifecycle.runtime.ktx)
    implementation(libs.androidx.lifecycle.runtime.compose)
    implementation(libs.androidx.lifecycle.viewmodel.compose)
    implementation(libs.kotlinx.coroutines.android)

    implementation(platform(libs.compose.bom))
    implementation(libs.compose.ui)
    implementation(libs.compose.ui.graphics)
    implementation(libs.compose.ui.tooling.preview)
    implementation(libs.compose.material3)
    implementation(libs.compose.material.icons.core)
    debugImplementation(libs.compose.ui.tooling)

    testImplementation(libs.junit)
    testImplementation(libs.turbine)
    testImplementation(libs.robolectric)
    testImplementation(libs.kotlinx.coroutines.test)
    testImplementation(libs.androidx.test.core.ktx)
    testImplementation(libs.androidx.test.ext.junit)
    testImplementation(platform(libs.compose.bom))
    testImplementation(libs.androidx.compose.ui.test.junit4)

    androidTestImplementation(libs.junit)
    androidTestImplementation(libs.androidx.test.core.ktx)
    androidTestImplementation(libs.androidx.test.ext.junit)
    androidTestImplementation(libs.androidx.test.runner)
    androidTestImplementation(platform(libs.compose.bom))
    androidTestImplementation(libs.androidx.compose.ui.test.junit4)

    // Ships the empty activity used by Compose UI tests (both androidTest and
    // Robolectric-based unit tests).
    debugImplementation(libs.androidx.compose.ui.test.manifest)
}

androidComponents {
    beforeVariants(selector().withBuildType("release")) { variantBuilder ->
        // `enableUnitTest` is deprecated and goes away in AGP 9. The
        // replacement is the host test builder.
        @Suppress("UNCHECKED_CAST")
        val hostTests = (variantBuilder as HasHostTestsBuilder).hostTests
        val unitTest = requireNotNull(hostTests[HostTestBuilder.UNIT_TEST_TYPE]) {
            "No unit test builder on ${variantBuilder.name}; the release variant " +
                "would run unit tests it is meant to skip"
        }
        unitTest.enable = false
    }
}


val rustJniOut = layout.buildDirectory.dir("generated/jniLibs")
val cargoBuildJni by tasks.registering(Exec::class) {
    group = "build"
    description = "Builds the Rust camera JNI library for arm64-v8a"
    workingDir(rootProject.file("rust"))
    inputs.dir(rootProject.file("rust/hacam-lib-rs/src"))
    inputs.dir(rootProject.file("rust/hacam-jni/src"))
    inputs.files(
        rootProject.file("rust/Cargo.toml"),
        rootProject.file("rust/Cargo.lock"),
        rootProject.file("rust/hacam-lib-rs/Cargo.toml"),
        rootProject.file("rust/hacam-jni/Cargo.toml"),
        rootProject.file("rust/.cargo/config.toml"),
    )
    outputs.dir(rustJniOut)
    commandLine(
        "cargo", "ndk", "-t", "arm64-v8a",
        "-o", rustJniOut.get().asFile.absolutePath,
        "build", "-p", "hacam-jni", "--release",
    )
}
tasks.matching { it.name.startsWith("merge") && it.name.endsWith("JniLibFolders") }.configureEach {
    dependsOn(cargoBuildJni)
}
