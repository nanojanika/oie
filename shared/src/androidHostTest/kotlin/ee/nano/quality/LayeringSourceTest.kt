package ee.nano.quality

import ee.nano.testsupport.kotlinWithoutComments
import ee.nano.testsupport.repoFile
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class LayeringSourceTest {

    @Test
    fun `the main sources break no layering rule beyond the allowlist`() {
        val sources = mainSources()
        val violations = scan(sources)
        val (unlisted, stale) = ratchet(violations, layeringAllowlist)

        val report = buildString {
            if (unlisted.isNotEmpty()) {
                append("layering violations with no allowlist entry; fix them, never add an entry to pass:\n", unlisted.joinToString("\n"), "\n")
            }
            if (stale.isNotEmpty()) append("allowlist entries whose violation is gone; delete them:\n", stale.joinToString("\n"))
        }
        assertEquals(report, "", report)
    }

    @Test
    fun `the allowlist stays empty`() {
        assertEquals("the layering allowlist is empty; fix the violation instead", emptyList<Allowed>(), layeringAllowlist)
    }

    @Test
    fun `the allowlist is well formed`() {
        val duplicates = layeringAllowlist.groupBy { it.file to it.ref }.filterValues { it.size > 1 }.keys
        assertEquals("more than one allowlist entry for the same file and ref", emptySet<Pair<String, String>>(), duplicates)

        val badRules = layeringAllowlist.filter { it.rules.isEmpty() || !RULES.containsAll(it.rules) }
        assertEquals("rules must be a non-empty subset of $RULES", emptyList<Allowed>(), badRules)

        val notKept = layeringAllowlist.filterNot { it.removedBy == "kept" }
        assertEquals(
            "Every entry must be a deliberate \"kept\" exception; fix the violation instead:\n" +
                notKept.joinToString("\n") { "${it.file} → ${it.ref} (removedBy=${it.removedBy})" },
            emptyList<Allowed>(),
            notKept,
        )

        val missing = layeringAllowlist.map { it.file }.distinct().filterNot { runCatching { repoFile(it) }.isSuccess }
        assertEquals("allowlist entries name files that do not exist", emptyList<String>(), missing)
    }

    @Test
    fun `the scan covers the whole main source tree and finds the view models`() {
        val sources = mainSources()
        assertTrue("scanned only ${sources.size} files - the assertion would be vacuous", sources.size > 150)

        val prepared = sources.map { prepare(it.text) }
        val bases = viewModelBases(prepared)
        val viewModels = prepared.flatMap { viewModelClasses(it, bases).map { vm -> vm.name } }
        assertTrue("found only $viewModels", viewModels.size >= 8)
        assertTrue("SyncViewModel, the one view model outside ui/, was not detected: $viewModels", "SyncViewModel" in viewModels)
        assertTrue("CalendarViewModel was not detected: $viewModels", "CalendarViewModel" in viewModels)

        val daos = daosOf(prepared)
        assertTrue("the @Dao scan found only ${daos.types}", daos.types.containsAll(MAIN_DAOS.types))
        assertTrue("the accessor scan found only ${daos.accessors}", daos.accessors.containsAll(MAIN_DAOS.accessors))

        val writes = repositoryWritesOf(prepared, daos).writesByType
        val roomContracts = setOf(
            "IDiaryEntryRepository", "IDayMarkRepository", "IMedicationRepository", "IMedicationCatalog", "IMedicationCourses",
            "IMedicationTakenLogs", "ISymptomCatalogRepository", "IOutboxRepository", "IPendingCleanupRepository", "ILocalDataWipe",
        )
        assertTrue("the Room repository scan found only ${writes.keys}", writes.keys.containsAll(roomContracts))
        val otherPorts = setOf("IUserProfileRepository", "ICsvFileWriter", "IPendingExportFileStore")
        assertTrue("non-Room ports are not L6's: ${writes.keys}", writes.keys.none { it in otherPorts })
        assertTrue(
            "${writes["IDiaryEntryRepository"]}",
            writes["IDiaryEntryRepository"].orEmpty().containsAll(setOf("insertEntry", "deleteEntry", "replaceEntryRows"))
        )
        assertTrue(
            "${writes["IMedicationRepository"]}",
            writes["IMedicationRepository"].orEmpty().containsAll(setOf("adoptMedicationRecord", "deleteMedicationTakenLog"))
        )
        assertTrue("${writes["IDayMarkRepository"]}", writes["IDayMarkRepository"].orEmpty().none { it.startsWith("get") })
    }

    @Test
    fun `the Room repositories come from the classes taking a DAO, with their contracts' supertypes`() {
        val writes = repositoryWritesOf(
            listOf(
                "package ee.nano.data.local\n\n@Dao\ninterface FooDao {\n}",
                "package ee.nano.domain.repository\n\ninterface IJoined : IFoo, IOther\n\ninterface IOther {\n    fun deleteY()\n}",
                "package ee.nano.data.repository\n\nclass JoinedImpl(\n    private val dao: ee.nano.data.local.FooDao,\n) : IJoined {\n}",
                "package ee.nano.domain.repository\n\ninterface IRead {\n    suspend fun getX(): Int\n    suspend fun removeX(id: Long)\n}",
                "package ee.nano.domain.repository\n\ninterface IFoo : IRead {\n    suspend fun insertX(x: Int): Long\n    fun <T> saveAll(items: List<T>)\n    fun all(): Flow<Int>\n}",
                "package ee.nano.domain.repository\n\ninterface IPrefs {\n    fun setX(x: Int)\n    fun deleteX()\n}",
                "package ee.nano.data.repository\n\nclass FooImpl(private val dao: FooDao) : IFoo {\n}",
                "package ee.nano.data.repository\n\nclass PrefsImpl(private val store: Store) : IPrefs {\n}",
            ),
            DaoSet(setOf("FooDao"), emptySet()),
        ).writesByType
        assertEquals(
            mapOf(
                "IFoo" to setOf("insertX", "saveAll", "removeX"), "IRead" to setOf("removeX"),
                "IJoined" to setOf("insertX", "saveAll", "removeX", "deleteY"), "IOther" to setOf("deleteY"),
            ),
            writes,
        )
    }

    @Test
    fun `the DAO set comes from the @Dao declarations and the functions returning them`() {
        val daos = daosOf(
            listOf(
                "package ee.nano.data.local\n\n@Dao\ninterface FooDao {\n}",
                "package ee.nano.data.local\n\n@androidx.room3.Dao\n@Suppress(\"x\")\nabstract class BarDao {\n}",
                "package ee.nano.data.local\n\nabstract class Db {\n    abstract fun fooDao(): FooDao\n    fun barDao(): ee.nano.data.local.BarDao = TODO()\n    fun other(): Foo = TODO()\n}",
                "package ee.nano.data.local\n\ninterface NotADao {\n}",
                "package ee.nano.data.local\n\n@Dao\nopen class BazDao {\n}\n\nfun Db.legacyDao(): BazDao = TODO()\nfun daoFor(id: String): FooDao = TODO()",
            ),
        )
        assertEquals(setOf("FooDao", "BarDao", "BazDao"), daos.types)
        assertEquals(setOf("fooDao", "barDao", "legacyDao", "daoFor"), daos.accessors)

        val custom = DaoSet(setOf("FooDao"), setOf("fooDao"))
        assertRefs(NOTIFICATION, "import ee.nano.data.local.FooDao", "L4" to "ee.nano.data.local.FooDao", daos = custom)
        assertRefs(NOTIFICATION, "val d = db.fooDao()", "L4" to "fooDao()", daos = custom)
        assertRefs(NOTIFICATION, "val d = db.diaryDao()\nimport ee.nano.data.local.DiaryDao", daos = custom)
    }

    @Test
    fun `view models are found through base classes, constructor annotations and nested type parameters`() {
        val sources = listOf(
            "abstract class BaseVm<T>(val x: Int) : ViewModel()",
            "class Indirect(val c: Context) : BaseVm<String>(1)",
            "class Deeper : Indirect(context)",
            "class Annotated @Inject constructor(val c: Context) : ViewModel()",
            "class Private @Inject internal constructor(val c: Context) : AndroidViewModel(app)",
            "class Generic<T : List<Map<String, Int>>>(val c: Context) : ViewModel()",
            "class Plain(val c: Context) : Helper()",
            "class NoCall(val c: Context) : BaseVmInterface",
            "class Marker : Iface\nclass Next(val c: Context) : Other(), ViewModel()",
        )
        val bases = viewModelBases(sources)
        val found = sources.flatMap { viewModelClasses(it, bases).map { vm -> vm.name } }

        assertEquals(listOf("BaseVm", "Indirect", "Deeper", "Annotated", "Private", "Generic", "Next"), found)
        assertEquals(listOf("val c: Context"), viewModelClasses(sources[5], bases).map { it.parameters })
        assertRefs(
            "$MAIN/sync/S.kt",
            "import android.content.Context\nclass V(val c: Context) : Base()",
            "L2" to "android.content.Context",
            bases = VIEW_MODEL_ROOTS + "Base",
        )
    }

    @Test
    fun `L1 catches imports, wildcards, qualified names and same-package names in ui and view models`() {
        assertRefs(UI, "import ee.nano.data.local.UserProfileStore", "L1" to "ee.nano.data.local.UserProfileStore")
        assertRefs(UI, "import ee.nano.data.local.*", "L1" to "ee.nano.data.local.*")
        assertRefs(UI, "val s = ee.nano.data.local.UserProfileStore(appContext)", "L1" to "ee.nano.data.local.UserProfileStore")
        assertRefs(UI, "import com.google.firebase.auth.FirebaseAuth", "L1" to "com.google.firebase.auth.FirebaseAuth")
        assertRefs(UI, "import ee.nano.sync.SyncService", "L1" to "ee.nano.sync.SyncService")
        assertRefs(UI, "import android.app.Application", "L1" to "android.app.Application")
        assertRefs(UI, "import ee.nano.data.repository.FooImpl", "L1" to "ee.nano.data.repository.FooImpl")
        assertRefs(
            "$MAIN/notification/S.kt",
            "import ee.nano.data.local.UserProfileStore\nclass V : ViewModel()",
            "L1" to "ee.nano.data.local.UserProfileStore",
        )
        assertRefs(
            "$MAIN/sync/S.kt",
            "package ee.nano.sync\n\nclass V(val s: SyncService) : ViewModel()",
            "L1" to "ee.nano.sync.SyncService",
            "L2" to "ee.nano.sync.SyncService",
            declared = mapOf("ee.nano.sync" to setOf("SyncService")),
        )
        assertRefs("$MAIN/sync/S.kt", "package ee.nano.sync\n\nclass Helper(val s: SyncService)", declared = mapOf("ee.nano.sync" to setOf("SyncService")))
        assertRefs(UI, "import ee.nano.sync.SyncViewModel\nimport ee.nano.notification.NotificationChannels\nval t = ee.nano.sync.DIALOG_MESSAGE_TYPES")
    }

    @Test
    fun `L1 catches firebase, sync and data remote in every form`() {
        assertRefs(UI, "import com.google.firebase.*", "L1" to "com.google.firebase.*")
        assertRefs(UI, "import dev.gitlive.firebase.firestore.FirebaseFirestore", "L1" to "dev.gitlive.firebase.firestore.FirebaseFirestore")
        assertRefs(UI, "import dev.gitlive.firebase.*", "L1" to "dev.gitlive.firebase.*")
        assertRefs(UI, "val db = dev.gitlive.firebase.Firebase.firestore", "L1" to "dev.gitlive.firebase.Firebase")
        assertRefs(DOMAIN, "import dev.gitlive.firebase.firestore.Timestamp", "L3" to "dev.gitlive.firebase.firestore.Timestamp")
        assertRefs(UI, "val db = com.google.firebase.firestore.FirebaseFirestore.getInstance()", "L1" to "com.google.firebase.firestore.FirebaseFirestore")
        assertRefs(
            UI,
            "import ee.nano.sync.*\nval s: SyncService? = null",
            "L1" to "ee.nano.sync.SyncService",
            declared = mapOf("ee.nano.sync" to setOf("SyncService", "SyncViewModel")),
        )
        assertRefs(UI, "val s = ee.nano.sync.SyncService.TAG", "L1" to "ee.nano.sync.SyncService")
        assertRefs(UI, "import ee.nano.sync.*\nval v: SyncViewModel? = null", declared = mapOf("ee.nano.sync" to setOf("SyncService", "SyncViewModel")))
        assertRefs(UI, "import ee.nano.data.remote.PollenApiService", "L1" to "ee.nano.data.remote.PollenApiService")
        assertRefs(UI, "import ee.nano.data.remote.*", "L1" to "ee.nano.data.remote.*")
        assertRefs(UI, "val r = ee.nano.data.remote.PollenRepository(api)", "L1" to "ee.nano.data.remote.PollenRepository")
        assertRefs(
            UI,
            "import com.google.firebase.auth.FirebaseAuth\nimport ee.nano.data.remote.PollenApiService\nclass V(val a: FirebaseAuth, val p: PollenApiService) : ViewModel()",
            "L1" to "com.google.firebase.auth.FirebaseAuth",
            "L1" to "ee.nano.data.remote.PollenApiService",
            "L2" to "com.google.firebase.auth.FirebaseAuth",
            "L2" to "ee.nano.data.remote.PollenApiService",
        )
    }

    @Test
    fun `L2 resolves constructor parameter types in every form`() {
        val vm = "class V(private val dao: DiaryDao) : ViewModel()"
        assertRefs(
            UI,
            "import ee.nano.data.local.DiaryDao\n$vm",
            "L1" to "ee.nano.data.local.DiaryDao",
            "L2" to "ee.nano.data.local.DiaryDao",
            "L4" to "ee.nano.data.local.DiaryDao"
        )
        assertRefs(
            UI,
            "import ee.nano.data.local.*\n$vm",
            "L1" to "ee.nano.data.local.*",
            "L1" to "ee.nano.data.local.DiaryDao",
            "L2" to "ee.nano.data.local.DiaryDao",
            "L4" to "ee.nano.data.local.DiaryDao",
            declared = mapOf("ee.nano.data.local" to setOf("DiaryDao")),
        )
        assertRefs(
            UI,
            "class V(\n    val dao: ee.nano.data.local.DiaryDao,\n) : ViewModel()",
            "L1" to "ee.nano.data.local.DiaryDao",
            "L2" to "ee.nano.data.local.DiaryDao",
            "L4" to "ee.nano.data.local.DiaryDao",
        )
        assertRefs(UI, "class V(val thing: Unknown) : ViewModel()", "L2" to "Unknown")
    }

    @Test
    fun `L2 checks the receiver, parameter and return types of function types`() {
        val context = "import android.content.Context\n"
        listOf(
            "() -> Context",
            "(Context) -> Unit",
            "suspend (id: Long, c: Context?) -> Unit",
            "(Context.() -> Unit)?",
            "() -> List<Context>",
            "(() -> Context) -> Unit",
        ).forEach { type ->
            assertRefs(UI, "${context}class V(val f: $type) : ViewModel()", "L2" to "android.content.Context")
        }
        assertRefs(UI, "class V(val f: (Int) -> Unknown) : ViewModel()", "L2" to "Unknown")
        assertRefs(UI, "class V(val f: () -> android.content.Context) : ViewModel()", "L2" to "android.content.Context")
        assertRefs(UI, "class V(val f: (Unit) -> String) : ViewModel()", "L2" to "Unit")
        assertRefs(UI, "class V(val f: (suspend (Int, String?) -> Unit)?, val g: () -> Nothing, val h: (Long) -> List<String>) : ViewModel()")
        assertRefs(
            UI,
            "import ee.nano.util.IClock\nclass V(val f: @Composable () -> Unit, val g: IClock?.() -> Unit, val h: (IClock).(Int) -> Unit) : ViewModel()",
        )
    }

    @Test
    fun `L2 allows domain types, IClock, SavedStateHandle, function types, primitives and strings`() {
        assertRefs(
            UI,
            """
            package ee.nano.ui.x

            import androidx.lifecycle.SavedStateHandle
            import ee.nano.domain.repository.IPollenRepository
            import ee.nano.util.IClock

            class V(
                private val repo: IPollenRepository,
                @Suppress("x") private val clock: IClock,
                private val savedState: SavedStateHandle,
                private val today: () -> String = DateUtils::today,
                private val onSave: (suspend (Int) -> Unit)? = null,
                private val interval: Long = 60_000L,
                private val label: String = "a,b(c)",
                private val counts: Map<String, Int> = emptyMap(),
            ) : ViewModel() {
            }
            """.trimIndent(),
        )
    }

    @Test
    fun `L3 lets domain reference only domain, util, room and the standard libraries`() {
        assertRefs(DOMAIN, "import android.content.Context", "L3" to "android.content.Context")
        assertRefs(DOMAIN, "import ee.nano.ui.theme.*", "L3" to "ee.nano.ui.theme.*")
        assertRefs(DOMAIN, "val c = androidx.compose.ui.graphics.Color(0xFF000000)", "L3" to "androidx.compose.ui.graphics.Color")
        assertRefs(DOMAIN, "import com.google.firebase.firestore.FirebaseFirestore", "L3" to "com.google.firebase.firestore.FirebaseFirestore")
        assertRefs(DOMAIN, "import ee.nano.sync.SyncService", "L3" to "ee.nano.sync.SyncService")
        assertRefs(DOMAIN, "import ee.nano.analysis.AnalysisOrchestrator", "L3" to "ee.nano.analysis.AnalysisOrchestrator")
        assertRefs(DOMAIN, "import androidx.lifecycle.ViewModel", "L3" to "androidx.lifecycle.ViewModel")
        assertRefs(DOMAIN, "import io.ktor.client.HttpClient", "L3" to "io.ktor.client.HttpClient")
        assertRefs(DOMAIN, "import androidx.room3.Entity\nimport ee.nano.util.AppLanguage\nimport ee.nano.domain.model.Symptom")
        assertRefs(DOMAIN, "import kotlinx.coroutines.flow.Flow\nimport java.time.LocalDate\nimport kotlin.math.abs\nimport ee.nano.domain.model.*")
    }

    @Test
    fun `an import ending in a semicolon still counts`() {
        assertRefs(UI, "import ee.nano.data.local.UserProfileStore;", "L1" to "ee.nano.data.local.UserProfileStore")
    }

    @Test
    fun `L4 keeps DAOs and their accessors inside data and di`() {
        assertRefs(NOTIFICATION, "import ee.nano.data.local.MedicationDao", "L4" to "ee.nano.data.local.MedicationDao")
        assertRefs(
            NOTIFICATION,
            "import ee.nano.data.local.*\nval d: SymptomDao? = null",
            "L4" to "ee.nano.data.local.SymptomDao",
            declared = mapOf("ee.nano.data.local" to setOf("SymptomDao")),
        )
        assertRefs("$MAIN/sync/S.kt", "val d = get<ee.nano.data.local.DiaryDao>()", "L4" to "ee.nano.data.local.DiaryDao")
        assertRefs("$MAIN/di/S.kt", "val d = get<ee.nano.data.local.DiaryDao>()")
        assertRefs(NOTIFICATION, "val dao = db.diaryDao()", "L4" to "diaryDao()")
        assertRefs("$MAIN/data/local/S.kt", "val dao = db.medicationDao()")
        assertRefs(NOTIFICATION, "val s = \"db.diaryDao()\"")
    }

    @Test
    fun `L5 keeps stores and injection out of compose files in ui and app`() {
        val composable = "@Composable\nfun Screen() {\n}"
        assertRefs(UI, "import ee.nano.domain.repository.IUserProfileRepository\n$composable", "L5" to "ee.nano.domain.repository.IUserProfileRepository")
        assertRefs(UI, "import ee.nano.domain.repository.*\n$composable", "L5" to "ee.nano.domain.repository.*")
        assertRefs(
            UI,
            "$composable\nval s = ee.nano.domain.repository.IUserProfileRepository::class",
            "L5" to "ee.nano.domain.repository.IUserProfileRepository"
        )
        assertRefs(
            UI,
            "import ee.nano.di.metro.appGraph\n$composable\nval s = appGraph.userProfileRepository",
            "L5" to "ee.nano.di.metro.appGraph",
        )
        assertRefs(UI, "import ee.nano.di.metro.*\n$composable", "L5" to "ee.nano.di.metro.*")
        assertRefs(UI, "$composable\nval s = ee.nano.di.metro.appGraphOrNull", "L5" to "ee.nano.di.metro.appGraphOrNull")
        assertRefs(UI, "import dev.zacsweers.metro.createGraph\n$composable", "L5" to "dev.zacsweers.metro.createGraph")
        assertRefs(
            UI,
            "import ee.nano.data.local.UserProfileStore\n$composable",
            "L1" to "ee.nano.data.local.UserProfileStore",
            "L5" to "ee.nano.data.local.UserProfileStore",
        )
        assertRefs(
            "$MAIN/app/A.kt",
            "import ee.nano.di.metro.appGraph\nimport ee.nano.domain.repository.IUserProfileRepository\nclass A {\n    fun f() { setContent { } }\n}",
            "L5" to "ee.nano.di.metro.appGraph",
            "L5" to "ee.nano.domain.repository.IUserProfileRepository",
        )
        assertRefs(
            "$MAIN/app/A.kt",
            "import ee.nano.domain.repository.IUserProfileRepository\n@androidx.compose.runtime.Composable\nfun R() {}",
            "L5" to "ee.nano.domain.repository.IUserProfileRepository"
        )
        assertRefs(
            UI,
            "import androidx.compose.runtime.Composable as C\nimport ee.nano.domain.repository.IUserProfileRepository\n@C\nfun S() {}",
            "L5" to "ee.nano.domain.repository.IUserProfileRepository",
        )
        assertRefs(
            "$MAIN/app/A.kt",
            "import ee.nano.domain.sync.DiaryRemoteWrites\nclass A {\n    fun f() { setContent(parent) { } }\n}",
            "L5" to "ee.nano.domain.sync.DiaryRemoteWrites"
        )
        assertRefs(UI, "$composable\nval p = context.getSharedPreferences(name, 0)", "L5" to "getSharedPreferences")
        assertRefs(
            UI,
            "$composable\nval p = PreferenceManager.getDefaultSharedPreferences(context)",
            "L5" to "PreferenceManager",
            "L5" to "getDefaultSharedPreferences"
        )
    }

    @Test
    fun `L5 allows view model accessors and spares non-compose files`() {
        val composable = "@Composable\nfun Screen() {\n}"
        assertRefs(UI, "import dev.zacsweers.metrox.viewmodel.metroViewModel\n$composable\nval vm: V = metroViewModel()")
        assertRefs(UI, "$composable\nval vm: V = dev.zacsweers.metrox.viewmodel.metroViewModel()")
        assertRefs(UI, "import dev.zacsweers.metrox.viewmodel.assistedMetroViewModel\n$composable\nval vm: V = assistedMetroViewModel()")
        assertRefs("$MAIN/app/W.kt", "import ee.nano.domain.repository.IUserProfileRepository\nclass W {\n    fun f() { builder.setContent(views) }\n}")
        assertRefs(
            "$MAIN/app/A.kt",
            "import ee.nano.di.metro.appViewModelFactory\nclass A {\n    val f get() = appViewModelFactory()\n    fun f() { setContent { } }\n}"
        )
        assertRefs(UI, "import ee.nano.domain.repository.IDiaryEntryRepository\nclass Grid(val r: IDiaryEntryRepository)")
        assertRefs("$MAIN/app/App.kt", "import ee.nano.domain.repository.IUserProfileRepository\nimport ee.nano.di.metro.appGraph\nclass App")
        assertRefs("$MAIN/notification/N.kt", "import ee.nano.domain.repository.IUserProfileRepository\n$composable")
        assertRefs(UI, "import ee.nano.domain.repository.IUserProfileRepository\n// @Composable\nval s = \"setContent { }\"")
    }

    @Test
    fun `L6 catches Room repository writes from ui, and only those`() {
        val writes = RepositoryWrites(
            mapOf("IDiaryEntryRepository" to setOf("deleteEntry", "insertEntry"), "IMedicationTakenLogs" to setOf("deleteMedicationTakenLog")),
        )
        val imports = "import ee.nano.domain.repository.IDiaryEntryRepository\nimport ee.nano.domain.repository.IMedicationTakenLogs\n"
        assertRefs(
            UI,
            "${imports}class S(private val repo: IDiaryEntryRepository, logs: IMedicationTakenLogs?) {\n    fun f() { repo.deleteEntry(e); logs?.deleteMedicationTakenLog(l) }\n}",
            "L6" to "IDiaryEntryRepository.deleteEntry()",
            "L6" to "IMedicationTakenLogs.deleteMedicationTakenLog()",
            writes = writes,
        )
        assertRefs(
            UI,
            "class S(val repo: ee.nano.domain.repository.IDiaryEntryRepository) {\n    val f = repo::insertEntry\n}",
            "L6" to "IDiaryEntryRepository.insertEntry()",
            writes = writes,
        )
        assertRefs(
            UI,
            "${imports}class S {\n    private val repo: IDiaryEntryRepository = get()\n    fun f() = repo\n        .insertEntry(e)\n}",
            "L6" to "IDiaryEntryRepository.insertEntry()",
            writes = writes,
        )
        assertRefs(
            UI,
            "${imports}class S(private val repo: IDiaryEntryRepository) {\n    fun f() { this.repo.deleteEntry(e) }\n}",
            "L6" to "IDiaryEntryRepository.deleteEntry()",
            writes = writes,
        )
        assertRefs(
            UI,
            "${imports}class S(private val repo: IDiaryEntryRepository, private val vm: CalendarViewModel) {\n    fun f() { repo.getEntryById(1); vm.deleteEntry(e) }\n}",
            writes = writes,
        )
        assertRefs(
            "$MAIN/domain/usecase/U.kt",
            "${imports}class U(private val repo: IDiaryEntryRepository) {\n    suspend fun f() = repo.deleteEntry(e)\n}",
            writes = writes
        )
        assertRefs(
            UI,
            "${imports}class S(private val repo: IDiaryEntryRepository) {\n    // repo.deleteEntry(e)\n    val s = \"repo.deleteEntry(e)\"\n}",
            writes = writes
        )
    }

    @Test
    fun `comments and kdoc never count`() {
        val commented = """
            // import ee.nano.data.local.DiaryDao
            /* ee.nano.sync.SyncService */
            /** [ee.nano.data.local.DiaryDatabase.ONE_SELF_ENTRY_PER_DATE] */
            val x = 1
        """.trimIndent()
        assertRefs(UI, commented)
        assertRefs(DOMAIN, commented)
    }

    @Test
    fun `the ratchet reports unlisted violations and stale entries`() {
        val (unlisted, stale) = ratchet(
            listOf(Violation("A", "r", "L1", 3), Violation("C", "s", "L4", 7)),
            listOf(Allowed("A", "r", setOf("L1"), "11.9"), Allowed("B", "q", setOf("L3"), "11.5")),
        )
        assertEquals(1, unlisted.size)
        assertTrue(unlisted.single(), listOf("C:7", "s", "L4").all { it in unlisted.single() })
        assertEquals(listOf("B → q (L3; removedBy=11.5)"), stale)
    }

    @Test
    fun `the ratchet reports a new rule on a listed pair and a rule that is gone`() {
        val (unlisted, stale) = ratchet(
            listOf(Violation("A", "r", "L1", 3), Violation("A", "r", "L2", 5), Violation("B", "q", "L1", 2)),
            listOf(Allowed("A", "r", setOf("L1"), "11.9"), Allowed("B", "q", setOf("L1", "L4"), "11.17")),
        )
        assertEquals(listOf("A:5 → r (L2)"), unlisted)
        assertEquals(listOf("B → q (L4; removedBy=11.17)"), stale)
    }

    private fun assertRefs(
        path: String,
        code: String,
        vararg expected: Pair<String, String>,
        declared: Map<String, Set<String>> = emptyMap(),
        daos: DaoSet = MAIN_DAOS,
        bases: Set<String> = VIEW_MODEL_ROOTS,
        writes: RepositoryWrites = RepositoryWrites.NONE,
    ) {
        val actual = violationsIn(path, code, declared, daos, bases, writes).map { it.rule to it.ref }.toSet()
        assertEquals("violations in sample at $path:\n$code", expected.toSet(), actual)
    }

    private companion object {
        const val MAIN = "shared/src/commonMain/kotlin/ee/nano"
        const val UI = "$MAIN/ui/x/S.kt"
        const val DOMAIN = "$MAIN/domain/x/S.kt"
        const val NOTIFICATION = "$MAIN/notification/S.kt"
        val RULES = setOf("L1", "L2", "L3", "L4", "L5", "L6")

        val MAIN_DAOS = DaoSet(setOf("DiaryDao", "SymptomDao", "MedicationDao"), setOf("diaryDao", "symptomDao", "medicationDao"))

        fun mainSources(): List<Source> = productionSources().map { Source(it.path, it.readText()) }.sortedBy { it.path }
    }
}

