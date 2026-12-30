import java.util.Properties
import com.google.gms.googleservices.GoogleServicesPlugin.MissingGoogleServicesStrategy

plugins {
  alias(libs.plugins.android.application)
  alias(libs.plugins.kotlin.compose)
  alias(libs.plugins.google.devtools.ksp)
  alias(libs.plugins.roborazzi)
  id("com.google.gms.google-services")
}

googleServices {
  // Firebase configuration can be supplied independently for each build variant.
  missingGoogleServicesStrategy = MissingGoogleServicesStrategy.WARN
}

// Only public Android settings belong in BuildConfig.
val clientSettings = Properties().apply {
  providers.fileContents(rootProject.layout.projectDirectory.file(".env")).asText.orNull
    ?.reader()?.use { load(it) }
}
fun clientSetting(name: String): String {
  val value = providers.environmentVariable(name).orNull?.takeIf { it.isNotBlank() }
    ?: clientSettings.getProperty(name, "")
  return value.trim().removeSurrounding("\"").removeSurrounding("'")
}

android {
  namespace = "com.example"
  // Optional for local builds. The editor also runs without a native toolchain.
  if (providers.gradleProperty("rustCurves").orNull == "true") {
    sourceSets.getByName("main").jniLibs.srcDir(rootProject.file(".gradle/editor-jni"))
  }
  // The Android preview and the payment service ship the same public price table.
  sourceSets.getByName("main").assets.srcDir(rootProject.file("functions/catalog"))
  compileSdk { version = release(36) { minorApiLevel = 1 } }

  defaultConfig {
    applicationId = "com.aistudio.neonmessenger.exijlx"
    minSdk = 24
    targetSdk = 36
    versionCode = 1
    versionName = "1.0"

    testInstrumentationRunner = "androidx.test.runner.AndroidJUnitRunner"
        for (name in listOf("GIPHY_API_KEY", "TENOR_API_KEY", "KUOTEX_API_BASE_URL", "KUOTEX_AI_BASE_URL")) {
      val value = clientSetting(name)
      require(value.none { it.isISOControl() || it == '"' || it == '\\' }) { "Invalid Android setting: $name" }
      buildConfigField("String", name, "\"$value\"")
    }
  }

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
      // Attach the upload keystore only when the store file and credentials are actually
      // available; otherwise produce an unsigned release APK instead of failing the build.
      val releaseKeystorePath = System.getenv("KEYSTORE_PATH") ?: "${rootDir}/my-upload-key.jks"
      val hasReleaseCredentials = file(releaseKeystorePath).exists() &&
        !System.getenv("STORE_PASSWORD").isNullOrBlank() &&
        !System.getenv("KEY_PASSWORD").isNullOrBlank()
      if (hasReleaseCredentials) {
        signingConfig = signingConfigs.getByName("release")
      }
    }
    debug {
      // debug.keystore is gitignored and therefore absent on fresh clones in cloud build
      // environments such as Google AI Studio. Use the custom config only when the file
      // exists (stable signatures across local machines); otherwise let AGP fall back to
      // its auto-generated default debug keystore so `assembleDebug` always succeeds.
      if (file("${rootDir}/debug.keystore").exists()) {
        signingConfig = signingConfigs.getByName("debugConfig")
      }
    }
  }
  compileOptions {
    isCoreLibraryDesugaringEnabled = true
    sourceCompatibility = JavaVersion.VERSION_17
    targetCompatibility = JavaVersion.VERSION_17
  }
  buildFeatures {
    compose = true
    buildConfig = true
  }
  testOptions {
    unitTests {
      isIncludeAndroidResources = true
      // Robolectric/Roborazzi fork a dedicated test JVM for testDebugUnitTest.
      // Bound its heap so tests cannot exhaust memory in constrained cloud
      // containers (12 GB / no swap), while still giving Robolectric more
      // headroom than Gradle's 512m default.
      all { it.maxHeapSize = "1536m" }
    }
  }
}


