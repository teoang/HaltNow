import com.google.firebase.crashlytics.buildtools.gradle.tasks.InjectMappingFileIdTask
import java.security.MessageDigest
import java.util.Properties

plugins {
  alias(libs.plugins.android.application)
  alias(libs.plugins.compose.compiler)
  alias(libs.plugins.kotlin.serialization)
  alias(libs.plugins.google.services)
  alias(libs.plugins.firebase.crashlytics)
}

// Build number: set by CI (one per release), 1 for local builds.
val versionProps = Properties().apply {
  rootProject.file("version.properties").inputStream().use { load(it) }
}
val versionMajor = versionProps.getProperty("major").toInt()
val versionMinor = versionProps.getProperty("minor").toInt()
val versionRunOffset = versionProps.getProperty("runOffset").toInt()
val ciBuildNumber = providers.environmentVariable("HALTNOW_BUILD_NUMBER").orNull?.toIntOrNull()
val buildNumber = ciBuildNumber ?: 1
val versionPatch = if (ciBuildNumber != null) (ciBuildNumber - versionRunOffset).coerceAtLeast(0) else 0

// Release signing. Locally: local-only/keys/keystore.properties at the repo root (the Gradle
// project lives in android/), with storeFile relative to the repo root. On CI: environment
// variables filled from GitHub secrets. Every release must use the same key (see AGENTS.md).
val repoRoot = rootProject.rootDir.parentFile
val keystoreProps = Properties().apply {
  val f = repoRoot.resolve("local-only/keys/keystore.properties")
  if (f.exists()) f.inputStream().use { load(it) }
}
fun signingValue(prop: String, env: String): String? =
  keystoreProps.getProperty(prop) ?: providers.environmentVariable(env).orNull

android {
  namespace = "io.github.teoang.haltnow"
  compileSdk {
    version = release(37) { minorApiLevel = 2 }
  }
  testOptions {
    // Robolectric needs the real resources to render composables.
    unitTests.isIncludeAndroidResources = true
  }
  defaultConfig {
    applicationId = "io.github.teoang.haltnow"
    minSdk = 37
    targetSdk = 37
    versionCode = buildNumber
    versionName = "$versionMajor.$versionMinor.$versionPatch"
    buildConfigField("String", "GITHUB_REPO", "\"teoang/HaltNow\"")
    testInstrumentationRunner = "androidx.test.runner.AndroidJUnitRunner"
    // The map library ships native code for every CPU. Every Android 17 phone HaltNow targets
    // (and the arm64 emulator) is 64-bit ARM: shipping only that keeps the APK small.
    ndk { abiFilters += "arm64-v8a" }
  }

  signingConfigs {
    val storePath = signingValue("storeFile", "HALTNOW_KEYSTORE_PATH")
    if (storePath != null) {
      create("release") {
        storeFile = repoRoot.resolve(storePath)
        storePassword = signingValue("storePassword", "HALTNOW_KEYSTORE_PASSWORD")
        keyAlias = signingValue("keyAlias", "HALTNOW_KEY_ALIAS")
        keyPassword = signingValue("keyPassword", "HALTNOW_KEY_PASSWORD")
      }
    }
  }

  buildTypes {
    debug {
      // "HaltNow Dev" installs next to the release build on the same phone.
      applicationIdSuffix = ".dev"
      versionNameSuffix = "-dev"
      resValue("string", "app_name", "HaltNow Dev")
      // Development builds never send analytics or crash reports.
      configure<com.google.firebase.crashlytics.buildtools.gradle.CrashlyticsExtension> { mappingFileUploadEnabled = false }
    }
    release {
      isMinifyEnabled = true
      isShrinkResources = true
      proguardFiles(getDefaultProguardFile("proguard-android-optimize.txt"), "proguard-rules.pro")
      signingConfig = signingConfigs.findByName("release")
      resValue("string", "app_name", "HaltNow")
    }
  }
  compileOptions {
    sourceCompatibility = JavaVersion.VERSION_26
    targetCompatibility = JavaVersion.VERSION_26
  }
  buildFeatures {
    compose = true
    buildConfig = true
    resValues = true
  }
  // An encrypted dependency list only Google Play can read: nobody else could check it.
  dependenciesInfo {
    includeInApk = false
    includeInBundle = false
  }
  packaging {
    resources {
      excludes += "/META-INF/{AL2.0,LGPL2.1}"
    }
  }
}

kotlin {
  jvmToolchain(26)
}

/** Puts the repo's license files in the APK assets, shown by About → License. */
abstract class CopyLicense : DefaultTask() {
  @get:InputFiles abstract val licenses: ConfigurableFileCollection
  @get:OutputDirectory abstract val outDir: DirectoryProperty

