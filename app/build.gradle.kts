import java.util.Properties

plugins {
    alias(libs.plugins.android.application)
    alias(libs.plugins.kotlin.compose)
    alias(libs.plugins.kotlin.serialization)
}

// Datos de firma: en keystore.properties (NO se sube al repositorio). Ver FIRMA.md
val keystoreProps = Properties().apply {
    val f = rootProject.file("keystore.properties")
    if (f.exists()) f.inputStream().use { load(it) }
}

android {
    namespace = "com.papiroscan.app"
    compileSdk = 37

    defaultConfig {
        applicationId = "io.github.frcprrtech.papiroscan"
        minSdk = 26
        targetSdk = 36
        versionCode = 17
        versionName = "1.1.0"

        testInstrumentationRunner = "androidx.test.runner.AndroidJUnitRunner"

        // Repositorio público (usuario/proyecto) donde se publican las versiones: de ahí la app
        // revisa si hay actualización. Se configura en gradle.properties (papiroscan.githubRepo).
        val githubRepo = (project.findProperty("papiroscan.githubRepo") as String?).orEmpty().trim()
        buildConfigField("String", "GITHUB_REPO", "\"$githubRepo\"")

        ndk {
            abiFilters += listOf("arm64-v8a") // solo 64 bits: todos los teléfonos desde ~2017
        }
    }

    signingConfigs {
        // Clave de prueba fija (respaldada): las versiones de prueba se actualizan sin desinstalar
        getByName("debug") {
            val fixedDebug = rootProject.file("papiroscan-debug.keystore")
            if (fixedDebug.exists()) {
                storeFile = fixedDebug
                storePassword = "android"
                keyAlias = "androiddebugkey"
                keyPassword = "android"
            }
        }
        if (keystoreProps.getProperty("storeFile") != null) {
            create("release") {
                storeFile = rootProject.file(keystoreProps.getProperty("storeFile"))
                storePassword = keystoreProps.getProperty("storePassword")
                keyAlias = keystoreProps.getProperty("keyAlias")
                keyPassword = keystoreProps.getProperty("keyPassword")
            }
        }
    }

    buildTypes {
        release {
            signingConfig = signingConfigs.findByName("release")
            // Sin R8: la versión firmada lleva exactamente el mismo código que la de pruebas. El
            // optimizador reescribía librerías que usan reflexión (ML Kit) y provocaba fallos que solo
            // aparecían en esta versión. Cuesta ~30 MB más de APK, a cambio de que ambas se comporten igual.
            isMinifyEnabled = false
            isShrinkResources = false
            proguardFiles(
                getDefaultProguardFile("proguard-android-optimize.txt"),
                "proguard-rules.pro"
            )
        }
        debug {
            applicationIdSuffix = ".debug"
            isDebuggable = true
        }
    }

    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }

    buildFeatures {
        compose = true
        buildConfig = true
    }

    packaging {
        resources {
            excludes += setOf(
                "/META-INF/{AL2.0,LGPL2.1}",
                "META-INF/DEPENDENCIES",
                "META-INF/LICENSE",
                "META-INF/LICENSE.txt",
                "META-INF/NOTICE",
                "META-INF/NOTICE.txt",
                "META-INF/INDEX.LIST",
                "META-INF/*.SF",
                "META-INF/*.DSA",
                "META-INF/*.RSA",
                // Tablas de criptografía post-cuántica de BouncyCastle: la app no las usa (~8,5 MB)
                "org/bouncycastle/pqc/**"
            )
        }
        // Librerías nativas comprimidas dentro del APK: descarga mucho más liviana
        jniLibs { useLegacyPackaging = true }
    }
}

dependencies {
    implementation(libs.androidx.core.ktx)
    implementation(libs.androidx.core.splashscreen)
    implementation(libs.androidx.activity.compose)
    implementation(libs.androidx.lifecycle.runtime.compose)
    implementation(libs.androidx.lifecycle.viewmodel.compose)
    implementation(libs.androidx.navigation.compose)
    implementation(libs.androidx.datastore.preferences)
    implementation(libs.androidx.exifinterface)
    implementation(libs.androidx.biometric)
    implementation(libs.androidx.work.runtime.ktx)
    implementation(libs.google.material)

    implementation(platform(libs.androidx.compose.bom))
    implementation(libs.androidx.compose.ui)
    implementation(libs.androidx.compose.ui.graphics)
    implementation(libs.androidx.compose.ui.tooling.preview)
    implementation(libs.androidx.compose.material3)
    implementation(libs.androidx.compose.material.icons.extended)
    debugImplementation(libs.androidx.compose.ui.tooling)

    implementation(libs.androidx.camera.core)
    implementation(libs.androidx.camera.camera2)
    implementation(libs.androidx.camera.lifecycle)
    implementation(libs.androidx.camera.view)

    implementation(libs.opencv)
    implementation(libs.mlkit.barcode.scanning)
    implementation(libs.mlkit.text.recognition)
    implementation(libs.mlkit.translate)
    implementation(libs.mlkit.language.id)
    implementation(libs.onnxruntime.android)
    implementation(libs.pdfbox.android)
    implementation(libs.kotlinx.serialization.json)
}

// Las novedades (CAMBIOS.md) viajan dentro de la app para la pantalla «Acerca de» y «Novedades».
val copyChangelog = tasks.register<Copy>("copyChangelog") {
    from(rootProject.file("CAMBIOS.md"))
    into(layout.projectDirectory.dir("src/main/assets"))
}
tasks.named("preBuild") { dependsOn(copyChangelog) }
