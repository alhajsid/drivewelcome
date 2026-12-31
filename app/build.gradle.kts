import java.util.Properties
import java.io.FileInputStream

val keystoreProperties = Properties()
val keystorePropertiesFile = rootProject.file("key.properties")
if (keystorePropertiesFile.exists()) {
    keystoreProperties.load(FileInputStream(keystorePropertiesFile))
}

plugins {
    id("com.android.application")
}

android {
    namespace = "com.alhajsid.drivewelcome"
    compileSdk = 36

    defaultConfig {
        applicationId = "com.alhajsid.drivewelcome"
        // Android 8.0+: covers the vast majority of aftermarket head units
        // still in use while keeping modern Bluetooth/media APIs safe.
        minSdk = 26
        targetSdk = 36
        versionCode = 15
        versionName = "1.4.2"
    }

    signingConfigs {
        create("release") {
            if (keystorePropertiesFile.exists()) {
                keyAlias = keystoreProperties["keyAlias"] as String
                keyPassword = keystoreProperties["keyPassword"] as String
                storeFile = file(keystoreProperties["storeFile"] as String)
                storePassword = keystoreProperties["storePassword"] as String
            }
        }
    }

    buildTypes {
        release {
            isMinifyEnabled = true
            isShrinkResources = true
            proguardFiles(getDefaultProguardFile("proguard-android-optimize.txt"), "proguard-rules.pro")
            signingConfig = if (keystorePropertiesFile.exists()) {
                signingConfigs.getByName("release")
            } else {
                signingConfigs.getByName("debug")
            }
        }
        debug {
            isMinifyEnabled = false
        }
    }

    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }
    kotlin {
        compilerOptions {
            jvmTarget.set(org.jetbrains.kotlin.gradle.dsl.JvmTarget.JVM_17)
        }
    }
    testOptions {
        unitTests.isIncludeAndroidResources = true
        unitTests.all {
            it.systemProperty("java.net.preferIPv4Stack", "true")
            it.systemProperty("robolectric.dependency.repo.url",
                System.getenv("ROBOLECTRIC_REPO_URL") ?: "https://repo.maven.apache.org/maven2")
            it.systemProperty("robolectric.dependency.repo.id", "mirror")
            it.systemProperty("smoke.out.dir",
                System.getenv("SMOKE_OUT_DIR") ?: "/home/hatch/workspace/drivewelcome/play-store/screenshots-raw")
            System.getenv("ROBOLECTRIC_OFFLINE_DIR")?.let { dir ->
                it.systemProperty("robolectric.offline", "true")
                it.systemProperty("robolectric.dependency.dir", dir)
            }
        }
    }
    packaging {
        resources.excludes += setOf("/META-INF/{AL2.0,LGPL2.1}")
    }
}

dependencies {
    // Intentionally zero runtime dependencies: platform APIs only.
    // No ads, no analytics, no accounts, no paid services.
    testImplementation("junit:junit:4.13.2")
    testImplementation("org.robolectric:robolectric:4.14.1")
}
