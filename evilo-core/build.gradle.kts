plugins {
    id("evilo.multiplatform")
    alias(libs.plugins.kotlinSerialization)
    alias(libs.plugins.ksp)
    alias(libs.plugins.room3)
    alias(libs.plugins.wasmline)
}

kotlin {
    sourceSets {
        commonMain.dependencies {
            api(libs.evilo.library)
            api(libs.wasmline.loader)
            api(libs.ktor.client.core)
            api(libs.kotlinx.coroutines.core)
            implementation(libs.kotlinx.datetime)
            implementation(libs.kotlinx.immutable)
            api(libs.androidx.datastore.core)
            api(libs.androidx.room3.runtime)
            implementation(libs.androidx.sqlite.async)
            api(libs.koin.core)
            implementation(libs.kotlinx.serialization.protobuf)
            implementation(libs.kotlinx.serialization.json)
            implementation(libs.okio)
        }
        androidMain.dependencies {
            implementation(libs.ktor.client.okhttp)
            implementation(libs.wasmline.engine.pulley)
        }
        jvmMain.dependencies {
            implementation(libs.ktor.client.okhttp)
            implementation(libs.wasmline.engine.pulley)
        }
        iosMain.dependencies {
            implementation(libs.ktor.client.darwin)
            implementation(libs.wasmline.engine.pulley)
        }
        commonTest.dependencies {
            implementation(libs.ktor.client.mock)
            implementation(libs.kotlinx.coroutines.test)
        }
    }
}

dependencies {
    listOf("Android", "Jvm", "IosArm64", "IosSimulatorArm64", "Js", "WasmJs").forEach { target ->
        add("ksp$target", libs.androidx.room3.compiler)
    }
}

room3 {
    schemaDirectory("$projectDir/schemas")
}

tasks.register<JavaExec>("checkPluginCatalog") {
    group = "verification"
    description = "Validate a local catalog using the host parser."
    val tests = kotlin.targets.getByName("jvm").compilations.getByName("test")
    classpath(tests.output.allOutputs, tests.runtimeDependencyFiles)
    mainClass.set("crow.evilo.plugin.catalog.CheckPluginCatalogKt")
    val catalog = providers.gradleProperty("catalogFile").orNull
    if (catalog != null) args(rootProject.file(catalog).absolutePath)
}
