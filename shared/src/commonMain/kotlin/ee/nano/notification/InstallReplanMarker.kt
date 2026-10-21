package ee.nano.notification

interface InstallReplanMarker {

    fun isDone(): Boolean

    fun markDone()

    companion object {
        const val FILE_NAME = "reminders_planned_on_this_install"
    }
}
