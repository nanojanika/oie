import java.util.Properties
import org.jetbrains.kotlin.gradle.dsl.JvmTarget
import org.jetbrains.kotlin.gradle.tasks.KotlinCompilationTask

plugins {
    alias(libs.plugins.kotlin.multiplatform)
    alias(libs.plugins.android.kotlin.multiplatform.library)
    alias(libs.plugins.android.lint)
    alias(libs.plugins.compose.multiplatform)
    alias(libs.plugins.kotlin.compose)
    alias(libs.plugins.kotlin.serialization)
    alias(libs.plugins.ksp)
    alias(libs.plugins.androidx.room3)
    alias(libs.plugins.metro)
    alias(libs.plugins.kover)
}

metro {
    unusedGraphInputsSeverity.set(dev.zacsweers.metro.gradle.DiagnosticSeverity.NONE)
}

compose.resources {
    packageOfResClass = "ee.nano.shared.generated.resources"
}

abstract class GenerateMeasuredPollenSeed : DefaultTask() {
    @get:Optional
    @get:InputFile
    @get:PathSensitive(PathSensitivity.NONE)
    abstract val seed: RegularFileProperty

    @get:OutputDirectory
    abstract val outputDir: DirectoryProperty

    @TaskAction
    fun generate() {
        val lines = seed.orNull?.asFile?.readLines(Charsets.UTF_8)?.filter { it.isNotBlank() }.orEmpty()
        if (lines.isNotEmpty()) {
            check(lines.first() == SEED_HEADER) { "measured.pollen.seed: the first line must be \"$SEED_HEADER\"" }
            lines.drop(1).forEachIndexed { index, line ->
                check(SEED_LINE.matches(line)) { "measured.pollen.seed: line ${index + 2} is not date,station,indicator,value" }
            }
        }
        val chunks = lines.drop(1).chunked(LINES_PER_CHUNK).map { "        \"" + it.joinToString("\\n") + "\"" }
        val file = outputDir.get().file("ee/nano/data/local/MeasuredPollenSeedData.kt").asFile
        file.parentFile.mkdirs()
        file.writeText(
            "package ee.nano.data.local\n\n" +
                "internal object MeasuredPollenSeedData {\n" +
                "    val chunks: List<String> = listOf(\n" + chunks.joinToString(",\n") + (if (chunks.isEmpty()) "" else "\n") +
                "    )\n}\n"
        )
    }

    private companion object {
        const val SEED_HEADER = "date,station,indicator,value"
        val SEED_LINE = Regex("""\d{4}-\d{2}-\d{2},\d{1,3},\d{1,3},\d{1,7}(\.\d{1,3})?""")
        const val LINES_PER_CHUNK = 500
    }
}

val measuredPollenSeed = (
    providers.gradleProperty("measured.pollen.seed").orNull
        ?: rootProject.file("local.properties").takeIf { it.isFile }
            ?.let { file -> Properties().apply { file.inputStream().use { load(it) } }.getProperty("measured.pollen.seed") }
    )?.trim()?.takeIf { it.isNotEmpty() }
val generateMeasuredPollenSeed = tasks.register<GenerateMeasuredPollenSeed>("generateMeasuredPollenSeed") {
    group = "build"
    description = "Puts the pollen-only seed named by measured.pollen.seed (scripts/measured-pollen-from-export.py) into the app."
    measuredPollenSeed?.let { path -> seed.set(file(path).also { check(it.isFile) { "measured.pollen.seed: no file at $it" } }) }
    outputDir.set(layout.buildDirectory.dir("generated/measuredPollenSeed/commonMain/kotlin"))
}

if (providers.gradleProperty("oie.composeReports").orNull == "true") {
    composeCompiler {
        reportsDestination = layout.buildDirectory.dir("compose-reports")
        metricsDestination = layout.buildDirectory.dir("compose-reports")
    }
}

