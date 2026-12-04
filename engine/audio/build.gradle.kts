plugins {
    alias(libs.plugins.android.library)
    alias(libs.plugins.kotlin.android)
}

android {
    namespace = "com.genoma.shiftrecorder.engine.audio"
    compileSdk = 35

    defaultConfig {
        minSdk = 31
        consumerProguardFiles("consumer-rules.pro")
    }

    buildFeatures {
        aidl = true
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
    implementation(libs.shizuku.api)
    implementation(libs.shizuku.provider)

    // Timeout unico della start() Enhanced: il valore vive in :bridge-api, mai duplicato qui.
    implementation(project(":bridge-api"))
    // Cifratura at-rest dei file catturati: la logica vive in :data:vault (SecureFileStore).
    implementation(project(":data:vault"))

    testImplementation(libs.junit)
}
