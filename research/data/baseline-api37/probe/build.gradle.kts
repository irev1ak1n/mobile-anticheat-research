plugins { id("com.android.application") }
android {
    namespace = "org.example.touchprobe"
    compileSdk = 35
    defaultConfig { applicationId = "org.example.touchprobe"; minSdk = 34; targetSdk = 35 }
    flavorDimensions += "visibility"
    productFlavors {
        create("plain") { dimension = "visibility" }
        create("query") { dimension = "visibility"; applicationIdSuffix = ".query" }
    }
    compileOptions { sourceCompatibility = JavaVersion.VERSION_17; targetCompatibility = JavaVersion.VERSION_17 }
}
