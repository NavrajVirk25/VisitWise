import java.util.Properties

plugins {
    alias(libs.plugins.android.application)
    alias(libs.plugins.ksp)
    alias(libs.plugins.room)
}

android {
    namespace = "ca.kpu.visitwise"
    compileSdk {
        version = release(37)
    }

    defaultConfig {
        applicationId = "ca.kpu.visitwise"
        minSdk = 26
        targetSdk = 37
        versionCode = 1
        versionName = "1.0"

        testInstrumentationRunner = "androidx.test.runner.AndroidJUnitRunner"

        // Where the app finds Ollama, the local AI that writes visit summaries, and which model
        // it asks. Each teammate can override them in local.properties (not in Git):
        //   ollama.url=http://127.0.0.1:11434/   (a real phone, after: adb reverse tcp:11434 tcp:11434)
        //   ollama.model=llama3.2:3b             (a smaller model for a computer with less memory)
        // The default address is the emulator's name for the computer running it.
        buildConfigField("String", "OLLAMA_BASE_URL", "\"${localProperty("ollama.url", "http://10.0.2.2:11434/")}\"")
        buildConfigField("String", "OLLAMA_MODEL", "\"${localProperty("ollama.model", "qwen2.5:7b")}\"")
        // Where the app finds whisper.cpp's server, which turns recorded speech into text on the
        // same computer. Override with whisper.url=... in local.properties, like ollama.url.
        buildConfigField("String", "WHISPER_BASE_URL", "\"${localProperty("whisper.url", "http://10.0.2.2:8178/")}\"")
    }

    buildTypes {
        release {
            optimization {
                enable = true
                packageScope = setOf("androidx.**", "kotlin.**", "kotlinx.**")
            }
        }
    }
    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_11
        targetCompatibility = JavaVersion.VERSION_11
    }
    buildFeatures {
        viewBinding = true
        buildConfig = true
    }
}

// Room writes a JSON copy of each database version here, so schema changes show up in Git
// and can be checked when a migration is written.
room {
    schemaDirectory("$projectDir/schemas")
}

dependencies {
    implementation(libs.androidx.activity.ktx)
    implementation(libs.androidx.appcompat)
    implementation(libs.androidx.constraintlayout)
    implementation(libs.androidx.datastore.preferences)
    implementation(libs.androidx.core.ktx)
    implementation(libs.androidx.lifecycle.runtime.ktx)
    implementation(libs.androidx.lifecycle.viewmodel.ktx)
    implementation(libs.androidx.recyclerview)
    implementation(libs.material)
    // Declared directly so the app and kotlinx-coroutines-test use the same version;
    // Room alone would pull in an older one and the tests would crash at runtime.
    implementation(libs.kotlinx.coroutines.android)
    // Same reason: Lifecycle pulls in an old 1.7.3, and the device tests are forced to the app's
    // version, so room-testing (which needs 1.8 or newer) would crash reading the schema files.
    implementation(libs.kotlinx.serialization.core)
    implementation(libs.androidx.room.runtime)
    implementation(libs.androidx.room.ktx)
    ksp(libs.androidx.room.compiler)
    // Online lookups (Health Canada, MedlinePlus). Responses are read as plain text and parsed
    // by hand into JSON elements or XML, so no serialization compiler plugin is needed.
    implementation(libs.retrofit)
    implementation(libs.kotlinx.serialization.json)
    // The map on the Find care nearby screen: open source, and needs no API key. The map style
    // comes from OpenFreeMap and the places from OpenStreetMap's Overpass API.
    implementation(libs.maplibre.android)
    // Dose reminders: runs the reminder at each dose time, even after the app is closed or the
    // phone restarts.
    implementation(libs.androidx.work.runtime.ktx)
    // The optional app lock: one system prompt for the phone's fingerprint, face or screen lock
    // (PIN, pattern or password), on every Android version the app supports.
    implementation(libs.androidx.biometric)
    testImplementation(libs.junit)
    testImplementation(libs.kotlinx.coroutines.test)
    androidTestImplementation(libs.androidx.espresso.core)
    androidTestImplementation(libs.androidx.junit)
    androidTestImplementation(libs.kotlinx.coroutines.test)
    // MigrationTestHelper, which builds an old database version and checks a migration.
    androidTestImplementation(libs.androidx.room.testing)
}

/** A value from local.properties, which is not in Git, or [default] when it is missing (as on CI). */
fun localProperty(key: String, default: String): String {
    val file = rootProject.file("local.properties")
    if (!file.exists()) return default
    val properties = Properties().apply { file.inputStream().use(::load) }
    return properties.getProperty(key, default)
}
