plugins {
    id("com.android.application")
}

android {
    namespace = "at.koan.metronom"
    compileSdk = 36
    defaultConfig {
        applicationId = "at.koan.metronom"
        minSdk = 26
        targetSdk = 36
        versionCode = 1
        versionName = "1.0"
        testInstrumentationRunner = "android.test.InstrumentationTestRunner"
    }
    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }
}

dependencies {
    testImplementation("junit:junit:4.13.2")
}
