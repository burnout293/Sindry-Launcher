import java.util.Properties

plugins {
    alias(libs.plugins.android.application)
    alias(libs.plugins.kotlin.compose)
    alias(libs.plugins.kotlin.serialization)
}

// The signing key never lives in the repository. Locally it is described by
// keystore.properties (ignored by git); on GitHub Actions, by secrets.
val keystoreProperties = Properties().apply {
    val file = rootProject.file("keystore.properties")
    if (file.exists()) file.inputStream().use(::load)
}

fun signing(name: String, env: String): String? =
    keystoreProperties.getProperty(name) ?: System.getenv(env)?.takeIf { it.isNotBlank() }

// What is new, for the settings: the same text as on GitHub. Asked for through the provider, so that a change is seen.
fun news(version: String): String = providers.fileContents(rootProject.layout.projectDirectory.file("nouveautes/$version.md")).asText.orNull.orEmpty()
    .lines().filter { it.startsWith("- ") }.joinToString("\\n") { it.drop(2).trim().replace("\\", "\\\\").replace("\"", "\\\"") }

android {
    namespace = "io.github.burnout293.launcher"
    compileSdk {
        version = release(37) { minorApiLevel = 1 }
    }

    defaultConfig {
        applicationId = "io.github.burnout293.launcher"
        minSdk = 26
        targetSdk = 36
        versionCode = 10
        versionName = "0.7.0"
        buildConfigField("boolean", "SERVICES", "true")
        buildConfigField("String", "NEWS", "\"${news(versionName!!)}\"")
    }

    signingConfigs {
        val store = signing("storeFile", "KEYSTORE_FILE")
        if (store != null) {
            create("release") {
                storeFile = rootProject.file(store)
                storePassword = signing("storePassword", "KEYSTORE_PASSWORD")
                keyAlias = signing("keyAlias", "KEY_ALIAS")
                keyPassword = signing("keyPassword", "KEY_PASSWORD") ?: storePassword
            }
        }
    }

    buildTypes {
        release {
            isMinifyEnabled = true
            isShrinkResources = true
            proguardFiles(getDefaultProguardFile("proguard-android-optimize.txt"))
            signingConfig = signingConfigs.findByName("release")
        }
        // The same app without the accessibility and notification services: see src/light.
        create("light") {
            initWith(getByName("release"))
            versionNameSuffix = "-legere"
            buildConfigField("boolean", "SERVICES", "false")
            matchingFallbacks += "release"
        }
        debug {
            applicationIdSuffix = ".debug"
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

    androidResources {
        localeFilters += listOf("fr")
    }

    testOptions {
        unitTests.isIncludeAndroidResources = true
    }

    lint {
        warningsAsErrors = false
        abortOnError = true
    }
}

dependencies {
    implementation(platform(libs.androidx.compose.bom))
    implementation(libs.androidx.activity.compose)
    implementation(libs.androidx.compose.foundation)
    implementation(libs.androidx.compose.material3)
    implementation(libs.androidx.compose.ui)
    implementation(libs.androidx.core.ktx)
    implementation(libs.androidx.lifecycle.runtime.compose)
    implementation(libs.kotlinx.coroutines.android)
    implementation(libs.kotlinx.serialization.json)

    testImplementation(libs.junit)
    testImplementation(libs.robolectric)
    testImplementation(platform(libs.androidx.compose.bom))
    testImplementation(libs.androidx.compose.ui.test)
}
