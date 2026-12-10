import com.google.gms.googleservices.GoogleServicesPlugin.MissingGoogleServicesStrategy
import java.util.Properties

plugins {
  alias(libs.plugins.android.application)
  alias(libs.plugins.kotlin.compose)
  alias(libs.plugins.google.devtools.ksp)
  alias(libs.plugins.secrets)
  alias(libs.plugins.google.services)
}

android {
  namespace = "com.example"
  compileSdk { version = release(36) { minorApiLevel = 1 } }

  defaultConfig {
    applicationId = "com.aistudio.paperpilot.vkmrqx"
    minSdk = 24
    targetSdk = 36
    versionCode = System.getenv("ANDROID_VERSION_CODE")?.toIntOrNull()?.takeIf { it >= 1 } ?: 1
    versionName = System.getenv("ANDROID_VERSION_NAME")?.takeIf { it.isNotBlank() } ?: "1.0"

    ndk {
      abiFilters += listOf("arm64-v8a", "armeabi-v7a", "x86", "x86_64")
    }

    testInstrumentationRunner = "androidx.test.runner.AndroidJUnitRunner"
    val envFileProps = Properties().apply {
      val f = rootProject.file(".env")
      if (f.exists()) f.inputStream().use { load(it) }
    }
    fun resolveSecret(name: String): String {
      return envFileProps.getProperty(name)?.trim()?.takeIf { it.isNotBlank() }
        ?: System.getenv(name)?.trim()?.takeIf { it.isNotBlank() }
        ?: ""
    }
    val googleDriveClientId = resolveSecret("GOOGLE_DRIVE_CLIENT_ID")
    val gmailClientId = resolveSecret("GMAIL_CLIENT_ID").ifBlank { googleDriveClientId }
    val dropboxAppKey = resolveSecret("DROPBOX_APP_KEY")
    // Official Google AdMob test IDs by default so builds never crash; override via Secrets panel / CI for production.
    val admobAppId = resolveSecret("ADMOB_APP_ID").ifBlank { "ca-app-pub-3940256099942544~3347511713" }
    val admobAppOpenId = resolveSecret("ADMOB_APP_OPEN_AD_UNIT_ID")
      .ifBlank { resolveSecret("ADMOB_APP_OPEN_ID") }
      .ifBlank { "ca-app-pub-3940256099942544/9257395921" }
    val admobBannerId = resolveSecret("ADMOB_BANNER_AD_UNIT_ID")
      .ifBlank { resolveSecret("ADMOB_BANNER_ID") }
      .ifBlank { "ca-app-pub-3940256099942544/9214589741" }
    val admobInterstitialId = resolveSecret("ADMOB_INTERSTITIAL_AD_UNIT_ID")
      .ifBlank { resolveSecret("ADMOB_INTERSTITIAL_ID") }
      .ifBlank { "ca-app-pub-3940256099942544/1033173712" }
    val admobRewardedId = resolveSecret("ADMOB_REWARDED_AD_UNIT_ID")
      .ifBlank { resolveSecret("ADMOB_REWARDED_ID") }
      .ifBlank { "ca-app-pub-3940256099942544/5224354917" }
    val admobRewardedInterstitialId = resolveSecret("ADMOB_REWARDED_INTERSTITIAL_AD_UNIT_ID")
      .ifBlank { resolveSecret("ADMOB_REWARDED_INTERSTITIAL_ID") }
      .ifBlank { "ca-app-pub-3940256099942544/5354046379" }
    val admobNativeId = resolveSecret("ADMOB_NATIVE_AD_UNIT_ID")
      .ifBlank { resolveSecret("ADMOB_NATIVE_ID") }
      .ifBlank { "ca-app-pub-3940256099942544/2247696110" }
    val admobIsTestMode = admobAppId.startsWith("ca-app-pub-3940256099942544")

    manifestPlaceholders["ADMOB_APP_ID"] = admobAppId
    buildConfigField("String", "GOOGLE_DRIVE_CLIENT_ID", "\"$googleDriveClientId\"")
    buildConfigField("String", "GMAIL_CLIENT_ID", "\"$gmailClientId\"")
    buildConfigField("String", "DROPBOX_APP_KEY", "\"$dropboxAppKey\"")
    buildConfigField("String", "ADMOB_APP_ID", "\"$admobAppId\"")
    buildConfigField("String", "ADMOB_APP_OPEN_ID", "\"$admobAppOpenId\"")
    buildConfigField("String", "ADMOB_BANNER_ID", "\"$admobBannerId\"")
    buildConfigField("String", "ADMOB_INTERSTITIAL_ID", "\"$admobInterstitialId\"")
    buildConfigField("String", "ADMOB_REWARDED_ID", "\"$admobRewardedId\"")
    buildConfigField("String", "ADMOB_REWARDED_INTERSTITIAL_ID", "\"$admobRewardedInterstitialId\"")
    buildConfigField("String", "ADMOB_NATIVE_ID", "\"$admobNativeId\"")
    buildConfigField("boolean", "ADMOB_IS_TEST_MODE", "$admobIsTestMode")
  }

  // Do not remove or modify these signingConfigs. They are necessary for building, installing,
  // and updating Android apps in AI Studio.
  signingConfigs {
    create("release") {
      val keystorePath = System.getenv("KEYSTORE_PATH") ?: "${rootDir}/my-upload-key.jks"
      storeFile = file(keystorePath)
      storePassword = System.getenv("STORE_PASSWORD")
      keyAlias = "upload"
      keyPassword = System.getenv("KEY_PASSWORD")
    }
    create("debugConfig") {
      storeFile = file("${rootDir}/debug.keystore")
      storePassword = "android"
      keyAlias = "androiddebugkey"
      keyPassword = "android"
    }
  }

  buildTypes {
    release {
      isCrunchPngs = false
      isMinifyEnabled = false
      proguardFiles(getDefaultProguardFile("proguard-android-optimize.txt"), "proguard-rules.pro")
      // Do not remove or modify this signingConfig assignment. It is necessary for Android apps in
      // AI Studio.
      signingConfig = signingConfigs.getByName("release")
    }
    debug {
      // Do not remove or modify this signingConfig assignment. It is necessary for Android apps in
      // AI Studio.
      signingConfig = signingConfigs.getByName("debugConfig")
    }
  }
  compileOptions {
    sourceCompatibility = JavaVersion.VERSION_11
    targetCompatibility = JavaVersion.VERSION_11
  }
  buildFeatures {
    compose = true
    buildConfig = true
  }
  testOptions {
    unitTests {
      isIncludeAndroidResources = true
      all {
        it.systemProperty(
          "robolectric.dependency.repo.url",
          "https://maven-central.storage-download.googleapis.com/maven2"
        )
      }
    }
  }
  packaging {
    jniLibs {
      useLegacyPackaging = false
    }
  }
  dependenciesInfo {
    includeInApk = false
    includeInBundle = true
  }
}

