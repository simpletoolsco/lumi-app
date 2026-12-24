import java.util.Properties

plugins {
  id("com.android.application")
  id("org.jetbrains.kotlin.plugin.compose")
}

// The official app is signed with a private key named in keystore.properties, which is never committed.
// Without that file a release build uses your own debug key.
val signing = rootProject.file("keystore.properties").takeIf { it.exists() }
  ?.let { f -> Properties().apply { f.inputStream().use { load(it) } } }

// Only the official app updates itself, from the address in the same file. A copy you build never looks for updates.
val updateFeed: String? = signing?.getProperty("updateFeed")

android {
  namespace = "com.crisp.status"
  compileSdk = 36
  defaultConfig {
    applicationId = "com.crisp.status"
    minSdk = 26
    targetSdk = 36
    versionCode = (project.findProperty("crispVc") as String?)?.toInt() ?: 18
    versionName = "2.7"
    ndk { abiFilters += "arm64-v8a" }   // the bundled Node.js is 64-bit ARM only
    buildConfigField("String", "UPDATE_FEED", "\"\"")
  }
  signingConfigs {
    if (signing != null) create("official") {
      storeFile = file(signing.getProperty("storeFile"))
      storePassword = signing.getProperty("storePassword")
      keyAlias = signing.getProperty("keyAlias")
      keyPassword = signing.getProperty("keyPassword")
    }
  }
  buildTypes {
    release {
      isMinifyEnabled = false
      signingConfig = signingConfigs.getByName(if (signing != null) "official" else "debug")
      if (updateFeed != null) buildConfigField("String", "UPDATE_FEED", "\"$updateFeed\"")
    }
  }
  compileOptions {
    sourceCompatibility = JavaVersion.VERSION_17
    targetCompatibility = JavaVersion.VERSION_17
  }
  // Installing an update needs an extra permission, so only the official app asks for it.
  if (updateFeed != null) sourceSets.getByName("release").manifest.srcFile("src/official/AndroidManifest.xml")
  buildFeatures { compose = true; buildConfig = true }
  // Node.js runs as a program, so its .so files must be unpacked onto disk at install.
  packaging { jniLibs { useLegacyPackaging = true } }
  androidResources { noCompress += "zip" }
}

dependencies {
  implementation(platform("androidx.compose:compose-bom:2024.09.02"))
  implementation("androidx.compose.ui:ui")
  implementation("androidx.compose.foundation:foundation")
  implementation("androidx.compose.material3:material3")
  implementation("androidx.activity:activity-compose:1.10.1")
  implementation("androidx.core:core-ktx:1.13.1")
  implementation("androidx.media3:media3-transformer:1.8.0")
  implementation("androidx.media3:media3-effect:1.8.0")
  implementation("androidx.media3:media3-common:1.8.0")
  implementation("androidx.media3:media3-exoplayer:1.8.0")
}
