package ee.nano.app

import ee.nano.app.FirebaseTarget.Reason.EMULATOR_DATA
import ee.nano.app.FirebaseTarget.Reason.NOT_OPTED_IN
import ee.nano.app.FirebaseTarget.Reason.UNMARKED_FIRESTORE_CACHE
import ee.nano.testsupport.repoFile
import org.junit.Assert.assertEquals
import org.junit.Assert.assertThrows
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.io.File

class FirebaseTargetTest {

    private fun resolve(
        debug: Boolean = true,
        run: String? = null,
        marker: Boolean = false,
        cache: Boolean = false,
        flag: Boolean = false,
        optIn: Boolean = false,
        flagHost: String = "10.0.2.2",
    ) = FirebaseTarget.resolve(
        debugBuild = debug,
        instrumentedRunHost = run,
        emulatorDataMarker = marker,
        unmarkedFirestoreCache = cache,
        optIns = FirebaseTarget.OptIns(emulators = flag, emulatorHost = flagHost, production = optIn),
    )

    private val booleans = listOf(false, true)

    @get:Rule
    val temp = TemporaryFolder()

    @Test
    fun `a release build always uses the project, whatever the properties, a run or a marker say`() {
        for (marker in booleans) for (cache in booleans) for (flag in booleans) for (optIn in booleans) {
            for (run in listOf(null, "10.0.2.2", " ")) {
                assertEquals(
                    "marker=$marker cache=$cache flag=$flag optIn=$optIn run=$run",
                    FirebaseTarget.Production,
                    resolve(debug = false, run = run, marker = marker, cache = cache, flag = flag, optIn = optIn),
                )
            }
        }
    }

    @Test
    fun `a debug build without an opt-in keeps Firebase off`() {
        assertEquals(FirebaseTarget.Off(NOT_OPTED_IN), resolve())
        assertEquals(FirebaseTarget.Off(NOT_OPTED_IN), resolve(marker = true))
        assertEquals(FirebaseTarget.Off(NOT_OPTED_IN), resolve(cache = true))
    }

    @Test
    fun `the production opt-in uses the project`() {
        assertEquals(FirebaseTarget.Production, resolve(optIn = true))
    }

    @Test
    fun `the production opt-in is refused on an install that used the emulators`() {
        assertEquals(FirebaseTarget.Off(EMULATOR_DATA), resolve(optIn = true, marker = true))
        assertEquals(FirebaseTarget.Off(EMULATOR_DATA), resolve(optIn = true, marker = true, cache = true))
    }

    @Test
    fun `the production opt-in is refused on an install with a Firestore cache no production run marked`() {
        assertEquals(FirebaseTarget.Off(UNMARKED_FIRESTORE_CACHE), resolve(optIn = true, cache = true))
        assertEquals(FirebaseTarget.Emulators("10.0.2.2"), resolve(flag = true, cache = true))
    }

    @Test
    fun `only Firestore's own databases count as its cache`() {
        assertTrue(FirebaseTarget.isFirestoreCache("firestore.%5BDEFAULT%5D.my-project-12345.%28default%29"))
        assertFalse(FirebaseTarget.isFirestoreCache("pollen_diary.db"))
        assertFalse(FirebaseTarget.isFirestoreCache("com.google.android.datatransport.events"))
    }

    @Test
    fun `the emulator flag puts Firestore and Auth on the emulators at its host, marker or not`() {
        assertEquals(FirebaseTarget.Emulators("192.168.1.5"), resolve(flag = true, flagHost = "192.168.1.5"))
        assertEquals(FirebaseTarget.Emulators("10.0.2.2"), resolve(flag = true, marker = true))
    }

    @Test
    fun `with both the flag and the opt-in the emulators win, never the project`() {
        assertEquals(FirebaseTarget.Emulators("10.0.2.2"), resolve(flag = true, optIn = true))
        assertEquals(FirebaseTarget.Emulators("10.0.2.2"), resolve(flag = true, optIn = true, marker = true))
    }

    @Test
    fun `an instrumented run uses the emulators at its own host, whatever else is set`() {
        for (marker in booleans) for (cache in booleans) for (flag in booleans) for (optIn in booleans) {
            assertEquals(
                "marker=$marker cache=$cache flag=$flag optIn=$optIn",
                FirebaseTarget.Emulators("127.0.0.1"),
                resolve(run = "127.0.0.1", marker = marker, cache = cache, flag = flag, optIn = optIn, flagHost = "192.168.1.5"),
            )
        }
    }

    @Test
    fun `a blank instrumented host fails instead of falling back`() {
        assertThrows(IllegalArgumentException::class.java) { resolve(run = " ") }
        assertThrows(IllegalArgumentException::class.java) { resolve(run = "", optIn = true) }
    }

    @Test
    fun `an emulator target marks the install, and either marker name counts`() {
        val dir = temp.newFolder()
        assertFalse(FirebaseTarget.hasEmulatorDataMarker(dir))
        assertTrue(FirebaseTarget.markEmulatorData(dir))
        assertTrue(FirebaseTarget.markEmulatorData(dir))
        assertTrue(FirebaseTarget.hasEmulatorDataMarker(dir))
        assertTrue(FirebaseTarget.markProductionData(dir))
        assertTrue(File(dir, FirebaseTarget.PRODUCTION_DATA_MARKER).isFile)

        val legacy = temp.newFolder()
        File(legacy, FirebaseTarget.LEGACY_CONNECTED_RUN_MARKER).createNewFile()
        assertTrue(FirebaseTarget.hasEmulatorDataMarker(legacy))
    }