  @TaskAction fun run() {
    licenses.forEach { it.copyTo(outDir.file(it.name).get().asFile, overwrite = true) }
  }
}

val copyLicense = tasks.register<CopyLicense>("copyLicense") {
  licenses.from(repoRoot.resolve("LICENSE-EXCEPTIONS.md"), repoRoot.resolve("LICENSE.md"))
}

// google-services.json only knows the release package: dev builds (".dev") get no Firebase
// config, so Firebase can't start in them at all.
tasks.configureEach {
  if (name == "processDebugGoogleServices") enabled = false
}

// Reproducible builds (see REPRODUCIBLE_BUILDS.md): Crashlytics puts a random mapping file ID in
// every APK. CI builds derive it from the build number instead, unique per release, so anyone can
// rebuild the same bytes. Local builds share build number 1 and keep the random ID.
if (ciBuildNumber != null) {
  val mappingFileId = MessageDigest.getInstance("SHA-256")
    .digest("io.github.teoang.haltnow:$ciBuildNumber".toByteArray())
    .joinToString("") { "%02x".format(it) }
    .take(32)
  tasks.withType<InjectMappingFileIdTask>().configureEach {
    inputs.property("fixedMappingFileId", mappingFileId)
    doLast {
      val task = this as InjectMappingFileIdTask
      // The upload task reads the ID from this file, the app from the generated resource.
      val idFile = task.mappingFileIdFile.get().asFile
      val randomId = idFile.readText()
      val resource = task.resourceDir.file("values/com_google_firebase_crashlytics_mappingfileid.xml").get().asFile
      val xml = resource.readText()
      check(randomId.isNotBlank() && randomId in xml) { "Crashlytics changed how it stores the mapping file ID" }
      resource.writeText(xml.replace(randomId, mappingFileId))
      idFile.writeText(mappingFileId)
    }
  }
}

// Tests make profiles and places of their own.
tasks.withType<org.jetbrains.kotlin.gradle.tasks.KotlinCompile>().matching { "Test" in it.name }.configureEach {
  compilerOptions.optIn.add("io.github.teoang.haltnow.core.UsersOwn")
}

androidComponents {
  onVariants { variant ->
    variant.sources.assets?.addGeneratedSourceDirectory(copyLicense, CopyLicense::outDir)
  }
}

dependencies {
  implementation(project(":core"))
  implementation(platform(libs.androidx.compose.bom))
  implementation(libs.androidx.core.ktx)
  implementation(libs.androidx.activity.compose)
  implementation(libs.androidx.lifecycle.runtime.compose)
  implementation(libs.androidx.lifecycle.viewmodel.compose)
  implementation(libs.androidx.navigation3.runtime)
  implementation(libs.androidx.navigation3.ui)
  implementation(libs.androidx.compose.ui)
  implementation(libs.androidx.compose.ui.tooling.preview)
  implementation(libs.androidx.compose.material3)
  implementation(libs.kotlinx.coroutines.android)
  implementation(libs.kotlinx.serialization.json)
  implementation(platform(libs.firebase.bom))
  implementation(libs.firebase.analytics)
  implementation(libs.firebase.crashlytics)
  implementation(libs.maplibre)
  // Needed to set the User-Agent OSM's tile policy asks for. MapLibre declares OkHttp 4;
  // OkHttp 5 is binary compatible and replaces it for MapLibre too.
  implementation(libs.okhttp)
  implementation(libs.play.services.location)
  // Drag to reorder profiles (#61).
  implementation(libs.reorderable)
  // Performance (#42, #43): installs the Baseline Profile.
  implementation(libs.androidx.profileinstaller)
  // Leak detection in debug builds only (#43).
  debugImplementation(libs.leakcanary)
  debugImplementation(libs.androidx.compose.ui.tooling)
  // Hosts composables in Compose UI tests.
  debugImplementation(libs.androidx.compose.ui.test.manifest)

  testImplementation(libs.junit)
  // Compose UI tests run on the JVM with Robolectric: no device needed.
  testImplementation(platform(libs.androidx.compose.bom))
  testImplementation(libs.androidx.compose.ui.test.junit4)
  testImplementation(libs.robolectric)

  // Instrumented tests on the emulator (app/src/androidTest).
  androidTestImplementation(libs.androidx.test.runner)
  androidTestImplementation(libs.androidx.test.ext.junit)
  androidTestImplementation(libs.androidx.uiautomator)
  androidTestImplementation(platform(libs.androidx.compose.bom))
  androidTestImplementation(libs.androidx.compose.ui.test.junit4)
}
