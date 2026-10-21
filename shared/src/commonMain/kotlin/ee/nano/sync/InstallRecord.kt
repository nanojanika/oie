package ee.nano.sync

internal interface InstallRecord {
    val installId: String
    fun registeredOn(): String?
    fun markRegistered(value: String)
}
