import java.util.Properties

plugins {
    alias(libs.plugins.android.application)
    alias(libs.plugins.kotlin.multiplatform)
    alias(libs.plugins.kotlin.compose)
    alias(libs.plugins.kotlin.serialization)
    alias(libs.plugins.compose.multiplatform)
    alias(libs.plugins.sqldelight)
}

// Firma de release: los secretos salen de keystore.properties (gitignored) o de las variables
// TOKIMICHI_*. Sin ninguna, el release no se firma y publicar_release.py se niega a seguir.
val keystoreProps = Properties().apply {
    val f = rootProject.file("keystore.properties")
    if (f.exists()) f.inputStream().use { load(it) }
}

fun datoFirma(clave: String, entorno: String): String? =
    (keystoreProps[clave] as String?)?.takeIf { it.isNotBlank() }
        ?: System.getenv(entorno)?.takeIf { it.isNotBlank() }

kotlin {
    androidTarget {
        compilerOptions {
            jvmTarget.set(org.jetbrains.kotlin.gradle.dsl.JvmTarget.JVM_17)
        }
    }

    listOf(iosArm64(), iosSimulatorArm64()).forEach { target ->
        target.binaries.framework {
            baseName = "ComposeApp"
            isStatic = true
            linkerOpts("-lsqlite3")
        }
    }

    sourceSets {
        commonMain.dependencies {
            implementation(compose.runtime)
            implementation(compose.foundation)
            implementation(compose.material3)
            implementation(compose.materialIconsExtended)
            implementation(compose.ui)
            implementation(compose.components.resources)
            implementation(libs.coroutines.core)
            implementation(libs.datetime)
            implementation(libs.serialization.json)
            implementation(libs.sqldelight.coroutines)
            implementation(libs.lifecycle.viewmodel.compose)
            implementation(libs.lifecycle.runtime.compose)
            implementation(libs.coil.compose)
            implementation(project(":montaje"))
        }
        androidMain.dependencies {
            implementation(libs.activity.compose)
            implementation(libs.coroutines.android)
            implementation(libs.sqldelight.android)
            implementation(libs.work.runtime)
            implementation(libs.play.services.auth)
            implementation(libs.coil.video)
            implementation(project(":actualizador"))
        }
        iosMain.dependencies {
            implementation(libs.sqldelight.native)
        }
        commonTest.dependencies {
            implementation(kotlin("test"))
            implementation(libs.coroutines.test)
        }
        androidUnitTest.dependencies {
            implementation(libs.sqldelight.sqlite)
        }
    }
}

android {
    namespace = "com.marcmayol.tokimichi"
    compileSdk = libs.versions.compileSdk.get().toInt()

    defaultConfig {
        applicationId = "com.marcmayol.tokimichi"
        minSdk = libs.versions.minSdk.get().toInt()
        targetSdk = libs.versions.targetSdk.get().toInt()
        versionCode = providers.gradleProperty("appVersionCode").get().toInt()
        versionName = providers.gradleProperty("appVersionName").get()
    }
    buildFeatures {
        buildConfig = true
    }
    signingConfigs {
        val store = datoFirma("storeFile", "TOKIMICHI_STORE_FILE")
        if (store != null) create("release") {
            storeFile = file(store)
            storePassword = datoFirma("storePassword", "TOKIMICHI_STORE_PASSWORD")
            keyAlias = datoFirma("keyAlias", "TOKIMICHI_KEY_ALIAS")
            keyPassword = datoFirma("keyPassword", "TOKIMICHI_KEY_PASSWORD")
        }
    }
    buildTypes {
        // Otro paquete: la de pruebas puede convivir con la publicada sin tocar sus datos.
        debug {
            applicationIdSuffix = ".debug"
            versionNameSuffix = "-debug"
        }
        release {
            signingConfig = signingConfigs.findByName("release")
        }
    }
    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }
}

sqldelight {
    databases {
        create("TokimichiDb") {
            packageName.set("com.marcmayol.tokimichi.db")
            schemaOutputDirectory.set(file("src/commonMain/sqldelight/databases"))
            verifyMigrations.set(true)
        }
    }
}
