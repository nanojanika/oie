import groovy.json.JsonSlurper
import java.util.Base64
import java.util.Properties
import org.gradle.api.artifacts.component.ComponentIdentifier
import org.gradle.api.artifacts.result.ResolvedComponentResult
import org.gradle.api.artifacts.result.ResolvedDependencyResult
import org.gradle.api.artifacts.result.UnresolvedDependencyResult

plugins {
    alias(libs.plugins.android.application)
    alias(libs.plugins.kotlin.compose)
    alias(libs.plugins.google.services)
    alias(libs.plugins.kover)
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
    compileSdk { version = release(37) { minorApiLevel = 2 } }

    defaultConfig {
        applicationId = "ee.nano"
        minSdk = 24
        targetSdk = 37
        versionCode = 2
        versionName = "2.0"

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
    if (name.contains("AndroidTest") || name.contains("UnitTest")) {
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

kover {
    reports {
        filters {
            excludes {
                classes(
                    "*_Impl", "*_Impl\$*", "*.BuildConfig", "*ComposableSingletons*", "ee.nano.data.local.DiaryDatabaseConstructor*",
                    "*MetroFactory*", "*MetroContribution*", "ee.nano.di.metro.AppGraph\$Impl*", "ee.nano.di.metro.AppGraph\$Factory\$Impl*",
                )
                packages("ee.nano.shared.generated.resources")
            }
        }
        verify {
            rule {
                minBound(75)
            }
        }
    }
}

val detektCli = configurations.detachedConfiguration(
    dependencies.create(libs.detekt.cli.get())
)
val detektLauncher = javaToolchains.launcherFor { languageVersion.set(JavaLanguageVersion.of(17)) }
val detektConfigDir = rootProject.layout.projectDirectory.dir("config/detekt")
val detektInput = listOf(
    rootProject.layout.projectDirectory.dir("shared/src/commonMain/kotlin"),
    rootProject.layout.projectDirectory.dir("shared/src/androidMain/kotlin"),
    rootProject.layout.projectDirectory.dir("shared/src/iosMain/kotlin"),
    layout.projectDirectory.dir("src/main/kotlin"),
).joinToString(",") { it.asFile.path }
val detektArgs = listOf(
    "--input", detektInput,
    "--config", detektConfigDir.file("detekt.yml").asFile.path,
    "--baseline", detektConfigDir.file("detekt-baseline.xml").asFile.path,
    "--build-upon-default-config",
)
tasks.register<JavaExec>("detekt") {
    group = "verification"
    description = "Runs detekt (size, complexity, potential-bugs, style and naming rules) against config/detekt/detekt-baseline.xml."
    classpath = detektCli
    mainClass.set("io.gitlab.arturbosch.detekt.cli.Main")
    javaLauncher.set(detektLauncher)
    args(detektArgs + listOf("--report", "txt:" + layout.buildDirectory.file("reports/detekt/detekt.txt").get().asFile.path))
}
tasks.register<JavaExec>("detektBaseline") {
    group = "verification"
    description = "Regenerates config/detekt/detekt-baseline.xml; a regenerated baseline may only lose entries."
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
        "--input", detektInput,
        "--config", detektConfigDir.file("detekt-formatting.yml").asFile.path,
        "--build-upon-default-config",
        "--report", "txt:" + layout.buildDirectory.file("reports/detekt/formatting.txt").get().asFile.path,
    )
    isIgnoreExitValue = true
}
tasks.named("check") { dependsOn("detekt") }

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
// The backup rules name files after the Firebase project id and app id. Those ids live only in the untracked
// google-services.json, so the rules are filled in from it per variant instead of being committed.
abstract class GenerateBackupRules : DefaultTask() {
    @get:InputDirectory
    abstract val templates: DirectoryProperty

    @get:InputFile
    abstract val googleServices: RegularFileProperty

    @get:Input
    abstract val packageName: Property<String>

    @get:OutputDirectory
    abstract val outputDir: DirectoryProperty

    @TaskAction
    fun generate() {
        val source = googleServices.get().asFile
        val json = JsonSlurper().parse(source) as Map<*, *>
        val projectId = ((json["project_info"] as Map<*, *>)["project_id"] as String?)
            ?: throw GradleException("$source has no project_info.project_id")
        val appId = (json["client"] as List<*>).map { it as Map<*, *> }
            .map { it["client_info"] as Map<*, *> }
            .firstOrNull { (it["android_client_info"] as Map<*, *>)["package_name"] == packageName.get() }
            ?.get("mobilesdk_app_id") as String?
            ?: throw GradleException("$source has no client for ${packageName.get()}")
        val encoder = Base64.getUrlEncoder().withoutPadding()
        val appKey = encoder.encodeToString("[DEFAULT]".toByteArray()) + "+" + encoder.encodeToString(appId.toByteArray())
        val xmlDir = outputDir.get().asFile.resolve("xml").apply { deleteRecursively(); mkdirs() }
        templates.get().asFile.listFiles { file -> file.extension == "xml" }.orEmpty().forEach { template ->
            xmlDir.resolve(template.name).writeText(
                template.readText()
                    .replace("@FIRESTORE_CACHE@", "firestore.%5BDEFAULT%5D.$projectId.%28default%29")
                    .replace("@FIREBASE_APP_KEY@", appKey)
            )
        }
    }
}

val guardedPreBuildTasks = mutableListOf<String>()
androidComponents.onVariants { variant ->
    val capitalized = variant.name.replaceFirstChar { it.uppercase() }
    val backupRules = tasks.register<GenerateBackupRules>("generate${capitalized}BackupRules") {
        templates.set(layout.projectDirectory.dir("backup-rules"))
        googleServices.set(layout.projectDirectory.file("google-services.json"))
        packageName.set(variant.applicationId)
        outputDir.set(layout.buildDirectory.dir("generated/backupRules/${variant.name}"))
    }
    checkNotNull(variant.sources.res) { "no res sources for ${variant.name}" }
        .addGeneratedSourceDirectory(backupRules, GenerateBackupRules::outputDir)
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
    kover(project(":shared"))
    coreLibraryDesugaring(libs.desugar.jdk.libs)
    implementation(project(":shared"))
    implementation(libs.androidx.activity.compose)
    implementation(libs.androidx.lifecycle.runtime.compose)
    implementation(libs.androidx.work.runtime)
    constraints {
        implementation(libs.androidx.room2.runtime) {
            because("WorkManager keeps the Room 2.8.5 it has run on since the start")
        }
    }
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
    testImplementation(libs.androidx.room3.runtime)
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
    androidTestImplementation(libs.metrox.viewmodel)
    debugImplementation(platform(libs.androidx.compose.bom))
    debugImplementation(libs.androidx.compose.ui.test.manifest)
}