internal data class Source(val path: String, val text: String)

internal data class Violation(val file: String, val ref: String, val rule: String, val line: Int)

internal data class ViewModelClass(val name: String, val parameters: String)

internal data class DaoSet(val types: Set<String>, val accessors: Set<String>)

internal data class RepositoryWrites(val writesByType: Map<String, Set<String>>) {
    companion object {
        val NONE = RepositoryWrites(emptyMap())
    }
}

internal fun scan(sources: List<Source>): List<Violation> {
    val prepared = sources.map { prepare(it.text) }
    val declared = declaredTypes(prepared)
    val daos = daosOf(prepared)
    val bases = viewModelBases(prepared)
    val writes = repositoryWritesOf(prepared, daos)
    return sources.flatMap { violationsIn(it.path, it.text, declared, daos, bases, writes) }
}

private val WRITE_FUNCTION = Regex("""^(?:insert|update|delete|save|replace|remove|adopt)(?:[A-Z_]\w*)?$""")

private val INTERFACE_HEADER = Regex("""\binterface\s+(\w+)[ \t]*(?::[ \t]*([^{\n]*))?""")
private val FUNCTION_NAME = Regex("""\bfun\s+(?:<[^>]*>\s*)?(\w+)\s*\(""")

internal fun repositoryWritesOf(preparedSources: List<String>, daos: DaoSet): RepositoryWrites {
    val contracts = preparedSources.flatMap { code ->
        INTERFACE_HEADER.findAll(code).map { m ->
            val open = (m.range.last + 1 until code.length).firstOrNull { !code[it].isWhitespace() }?.takeIf { code[it] == '{' }
            val body = open?.let { code.substring(it, matchingClose(code, it) ?: code.length) }.orEmpty()
            val supertypes = splitTopLevel(m.groupValues[2], ',').map { it.trim().substringBefore('<').substringAfterLast('.') }.filter { it.isNotEmpty() }
            m.groupValues[1] to Contract(supertypes, FUNCTION_NAME.findAll(body).map { it.groupValues[1] }.filter(WRITE_FUNCTION::matches).toSet())
        }.toList()
    }.toMap()
    val room = preparedSources.flatMap(::classHeaders)
        .filter { h -> constructorTypes(h.parameters).any { unwrapType(it).substringBefore('<').substringAfterLast('.') in daos.types } }
        .flatMap { it.supertypes }
        .filter { it in contracts }
        .toMutableSet()
    do {
        val grew = room.addAll(room.flatMap { contracts.getValue(it).supertypes }.filter { it in contracts })
    } while (grew)
    fun writesOf(type: String): Set<String> = contracts.getValue(type).let { c -> c.writes + c.supertypes.filter { it in contracts }.flatMap(::writesOf) }
    return RepositoryWrites(room.associateWith(::writesOf))
}

