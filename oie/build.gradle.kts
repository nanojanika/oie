import java.util.Properties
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
val useFirestoreEmulator = localProperties.getProperty("firestore.emulator")?.toBoolean() == true
val firestoreEmulatorHost = localProperties.getProperty("firestore.emulator.host") ?: "10.0.2.2"

android {
    namespace = "ee.nano"
    compileSdk = 35

    defaultConfig {
        applicationId = "ee.nano"
        minSdk = 24
        targetSdk = 35
        versionCode = 1
        versionName = "1.0"

        testInstrumentationRunner = "androidx.test.runner.AndroidJUnitRunner"
        vectorDrawables {
            useSupportLibrary = true
        }
    }

    buildTypes {
        debug {
            buildConfigField("boolean", "USE_FIRESTORE_EMULATOR", useFirestoreEmulator.toString())
            buildConfigField("String", "FIRESTORE_EMULATOR_HOST", "\"$firestoreEmulatorHost\"")
        }
        release {
            buildConfigField("boolean", "USE_FIRESTORE_EMULATOR", "false")
            buildConfigField("String", "FIRESTORE_EMULATOR_HOST", "\"\"")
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
        getByName("androidTest").assets.srcDirs(files("$projectDir/schemas"))
    }
    testOptions {
        unitTests.isIncludeAndroidResources = true
    }
    lint {
        disable += "MutableCollectionMutableState"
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
    "AGP brings Kotlin ${getKotlinPluginVersion()}, but gradle/libs.versions.toml says kotlin = ${libs.versions.kotlin.get()}: set it to AGP's"
}
kotlin {
    jvmToolchain(17)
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
                minBound(33)
            }
        }
    }
}

tasks.withType<Test>().configureEach {
    maxHeapSize = "2g"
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
    description = "Runs detekt (size, complexity, potential-bugs, style and naming rules) against oie/detekt-baseline.xml."
    classpath = detektCli
    mainClass.set("io.gitlab.arturbosch.detekt.cli.Main")
    javaLauncher.set(detektLauncher)
    args(detektArgs + listOf("--report", "txt:" + layout.buildDirectory.file("reports/detekt/detekt.txt").get().asFile.path))
}
tasks.register<JavaExec>("detektBaseline") {
    group = "verification"
    description = "Regenerates oie/detekt-baseline.xml; a regenerated baseline may only lose entries."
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

    implementation(libs.androidx.room.runtime)
    implementation(libs.androidx.room.ktx)
    ksp(libs.androidx.room.compiler)

    implementation(libs.retrofit)
    implementation(libs.retrofit.converter.kotlinx.serialization)
    implementation(libs.kotlinx.serialization.json)
    implementation(libs.okhttp)
    implementation(libs.okhttp.logging.interceptor)

    implementation(libs.androidx.lifecycle.viewmodel.compose)

    implementation(platform(libs.firebase.bom))
    implementation(libs.firebase.firestore)
    implementation(libs.firebase.auth)

    implementation(libs.koin.android)
    implementation(libs.koin.androidx.compose)

    implementation(libs.androidx.work.runtime.ktx)

    testImplementation(libs.junit)
    testImplementation(libs.kotlinx.coroutines.test)
    testImplementation(libs.mockk)
    testImplementation(libs.robolectric)
    testImplementation(libs.androidx.test.core)
    testImplementation(libs.androidx.work.testing)
    testImplementation(platform(libs.androidx.compose.bom))
    testImplementation(libs.androidx.compose.ui.test.junit4)
    testImplementation(libs.androidx.compose.ui.test.manifest)
    androidTestImplementation(libs.androidx.room.testing)
    androidTestImplementation(libs.androidx.test.ext.junit)
    androidTestImplementation(libs.androidx.test.espresso.core)
    androidTestImplementation(platform(libs.androidx.compose.bom))
    androidTestImplementation(libs.androidx.compose.ui.test.junit4)
    debugImplementation(libs.androidx.compose.ui.tooling)
    debugImplementation(libs.androidx.compose.ui.test.manifest)
}
