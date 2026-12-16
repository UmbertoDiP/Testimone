plugins {
    alias(libs.plugins.android.library)
    alias(libs.plugins.kotlin.android)
}

android {
    namespace = "com.genoma.shiftrecorder.engine.transcription"
    compileSdk = 35
    ndkVersion = "27.0.12077973"

    defaultConfig {
        minSdk = 31
        consumerProguardFiles("consumer-rules.pro")
        // whisper.cpp e' compilato solo per arm64: le altre ABI non avrebbero nessun motore.
        ndk {
            abiFilters += listOf("arm64-v8a")
        }
        externalNativeBuild {
            cmake {
                arguments += listOf("-DANDROID_STL=c++_shared")
            }
        }
    }

    externalNativeBuild {
        cmake {
            path = file("src/main/cpp/CMakeLists.txt")
            version = "3.22.1"
        }
    }

    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }

    kotlinOptions {
        jvmTarget = "17"
    }

    testOptions {
        unitTests.isIncludeAndroidResources = false
    }
}

dependencies {
    implementation(libs.androidx.core.ktx)
    implementation(libs.kotlinx.coroutines.android)

    // Il vault fornisce la decifratura (SecureFileStore) e le entita' della trascrizione.
    implementation(project(":data:vault"))
    // Il picco si misura con lo stesso estrattore gia' usato per la qualita' della cattura.
    implementation(project(":engine:audio"))

    // Un solo motore: whisper.cpp. Vosk e ML Kit sono stati rimossi il 2026-12-16.

    testImplementation(libs.junit)
    // org.json reale nei test JVM: su android.jar le classi omonime sono solo stub.
    testImplementation("org.json:json:20240303")
}
