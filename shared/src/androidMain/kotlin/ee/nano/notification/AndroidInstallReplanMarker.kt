package ee.nano.notification

import android.content.Context
import java.io.File

class AndroidInstallReplanMarker(context: Context) : InstallReplanMarker {

    private val appContext: Context = context.applicationContext

    override fun isDone(): Boolean = File(appContext.noBackupFilesDir, InstallReplanMarker.FILE_NAME).exists()

    override fun markDone() {
        File(appContext.noBackupFilesDir, InstallReplanMarker.FILE_NAME).createNewFile()
    }
}

fun InstallReplanMarker.Companion.isDone(context: Context): Boolean = AndroidInstallReplanMarker(context).isDone()

fun InstallReplanMarker.Companion.markDone(context: Context) = AndroidInstallReplanMarker(context).markDone()
