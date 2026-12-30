plugins {
  alias(libs.plugins.android.application)
  alias(libs.plugins.compose.compiler)
}

android {
  namespace = "io.github.evan1230.antilink"
  compileSdk = 35
  defaultConfig {
    applicationId = "io.github.evan1230.antilink"
    minSdk = 33
    targetSdk = 35
    versionCode = 25
    versionName = "0.2.5"
  }

  buildTypes {
    release {
      // Kept false for v0.2.5 offline builds; app/proguard-rules.pro is prepared for v1.0.0 release verification.
      // Enable isMinifyEnabled = true together with isShrinkResources = true only after full R8 + device smoke testing.
      isMinifyEnabled = false
      proguardFiles(getDefaultProguardFile("proguard-android-optimize.txt"), "proguard-rules.pro")
    }
  }
  compileOptions {
    sourceCompatibility = JavaVersion.VERSION_17
    targetCompatibility = JavaVersion.VERSION_17
  }
  buildFeatures {
    compose = true
    aidl = false
    buildConfig = false
    shaders = false
  }

  packaging {
    resources {
      excludes += "/META-INF/{AL2.0,LGPL2.1}"
    }
  }
}

kotlin {
  jvmToolchain(17)
}

androidComponents {
  onVariants { variant ->
    variant.outputs
      .filterIsInstance<com.android.build.api.variant.impl.VariantOutputImpl>()
      .forEach { output ->
        output.outputFileName.set("AntiLink-Beta.apk")
      }
  }
}

val apkOutputsDir = layout.buildDirectory.dir("outputs/apk")

val flattenDebugApk by tasks.registering {
  val apkRootDir = apkOutputsDir
  mustRunAfter(
    tasks.matching {
      it.name in setOf("packageDebug", "createDebugApkListingFileRedirect", "assembleDebug")
    },
  )
  doLast {
    val root = apkRootDir.get().asFile
    val debugDir = root.resolve("debug")
    val builtApk = debugDir.resolve("AntiLink-Beta.apk")
    if (builtApk.isFile) {
      val destApk = root.resolve("AntiLink-Beta.apk")
      builtApk.copyTo(destApk, overwrite = true)
      if (destApk.isFile && destApk.length() > 0L) {
        debugDir.deleteRecursively()
      }
    }
  }
}

tasks.matching { it.name == "packageDebug" }.configureEach {
  val debugMetaFile = apkOutputsDir.map { it.file("debug/output-metadata.json") }
  outputs.upToDateWhen { debugMetaFile.get().asFile.isFile }
}

tasks.matching { it.name == "assembleDebug" }.configureEach {
  finalizedBy(flattenDebugApk)
}

dependencies {
  val composeBom = platform(libs.androidx.compose.bom)
  implementation(composeBom)
  androidTestImplementation(composeBom)

  // Core Android dependencies
  implementation(libs.androidx.core.ktx)
  implementation(libs.androidx.lifecycle.runtime.ktx)
  implementation(libs.androidx.activity.compose)
  implementation(libs.kotlinx.coroutines.android)

  // Arch Components
  implementation(libs.androidx.lifecycle.runtime.compose)
  implementation(libs.androidx.lifecycle.viewmodel.compose)

  // WebView Multi-Profile & Chrome Custom Tabs
  implementation(libs.androidx.webkit)
  implementation(libs.androidx.browser)

  // CameraX & ZXing QR Decoding
  implementation(libs.androidx.camera.core)
  implementation(libs.androidx.camera.camera2)
  implementation(libs.androidx.camera.lifecycle)
  implementation(libs.androidx.camera.view)
  implementation(libs.zxing.core)

  // Compose
  implementation(libs.androidx.compose.ui)
  implementation(libs.androidx.compose.ui.tooling.preview)
  implementation(libs.androidx.compose.material3)
  // R8 will strip unused icons once isMinifyEnabled = true is enabled for v1.0.0 (or replace with targeted vector drawables).
  implementation(libs.androidx.compose.material.icons.extended)

  // Tooling
  debugImplementation(libs.androidx.compose.ui.tooling)
  androidTestImplementation(libs.androidx.compose.ui.test.junit4)
  debugImplementation(libs.androidx.compose.ui.test.manifest)

  // Local unit tests
  testImplementation(libs.junit)
  testImplementation(libs.kotlinx.coroutines.test)
  testImplementation(libs.org.json)

  // Instrumented tests
  androidTestImplementation(libs.androidx.test.core)
  androidTestImplementation(libs.androidx.test.ext.junit)
  androidTestImplementation(libs.androidx.test.runner)
  androidTestImplementation(libs.androidx.test.espresso.core)
}
