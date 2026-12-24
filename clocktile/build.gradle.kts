plugins {
    id("com.android.application")
    id("org.jetbrains.kotlin.android")
}

android {
    namespace = "com.donk.carlauncher.clocktile"
    compileSdk = 34

    defaultConfig {
        applicationId = "com.donk.carlauncher.clocktile"
        minSdk = 30
        targetSdk = 30
        versionCode = (project.findProperty("VERSION_CODE") as String?)?.toInt() ?: 1
        versionName = project.findProperty("TILE_VERSION_NAME") as String? ?: "1.0.0"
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
    implementation(project(":tileapi"))
    implementation("androidx.core:core-ktx:1.12.0")
}
