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

// Signing credentials stay outside the repository: each machine's gitignored local.properties
// points at the keystore shared by debug and release builds.
val localProperties = Properties().apply {
    providers.fileContents(rootProject.layout.projectDirectory.file("local.properties"))
        .asText.orNull
        ?.reader()
        ?.use(::load)
}

fun localProperty(name: String): String? = localProperties.getProperty(name)

val releaseStore = localProperty("evilo.releaseStoreFile")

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
                storePassword = localProperty("evilo.releaseStorePassword")
                keyAlias = localProperty("evilo.releaseKeyAlias")
                keyPassword = localProperty("evilo.releaseKeyPassword")
            }
            create("release") {
                storeFile = rootProject.file(releaseStore)
                storePassword = localProperty("evilo.releaseStorePassword")
                keyAlias = localProperty("evilo.releaseKeyAlias")
                keyPassword = localProperty("evilo.releaseKeyPassword")
            }
        }
    }
    buildTypes {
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
