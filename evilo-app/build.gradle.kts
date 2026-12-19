import crow.evilo.buildlogic.GenerateEviloAppConfiguration
import crow.evilo.buildlogic.GenerateEviloPluginKeys
import crow.evilo.buildlogic.eviloPluginKeyDirectory
import crow.evilo.buildlogic.eviloProperty
import org.jetbrains.kotlin.gradle.plugin.mpp.KotlinNativeTarget
import org.jetbrains.kotlin.gradle.tasks.KotlinCompilationTask

plugins {
    id("evilo.compose")
    alias(libs.plugins.wasmline)
    alias(libs.plugins.aboutlibraries)
}

val pluginKeys = tasks.register<GenerateEviloPluginKeys>("generatePluginSigningKeys") {
    group = "evilo"
    description = "Create the unique plugin-signing authority outside the repository; never overwrite existing keys."
    keyDirectory.set(eviloPluginKeyDirectory())
    repositoryDirectory.set(rootProject.layout.projectDirectory)
    outputs.upToDateWhen { false }
}
val appConfiguration = tasks.register<GenerateEviloAppConfiguration>("generateEviloAppConfiguration") {
    val supplied = providers.environmentVariable("EVILO_PUBLIC_KEY_HEX")
    publicKeyHex.set(supplied)
    if (!supplied.isPresent) publicKeyFile.set(layout.file(provider { eviloPluginKeyDirectory().resolve("public.key") }))
    appVersion.set(eviloProperty("EVILO_VERSION_NAME"))
    appVersionCode.set(eviloProperty("EVILO_VERSION_CODE").toLong())
    outputDirectory.set(layout.buildDirectory.dir("generated/eviloConfiguration"))
}
tasks.withType<KotlinCompilationTask<*>>().configureEach { dependsOn(appConfiguration) }

kotlin {
    sourceSets.commonMain.get().kotlin.srcDir(appConfiguration.flatMap { it.outputDirectory })
    android {
        namespace = "${eviloProperty("EVILO_NAMESPACE")}.app.shared"
        androidResources.enable = true
    }

    // Browser UI test bundles need the Skiko executable runtime even in this shared module.
    js { binaries.executable() }
    @OptIn(org.jetbrains.kotlin.gradle.ExperimentalWasmDsl::class)
    wasmJs { binaries.executable() }

    targets.withType<KotlinNativeTarget>().configureEach {
        binaries.framework {
            baseName = "Evilo"
            isStatic = true
        }
    }

    sourceSets {
        commonMain.dependencies {
            api(projects.eviloCore)
            implementation(libs.kotlinx.datetime)
            implementation(libs.compose.animation)
            implementation(libs.aboutlibraries.core)
            implementation(libs.compose.ui.backhandler)
            implementation(libs.coil.compose)
            implementation(libs.coil.core)
            implementation(libs.koin.compose)
            implementation(libs.androidx.datastore.okio)
            implementation(libs.okio)
        }
        commonTest.dependencies {
            implementation(libs.ktor.client.mock)
            implementation(libs.kotlinx.coroutines.test)
        }
        androidMain.dependencies {
            implementation(libs.androidx.core)
            implementation(libs.androidx.activity.compose)
            implementation(libs.androidx.sqlite.bundled)
            implementation(libs.androidx.media3.exoplayer)
            implementation(libs.androidx.media3.exoplayer.hls)
            implementation(libs.androidx.media3.datasource)
        }
        jvmMain.dependencies {
            implementation(libs.androidx.sqlite.bundled)
            implementation(libs.vlcj)
        }
        jvmTest.dependencies {
            // Dock/cover geometry tests build real Skia paths, which need the host runtime.
            implementation(compose.desktop.currentOs)
        }
        iosMain.dependencies {
            implementation(libs.androidx.sqlite.bundled)
        }
        webMain.dependencies {
            implementation(libs.androidx.sqlite.web)
            implementation(libs.kotlinx.browser)
        }
    }
}

// AboutLibraries owns dependency discovery and license data; no handwritten list.
val aboutLibrariesExportedJson = layout.buildDirectory.file("generated/aboutLibrariesExport/aboutlibraries.json")
val mergeCommonMainComposeResources = tasks.register<Sync>("mergeCommonMainComposeResources") {
    from(layout.projectDirectory.dir("src/commonMain/composeResources"))
    from(aboutLibrariesExportedJson) { into("files") }
    dependsOn("exportLibraryDefinitions")
    into(layout.buildDirectory.dir("generated/mergedCommonMainComposeResources"))
}
aboutLibraries {
    export {
        outputFile = aboutLibrariesExportedJson
        prettyPrint = true
    }
    library {
        duplicationMode = com.mikepenz.aboutlibraries.plugin.DuplicateMode.MERGE
        duplicationRule = com.mikepenz.aboutlibraries.plugin.DuplicateRule.SIMPLE
    }
}
compose.resources {
    packageOfResClass = "crow.evilo.app.resources"
    customDirectory("commonMain", mergeCommonMainComposeResources.map {
        layout.buildDirectory.dir("generated/mergedCommonMainComposeResources").get()
    })
}

tasks.register<JavaExec>("benchmarkMedia") {
    group = "verification"
    description = "Measure catalog filtering, sorting and library paging on the JVM."
    val tests = kotlin.targets.getByName("jvm").compilations.getByName("test")
    classpath(tests.output.allOutputs, tests.runtimeDependencyFiles)
    mainClass.set("crow.evilo.feature.reader.MediaBenchmarkKt")
}
