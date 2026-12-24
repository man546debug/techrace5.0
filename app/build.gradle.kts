plugins {
    id("com.android.application")
    id("org.jetbrains.kotlin.android")
}

android {
    namespace = "br.com.anderson.techrace"
    compileSdk = 36

    defaultConfig {
        applicationId = "br.com.anderson.techrace"
        minSdk = 24
        targetSdk = 36
        versionCode = 83
        versionName = "8.0"
        resValue("string", "app_name", "TechRace Flex ECU $versionName")
    }

    buildFeatures { buildConfig = true }

    testOptions {
        unitTests.isIncludeAndroidResources = true
        unitTests.all {
            // Allow CI to use the published Maven Central mirror when the canonical endpoint is rate-limited.
            it.systemProperty("robolectric.dependency.repo.url", providers.gradleProperty("robolectricRepoUrl").getOrElse("https://repo.maven.apache.org/maven2"))
        }
    }

    buildTypes {
        release {
            isMinifyEnabled = false
        }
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
    implementation("com.github.mik3y:usb-serial-for-android:3.8.1")
    testImplementation("junit:junit:4.13.2")
    testImplementation("org.robolectric:robolectric:4.16")
}