private data class Contract(val supertypes: List<String>, val writes: Set<String>)

private fun repositoryWriteCalls(code: String, writes: RepositoryWrites): List<Pair<String, Int>> {
    if (writes.writesByType.isEmpty()) return emptyList()
    val body = HEADER_LINE.replace(code) { " ".repeat(it.value.length) }
    val types = writes.writesByType.keys.joinToString("|")
    val receivers = Regex("""\b(\w+)\s*:\s*(?:[\w.]+\.)?($types)\b(?!\s*[.<(])""").findAll(body)
        .associate { it.groupValues[1] to it.groupValues[2] }
    return receivers.flatMap { (name, type) ->
        Regex("""(?<![\w.])(?:this\s*\.\s*)?$name\s*(?:\?\.|\.|::)\s*(\w+)""").findAll(body)
            .filter { it.groupValues[1] in writes.writesByType.getValue(type) }
            .map { "$type.${it.groupValues[1]}()" to lineOf(code, it.range.first) }
            .toList()
    }
}

private val DAO_DECLARATION = Regex(
    """@(?:androidx\.room3\.)?Dao\b\s+(?:@[\w.]+(?:\([^)]*\))?\s+)*(?:(?:public|internal|private|abstract|open|sealed)\s+)*(?:interface|class)\s+(\w+)""",
)