kotlin {
    jvmToolchain(25)

    android {
        namespace = "ee.nano.shared"
        compileSdk { version = release(37) { minorApiLevel = 2 } }
        minSdk = 24
        compilerOptions {
            jvmTarget.set(JvmTarget.JVM_25)
        }
        withHostTest {
            isIncludeAndroidResources = true
        }
        androidResources {
            enable = true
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

    listOf(iosArm64(), iosSimulatorArm64()).forEach { iosTarget ->
        iosTarget.binaries.framework {
            baseName = "Shared"
            isStatic = true
        }
    }

    compilerOptions {
        allWarningsAsErrors.set(true)
        freeCompilerArgs.add("-Xexpect-actual-classes")
    }

    sourceSets {
        commonMain {
            kotlin.srcDir(generateMeasuredPollenSeed.flatMap { it.outputDir })
        }
        commonMain.dependencies {
            api(libs.compose.runtime)
            implementation(libs.metrox.viewmodel)
            implementation(libs.metrox.viewmodel.compose)
            implementation(libs.compose.animation)
            implementation(libs.compose.foundation)
            implementation(libs.compose.material3)
            implementation(libs.compose.ui)
            implementation(libs.compose.ui.tooling.preview)
            implementation(libs.compose.components.resources)
            implementation(libs.compose.material.icons.core.multiplatform)
            implementation(libs.compose.material3.adaptive.multiplatform)
            implementation(libs.jetbrains.window.core)
            implementation(libs.jetbrains.lifecycle.viewmodel.compose)
            implementation(libs.jetbrains.lifecycle.runtime.compose)
            implementation(libs.androidx.room3.runtime)
            implementation(project.dependencies.platform(libs.kotlinx.coroutines.bom))
            implementation(libs.kotlinx.coroutines.core)
            implementation(libs.kotlinx.datetime)
            implementation(libs.kotlinx.io.core)
            implementation(libs.kotlinx.atomicfu)
            implementation(libs.kotlincrypto.sha2)
            implementation(libs.kotlincrypto.crypto.rand)
            implementation(libs.androidx.annotation)
            implementation(libs.kotlinx.serialization.json)
            implementation(libs.ktor.client.core)
            implementation(libs.ktor.client.logging)
            implementation(libs.gitlive.firebase.auth)
            implementation(libs.gitlive.firebase.firestore)
        }
        androidMain.dependencies {
            implementation(libs.androidx.sqlite.framework)
            implementation(project.dependencies.platform(libs.firebase.bom))
            implementation(libs.ktor.client.okhttp)
            implementation(libs.androidx.core.ktx)
            implementation(libs.androidx.activity.compose)
            implementation(libs.androidx.work.runtime)
        }
        iosMain.dependencies {
            implementation(libs.skiko)
            implementation(libs.androidx.sqlite.bundled)
            implementation(libs.ktor.client.darwin)
            implementation(libs.jetbrains.navigationevent.compose)
        }
        commonTest.dependencies {
            implementation(kotlin("test"))
            implementation(project.dependencies.platform(libs.kotlinx.coroutines.bom))
            implementation(libs.kotlinx.coroutines.test)
            implementation(libs.ktor.client.mock)
        }

        getByName("androidHostTest").dependencies {
            implementation(libs.junit)
            implementation(libs.robolectric)
            implementation(libs.androidx.test.core)
            implementation(libs.mockk)
            implementation(libs.androidx.sqlite.bundled.jvm)
            implementation(libs.androidx.work.testing)
            implementation(project.dependencies.platform(libs.androidx.compose.bom))
            implementation(libs.androidx.compose.ui.test.junit4)
            implementation(libs.androidx.compose.ui.test.manifest)
            implementation(libs.androidx.test.espresso.core)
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

tasks.withType<KotlinCompilationTask<*>>().configureEach {
    if (name == "compileIosMainKotlinMetadata") {
        enabled = false
    }
}

val iosTestFirebase = providers.gradleProperty("oie.iosTestFirebase").orNull?.takeIf { it.isNotBlank() }?.let { rootProject.file(it) }
val iosTestRun = providers.gradleProperty("oie.iosTestRun").orNull == "true"
tasks.matching { it.name == "linkDebugTestIosSimulatorArm64" }.configureEach { enabled = iosTestFirebase != null }
tasks.matching { it.name == "iosSimulatorArm64Test" }.configureEach { enabled = iosTestFirebase != null && iosTestRun }
if (iosTestFirebase != null) {
    val products = iosTestFirebase.resolve("DerivedData/Build/Products/Debug-iphonesimulator")
    val stubs = iosTestFirebase.resolve("stubs")
    val stubbed = listOf("FirebaseCore", "FirebaseAuth", "FirebaseFirestore")
    val objects = products.listFiles { file -> file.name.endsWith(".o") && file.nameWithoutExtension !in stubbed }.orEmpty()
        .sortedBy { it.name }
    val developerDir = providers.exec {
        commandLine("xcode-select", "-p")
        isIgnoreExitValue = true
    }.standardOutput.asText.get().trim()
    val swiftCompatibility = file("$developerDir/Toolchains/XcodeDefault.xctoolchain/usr/lib/swift/iphonesimulator")
    val frameworks = listOf(
        "FirebaseFirestoreInternal", "absl", "grpc", "grpcpp", "openssl_grpc",
        "SystemConfiguration", "Security", "UIKit", "Network", "AuthenticationServices", "SafariServices",
        "LocalAuthentication", "CoreTelephony",
    ).flatMap { listOf("-framework", it) }
    kotlin.targets.withType<org.jetbrains.kotlin.gradle.plugin.mpp.KotlinNativeTarget>()
        .matching { it.name == "iosSimulatorArm64" }
        .configureEach {
            binaries.getTest("DEBUG").linkerOpts(
                listOf(
                    "-F", products.absolutePath, "-F", stubs.absolutePath, "-ObjC",
                    "-L", swiftCompatibility.absolutePath, "-L", "/usr/lib/swift", "-lc++", "-lz", "-lsqlite3",
                ) + frameworks + objects.map { it.absolutePath }
            )
        }
    tasks.matching { it.name == "linkDebugTestIosSimulatorArm64" }.configureEach {
        val stubFiles = stubbed.associateWith { stubs.resolve("$it.framework/$it") }
        inputs.files(objects + stubFiles.values.filter { it.isFile }).withPropertyName("iosTestFirebase")
        val missing = stubFiles.filterValues { !it.isFile }.keys.toList()
        val toolchainFound = swiftCompatibility.isDirectory
        val objectsFound = objects.isNotEmpty()
        val folder = iosTestFirebase.path
        doFirst {
            check(missing.isEmpty() && objectsFound) {
                "No complete simulator Firebase build in $folder (missing: ${missing.ifEmpty { listOf("objects") }}): " +
                    "run scripts/ios-test-firebase.sh"
            }
            check(toolchainFound) { "No Xcode toolchain at $developerDir: select Xcode with `sudo xcode-select -s`" }
        }
    }
}

dependencies {
    add("kspAndroid", libs.androidx.room3.compiler)
    add("kspIosArm64", libs.androidx.room3.compiler)
    add("kspIosSimulatorArm64", libs.androidx.room3.compiler)
    constraints {
        add("androidMainImplementation", libs.androidx.room2.runtime) {
            because("WorkManager keeps the Room 2.8.5 it has run on since the start")
        }
    }
}

room3 {
    schemaDirectory("$projectDir/schemas")
}

val pollenSchema17IdentityHash = "dfad2d6c481885a37620962afd7acfc1"
val checkSchemaParity = tasks.register("checkSchemaParity") {
    group = "verification"
    description = "Fails when shared/schemas/…/17.json has a different identityHash than pollen's released schema 17."
    val sharedSchema = layout.projectDirectory.file("schemas/ee.nano.data.local.DiaryDatabase/17.json")
    val pollenHash = pollenSchema17IdentityHash
    inputs.file(sharedSchema)
    inputs.property("pollenIdentityHash", pollenHash)
    dependsOn("copyRoomSchemas")
    doLast {
        val file = sharedSchema.asFile
        val shared = Regex("\"identityHash\"\\s*:\\s*\"([0-9a-f]+)\"").find(file.readText())
            ?.groupValues?.get(1) ?: error("No identityHash in $file")
        check(shared == pollenHash) { "Room schema 17 differs from pollen's: shared $shared, pollen $pollenHash" }
        logger.lifecycle("Room schema 17 identityHash $shared matches pollen's")
    }
}
tasks.named("check") { dependsOn(checkSchemaParity) }