// Configure the Secrets Gradle Plugin to use .env and .env.example files
// to match the convention used in Web projects.
secrets {
  propertiesFileName = ".env"
  defaultPropertiesFileName = ".env.example"
  ignoreList.add("FIREBASE_APPCHECK_DEBUG_TOKEN")
  ignoreList.add("GOOGLE_DRIVE_CLIENT_ID")
  ignoreList.add("GMAIL_CLIENT_ID")
  ignoreList.add("DROPBOX_APP_KEY")
  ignoreList.add("ADMOB_APP_ID")
  ignoreList.add("ADMOB_BANNER_AD_UNIT_ID")
  ignoreList.add("ADMOB_BANNER_ID")
  ignoreList.add("ADMOB_APP_OPEN_AD_UNIT_ID")
  ignoreList.add("ADMOB_APP_OPEN_ID")
  ignoreList.add("ADMOB_INTERSTITIAL_AD_UNIT_ID")
  ignoreList.add("ADMOB_INTERSTITIAL_ID")
  ignoreList.add("ADMOB_REWARDED_AD_UNIT_ID")
  ignoreList.add("ADMOB_REWARDED_ID")
  ignoreList.add("ADMOB_REWARDED_INTERSTITIAL_AD_UNIT_ID")
  ignoreList.add("ADMOB_REWARDED_INTERSTITIAL_ID")
  ignoreList.add("ADMOB_NATIVE_AD_UNIT_ID")
  ignoreList.add("ADMOB_NATIVE_ID")
}

