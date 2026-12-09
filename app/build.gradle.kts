// Co-authored-by: Claude Code (Claude Opus 5.5)
import com.android.build.api.variant.HasUnitTest
import org.jetbrains.kotlin.gradle.dsl.JvmTarget

plugins {
  alias(libs.plugins.androidApplication)
  alias(libs.plugins.kotlinCompose)
  alias(libs.plugins.ktfmt)
  alias(libs.plugins.sonar)
  alias(libs.plugins.secrets)
  id("jacoco")
  id("com.google.gms.google-services")
}

android {
  namespace = "com.android.polybazaar"
  compileSdk = 37

  defaultConfig {
    applicationId = "com.android.polybazaar"
    minSdk = 28
    targetSdk = 34
    versionCode = 1
    versionName = "1.0"

    testInstrumentationRunner = "androidx.test.runner.AndroidJUnitRunner"
    vectorDrawables { useSupportLibrary = true }
  }

  buildTypes {
    release {
      isMinifyEnabled = true
      isShrinkResources = true
      proguardFiles(
          getDefaultProguardFile("proguard-android-optimize.txt"),
          "proguard-rules.pro",
      )
      // Signed with the debug key so a release build installs on a device to profile it; not for
      // the Play Store.
      signingConfig = signingConfigs.getByName("debug")
    }

    debug {
      enableUnitTestCoverage = true
      enableAndroidTestCoverage = true
    }
  }

  // 0.8.14+ reads Java 25 classes, which Bouncy Castle (via Reown AppKit, #558) ships.
  testCoverage { jacocoVersion = "0.8.16" }

  buildFeatures {
    compose = true
    // So the Secrets plugin exposes GEOCODING_API_KEY to the code.
    buildConfig = true
  }

  compileOptions {
    sourceCompatibility = JavaVersion.VERSION_17
    targetCompatibility = JavaVersion.VERSION_17
  }

  packaging { resources { excludes += "/META-INF/{AL2.0,LGPL2.1}" } }

  // Reown AppKit brings Timber, whose lint checks then flag every android.util.Log call. The app
  // logs with Log and doesn't use Timber, so this check doesn't apply.
  lint { disable += "LogNotTimber" }

  testOptions {
    unitTests {
      isIncludeAndroidResources = true
      isReturnDefaultValues = true
    }
  }

  // Robolectric needs to be run only in debug. But its tests are placed in the shared source set
  // (test)
  // The next lines transfers the src/test/* from shared to the testDebug one
  //
  // This prevent errors from occurring during unit tests
  sourceSets.getByName("testDebug") {
    val test = sourceSets.getByName("test")

    java.directories.clear()
    java.directories.addAll(test.java.directories)
    res.directories.clear()
    res.directories.addAll(test.res.directories)
    resources.directories.clear()
    resources.directories.addAll(test.resources.directories)

    // Fakes shared with the instrumented tests. Kotlin keeps its own directory list, which the
    // redirection above does not touch.
    kotlin.directories.add("src/sharedTest/java")
  }

  sourceSets.getByName("test") {
    java.directories.clear()
    res.directories.clear()
    resources.directories.clear()
  }

  sourceSets.getByName("androidTest") { kotlin.directories.add("src/sharedTest/java") }
}

// ktfmt's per-source-set tasks do not see the shared test folder, so it gets its own pair.
val sharedTestSources = layout.projectDirectory.dir("src/sharedTest")

val ktfmtCheckSharedTest by
    tasks.registering(com.ncorti.ktfmt.gradle.tasks.KtfmtCheckTask::class) {
      source(sharedTestSources)
      include("**/*.kt")
    }

val ktfmtFormatSharedTest by
    tasks.registering(com.ncorti.ktfmt.gradle.tasks.KtfmtFormatTask::class) {
      source(sharedTestSources)
      include("**/*.kt")
    }

tasks.named("ktfmtCheck") { dependsOn(ktfmtCheckSharedTest) }

tasks.named("ktfmtFormat") { dependsOn(ktfmtFormatSharedTest) }

// The Secrets plugin sets MAPS_API_KEY on app variants only; unit-test manifests need it too.
androidComponents {
  onVariants { variant ->
    val unitTest = (variant as HasUnitTest).unitTest
    unitTest
        ?.manifestPlaceholders
        ?.put(
            "MAPS_API_KEY",
            variant.manifestPlaceholders.getting("MAPS_API_KEY"),
        )
  }
}

// With AGP 9+ the JVM target is set outside the Android block.
kotlin { compilerOptions { jvmTarget.set(JvmTarget.JVM_17) } }

// Reads MAPS_API_KEY and GEOCODING_API_KEY from local.properties, or from the committed defaults
// file when they are absent.
secrets {
  propertiesFileName = "local.properties"
  defaultPropertiesFileName = "secrets.defaults.properties"
}

