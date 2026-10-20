package ee.nano.app

import android.Manifest
import android.app.Application
import android.app.Notification
import android.app.NotificationManager
import android.content.Context
import android.database.sqlite.SQLiteDatabase
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.test.core.app.ApplicationProvider
import ee.nano.data.local.DiaryDatabase
import ee.nano.data.local.UserProfileStore
import ee.nano.domain.enum.DatabaseOpenFailure as Failure
import ee.nano.domain.repository.IDiaryDatabaseOpener
import ee.nano.notification.DatabaseUpdateNotice
import ee.nano.notification.DiaryDatabaseOpenerImpl
import ee.nano.testsupport.databaseGateViewModel
import ee.nano.testsupport.RobolectricSdk
import ee.nano.testsupport.startReceiverKoin
import ee.nano.testsupport.stopReceiverKoin
import ee.nano.util.AppLanguage
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.test.setMain
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import java.io.File

@OptIn(ExperimentalCoroutinesApi::class)
@RunWith(RobolectricTestRunner::class)
@Config(application = Application::class, sdk = [RobolectricSdk.TARGET])
class DatabaseGateTest {

    @get:Rule
    val composeRule = createComposeRule()

    private val app: Application = ApplicationProvider.getApplicationContext()
    private val main = StandardTestDispatcher()
    private val manager get() = app.getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager

    @Before
    fun setUp() {
        DiaryDatabase.resetInstanceForTests()
        startReceiverKoin(app)
        shadowOf(app).grantPermissions(Manifest.permission.POST_NOTIFICATIONS)
        Dispatchers.setMain(main)
    }

    @After
    fun tearDown() {
        Dispatchers.resetMain()
        stopReceiverKoin()
        DiaryDatabase.resetInstanceForTests()
        app.deleteDatabase(DB_NAME)
    }

    private fun noticeTitle(): String? =
        shadowOf(manager).getNotification(DatabaseUpdateNotice.NOTIFICATION_TAG, DatabaseUpdateNotice.NOTIFICATION_ID)
            ?.extras?.getString(Notification.EXTRA_TITLE)

    private fun opener(result: suspend () -> Failure?) = object : IDiaryDatabaseOpener {
        override suspend fun open(): Failure? = result()
    }

    private fun TestScope.realOpener() = DiaryDatabaseOpenerImpl(app, StandardTestDispatcher(testScheduler))

    @Test
    fun `the gate checks until the open returns and then opens`() = runTest(main) {
        val opened = CompletableDeferred<Failure?>()
        val gate = databaseGateViewModel(opener { opened.await() })
        advanceUntilIdle()

        assertEquals(DatabaseGateState.Checking, gate.state.value)
        opened.complete(null)
        advanceUntilIdle()

        assertEquals(DatabaseGateState.Open, gate.state.value)
    }

    @Test
    fun `the gate fails with the open's failure`() = runTest(main) {
        val gate = databaseGateViewModel(opener { Failure.CANNOT_OPEN })
        advanceUntilIdle()

        assertEquals(DatabaseGateState.Failed(Failure.CANNOT_OPEN), gate.state.value)
    }

    @Test
    fun `an error from the open reads as cannot-open with its notice, not a crash`() = runTest(main) {
        UserProfileStore(app).setLanguage(AppLanguage.EN)
        val opener = DiaryDatabaseOpenerImpl(app, StandardTestDispatcher(testScheduler)) { throw ExceptionInInitializerError("no driver") }

        assertEquals(Failure.CANNOT_OPEN, opener.open())

        assertEquals("The diary cannot be opened", noticeTitle())
    }

    @Test
    fun `a cancellation of the open is not read as a failure`() = runTest(main) {
        val opener = DiaryDatabaseOpenerImpl(app, StandardTestDispatcher(testScheduler)) { throw CancellationException("left") }

        val thrown = runCatching { opener.open() }.exceptionOrNull()

        assertTrue("rethrown, not a CANNOT_OPEN", thrown is CancellationException)
        assertNull(noticeTitle())
    }

