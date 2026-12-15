import java.util.Properties

plugins {
    alias(libs.plugins.android.application)
    alias(libs.plugins.kotlin.android)
    alias(libs.plugins.kotlin.compose)
}

val appVersionName = System.getenv("VERSION_NAME") ?: project.findProperty("versionName")?.toString() ?: "0.1.0"

// Il codice nasce dalla versione (0.10.1 -> 1001) quando non e' dichiarato: un APK
// ufficiale aggiorna sempre il precedente, anche se la build e' fatta a mano.
fun versionCodeOf(name: String): Int = name.split(".").let { parts ->
    val major = parts.getOrNull(0)?.toIntOrNull() ?: 0
    val minor = parts.getOrNull(1)?.toIntOrNull() ?: 0
    val patch = parts.getOrNull(2)?.toIntOrNull() ?: 0
    major * 10_000 + minor * 100 + patch
}

val appVersionCode = (System.getenv("VERSION_CODE") ?: project.findProperty("versionCode")?.toString()
    ?: versionCodeOf(appVersionName).toString()).toInt()

val keystorePath = System.getenv("KEYSTORE_FILE")
val hasReleaseSigning = !keystorePath.isNullOrBlank() && File(keystorePath).exists()

/**
 * Chiave del modello di riassunto: mai nel repo. Arriva da local.properties o dall'ambiente,
 * e senza chiave resta vuota: l'app usa il riassunto locale e non chiede niente alla rete.
 */
fun deepSeekKey(): String {
    fun cleaned(value: String?): String = value.orEmpty().trim().replace("\"", "").replace("\n", "")
    val fromEnvironment = cleaned(System.getenv("DEEPSEEK_API_KEY"))
    if (fromEnvironment.isNotEmpty()) return fromEnvironment
    val fromProperty = cleaned(project.findProperty("DEEPSEEK_API_KEY")?.toString())
    if (fromProperty.isNotEmpty()) return fromProperty
    val local = rootProject.file("local.properties")
    if (!local.exists()) return ""
    val properties = Properties()
    local.inputStream().use { properties.load(it) }
    return cleaned(properties.getProperty("DEEPSEEK_API_KEY"))
}

val deepSeekApiKey = deepSeekKey()

android {
    namespace = "com.genoma.shiftrecorder"
    compileSdk = 35

    testOptions {
        // Un processo per test: nessuno stato Compose condiviso tra i casi.
        execution = "ANDROIDX_TEST_ORCHESTRATOR"
        // Robolectric apre manifest e risorse vere: le card si provano senza emulatore.
        unitTests.isIncludeAndroidResources = true
    }

    defaultConfig {
        applicationId = "com.genoma.shiftrecorder"
        minSdk = 31
        targetSdk = 35
        versionCode = appVersionCode
        versionName = appVersionName
        testInstrumentationRunner = "androidx.test.runner.AndroidJUnitRunner"
        // ID client OAuth Web: serve al pannello cloud, non al login dell'app.
        buildConfigField(
            "String",
            "GOOGLE_WEB_CLIENT_ID",
            "\"675957370157-bn3ave824tihinenb05sdc3sssd96595.apps.googleusercontent.com\"",
        )
        // Il dominio del prodotto, non quello del worker: l'app non espone handle personali.
        buildConfigField(
            "String",
            "API_BASE_URL",
            "\"https://shiftrecorder.pages.dev\"",
        )
        // Vuota quando la chiave non e' configurata: la compilazione non dipende da un segreto.
        buildConfigField(
            "String",
            "DEEPSEEK_API_KEY",
            "\"${deepSeekApiKey.replace("\\", "\\\\")}\"",
        )
    }

    signingConfigs {
        if (hasReleaseSigning) {
            create("release") {
                storeFile = file(keystorePath!!)
                storePassword = System.getenv("KEYSTORE_PASSWORD")
                keyAlias = System.getenv("KEY_ALIAS")
                keyPassword = System.getenv("KEY_PASSWORD")
            }
        }
    }

    buildTypes {
        debug {
            applicationIdSuffix = ".debug"
            versionNameSuffix = "-debug"
            // Client OAuth della firma di debug (SHA-1 del debug keystore).
            buildConfigField(
                "String",
                "GOOGLE_ANDROID_CLIENT_ID",
                "\"675957370157-8asjoi5rmbrqbbvm8o0l504ek0vd30hd.apps.googleusercontent.com\"",
            )
        }
        release {
            // Client OAuth della firma di release (SHA-1 del keystore di release).
            buildConfigField(
                "String",
                "GOOGLE_ANDROID_CLIENT_ID",
                "\"675957370157-cug9e44p06thkhv3updq4puvf56pgal5.apps.googleusercontent.com\"",
            )
            isMinifyEnabled = false
            isShrinkResources = false
            proguardFiles(
                getDefaultProguardFile("proguard-android-optimize.txt"),
                "proguard-rules.pro",
            )
            signingConfig = if (hasReleaseSigning) {
                signingConfigs.getByName("release")
            } else {
                // Build locale senza segreti: APK firmato con la debug key, installabile su dispositivo.
                signingConfigs.getByName("debug")
            }
        }
    }

    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }

    kotlinOptions {
        jvmTarget = "17"
    }

    buildFeatures {
        compose = true
        buildConfig = true
    }

    packaging {
        resources {
            excludes += "/META-INF/{AL2.0,LGPL2.1}"
        }
        // Telefono reale arm64 e emulatore x86_64: le altre ABI di libvosk pesano 28 MB e non servono.
        jniLibs {
            excludes += listOf(
                "lib/armeabi/**",
                "lib/armeabi-v7a/**",
                "lib/mips/**",
                "lib/mips64/**",
                "lib/x86/**",
            )
        }
    }
}