internal fun daosOf(preparedSources: List<String>): DaoSet {
    val types = preparedSources.flatMap { code -> DAO_DECLARATION.findAll(code).map { it.groupValues[1] }.toList() }.toSet()
    if (types.isEmpty()) return DaoSet(emptySet(), emptySet())
    val accessor = Regex("""\bfun\s+(?:<[^>]*>\s*)?(?:[\w.]+\.)?(\w+)\s*\([^)]*\)\s*:\s*(?:[\w.]+\.)?(?:${types.joinToString("|")})\b(?!\s*[.<])""")
    val accessors = preparedSources.flatMap { code -> accessor.findAll(code).map { it.groupValues[1] }.toList() }.toSet()
    return DaoSet(types, accessors)
}

internal fun ratchet(violations: List<Violation>, allowed: List<Allowed>): Pair<List<String>, List<String>> {
    val found = violations.groupBy { it.file to it.ref }
    val listed = allowed.associateBy { it.file to it.ref }
    val unlisted = found.mapNotNull { (key, hits) ->
        val extra = hits.filter { it.rule !in listed[key]?.rules.orEmpty() }
        if (extra.isEmpty()) null
        else "${key.first}:${extra.minOf { it.line }} → ${key.second} (${extra.map { it.rule }.distinct().sorted().joinToString(", ")})"
    }
    val stale = allowed.mapNotNull { entry ->
        val gone = entry.rules - found[entry.file to entry.ref].orEmpty().map { it.rule }.toSet()
        if (gone.isEmpty()) null else "${entry.file} → ${entry.ref} (${gone.sorted().joinToString(", ")}; removedBy=${entry.removedBy})"
    }
    return unlisted to stale
}

