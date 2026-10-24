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

        testInstrumentationRunner = "ee.nano.PollenTestRunner"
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
    sourceSets {
        getByName("androidTest").assets.directories.add(rootProject.layout.projectDirectory.dir("shared/schemas").asFile.path)
        getByName("androidTest").assets.directories.add(
            rootProject.layout.projectDirectory.dir("shared/src/androidHostTest/resources/room2-diary-v17").asFile.path
        )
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
tasks.withType<org.jetbrains.kotlin.gradle.tasks.KotlinCompile>().configureEach {
    if (name.contains("UnitTest") || name.contains("AndroidTest")) {
        compilerOptions.optIn.add("kotlinx.coroutines.ExperimentalCoroutinesApi")
    }
}
tasks.withType<org.jetbrains.kotlin.gradle.tasks.KotlinCompile>().configureEach {
    if (name.contains("AndroidTest")) {
        val sharedBuildDir = rootProject.layout.projectDirectory.dir("shared/build").asFile
        friendPaths.from(libraries.filter { it.startsWith(sharedBuildDir) })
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

val connectedAppIds = (checkNotNull(android.defaultConfig.applicationId) + android.buildTypes.getByName("debug").applicationIdSuffix.orEmpty())
    .let { listOf(it, "$it.test") }
val connectedAdb = androidComponents.sdkComponents.adb
tasks.matching { it.name == "connectedDebugAndroidTest" }.configureEach {
    val results = layout.buildDirectory.dir("outputs/androidTest-results/connected/debug")
    val adb = connectedAdb
    val appIds = connectedAppIds
    doFirst {
        results.get().asFile.deleteRecursively()
        val adbPath = adb.get().asFile.absolutePath
        val onlySerial = System.getenv("ANDROID_SERIAL")?.takeIf { it.isNotBlank() }
        val serials = ProcessBuilder(adbPath, "devices").redirectErrorStream(true).start().inputStream.bufferedReader()
            .readLines().drop(1).mapNotNull { line -> line.split('\t').takeIf { it.size == 2 && it[1] == "device" }?.get(0) }
            .filter { onlySerial == null || it == onlySerial }
        for (serial in serials) {
            for (appId in appIds) {
                ProcessBuilder(adbPath, "-s", serial, "uninstall", appId).redirectErrorStream(true).start().apply {
                    inputStream.readBytes()
                    waitFor()
                }
            }
        }
    }
    doLast {
        val testsAttribute = Regex("""<testsuites?\b[^>]*?\btests="(\d+)"""")
        val counts = results.get().asFile.walkTopDown()
            .filter { it.isFile && it.name.startsWith("TEST-") && it.extension == "xml" }
            .map { testsAttribute.find(it.readText())?.groupValues?.get(1)?.toInt() ?: 0 }
            .toList()
        if (counts.isEmpty() || counts.any { it == 0 }) {
            throw GradleException(
                "No test ran on at least one device: the instrumentation crashed before the first test, or a test filter " +
                    "matched nothing. Most often the Firebase emulators are not running: start them with " +
                    "`firebase emulators:start --only auth,firestore --project demo-pollen` from the repository root. " +
                    "The cause is in `adb logcat -d AndroidRuntime:E '*:S'`."
            )
        }
    }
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
    androidTestImplementation(platform(libs.kotlinx.coroutines.bom))
    androidTestImplementation(libs.kotlinx.coroutines.test)
    androidTestImplementation(libs.androidx.room3.testing)
    androidTestImplementation(libs.androidx.test.ext.junit)
    androidTestImplementation(libs.androidx.test.espresso.core)
    androidTestImplementation(platform(libs.androidx.compose.bom))
    androidTestImplementation(libs.androidx.compose.ui.test.junit4)
    androidTestImplementation(libs.compose.foundation)
    androidTestImplementation(libs.compose.material3)
    androidTestImplementation(libs.compose.ui)
    androidTestImplementation(libs.compose.material.icons.core.multiplatform)
    androidTestImplementation(libs.compose.components.resources)
    androidTestImplementation(libs.androidx.room3.runtime)
    androidTestImplementation(libs.androidx.sqlite.framework)
    androidTestImplementation(libs.kotlinx.datetime)
    androidTestImplementation(libs.firebase.firestore)
    androidTestImplementation(libs.jetbrains.lifecycle.runtime.compose)
    androidTestImplementation(libs.gitlive.firebase.firestore)
    androidTestImplementation(libs.androidx.compose.ui.tooling.preview)
    debugImplementation(platform(libs.androidx.compose.bom))
    debugImplementation(libs.androidx.compose.ui.test.manifest)
}
