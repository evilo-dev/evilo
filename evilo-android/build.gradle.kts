import crow.evilo.buildlogic.eviloProperty
import java.util.Properties
import org.jetbrains.kotlin.gradle.dsl.JvmTarget

plugins {
    id("evilo.android.application")
}

kotlin {
    compilerOptions {
        jvmTarget = JvmTarget.fromTarget(libs.versions.jvm.get())
    }
}
dependencies {
    implementation(projects.eviloApp)

    implementation(libs.androidx.activity.compose)
    implementation(libs.androidx.core.splashscreen)

    implementation(libs.compose.uiToolingPreview)
    debugImplementation(libs.compose.uiTooling)
}

// CI reads the official identity from environment variables. Local builds retain the
// gitignored local.properties keystore shared by debug and release builds.
val localProperties = Properties().apply {
    providers.fileContents(rootProject.layout.projectDirectory.file("local.properties"))
        .asText.orNull
        ?.reader()
        ?.use(::load)
}

fun localProperty(name: String): String? = localProperties.getProperty(name)

val signingEnvironment = listOf(
    "ANDROID_KEYSTORE_FILE", "ANDROID_KEYSTORE_PASSWORD", "ANDROID_KEY_ALIAS", "ANDROID_KEY_PASSWORD",
).associateWith { providers.environmentVariable(it).orNull }
val useEnvironmentSigning = signingEnvironment.values.any { it != null }
if (useEnvironmentSigning) {
    require(signingEnvironment.values.all { !it.isNullOrBlank() }) {
        "Official Android signing requires ANDROID_KEYSTORE_FILE, ANDROID_KEYSTORE_PASSWORD, ANDROID_KEY_ALIAS and ANDROID_KEY_PASSWORD."
    }
}
fun signingProperty(localName: String, environmentName: String): String? =
    if (useEnvironmentSigning) signingEnvironment.getValue(environmentName) else localProperty(localName)

val releaseStore = signingProperty("evilo.releaseStoreFile", "ANDROID_KEYSTORE_FILE")
val releaseStorePassword = signingProperty("evilo.releaseStorePassword", "ANDROID_KEYSTORE_PASSWORD")
val releaseKeyAlias = signingProperty("evilo.releaseKeyAlias", "ANDROID_KEY_ALIAS")
val releaseKeyPassword = signingProperty("evilo.releaseKeyPassword", "ANDROID_KEY_PASSWORD")
val apkAbi = providers.gradleProperty("evilo.androidAbi").orNull?.takeUnless { it == "universal" }
require(apkAbi == null || apkAbi in setOf("arm64-v8a", "armeabi-v7a", "x86", "x86_64")) {
    "evilo.androidAbi must be universal, arm64-v8a, armeabi-v7a, x86 or x86_64."
}

android {
    namespace = eviloProperty("EVILO_APPLICATION_ID")
    compileSdk = libs.versions.android.compileSdk.get().toInt()
    // AGP needs the installed NDK's llvm-strip even for prebuilt JNI libraries.
    providers.gradleProperty("evilo.ndkVersion").orNull?.let { ndkVersion = it }

    defaultConfig {
        applicationId = eviloProperty("EVILO_APPLICATION_ID")
        minSdk = libs.versions.android.minSdk.get().toInt()
        targetSdk = libs.versions.android.targetSdk.get().toInt()
        versionCode = eviloProperty("EVILO_VERSION_CODE").toInt()
        versionName = eviloProperty("EVILO_VERSION_NAME")
        resValue("string", "app_name", eviloProperty("EVILO_NAME"))
        apkAbi?.let { ndk.abiFilters.add(it) }
    }
    packaging {
        resources {
            excludes += "/META-INF/{AL2.0,LGPL2.1}"
        }
    }
    signingConfigs {
        if (releaseStore != null) {
            getByName("debug") {
                storeFile = rootProject.file(releaseStore)
                storePassword = releaseStorePassword
                keyAlias = releaseKeyAlias
                keyPassword = releaseKeyPassword
            }
            create("release") {
                storeFile = rootProject.file(releaseStore)
                storePassword = releaseStorePassword
                keyAlias = releaseKeyAlias
                keyPassword = releaseKeyPassword
            }
        }
    }
    buildTypes {
        getByName("debug") {
            // Keep test installs and their private storage separate from the regular app.
            applicationIdSuffix = ".debug"
            resValue("string", "app_name", "Evilo Debug")
        }
        release {
            if (releaseStore != null) signingConfig = signingConfigs.getByName("release")
            isMinifyEnabled = false
            proguardFiles(
                getDefaultProguardFile("proguard-android-optimize.txt"),
                "proguard-rules.pro"
            )
        }
        // A release-like variant that can coexist with the regular app on a test device.
        create("performance") {
            initWith(getByName("release"))
            isMinifyEnabled = true
            isShrinkResources = true
            // Keep the default APK universal for emulators and mixed device fleets.
            providers.gradleProperty("evilo.performanceAbi").orNull?.let { abi ->
                require(abi in setOf("arm64-v8a", "armeabi-v7a", "x86", "x86_64")) {
                    "evilo.performanceAbi must be arm64-v8a, armeabi-v7a, x86 or x86_64"
                }
                require(apkAbi == null || apkAbi == abi) {
                    "evilo.androidAbi and evilo.performanceAbi must select the same ABI when combined."
                }
                ndk.abiFilters.add(abi)
            }
            applicationIdSuffix = ".performance"
            versionNameSuffix = "-perf"
            resValue("string", "app_name", "Evilo Perf")
            signingConfig = signingConfigs.getByName("debug")
            matchingFallbacks += "release"
        }
    }
    compileOptions {
        sourceCompatibility = JavaVersion.toVersion(libs.versions.jvm.get())
        targetCompatibility = JavaVersion.toVersion(libs.versions.jvm.get())
    }
    buildFeatures {
        compose = true
        resValues = true
    }
}