internal fun prepare(text: String): String = blankStrings(kotlinWithoutComments(text))

internal fun violationsIn(
    path: String,
    text: String,
    declared: Map<String, Set<String>>,
    daos: DaoSet,
    bases: Set<String>,
    writes: RepositoryWrites = RepositoryWrites.NONE,
): List<Violation> {
    val code = prepare(text)
    val layer = path.substringAfter("/ee/nano/", "").substringBefore('/')
    val viewModels = viewModelClasses(code, bases)
    val refs = references(code, declared, daos)
    val violations = mutableListOf<Violation>()

    if (layer == "ui" || viewModels.isNotEmpty()) {
        refs.filter { isForbiddenInUi(it.ref) }.forEach { violations += Violation(path, it.ref, "L1", it.line) }
    }
    if (layer == "ui") {
        repositoryWriteCalls(code, writes).forEach { (ref, line) -> violations += Violation(path, ref, "L6", line) }
    }
    if (layer == "domain") {
        refs.filter { isForbiddenInDomain(it.ref) }.forEach { violations += Violation(path, it.ref, "L3", it.line) }
    }
    if ((layer == "ui" || layer == "app") && isComposeFile(code)) {
        refs.filter { isForbiddenInCompose(it.ref) }.forEach { violations += Violation(path, it.ref, "L5", it.line) }
        val body = HEADER_LINE.replace(code) { " ".repeat(it.value.length) }
        PREFERENCES_CALL.findAll(body).forEach { violations += Violation(path, it.groupValues[1], "L5", lineOf(code, it.range.first)) }
        DI_QUALIFIED.findAll(body).forEach { m ->
            val ref = normalise(m.groupValues[1])
            if (isForbiddenInCompose(ref)) violations += Violation(path, ref, "L5", lineOf(code, m.range.first))
        }
    }
    if (layer != "data" && layer != "di") {
        refs.filter {
            classSegment(it.ref) in daos.types || (it.ref.endsWith("()") && it.ref.removeSuffix("()") in daos.accessors)
        }.forEach { violations += Violation(path, it.ref, "L4", it.line) }
    }
    val imports = explicitImports(code)
    val packageName = packageOf(code)
    val wildcards = wildcardPackages(code)
    viewModels.forEach { vm ->
        constructorTypes(vm.parameters).forEach { type ->
            val resolved = resolveType(type, imports, packageName, wildcards, declared)
            if (!isAllowedViewModelDependency(resolved)) violations += Violation(path, resolved, "L2", lineOf(code, code.indexOf(vm.name)))
        }
    }
    return violations.distinctBy { Triple(it.file, it.ref, it.rule) }
}

