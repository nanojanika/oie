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
}

metro {
    unusedGraphInputsSeverity.set(dev.zacsweers.metro.gradle.DiagnosticSeverity.NONE)
}

compose.resources {
    packageOfResClass = "ee.nano.shared.generated.resources"
}

kotlin {
    jvmToolchain(25)

    android {
        namespace = "ee.nano.shared"
        compileSdk = 37
        minSdk = 24
        compilerOptions {
            jvmTarget.set(JvmTarget.JVM_17)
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
            api(libs.koin.core)
            implementation(libs.koin.compose)
            implementation(libs.koin.compose.viewmodel)
            implementation(libs.gitlive.firebase.auth)
            implementation(libs.gitlive.firebase.firestore)
        }
        androidMain.dependencies {
            implementation(libs.androidx.sqlite.framework)
            implementation(project.dependencies.platform(libs.firebase.bom))
            implementation(libs.ktor.client.okhttp)
            implementation(libs.koin.android)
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
            implementation(libs.koin.test)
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
        compilerOptions.allWarningsAsErrors.set(false)
    }
}

tasks.matching {
    it.name == "linkDebugTestIosSimulatorArm64" || it.name == "iosSimulatorArm64Test"
}.configureEach {
    enabled = false
}

dependencies {
    add("kspAndroid", libs.androidx.room3.compiler)
    add("kspIosArm64", libs.androidx.room3.compiler)
    add("kspIosSimulatorArm64", libs.androidx.room3.compiler)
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
