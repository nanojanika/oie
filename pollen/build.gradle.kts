import java.util.Properties
import org.gradle.api.artifacts.component.ComponentIdentifier
import org.gradle.api.artifacts.result.ResolvedComponentResult
import org.gradle.api.artifacts.result.ResolvedDependencyResult
import org.gradle.api.artifacts.result.UnresolvedDependencyResult
import org.jetbrains.kotlin.gradle.plugin.getKotlinPluginVersion

plugins {
    alias(libs.plugins.android.application)
    alias(libs.plugins.kotlin.serialization)
    alias(libs.plugins.kotlin.compose)
    alias(libs.plugins.ksp)
    alias(libs.plugins.google.services)
    alias(libs.plugins.kover)
}

val localProperties = Properties().apply {
    rootProject.file("local.properties").takeIf { it.exists() }?.inputStream()?.use { load(it) }
}
fun localFlag(name: String): Boolean = when (val value = localProperties.getProperty(name)?.trim()?.lowercase()) {
    null, "", "false" -> false
    "true" -> true
    else -> throw GradleException("local.properties: $name must be true or false, not \"$value\"")
}
val useFirebaseEmulators = localFlag("firestore.emulator")
val firebaseEmulatorHost = localProperties.getProperty("firestore.emulator.host")?.trim()?.takeIf { it.isNotEmpty() } ?: "10.0.2.2"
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
        vectorDrawables {
            useSupportLibrary = true
        }
    }

    buildTypes {
        debug {
            buildConfigField("boolean", "USE_FIREBASE_EMULATORS", useFirebaseEmulators.toString())
            buildConfigField("String", "FIREBASE_EMULATOR_HOST", "\"$firebaseEmulatorHost\"")
            buildConfigField("boolean", "FIREBASE_DEBUG_PRODUCTION", firebaseDebugProduction.toString())
        }
        release {
            buildConfigField("boolean", "USE_FIREBASE_EMULATORS", "false")
            buildConfigField("String", "FIREBASE_EMULATOR_HOST", "\"\"")
            buildConfigField("boolean", "FIREBASE_DEBUG_PRODUCTION", "false")
            if (releaseWithDebugKey) signingConfig = signingConfigs.getByName("debug")
            isMinifyEnabled = false
            proguardFiles(
                getDefaultProguardFile("proguard-android-optimize.txt"),
                "proguard-rules.pro"
            )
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
    packaging {
        resources {
            excludes += "/META-INF/{AL2.0,LGPL2.1}"
        }
    }
    sourceSets {
        getByName("androidTest").assets.directories.add("$projectDir/schemas")
        getByName("androidTest").assets.directories.add("$projectDir/src/test/resources/room2-diary-v17")
    }
    testOptions {
        unitTests.isIncludeAndroidResources = true
    }
    lint {
        disable += setOf(
            "GradleDependency", "NewerVersionAvailable", "AndroidGradlePluginVersion",
            "PlaySdkIndexNonCompliant", "PlaySdkIndexGenericIssues", "OutdatedLibrary", "RiskyLibrary",
        )
        warningsAsErrors = true
        abortOnError = true
        baseline = file("lint-baseline.xml")
    }
}

check(getKotlinPluginVersion() == libs.versions.kotlin.get()) {
    "The build runs Kotlin Gradle plugin ${getKotlinPluginVersion()}, but gradle/libs.versions.toml says kotlin = " +
        "${libs.versions.kotlin.get()}. Keep classpath(libs.kotlin.gradle.plugin) in the root build.gradle.kts, and keep " +
        "the catalog's kotlin at or above the Kotlin Gradle plugin AGP (or another plugin) brings"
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

ksp {
    arg("room.schemaLocation", "$projectDir/schemas")
}

kover {
    reports {
        filters {
            excludes {
                classes("*_Impl", "*_Impl\$*", "*.BuildConfig", "*ComposableSingletons*")
            }
        }
        verify {
            rule {
                minBound(70)
            }
        }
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

val detektCli = configurations.detachedConfiguration(
    dependencies.create(libs.detekt.cli.get())
)
val detektLauncher = javaToolchains.launcherFor { languageVersion.set(JavaLanguageVersion.of(17)) }
val detektArgs = listOf(
    "--input", layout.projectDirectory.dir("src/main/kotlin").asFile.path,
    "--config", layout.projectDirectory.file("detekt.yml").asFile.path,
    "--baseline", layout.projectDirectory.file("detekt-baseline.xml").asFile.path,
    "--build-upon-default-config",
)
tasks.register<JavaExec>("detekt") {
    group = "verification"
    description = "Runs detekt (size, complexity, potential-bugs, style and naming rules) against pollen/detekt-baseline.xml."
    classpath = detektCli
    mainClass.set("io.gitlab.arturbosch.detekt.cli.Main")
    javaLauncher.set(detektLauncher)
    args(detektArgs + listOf("--report", "txt:" + layout.buildDirectory.file("reports/detekt/detekt.txt").get().asFile.path))
}
tasks.register<JavaExec>("detektBaseline") {
    group = "verification"
    description = "Regenerates pollen/detekt-baseline.xml; a regenerated baseline may only lose entries."
    classpath = detektCli
    mainClass.set("io.gitlab.arturbosch.detekt.cli.Main")
    javaLauncher.set(detektLauncher)
    args(detektArgs + "--create-baseline")
}
tasks.register<JavaExec>("detektFormatting") {
    group = "verification"
    description = "Reports ktlint formatting findings under .editorconfig; never fails."
    classpath = detektCli + configurations.detachedConfiguration(dependencies.create(libs.detekt.formatting.get()))
    mainClass.set("io.gitlab.arturbosch.detekt.cli.Main")
    javaLauncher.set(detektLauncher)
    args(
        "--input", layout.projectDirectory.dir("src/main/kotlin").asFile.path,
        "--config", layout.projectDirectory.file("detekt-formatting.yml").asFile.path,
        "--build-upon-default-config",
        "--report", "txt:" + layout.buildDirectory.file("reports/detekt/formatting.txt").get().asFile.path,
    )
    isIgnoreExitValue = true
}
tasks.named("check") { dependsOn("detekt") }

val connectedAppIds = checkNotNull(android.defaultConfig.applicationId).let { listOf(it, "$it.test") }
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

abstract class AppClasspathGuard : DefaultTask() {
    @get:Input
    abstract val bannedGroups: ListProperty<String>

    @get:Input
    abstract val bannedModules: ListProperty<String>

    @get:Internal
    abstract val root: Property<ResolvedComponentResult>

    @TaskAction
    fun check() {
        val groups = bannedGroups.get()
        val modules = bannedModules.get()
        fun banned(group: String, module: String) = groups.any { group == it || group.startsWith("$it.") } ||
            modules.any { pattern ->
                val coordinates = "$group:$module"
                if (pattern.endsWith("*")) coordinates.startsWith(pattern.dropLast(1)) else coordinates == pattern
            }
        fun isPlatform(component: ResolvedComponentResult) =
            component.variants.isNotEmpty() && component.variants.all { variant ->
                variant.attributes.keySet().any { key ->
                    key.name == "org.gradle.category" &&
                        variant.attributes.getAttribute(key).toString() in setOf("platform", "enforced-platform")
                }
            }
        val start = root.get()
        val pathTo = mutableMapOf<ComponentIdentifier, String>(start.id to start.id.displayName)
        val queue = ArrayDeque(listOf(start))
        val hits = linkedSetOf<String>()
        val unresolved = linkedSetOf<String>()
        while (queue.isNotEmpty()) {
            val component = queue.removeFirst()
            for (dependency in component.dependencies) {
                if (dependency is UnresolvedDependencyResult) {
                    unresolved += pathTo.getValue(component.id) + " > " + dependency.requested.displayName
                    continue
                }
                if (dependency !is ResolvedDependencyResult || dependency.isConstraint) continue
                val selected = dependency.selected
                val path = pathTo.getValue(component.id) + " > " + selected.id.displayName
                val coordinates = selected.moduleVersion
                if (coordinates != null && !isPlatform(selected) && banned(coordinates.group, coordinates.name)) hits += path
                if (selected.id in pathTo) continue
                pathTo[selected.id] = path
                queue += selected
            }
        }
        if (unresolved.isNotEmpty()) {
            throw GradleException("$name: dependencies that did not resolve, so the check would be partial:\n" + unresolved.joinToString("\n"))
        }
        if (hits.isNotEmpty()) {
            throw GradleException(
                "$name: test libraries or Jackson on an app runtime classpath would ship in the APK. " +
                    "Exclude them from the dependency that brings them (every path is listed):\n" + hits.joinToString("\n")
            )
        }
    }
}
val testLibraryGroups = listOf(
    "junit", "org.junit", "org.opentest4j", "org.apiguardian", "org.hamcrest", "org.assertj", "org.mockito",
    "net.bytebuddy", "org.objenesis", "org.ow2.asm", "com.google.truth", "io.mockk", "io.kotest", "app.cash.turbine",
    "org.robolectric", "androidx.test", "com.fasterxml.jackson", "tools.jackson",
)
val testLibraryModules = listOf(
    "org.jetbrains.kotlin:kotlin-test*", "org.jetbrains.kotlinx:kotlinx-coroutines-test",
    "androidx.work:work-testing", "androidx.room:room-testing", "androidx.room3:room3-testing*", "androidx.compose.ui:ui-test",
    "androidx.compose.ui:ui-test-junit4*", "com.google.guava:guava-testlib",
)
val guardedPreBuildTasks = mutableListOf<String>()
androidComponents.onVariants { variant ->
    val capitalized = variant.name.replaceFirstChar { it.uppercase() }
    val guard = tasks.register<AppClasspathGuard>("check${capitalized}RuntimeClasspathHasNoTestLibraries") {
        group = "verification"
        description = "Fails when the ${variant.name} APK's runtime classpath carries a test library or Jackson."
        bannedGroups.set(testLibraryGroups)
        bannedModules.set(testLibraryModules)
        root.set(variant.runtimeConfiguration.incoming.resolutionResult.rootComponent)
    }
    guardedPreBuildTasks += "pre${capitalized}Build"
    tasks.matching { it.name == "pre${capitalized}Build" }.configureEach { dependsOn(guard) }
    tasks.named("check") { dependsOn(guard) }
}
gradle.projectsEvaluated {
    val missing = guardedPreBuildTasks.filterNot { it in tasks.names }
    check(missing.isEmpty()) { "Classpath guard: no task $missing to hook into; wire the guard to the variant's first task" }
}

dependencies {
    coreLibraryDesugaring(libs.desugar.jdk.libs)

    implementation(libs.androidx.core.ktx)
    implementation(libs.androidx.lifecycle.runtime.ktx)
    implementation(libs.androidx.lifecycle.runtime.compose)
    implementation(libs.androidx.activity.compose)
    implementation(platform(libs.androidx.compose.bom))
    implementation(libs.androidx.compose.ui)
    implementation(libs.androidx.compose.ui.graphics)
    implementation(libs.androidx.compose.ui.tooling.preview)
    implementation(libs.androidx.compose.material3)
    implementation(libs.androidx.compose.material.icons.core)
    implementation(libs.androidx.compose.material3.adaptive)
    implementation(libs.androidx.window.core)

    implementation(libs.androidx.room3.runtime)
    implementation(libs.androidx.sqlite.framework)
    ksp(libs.androidx.room3.compiler)

    implementation(libs.retrofit)
    implementation(libs.retrofit.converter.kotlinx.serialization)
    implementation(libs.kotlinx.serialization.json)
    implementation(libs.okhttp)
    implementation(libs.okhttp.logging.interceptor)

    implementation(libs.androidx.lifecycle.viewmodel.compose)

    implementation(platform(libs.kotlinx.coroutines.bom))
    implementation(libs.kotlinx.coroutines.android)
    implementation(libs.kotlinx.coroutines.play.services)

    implementation(platform(libs.firebase.bom))
    implementation(libs.firebase.firestore) {
        exclude(group = "com.google.truth", module = "truth")
        exclude(group = "junit", module = "junit")
        exclude(group = "org.mockito", module = "mockito-core")
        exclude(group = "com.fasterxml.jackson.core", module = "jackson-databind")
    }
    implementation(libs.firebase.auth)

    implementation(libs.koin.android)
    implementation(libs.koin.androidx.compose)

    implementation(libs.androidx.work.runtime)
    constraints {
        implementation(libs.androidx.room2.runtime) {
            because("WorkManager keeps the Room 2.8.5 it has run on since the start")
        }
    }

    testImplementation(libs.junit)
    testImplementation(platform(libs.kotlinx.coroutines.bom))
    testImplementation(libs.kotlinx.coroutines.test)
    testImplementation(libs.mockk)
    testImplementation(libs.robolectric)
    testImplementation(libs.androidx.test.core)
    testImplementation(libs.androidx.test.espresso.core)
    testImplementation(libs.androidx.work.testing)
    testImplementation(platform(libs.androidx.compose.bom))
    testImplementation(libs.androidx.compose.ui.test.junit4)
    testImplementation(libs.androidx.compose.ui.test.manifest)
    androidTestImplementation(platform(libs.kotlinx.coroutines.bom))
    androidTestImplementation(libs.androidx.room3.testing)
    androidTestImplementation(libs.androidx.test.ext.junit)
    androidTestImplementation(libs.androidx.test.espresso.core)
    androidTestImplementation(platform(libs.androidx.compose.bom))
    androidTestImplementation(libs.androidx.compose.ui.test.junit4)
    debugImplementation(libs.androidx.compose.ui.tooling)
    debugImplementation(libs.androidx.compose.ui.test.manifest)
}