private data class Ref(val ref: String, val line: Int)

private val IMPORT = Regex("""^[ \t]*import[ \t]+([\w.]+?)(\.\*)?([ \t]+as[ \t]+(\w+))?[ \t]*;?[ \t]*$""", RegexOption.MULTILINE)
private val PACKAGE = Regex("""^[ \t]*package[ \t]+([\w.]+)""", RegexOption.MULTILINE)
private val HEADER_LINE = Regex("""^[ \t]*(package|import)\b.*$""", RegexOption.MULTILINE)
private val QUALIFIED = Regex("""(?<![\w.])((?:ee\.nano|com\.google\.firebase|dev\.gitlive\.firebase|androidx|android)(?:\.\w+)+)""")
private val SIMPLE_NAME = Regex("""(?<![\w.])([A-Z]\w*)\b""")
private val TOP_LEVEL_TYPE = Regex(
    """^(?:(?:public|internal|private|data|sealed|abstract|open|enum|annotation|value|fun|inline)\s+)*(?:class|interface|object|typealias)\s+(\w+)""",
    RegexOption.MULTILINE,
)

private fun references(code: String, declared: Map<String, Set<String>>, daos: DaoSet): List<Ref> {
    val refs = mutableListOf<Ref>()
    IMPORT.findAll(code).forEach { m ->
        val name = m.groupValues[1]
        val ref = if (m.groupValues[2].isNotEmpty()) "$name.*" else normalise(name)
        refs += Ref(ref, lineOf(code, m.range.first + m.value.indexOf("import")))
    }
    val body = HEADER_LINE.replace(code) { " ".repeat(it.value.length) }
    QUALIFIED.findAll(body).forEach { refs += Ref(normalise(it.groupValues[1]), lineOf(code, it.range.first)) }
    if (daos.accessors.isNotEmpty()) {
        Regex("""\b(${daos.accessors.joinToString("|")})\s*\(""").findAll(body)
            .forEach { refs += Ref(it.groupValues[1] + "()", lineOf(code, it.range.first)) }
    }

    val explicit = explicitImports(code)
    val own = packageOf(code)
    val wildcards = wildcardPackages(code)
    SIMPLE_NAME.findAll(body).forEach { m ->
        val name = m.groupValues[1]
        if ((name == "SyncService" || name.endsWith("Impl") || name in daos.types) && name !in explicit) {
            val pkg = (listOfNotNull(own) + wildcards).firstOrNull { name in declared[it].orEmpty() }
            if (pkg != null) refs += Ref("$pkg.$name", lineOf(code, m.range.first))
        }
    }
    return refs.groupBy { it.ref }.map { (ref, found) -> Ref(ref, found.minOf { it.line }) }
}

private fun normalise(name: String): String {
    val segments = name.split('.')
    val type = segments.indexOfFirst { it.first().isUpperCase() }
    return if (type < 0) name else segments.take(type + 1).joinToString(".")
}

private fun classSegment(ref: String): String = ref.substringAfterLast('.')

