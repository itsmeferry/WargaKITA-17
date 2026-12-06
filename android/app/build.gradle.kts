plugins {
    id("com.android.application")
}

android {
    namespace = "id.kebonagung.rt17.wargakita"
    compileSdk = 37

    defaultConfig {
        applicationId = "id.kebonagung.rt17.wargakita"
        minSdk = 24
        targetSdk = 37
        versionCode = 39
        versionName = "1.17.9"
        testInstrumentationRunner = "androidx.test.runner.AndroidJUnitRunner"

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
}

kotlin {
    compilerOptions {
        jvmTarget.set(org.jetbrains.kotlin.gradle.dsl.JvmTarget.JVM_17)
    }
}

dependencies {
    implementation("androidx.core:core-ktx:1.19.1")
    implementation("androidx.appcompat:appcompat:1.8.0")
    implementation("androidx.activity:activity-ktx:1.13.0")
    implementation("androidx.webkit:webkit:1.18.0")
    implementation("androidx.core:core-splashscreen:1.2.0")
    testImplementation("junit:junit:4.13.2")
    testImplementation("org.json:json:20250517")
    androidTestImplementation("androidx.test:runner:1.6.2")
    androidTestImplementation("androidx.test:core:1.6.1")
    androidTestImplementation("androidx.test.ext:junit:1.2.1")
}