    @Test
    fun `a database that opens reports no failure and clears an earlier notice`() = runTest(main) {
        DatabaseUpdateNotice.show(app, Failure.NEEDS_UPDATE)
        assertNotNull(noticeTitle())

        assertNull(realOpener().open())

        assertNull(noticeTitle())
    }

    @Test
    fun `a downgraded database reports needs-update with the update notice`() = runTest(main) {
        UserProfileStore(app).setLanguage(AppLanguage.ET)
        val file = app.getDatabasePath(DB_NAME)
        file.parentFile?.mkdirs()
        SQLiteDatabase.openOrCreateDatabase(file, null).use { it.version = 999 }

        assertEquals(Failure.NEEDS_UPDATE, realOpener().open())

        assertEquals("Päeviku andmebaas vajab uuendust", noticeTitle())
    }

    @Test
    fun `a lock Room3 cannot create reports cannot-open with the could-not-open notice`() = runTest(main) {
        UserProfileStore(app).setLanguage(AppLanguage.ET)
        val lock = File(app.getDatabasePath(DB_NAME).path + ".lck")
        lock.deleteRecursively()
        assertTrue(File(lock, "blocker").let { it.parentFile!!.mkdirs() && it.createNewFile() })
        try {
            assertEquals(Failure.CANNOT_OPEN, realOpener().open())

            assertEquals("Päevikut ei saa avada", noticeTitle())
        } finally {
            lock.deleteRecursively()
        }
    }

    @Test
    fun `a failed open shows the notice's title and body over the whole screen and not the app`() {
        composeRule.setContent {
            MaterialTheme { DatabaseGateContent(DatabaseGateState.Failed(Failure.CANNOT_OPEN), AppLanguage.EN) { Text(APP) } }
        }

        composeRule.onNodeWithText("The diary cannot be opened").assertExists()
        composeRule.onNodeWithText("The diary database could not be opened. Free up space on the phone or restart it.").assertExists()
        composeRule.onNodeWithText(APP).assertDoesNotExist()
    }

    @Test
    fun `a schema failure shows the notice's own title and body in estonian`() {
        composeRule.setContent {
            MaterialTheme { DatabaseGateContent(DatabaseGateState.Failed(Failure.NEEDS_UPDATE), AppLanguage.ET) { Text(APP) } }
        }

        composeRule.onNodeWithText("Päeviku andmebaas vajab uuendust").assertExists()
        composeRule.onNodeWithText(
            "Päevikut ei saa avada, sest rakendus vajab uuendust. Uuenda rakendus, et päevik ja meeldetuletused jälle töötaksid."
        ).assertExists()
        composeRule.onNodeWithText(APP).assertDoesNotExist()
    }

    @Test
    fun `while checking a labelled spinner shows only after the delay, and once open the app does`() {
        var state: DatabaseGateState by mutableStateOf(DatabaseGateState.Checking)
        composeRule.mainClock.autoAdvance = false
        composeRule.setContent { MaterialTheme { DatabaseGateContent(state, AppLanguage.EN) { Text(APP) } } }

        composeRule.mainClock.advanceTimeBy(SPINNER_DELAY_MILLIS / 2)
        composeRule.onNodeWithContentDescription("Opening the diary").assertDoesNotExist()
        composeRule.mainClock.advanceTimeBy(SPINNER_DELAY_MILLIS)
        composeRule.onNodeWithContentDescription("Opening the diary").assertExists()
        composeRule.onNodeWithText(APP).assertDoesNotExist()
        state = DatabaseGateState.Open
        composeRule.mainClock.advanceTimeByFrame()

        composeRule.onNodeWithText(APP).assertExists()
    }

    private companion object {
        const val DB_NAME = "pollen_diary.db"
        const val APP = "the app"
    }
}