sonar {
  properties {
    property("sonar.projectKey", "polybazaar-project_polybazaar")
    property("sonar.projectName", "PolyBazaar")
    property("sonar.organization", "polybazaar-project")
    property("sonar.host.url", "https://sonarcloud.io")
    // Comma-separated paths to the various directories containing the *.xml JUnit report files.
    // Each path may be absolute or relative to the project base directory.
    property(
        "sonar.junit.reportPaths",
        "${project.layout.buildDirectory.get()}/test-results/testDebugUnitTest/",
    )
    // Paths to xml files with Android Lint issues. If the main flavor is changed, this file will
    // have to be changed too.
    property(
        "sonar.androidLint.reportPaths",
        "${project.layout.buildDirectory.get()}/reports/lint-results-debug.xml",
    )
    // Paths to JaCoCo XML coverage report files.
    property(
        "sonar.coverage.jacoco.xmlReportPaths",
        "${project.layout.buildDirectory.get()}/reports/jacoco/jacocoTestReport/jacocoTestReport.xml",
    )
    // Only starts Reown AppKit (#558), which needs the WalletConnect relay and native libraries
    // and can't run in unit tests. Its session logic is in AppKitSession, which is covered.
    property(
        "sonar.coverage.exclusions",
        "**/wallet/model/AppKitWalletConnection.kt",
    )
  }
}

// When a library is used both by robolectric and connected tests, use this function
fun DependencyHandlerScope.globalTestImplementation(dep: Any) {
  androidTestImplementation(dep)
  testImplementation(dep)
}

dependencies {
  implementation(libs.androidx.core.ktx)
  implementation(libs.androidx.appcompat)
  implementation(libs.material)
  implementation(libs.androidx.lifecycle.runtime.ktx)
  implementation(libs.androidx.lifecycle.runtime.compose)
  // Jetpack Compose
  implementation(platform(libs.compose.bom))
  implementation(libs.compose.ui)
  implementation(libs.compose.ui.graphics)
  // Material Design 3
  implementation(libs.compose.material3)
  // Integration with activities
  implementation(libs.compose.activity)
  // Integration with ViewModels
  implementation(libs.compose.viewmodel)
  // Navigation between screens
  implementation(libs.compose.navigation)
  // Android Studio Preview support
  implementation(libs.compose.preview)
  // Reown AppKit (WalletConnect): connects the user's own wallet for USDC payments (#558).
  implementation(platform(libs.reown.bom))
  implementation(libs.reown.core)
  implementation(libs.reown.appkit)
  implementation(libs.bouncycastle.prov)
  // Firebase
  implementation(platform(libs.firebase.bom))
  implementation(libs.firebase.auth)
  implementation(libs.firebase.firestore)
  implementation(libs.firebase.storage)
  implementation(libs.firebase.messaging)
  implementation(libs.firebase.installations)
  // Calls syncEscrow, which mirrors a booking's USDC escrow (#559).
  implementation(libs.firebase.functions)

  // Coroutines
  implementation(libs.kotlinx.coroutines.play.services)
  // Google Maps
  implementation(libs.maps.compose)
  implementation(libs.maps.compose.utils)
  implementation(libs.play.services.location)

  debugImplementation(libs.compose.tooling)
  debugImplementation(libs.compose.test.manifest)

  // Robolectric and unit tests
  testImplementation(libs.junit)
  testImplementation(libs.robolectric)
  testImplementation(libs.mockito.kotlin)
  testImplementation(libs.mockito.inline)
  testImplementation(libs.kotlinx.coroutines.test)

  globalTestImplementation(libs.androidx.junit)
  globalTestImplementation(libs.androidx.espresso.core)
  globalTestImplementation(platform(libs.compose.bom))
  // UI Tests
  globalTestImplementation(libs.compose.test.junit)
  // Kaspresso test framework
  globalTestImplementation(libs.kaspresso)
  globalTestImplementation(libs.kaspresso.compose)
}

tasks.withType<Test> {
  // Configure Jacoco for each tests
  configure<JacocoTaskExtension> {
    isIncludeNoLocationClasses = true
    excludes = listOf("jdk.internal.*")
  }

  // ArchitectureDocTest reads these files, so editing only them must rerun the tests instead of
  // reusing a cached result.
  inputs
      .files(rootProject.files("ARCHITECTURE.md", "firestore.rules"))
      .withPropertyName("architectureDocSources")
      .withPathSensitivity(PathSensitivity.RELATIVE)
}

tasks.register("jacocoTestReport", JacocoReport::class) {
  group = "verification"
  description = "Generates the JaCoCo coverage report from the unit and connected tests."
  mustRunAfter("testDebugUnitTest", "connectedDebugAndroidTest")

  reports {
    xml.required = true
    html.required = true
  }

  val fileFilter =
      listOf(
          "**/R.class",
          "**/R$*.class",
          "**/BuildConfig.*",
          "**/Manifest*.*",
          "**/*Test*.*",
          "android/**/*.*",
      )

  val debugTree =
      fileTree(
          "${project.layout.buildDirectory.get()}/intermediates/built_in_kotlinc/debug/compileDebugKotlin/classes"
      ) {
        exclude(fileFilter)
      }

  val mainSrc = "${project.layout.projectDirectory}/src/main/java"
  sourceDirectories.setFrom(files(mainSrc))
  classDirectories.setFrom(files(debugTree))
  executionData.setFrom(
      fileTree(project.layout.buildDirectory.get()) {
        include("outputs/unit_test_code_coverage/debugUnitTest/testDebugUnitTest.exec")
        include("outputs/code_coverage/debugAndroidTest/connected/*/coverage.ec")
      }
  )
}

// Reown AppKit (#574) brings Bouncy Castle 1.84, whose jar has Java 25 classes
// (META-INF/versions/25). The Compose compiler's produceReleaseComposeMapping task cannot read
// them ("Unsupported class file major version 69") and fails the release build. The mapping file
// only makes obfuscated Compose stack traces readable, so it is left out until AppKit or the
// Compose compiler handles those classes. See docs/wallet-connection-options.md.
composeCompiler { includeComposeMappingFile.set(false) }
