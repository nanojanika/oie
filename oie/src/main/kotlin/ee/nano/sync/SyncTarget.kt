package ee.nano.sync

sealed class SyncTarget {
    data object Self : SyncTarget()
    data class Child(val uid: String) : SyncTarget()
    data class Dependent(val id: String) : SyncTarget()

    fun logLabel(): String = when (this) {
        Self -> "self"
        is Child -> "child:$uid"
        is Dependent -> "dependent:$id"
    }
}
