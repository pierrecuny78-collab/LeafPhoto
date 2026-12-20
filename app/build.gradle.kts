plugins { id("com.android.application"); id("org.jetbrains.kotlin.android"); id("org.jetbrains.kotlin.plugin.compose") }
android {
 namespace = "com.leafvibe.leafphoto"; compileSdk = 35; buildToolsVersion = "35.0.0"
 defaultConfig { applicationId = "com.leafvibe.leafphoto"; minSdk = 26; targetSdk = 35; versionCode = 2; versionName = "0.2.0" }
 // Signature stable locale si la clé debug Leaf est fournie (installation par-dessus sans désinstaller).
 val leafKeystore = System.getenv("LEAF_DEBUG_KEYSTORE")?.let { file(it) }?.takeIf { it.exists() }
 signingConfigs {
   if (leafKeystore != null) {
     getByName("debug") { storeFile = leafKeystore; storePassword = "android"; keyAlias = "androiddebugkey"; keyPassword = "android" }
     create("leafRelease") { storeFile = leafKeystore; storePassword = "android"; keyAlias = "androiddebugkey"; keyPassword = "android" }
   }
 }
 buildTypes { release { isMinifyEnabled = false; if (leafKeystore != null) signingConfig = signingConfigs.getByName("leafRelease") } }
 compileOptions { sourceCompatibility = JavaVersion.VERSION_17; targetCompatibility = JavaVersion.VERSION_17 }
 kotlinOptions { jvmTarget = "17" }; buildFeatures { compose = true }
}
dependencies {
 implementation(platform("androidx.compose:compose-bom:2024.12.01"))
 implementation("androidx.activity:activity-compose:1.10.0")
 implementation("androidx.compose.ui:ui")
 implementation("androidx.compose.material3:material3")
 implementation("androidx.compose.foundation:foundation")
 testImplementation("junit:junit:4.13.2")
}