dependencies {
    implementation(project(":engine:audio"))
    implementation(project(":engine:transcription"))
    implementation(project(":service:shift"))
    implementation(project(":data:vault"))
    // Il manifest dell'app dichiara ShizukuProvider: la dipendenza va anche qui, non solo
    // transitiva da :engine:audio, altrimenti lint non vede la classe (MissingClass).
    implementation(libs.shizuku.provider)

    // Moduli locali Testimone Bridge: agganciati automaticamente quando presenti in settings.gradle.kts.
    if (rootProject.findProject(":bridge-api") != null) {
        implementation(project(":bridge-api"))
    }
    if (rootProject.findProject(":bridge") != null) {
        implementation(project(":bridge"))
    }

    implementation(libs.androidx.core.ktx)
    implementation(libs.androidx.activity.compose)
    implementation(libs.androidx.biometric)
    implementation(libs.androidx.lifecycle.runtime.compose)
    implementation(libs.androidx.lifecycle.viewmodel.compose)
    implementation(libs.kotlinx.coroutines.android)
    implementation(libs.androidx.credentials)
    implementation(libs.androidx.credentials.play.services.auth)
    implementation(libs.googleid)
    implementation(libs.androidx.work.runtime)

    // Playback dei media nel formato originale (Apache-2.0): nessuna conversione.
    implementation(libs.androidx.media3.exoplayer)
    implementation(libs.androidx.media3.ui)

    implementation(platform(libs.androidx.compose.bom))
    implementation(libs.androidx.compose.ui)
    implementation(libs.androidx.compose.ui.graphics)
    implementation(libs.androidx.compose.ui.tooling.preview)
    implementation(libs.androidx.compose.material3)
    implementation(libs.androidx.compose.material.icons.extended)
    implementation(libs.calendar.compose)

    testImplementation(libs.junit)
    // La card si prova sul vero motore Compose, con le risorse dell'app: nessun emulatore.
    testImplementation(libs.robolectric)
    testImplementation(libs.androidx.test.core)
    testImplementation(platform(libs.androidx.compose.bom))
    testImplementation(libs.androidx.compose.ui.test.junit4)

    debugImplementation(libs.androidx.compose.ui.tooling)

    androidTestImplementation(platform(libs.androidx.compose.bom))
    androidTestImplementation(libs.androidx.compose.ui.test.junit4)
    androidTestImplementation(libs.androidx.test.ext.junit)
    androidTestImplementation(libs.androidx.test.runner)
    androidTestImplementation(libs.androidx.test.rules)
    androidTestImplementation(libs.androidx.test.espresso.core)
    androidTestUtil(libs.androidx.test.orchestrator)
    debugImplementation(libs.androidx.compose.ui.test.manifest)
}