private fun isComposeFile(code: String): Boolean {
    val aliases = Regex("""^[ \t]*import[ \t]+androidx\.compose\.runtime\.Composable[ \t]+as[ \t]+(\w+)""", RegexOption.MULTILINE)
        .findAll(code).map { it.groupValues[1] }.toList()
    val names = (listOf("Composable", "androidx\\.compose\\.runtime\\.Composable") + aliases).joinToString("|")
    return Regex("""@(?:$names)\b|\bsetContent\s*(?:\([^)]*\)\s*)?\{""").containsMatchIn(code)
}

private val PREFERENCES_CALL = Regex("""\b(getSharedPreferences|getDefaultSharedPreferences|PreferenceManager)\b""")

private val DI_QUALIFIED = Regex("""(?<![\w.])((?:ee\.nano\.di|dev\.zacsweers\.metrox?)(?:\.\w+)+)""")

private val DI_VIEW_MODEL_ACCESSORS = setOf(
    "dev.zacsweers.metrox.viewmodel.metroViewModel",
    "dev.zacsweers.metrox.viewmodel.assistedMetroViewModel",
    "ee.nano.di.metro.appViewModelFactory",
)

private fun isForbiddenInCompose(ref: String): Boolean =
    ref.startsWith("ee.nano.domain.repository.") ||
        ref.startsWith("ee.nano.domain.sync.") ||
        ref.startsWith("ee.nano.data.") ||
        ((ref.startsWith("ee.nano.di.") || ref.startsWith("dev.zacsweers.metro")) && ref !in DI_VIEW_MODEL_ACCESSORS)

private fun isForbiddenInUi(ref: String): Boolean =
    ref.startsWith("ee.nano.data.") ||
        ref.startsWith("com.google.firebase") ||
        ref.startsWith("dev.gitlive.firebase") ||
        ref == "ee.nano.sync.SyncService" ||
        ref == "android.app.Application" || ref == "android.app.*" ||
        (!ref.endsWith("()") && classSegment(ref).endsWith("Impl"))

private val DOMAIN_MAY_REFERENCE =
    listOf("ee.nano.domain.", "ee.nano.util.", "androidx.room3.", "kotlin.", "kotlinx.", "java.", "org.kotlincrypto.hash.", "org.kotlincrypto.random.")

private fun isForbiddenInDomain(ref: String): Boolean = DOMAIN_MAY_REFERENCE.none { ref.startsWith(it) }

private val PRIMITIVES = setOf("Int", "Long", "Short", "Byte", "Double", "Float", "Boolean", "Char", "String")

private val FUNCTION_RESULTS = setOf("Unit", "Nothing")

private val KOTLIN_CONTAINERS = setOf("List", "Set", "Map", "Collection", "Iterable", "Sequence", "Pair", "Triple")

private fun isAllowedViewModelDependency(type: String): Boolean =
    type.isEmpty() || type.startsWith("ee.nano.domain.") || type == "ee.nano.util.IClock" ||
        type == "androidx.lifecycle.SavedStateHandle" || type in PRIMITIVES

private fun packageOf(code: String): String? = PACKAGE.find(code)?.groupValues?.get(1)

private fun explicitImports(code: String): Map<String, String> =
    IMPORT.findAll(code).filter { it.groupValues[2].isEmpty() }.associate { m ->
        val type = normalise(m.groupValues[1])
        (m.groupValues[4].ifEmpty { classSegment(type) }) to type
    }

private fun wildcardPackages(code: String): List<String> =
    IMPORT.findAll(code).filter { it.groupValues[2].isNotEmpty() }.map { it.groupValues[1] }.toList()

internal fun declaredTypes(preparedSources: List<String>): Map<String, Set<String>> =
    preparedSources.mapNotNull { code -> packageOf(code)?.let { it to TOP_LEVEL_TYPE.findAll(code).map { m -> m.groupValues[1] }.toSet() } }
        .groupBy({ it.first }, { it.second })
        .mapValues { (_, sets) -> sets.flatten().toSet() }

private fun resolveType(
    rawType: String,
    imports: Map<String, String>,
    packageName: String?,
    wildcards: List<String>,
    declared: Map<String, Set<String>>,
): String {
    val type = unwrapType(rawType)
    val arrow = indexOfTopLevel(type, "->")
    if (arrow != null) {
        val (inputs, result) = functionTypeParts(type, arrow)
        val resolved = inputs.map { resolveType(it, imports, packageName, wildcards, declared) } +
            (if (result in FUNCTION_RESULTS) "" else resolveType(result, imports, packageName, wildcards, declared))
        return resolved.firstOrNull { !isAllowedViewModelDependency(it) } ?: ""
    }
    val base = type.substringBefore('<').trim()
    if (base in PRIMITIVES) return base
    if (base in KOTLIN_CONTAINERS) {
        val arguments = splitTopLevel(type.substring(type.indexOf('<') + 1, type.lastIndexOf('>').coerceAtLeast(type.indexOf('<') + 1)), ',')
        return arguments.map { unwrapType(it) }.filter { it.isNotEmpty() && it != "*" }
            .map { resolveType(it, imports, packageName, wildcards, declared) }
            .firstOrNull { !isAllowedViewModelDependency(it) } ?: ""
    }
    if ('.' in base) return normalise(base)
    imports[base]?.let { return it }
    packageName?.takeIf { base in declared[it].orEmpty() }?.let { return "$it.$base" }
    wildcards.firstOrNull { base in declared[it].orEmpty() }?.let { return "$it.$base" }
    return base
}

internal val VIEW_MODEL_ROOTS = setOf("ViewModel", "AndroidViewModel")

private data class ClassHeader(val name: String, val parameters: String, val superCalls: List<String>, val supertypes: List<String>)

private val NEXT_DECLARATION = Regex(
    """\n[ \t]*(?:@|(?:(?:public|internal|private|protected|abstract|open|data|sealed|enum|inline|value|annotation)\s+)*(?:class|interface|object|fun|val|var|typealias)\b)""",
)

private val CLASS_KEYWORD = Regex("""\bclass\s+(\w+)""")
private val CONSTRUCTOR_PREFIX = Regex("""(\s*(@[\w.:]+(\s*\([^)]*\))?|(private|internal|public|protected|constructor)\b))*\s*""")

