package ee.nano.notification

import android.content.Context
import java.io.File

internal object InstallReplanMarker {

    private const val FILE_NAME = "reminders_planned_on_this_install"

    fun isDone(context: Context): Boolean = File(context.noBackupFilesDir, FILE_NAME).exists()

    fun markDone(context: Context) {
        File(context.noBackupFilesDir, FILE_NAME).createNewFile()
    }
}
