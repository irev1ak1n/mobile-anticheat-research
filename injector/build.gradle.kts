plugins {
    id("com.android.application")
}

android {
    namespace = "dev.inputguard.injector"
    compileSdk = 35

    defaultConfig {
        applicationId = "dev.inputguard.injector"
        minSdk = 34
        targetSdk = 35
        versionCode = 1
        versionName = "1.0"
    }

    // The two variants differ only in whether the service declares itself an accessibility tool.
    flavorDimensions += "declaration"
    productFlavors {
        create("plain") {
            dimension = "declaration"
            applicationIdSuffix = ".plain"
        }
        create("tool") {
            dimension = "declaration"
            applicationIdSuffix = ".tool"
        }
    }

    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }
}