private fun classHeaders(code: String): List<ClassHeader> = CLASS_KEYWORD.findAll(code).mapNotNull { m ->
    var i = m.range.last + 1
    while (i < code.length && code[i].isWhitespace()) i++
    if (code.getOrNull(i) == '<') i = (matchingAngle(code, i) ?: return@mapNotNull null) + 1
    i = CONSTRUCTOR_PREFIX.matchAt(code, i)?.let { it.range.last + 1 } ?: i
    val parameters = if (code.getOrNull(i) == '(') {
        val close = matchingClose(code, i) ?: return@mapNotNull null
        code.substring(i + 1, close).also { i = close + 1 }
    } else {
        ""
    }
    val supertypes = code.substring(i).substringBefore('{').substringBefore("\n\n")
        .let { text -> NEXT_DECLARATION.find(text)?.let { text.substring(0, it.range.first) } ?: text }
        .trimStart()
    val supertypeNames = if (!supertypes.startsWith(":")) emptyList() else splitTopLevel(supertypes.substring(1), ',').map { entry ->
        entry.trim().takeWhile { it.isLetterOrDigit() || it == '_' || it == '.' }.substringAfterLast('.')
    }.filter { it.isNotEmpty() }
    val superCalls = if (!supertypes.startsWith(":")) emptyList() else splitTopLevel(supertypes.substring(1), ',').mapNotNull { entry ->
        val name = entry.trim().takeWhile { it.isLetterOrDigit() || it == '_' || it == '.' }.substringAfterLast('.')
        val afterName = entry.trim().substring(entry.trim().takeWhile { it.isLetterOrDigit() || it == '_' || it == '.' }.length).trimStart()
        val call = afterName.startsWith("(") || (
            afterName.startsWith("<") && matchingAngle(afterName, 0)?.let {
                afterName.substring(it + 1).trimStart().startsWith("(")
            } == true
            )
        name.takeIf { call && it.isNotEmpty() }
    }
    ClassHeader(m.groupValues[1], parameters, superCalls, supertypeNames)
}.toList()

internal fun viewModelBases(preparedSources: List<String>): Set<String> {
    val headers = preparedSources.flatMap(::classHeaders)
    val bases = VIEW_MODEL_ROOTS.toMutableSet()
    do {
        val grew = bases.addAll(headers.filter { h -> h.superCalls.any { it in bases } }.map { it.name })
    } while (grew)
    return bases
}

internal fun viewModelClasses(code: String, bases: Set<String> = VIEW_MODEL_ROOTS): List<ViewModelClass> =
    classHeaders(code).filter { h -> h.superCalls.any { it in bases } }.map { ViewModelClass(it.name, it.parameters) }

private fun matchingAngle(code: String, open: Int): Int? {
    var depth = 0
    for (i in open until code.length) {
        when {
            code[i] == '<' -> depth++
            code[i] == '>' && code.getOrNull(i - 1) != '-' -> {
                depth--
                if (depth == 0) return i
            }
            code[i] == '{' || code[i] == ';' -> return null
        }
    }
    return null
}

private fun functionTypeParts(type: String, arrow: Int): Pair<List<String>, String> {
    val left = type.substring(0, arrow).trim().removePrefix("suspend").trim()
    val result = unwrapType(type.substring(arrow + 2))
    val open = if (left.endsWith(")")) matchingOpen(left, left.lastIndex) else null
    if (open == null) return listOf(unwrapType(left)).filter { it.isNotEmpty() } to result
    val receiver = unwrapType(left.substring(0, open).trim().removeSuffix("."))
    val parameters = splitTopLevel(left.substring(open + 1, left.lastIndex), ',').map { parameter ->
        unwrapType(indexOfTopLevel(parameter, ":")?.let { parameter.substring(it + 1) } ?: parameter)
    }
    return (listOf(receiver) + parameters).filter { it.isNotEmpty() } to result
}

private val TYPE_ANNOTATIONS = Regex("""^(\s*@[\w.:]+(\([^)]*\))?)+\s*""")

private fun unwrapType(type: String): String {
    var t = type
    while (true) {
        val next = t.replace(TYPE_ANNOTATIONS, "").trim().removePrefix("suspend ").trim().removeSuffix("?").trim()
            .let { if (it.startsWith("(") && matchingClose(it, 0) == it.lastIndex) it.substring(1, it.lastIndex) else it }
        if (next == t) return t
        t = next
    }
}

private fun matchingOpen(code: String, close: Int): Int? {
    var depth = 0
    for (i in close downTo 0) {
        when (code[i]) {
            ')', ']', '}' -> depth++
            '(', '[', '{' -> {
                depth--
                if (depth == 0) return i
            }
        }
    }
    return null
}

private fun matchingClose(code: String, open: Int): Int? {
    var depth = 0
    for (i in open until code.length) {
        when (code[i]) {
            '(', '[', '{' -> depth++
            ')', ']', '}' -> {
                depth--
                if (depth == 0) return i
            }
        }
    }
    return null
}

private val PARAMETER_PREFIX = Regex("""^(\s*(@\w+(\([^)]*\))?|private|internal|protected|public|override|val|var|vararg)\s+)*""")

private fun constructorTypes(parameters: String): List<String> =
    splitTopLevel(parameters, ',').map { it.trim() }.filter { it.isNotEmpty() }.mapNotNull { parameter ->
        val declaration = parameter.replace(PARAMETER_PREFIX, "")
        val colon = indexOfTopLevel(declaration, ":") ?: return@mapNotNull null
        val afterColon = declaration.substring(colon + 1)
        var type = afterColon.substring(0, indexOfTopLevel(afterColon, "=") ?: afterColon.length).trim().removeSuffix("?").trim()
        if (type.startsWith("(") && matchingClose(type, 0) == type.lastIndex) type = type.substring(1, type.lastIndex).trim()
        type
    }

private fun splitTopLevel(text: String, separator: Char): List<String> {
    val parts = mutableListOf<String>()
    var depth = 0
    var start = 0
    text.forEachIndexed { i, c ->
        when {
            c in "([{<" -> depth++
            c in ")]}" || (c == '>' && text.getOrNull(i - 1) != '-') -> depth--
            c == separator && depth == 0 -> {
                parts += text.substring(start, i)
                start = i + 1
            }
        }
    }
    parts += text.substring(start)
    return parts
}

private fun indexOfTopLevel(text: String, token: String): Int? {
    var depth = 0
    text.forEachIndexed { i, c ->
        when {
            depth == 0 && text.startsWith(token, i) && !(token == "=" && text.getOrNull(i + 1) == '>') -> return i
            c in "([{<" -> depth++
            c in ")]}" || (c == '>' && text.getOrNull(i - 1) != '-') -> depth--
        }
    }
    return null
}

private fun lineOf(code: String, offset: Int): Int = code.substring(0, offset.coerceIn(0, code.length)).count { it == '\n' } + 1

private fun blankStrings(code: String): String {
    val out = StringBuilder(code)
    var i = 0
    fun blank(from: Int, to: Int) { for (j in from until to) if (out[j] != '\n') out[j] = ' ' }
    while (i < code.length) {
        when {
            code.startsWith("\"\"\"", i) -> {
                val end = code.indexOf("\"\"\"", i + 3).let { if (it < 0) code.length else it }
                blank(i + 3, end)
                i = minOf(end + 3, code.length)
            }
            code[i] == '"' || code[i] == '\'' -> {
                val quote = code[i]
                var j = i + 1
                while (j < code.length && code[j] != quote && code[j] != '\n') j += if (code[j] == '\\') 2 else 1
                blank(i + 1, minOf(j, code.length))
                i = j + 1
            }
            else -> i++
        }
    }
    return out.toString()
}
