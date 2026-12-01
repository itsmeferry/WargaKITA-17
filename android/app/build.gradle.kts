plugins {
    id("com.android.application")
    id("org.jetbrains.kotlin.android")
}

android {
    namespace = "id.kebonagung.rt17.wargakita"
    compileSdk = 35

    defaultConfig {
        applicationId = "id.kebonagung.rt17.wargakita"
        minSdk = 23
        targetSdk = 35
        versionCode = 33
        versionName = "1.17.0"

        buildConfigField("String", "SUPABASE_URL", "\"https://mcezxhdabiuckeztrftm.supabase.co\"")
        buildConfigField("String", "SUPABASE_ANON_KEY", "\"sb_publishable_Sto3oP18p0Jqin_QGSr5Hg_qRUoNMlG\"")
        buildConfigField("long", "BUILD_EPOCH_MS", "${System.currentTimeMillis()}L")
    }

    signingConfigs {
        create("release") {
            val ksPath = System.getenv("WK_KEYSTORE_PATH")
            if (!ksPath.isNullOrBlank()) {
                storeFile = file(ksPath)
                storePassword = System.getenv("WK_KEYSTORE_PASS") ?: ""
                keyAlias = System.getenv("WK_KEY_ALIAS") ?: ""
                keyPassword = System.getenv("WK_KEY_PASS") ?: ""
            }
        }
    }

    buildTypes {
        getByName("release") {
            isMinifyEnabled = false
            val ksPath = System.getenv("WK_KEYSTORE_PATH")
            if (!ksPath.isNullOrBlank()) {
                signingConfig = signingConfigs.getByName("release")
            }
        }
    }

    buildFeatures {
        buildConfig = true
    }

    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }
    kotlinOptions {
        jvmTarget = "17"
    }
}

dependencies {
    implementation("androidx.core:core-ktx:1.13.1")
    implementation("androidx.activity:activity-ktx:1.9.2")
}
