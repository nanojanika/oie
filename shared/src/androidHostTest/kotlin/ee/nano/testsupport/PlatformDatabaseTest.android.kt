package ee.nano.testsupport

import android.app.Application
import android.content.Context
import androidx.room3.RoomDatabase
import androidx.sqlite.SQLiteDriver
import androidx.test.core.app.ApplicationProvider
import ee.nano.data.local.AndroidDatabaseBuilderFactory
import ee.nano.data.local.DiaryDatabase
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.io.File

@RunWith(RobolectricTestRunner::class)
@Config(application = Application::class, sdk = [RobolectricSdk.TARGET])
actual abstract class PlatformDatabaseTest actual constructor()

actual fun testDatabasePath(name: String): String {
    val file = ApplicationProvider.getApplicationContext<Context>().getDatabasePath(name)
    file.parentFile?.mkdirs()
    listOf("", "-journal", "-wal", "-shm", ".lck").forEach { suffix -> File(file.path + suffix).delete() }
    return file.absolutePath
}

actual fun testDatabaseBuilder(name: String): RoomDatabase.Builder<DiaryDatabase> =
    AndroidDatabaseBuilderFactory(ApplicationProvider.getApplicationContext<Context>()).builder(name)

actual fun testDriver(): SQLiteDriver =
    AndroidDatabaseBuilderFactory(ApplicationProvider.getApplicationContext<Context>()).driver()
