plugins {
    id("com.android.application")
    id("org.jetbrains.kotlin.android")
}

val buildRunNumber = System.getenv("GITHUB_RUN_NUMBER")?.toIntOrNull() ?: 1

android {
    namespace = "com.arac.medyamerkezi.kurulum"
    compileSdk = 34

    defaultConfig {
        applicationId = "com.arac.medyamerkezi.kurulum"
        minSdk = 26
        targetSdk = 34
        versionCode = buildRunNumber
        versionName = "1.0.$buildRunNumber"
    }

    buildFeatures {
        aidl = true
    }

    val ksFile = rootProject.file("aracmedya.jks")
    val ksPass = System.getenv("KEYSTORE_PASSWORD") ?: ""
    val hasReleaseKey = ksFile.exists() && ksPass.isNotEmpty()

    signingConfigs {
        if (hasReleaseKey) {
            create("release") {
                storeFile = ksFile
                storePassword = ksPass
                keyAlias = "aracmedya"
                keyPassword = ksPass
            }
        }
    }

    buildTypes {
        release {
            isMinifyEnabled = false
            if (hasReleaseKey) {
                signingConfig = signingConfigs.getByName("release")
            }
        }
    }

    packaging {
        resources {
            excludes += setOf(
                "META-INF/LICENSE*",
                "META-INF/NOTICE*",
                "META-INF/DEPENDENCIES"
            )
        }
    }

    lint {
        checkReleaseBuilds = false
        abortOnError = false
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
    implementation("org.lsposed.hiddenapibypass:hiddenapibypass:4.3")
    implementation("dev.rikka.shizuku:api:13.1.5")
    implementation("dev.rikka.shizuku:provider:13.1.5")

    // Gömülü Kablosuz ADB (TLS Eşleştirme & Yerel Shell Kurulumu)
    implementation("com.github.MuntashirAkon:libadb-android:3.1.0")
    implementation("io.github.muntashirakon:sun-security-android:1.1")
    implementation("org.conscrypt:conscrypt-android:2.5.2")
}
