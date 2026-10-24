import java.util.Properties

plugins {
    alias(libs.plugins.android.application)
    alias(libs.plugins.kotlin.compose)
    alias(libs.plugins.google.services)
}

val localProperties = Properties().apply {
    rootProject.file("local.properties").takeIf { it.exists() }?.inputStream()?.use { load(it) }
}
fun localFlag(name: String): Boolean = when (
    val value = providers.gradleProperty(name).orNull?.trim()?.lowercase()
        ?: localProperties.getProperty(name)?.trim()?.lowercase()
) {
    null, "", "false" -> false
    "true" -> true
    else -> throw GradleException("local.properties: $name must be true or false, not \"$value\"")
}
val useFirebaseEmulators = localFlag("firestore.emulator")
val firebaseEmulatorHost = providers.gradleProperty("firestore.emulator.host").orNull?.trim()?.takeIf { it.isNotEmpty() }
    ?: localProperties.getProperty("firestore.emulator.host")?.trim()?.takeIf { it.isNotEmpty() }
    ?: "10.0.2.2"
check(Regex("[A-Za-z0-9.:\\[\\]-]+").matches(firebaseEmulatorHost)) {
    "local.properties: firestore.emulator.host must be a host name or IP address, not \"$firebaseEmulatorHost\""
}
val firebaseDebugProduction = localFlag("firebase.debug.production")
val releaseWithDebugKey = localFlag("release.debug.key")

android {
    namespace = "ee.nano"
    compileSdk = 37

    defaultConfig {
        applicationId = "ee.nano"
        minSdk = 24
        targetSdk = 37
        versionCode = 1
        versionName = "1.0"
    }

    buildTypes {
        debug {
            applicationIdSuffix = ".kmp"
            buildConfigField("boolean", "USE_FIREBASE_EMULATORS", useFirebaseEmulators.toString())
            buildConfigField("String", "FIREBASE_EMULATOR_HOST", "\"$firebaseEmulatorHost\"")
            buildConfigField("boolean", "FIREBASE_DEBUG_PRODUCTION", firebaseDebugProduction.toString())
        }
        release {
            buildConfigField("boolean", "USE_FIREBASE_EMULATORS", "false")
            buildConfigField("String", "FIREBASE_EMULATOR_HOST", "\"\"")
            buildConfigField("boolean", "FIREBASE_DEBUG_PRODUCTION", "false")
            isMinifyEnabled = false
            if (releaseWithDebugKey) signingConfig = signingConfigs.getByName("debug")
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
        unitTests.isIncludeAndroidResources = true
    }
}

kotlin {
    jvmToolchain(25)
    compilerOptions {
        jvmTarget.set(org.jetbrains.kotlin.gradle.dsl.JvmTarget.JVM_17)
        allWarningsAsErrors.set(true)
    }
}

tasks.withType<Test>().configureEach {
    maxHeapSize = "2g"
    jvmArgs(
        "-XX:+EnableDynamicAgentLoading",
        "--sun-misc-unsafe-memory-access=allow",
        "--enable-native-access=ALL-UNNAMED",
        "--add-exports=java.base/jdk.internal.access=ALL-UNNAMED",
    )
}

dependencies {
    coreLibraryDesugaring(libs.desugar.jdk.libs)
    implementation(project(":shared"))
    implementation(libs.androidx.activity.compose)
    implementation(libs.androidx.work.runtime)
    implementation(libs.koin.android)
    implementation(platform(libs.firebase.bom))
    implementation(libs.firebase.auth)

    testImplementation(libs.junit)
    testImplementation(platform(libs.kotlinx.coroutines.bom))
    testImplementation(libs.kotlinx.coroutines.test)
    testImplementation(libs.mockk)
    testImplementation(libs.robolectric)
    testImplementation(libs.androidx.test.core)
    testImplementation(libs.androidx.test.espresso.core)
    testImplementation(platform(libs.androidx.compose.bom))
    testImplementation(libs.androidx.compose.ui.test.junit4)
    testImplementation(libs.androidx.compose.ui.test.manifest)
    testImplementation(libs.kotlinx.serialization.json)
    debugImplementation(platform(libs.androidx.compose.bom))
    debugImplementation(libs.androidx.compose.ui.test.manifest)
}