    @Test
    fun `a marker that cannot be written is reported, so the app stays off`() {
        val notADirectory = temp.newFile()
        assertFalse(FirebaseTarget.markEmulatorData(notADirectory))
        assertFalse(FirebaseTarget.markProductionData(notADirectory))
        assertFalse(FirebaseTarget.markEmulatorData(File(temp.root, "missing/dir")))
    }

    @Test
    fun `only the debug build type reads the opt-ins from local properties, and the app passes them on`() {
        val build = repoFile("androidApp/build.gradle.kts").readText()
        val buildTypes = build.substringAfter("buildTypes {")
        val debug = buildTypes.substringAfter("debug {").substringBefore("release {")
        val release = buildTypes.substringAfter("release {").substringBefore("}")
        listOf(
            "localFlag(\"firebase.debug.production\")",
            "localFlag(\"firestore.emulator\")",
        ).forEach { assertTrue("build.gradle.kts no longer reads $it", build.contains(it)) }
        listOf(
            "buildConfigField(\"boolean\", \"FIREBASE_DEBUG_PRODUCTION\", firebaseDebugProduction.toString())",
            "buildConfigField(\"boolean\", \"USE_FIREBASE_EMULATORS\", useFirebaseEmulators.toString())",
        ).forEach { assertTrue("the debug build type lost $it", debug.contains(it)) }
        listOf(
            "buildConfigField(\"boolean\", \"FIREBASE_DEBUG_PRODUCTION\", \"false\")",
            "buildConfigField(\"boolean\", \"USE_FIREBASE_EMULATORS\", \"false\")",
        ).forEach { assertTrue("the release build type must pin $it", release.contains(it)) }
        val app = repoFile("androidApp/src/main/kotlin/ee/nano/app/PollenApp.kt").readText()
        listOf(
            "debug = BuildConfig.DEBUG",
            "useFirebaseEmulators = BuildConfig.USE_FIREBASE_EMULATORS",
            "firebaseDebugProduction = BuildConfig.FIREBASE_DEBUG_PRODUCTION",
            "flags = startFlags(requested, firebaseUp = checkFirebase()) { resolveFirebaseFlags(it) }",
            "debugBuild = requested.debug",
            "emulators = requested.useFirebaseEmulators",
            "unmarkedFirestoreCache = requested.debug && hasUnmarkedFirestoreCache()",
            "FirebaseTarget.markProductionData(noBackupFilesDir)",
            "FirebaseTarget.markEmulatorData(noBackupFilesDir)",
            "production = requested.firebaseDebugProduction",
        ).forEach { assertTrue("PollenApp no longer resolves with $it", app.contains(it)) }
        assertFalse("a missing default Firebase app must not fail the start", app.contains("checkNotNull(FirebaseApp"))
        assertTrue(
            "the flags are chosen, with Firebase checked, before the runtime starts",
            app.indexOf("firebaseUp = checkFirebase()") in 0 until app.indexOf("startAndroidRuntime(this, flags)"),
        )
    }

    @Test
    fun `only a loopback emulator host escapes android 17's local network block`() {
        listOf("localhost", " LOCALHOST ", "127.0.0.1", "127.0.0.2", "::1", "[::1]").forEach {
            assertEquals(it, true, PollenApp.isLoopback(it))
        }
        listOf("10.0.2.2", "192.168.1.5", "host.example", "1270.0.0.1x").forEach {
            assertEquals(it, false, PollenApp.isLoopback(it))
        }
    }

    @Test
    fun `firebase is up with the auto-initialised app, or with one a manual init makes`() {
        val none = { throw IllegalStateException("Default FirebaseApp is not initialized in this process") }
        assertTrue(PollenApp.firebaseUp(existing = { Any() }, initialize = { error("not asked") }))
        assertTrue(PollenApp.firebaseUp(existing = none, initialize = { Any() }))
        assertFalse("no google-services values: initializeApp returns null", PollenApp.firebaseUp(existing = none, initialize = { null }))
        assertFalse(PollenApp.firebaseUp(existing = none, initialize = { throw IllegalArgumentException("bad config") }))
    }

    @Test
    fun `without firebase the app starts offline and resolves no target, so no marker is written`() {
        var resolved = 0
        val resolve = { flags: BuildFlags ->
            resolved++
            flags
        }
        listOf(
            BuildFlags.PRODUCTION,
            BuildFlags(debug = true, useFirebaseEmulators = true, firebaseEmulatorHost = "10.0.2.2", firebaseDebugProduction = true),
        ).forEach { requested ->
            val flags = PollenApp.startFlags(requested, firebaseUp = false, resolve = resolve)
            assertFalse(flags.firebaseConfigured)
            assertFalse(flags.useFirebaseEmulators)
            assertFalse(flags.firebaseDebugProduction)
            assertEquals(requested.debug, flags.debug)
        }
        assertEquals(0, resolved)

        assertEquals(BuildFlags.PRODUCTION, PollenApp.startFlags(BuildFlags.PRODUCTION, firebaseUp = true, resolve = resolve))
        assertEquals(1, resolved)
    }

    @Test
    fun `the release build is signed with the debug key only when local properties asks for it`() {
        val build = repoFile("androidApp/build.gradle.kts").readText()
        val release = build.substringAfter("buildTypes {").substringAfter("release {").substringBefore("}")
        assertTrue(build.contains("val releaseWithDebugKey = localFlag(\"release.debug.key\")"))
        assertTrue(release.contains("if (releaseWithDebugKey) signingConfig = signingConfigs.getByName(\"debug\")"))
        assertFalse("no unconditional release signing", Regex("""^\s*signingConfig\s*=""", RegexOption.MULTILINE).containsMatchIn(release))
    }
}
