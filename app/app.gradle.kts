plugins { id("com.android.application"); id("org.jetbrains.kotlin.android") }
// the icons sit beside the code; copy them to where Android expects pictures
copy { from(rootProject.file("../code")) { include("ic_*.xml") }; into("src/main/res/drawable") }

android {
    namespace = "com.ellery.finder"
    compileSdk = 34
    defaultConfig { applicationId = "com.ellery.finder"; minSdk = 26; targetSdk = 34; versionCode = 1; versionName = "1.0" }
    // one fixed signing key, so a new APK installs over the old one and keeps its data and settings
    signingConfigs { getByName("debug") { storeFile = rootProject.file("ellery.p12"); storeType = "PKCS12"; storePassword = "ellery123"; keyAlias = "ellery"; keyPassword = "ellery123" } }
    buildTypes { release { isMinifyEnabled = false } }
    compileOptions { sourceCompatibility = JavaVersion.VERSION_17; targetCompatibility = JavaVersion.VERSION_17 }
    kotlinOptions { jvmTarget = "17" }
}
dependencies { implementation("com.google.zxing:core:3.5.3") }