// Some unused dependencies are commented out below instead of being removed.
// This makes it easy to add them back in the future if needed.
dependencies {
  implementation("org.jetbrains.kotlinx:kotlinx-coroutines-play-services:1.7.3")
  implementation(libs.androidx.credentials)
  implementation(libs.androidx.credentials.play.services.auth)
  implementation(libs.googleid)
  implementation(libs.koin.android)
  implementation(libs.koin.androidx.compose)
  implementation(libs.koin.core)
  implementation("androidx.work:work-runtime-ktx:2.9.0")
  implementation(platform(libs.androidx.compose.bom))
  implementation(platform(libs.firebase.bom))
  implementation("com.google.firebase:firebase-analytics")
  implementation("com.google.firebase:firebase-appcheck-debug")
  implementation("com.google.firebase:firebase-appcheck-playintegrity")
  implementation("com.google.firebase:firebase-appcheck")
  implementation("com.google.firebase:firebase-config")
  implementation("com.google.firebase:firebase-messaging")
  implementation("com.google.firebase:firebase-auth")
  implementation("com.google.firebase:firebase-firestore")
  implementation("com.google.firebase:firebase-storage")
  implementation(libs.accompanist.permissions)
  implementation(libs.androidx.security.crypto)
  implementation(libs.tink.android)
  implementation(libs.androidx.activity.compose)
  implementation(libs.androidx.media3.exoplayer)
  implementation(libs.androidx.media3.ui)
  implementation(libs.androidx.media3.common)
  implementation(libs.androidx.media3.session)
  implementation("androidx.media3:media3-effect:${libs.versions.media3.get()}")
  implementation("androidx.media3:media3-transformer:${libs.versions.media3.get()}")
  implementation(libs.androidx.camera.camera2)
  implementation(libs.androidx.camera.core)
  implementation(libs.androidx.camera.lifecycle)
  implementation(libs.androidx.camera.view)
  implementation("androidx.camera:camera-video:${libs.versions.cameraCore.get()}")
  coreLibraryDesugaring("com.android.tools:desugar_jdk_libs:2.1.4")
  implementation(libs.stream.webrtc.android)
  implementation(libs.androidx.compose.material.icons.core)
  implementation(libs.androidx.compose.material.icons.extended)
  implementation(libs.androidx.compose.material3)
  implementation(libs.androidx.compose.ui)
  implementation(libs.androidx.compose.ui.graphics)
  implementation(libs.androidx.compose.ui.tooling.preview)
  implementation(libs.androidx.core.ktx)
  implementation(libs.androidx.core.splashscreen)
  implementation(libs.androidx.webkit)
  implementation(libs.androidx.datastore.preferences)
  implementation("androidx.lifecycle:lifecycle-process:${libs.versions.lifecycleRuntimeKtx.get()}")
  implementation(libs.androidx.lifecycle.runtime.compose)
  implementation(libs.androidx.lifecycle.runtime.ktx)
  implementation(libs.androidx.lifecycle.viewmodel.compose)
  implementation(libs.androidx.navigation.compose)
  implementation(libs.androidx.room.ktx)
  implementation(libs.androidx.room.runtime)
  implementation(libs.android.database.sqlcipher)
  implementation(libs.androidx.sqlite.ktx)
  implementation(libs.coil.compose)
  implementation(libs.coil.gif)
  implementation(libs.lottie.compose)
  implementation(libs.converter.moshi)
  implementation(libs.firebase.ai)
  implementation(libs.kotlinx.coroutines.android)
  implementation(libs.kotlinx.coroutines.core)
  implementation(libs.logging.interceptor)
  implementation(libs.moshi.kotlin)
  implementation(libs.okhttp)
  implementation(libs.play.services.location)
  implementation(libs.retrofit)
  implementation("com.google.zxing:core:3.5.2")
  implementation("androidx.recyclerview:recyclerview:1.3.2")
  implementation("androidx.cardview:cardview:1.0.0")
  testImplementation(libs.androidx.compose.ui.test.junit4)
  testImplementation(libs.androidx.core)
  testImplementation(libs.androidx.junit)
  testImplementation(libs.junit)
  testImplementation(libs.kotlinx.coroutines.test)
  testImplementation(libs.robolectric)
  testImplementation(libs.roborazzi)
  testImplementation(libs.roborazzi.compose)
  testImplementation(libs.roborazzi.junit.rule)
  androidTestImplementation(platform(libs.androidx.compose.bom))
  androidTestImplementation(libs.androidx.compose.ui.test.junit4)
  androidTestImplementation(libs.androidx.espresso.core)
  androidTestImplementation(libs.androidx.junit)
  androidTestImplementation(libs.androidx.runner)
  debugImplementation(libs.androidx.compose.ui.test.manifest)
  debugImplementation(libs.androidx.compose.ui.tooling)
  debugImplementation(libs.leakcanary.android)
  "ksp"(libs.androidx.room.compiler)
  "ksp"(libs.moshi.kotlin.codegen)
}