googleServices { missingGoogleServicesStrategy = MissingGoogleServicesStrategy.WARN }

// Some unused dependencies are commented out below instead of being removed.
// This makes it easy to add them back in the future if needed.
dependencies {
  implementation(platform(libs.androidx.compose.bom))
  implementation(platform(libs.firebase.bom))
  // implementation(libs.accompanist.permissions)
  implementation(libs.androidx.activity.compose)
  implementation(libs.androidx.camera.camera2)
  implementation(libs.androidx.camera.core)
  implementation(libs.androidx.camera.lifecycle)
  implementation(libs.androidx.camera.view)
  implementation(libs.androidx.compose.material.icons.core)
  implementation(libs.androidx.compose.material.icons.extended)
  implementation(libs.androidx.compose.material3)
  implementation(libs.androidx.compose.material3.window.size)
  implementation(libs.androidx.compose.ui)
  implementation(libs.androidx.compose.ui.graphics)
  implementation(libs.androidx.compose.ui.tooling.preview)
  implementation(libs.androidx.core.ktx)
  implementation(libs.androidx.datastore.preferences)
  implementation(libs.androidx.lifecycle.runtime.compose)
  implementation(libs.androidx.lifecycle.runtime.ktx)
  implementation(libs.androidx.lifecycle.viewmodel.compose)
  implementation(libs.androidx.navigation.compose)
  implementation(libs.androidx.room.ktx)
  implementation(libs.androidx.room.runtime)
  implementation(libs.coil.compose)
  // implementation(libs.converter.moshi)
  implementation(libs.firebase.ai)
  implementation(libs.firebase.firestore)
  implementation(libs.firebase.auth)
  // implementation(libs.billing.ktx)
  implementation(libs.androidx.credentials)
  implementation(libs.androidx.credentials.play.services)
  implementation(libs.googleid)
  implementation(libs.firebase.appcheck.recaptcha)
  implementation(libs.firebase.appcheck.debug)
  implementation(libs.kotlinx.coroutines.android)
  implementation(libs.kotlinx.coroutines.core)
  implementation(libs.kotlinx.coroutines.play.services)
  implementation(libs.pdfbox.android)
  implementation(libs.mlkit.text.recognition)
  implementation(libs.play.services.ads)
  implementation(libs.user.messaging.platform)
  // implementation(libs.logging.interceptor)
  // implementation(libs.moshi.kotlin)
  implementation(libs.okhttp)
  // implementation(libs.play.services.location)
  // implementation(libs.retrofit)
  testImplementation(libs.androidx.compose.ui.test.junit4)
  testImplementation(libs.androidx.core)
  testImplementation(libs.androidx.junit)
  testImplementation(libs.junit)
  testImplementation(libs.kotlinx.coroutines.test)
  testImplementation(libs.robolectric)
  androidTestImplementation(platform(libs.androidx.compose.bom))
  androidTestImplementation(libs.androidx.compose.ui.test.junit4)
  androidTestImplementation(libs.androidx.espresso.core)
  androidTestImplementation(libs.androidx.junit)
  androidTestImplementation(libs.androidx.runner)
  debugImplementation(libs.androidx.compose.ui.test.manifest)
  debugImplementation(libs.androidx.compose.ui.tooling)
  "ksp"(libs.androidx.room.compiler)
  // "ksp"(libs.moshi.kotlin.codegen)
}
