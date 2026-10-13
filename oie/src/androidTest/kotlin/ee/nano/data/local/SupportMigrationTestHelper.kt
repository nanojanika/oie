package ee.nano.data.local

import androidx.room3.testing.MigrationTestHelper
import androidx.sqlite.db.SupportSQLiteDatabase
import androidx.sqlite.driver.AndroidSQLiteDriver
import androidx.test.platform.app.InstrumentationRegistry
import kotlinx.coroutines.runBlocking
import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.rules.TestRule
import org.junit.runner.Description
import org.junit.runners.model.Statement

class SupportMigrationTestHelper(private val name: String) : TestRule {
    private val instrumentation = InstrumentationRegistry.getInstrumentation()
    private val delegate = MigrationTestHelper(
        instrumentation,
        instrumentation.targetContext.getDatabasePath(name),
        AndroidSQLiteDriver(),
        DiaryDatabase::class
    )

    override fun apply(base: Statement, description: Description): Statement = delegate.apply(base, description)

    fun createDatabase(name: String, version: Int): SupportSQLiteDatabase {
        check(name == this.name) { "this helper is bound to ${this.name}" }
        instrumentation.targetContext.deleteDatabase(name)
        return runBlocking { delegate.createDatabase(version) }.supportDatabase()
    }

    fun runMigrationsAndValidate(
        name: String,
        version: Int,
        validateDroppedTables: Boolean,
        vararg migrations: SupportMigration,
    ): SupportSQLiteDatabase {
        check(name == this.name) { "this helper is bound to ${this.name}" }
        val db = runBlocking { delegate.runMigrationsAndValidate(version, migrations.toList()) }.supportDatabase()
        if (validateDroppedTables) assertEquals("tables after migrating to $version", schemaTables(version), tables(db))
        return db
    }

    private fun schemaTables(version: Int): Set<String> {
        val json = instrumentation.context.assets.open("${DiaryDatabase::class.qualifiedName}/$version.json")
            .bufferedReader().use { it.readText() }
        val entities = JSONObject(json).getJSONObject("database").getJSONArray("entities")
        return (0 until entities.length()).map { entities.getJSONObject(it).getString("tableName") }.toSet() + ROOM_MASTER
    }

    private fun tables(db: SupportSQLiteDatabase): Set<String> =
        db.query("SELECT name FROM sqlite_master WHERE type = 'table' AND name NOT LIKE 'sqlite_%' AND name != 'android_metadata'")
            .use { c -> buildSet { while (c.moveToNext()) add(c.getString(0)) } }

    private companion object {
        const val ROOM_MASTER = "room_master_table"
    }
}
