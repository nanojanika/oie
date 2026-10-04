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
            if (unlisted.isNotEmpty()) append("layering violations with no allowlist entry; fix them, never add an entry to pass:\n", unlisted.joinToString("\n"), "\n")
            if (stale.isNotEmpty()) append("allowlist entries whose violation is gone; delete them in the change that removed them:\n", stale.joinToString("\n"))
        }
        assertEquals(report, "", report)
    }

    @Test
    fun `the allowlist is well formed`() {
        val duplicates = layeringAllowlist.groupBy { it.file to it.ref }.filterValues { it.size > 1 }.keys
        assertEquals("more than one allowlist entry for the same file and ref", emptySet<Pair<String, String>>(), duplicates)

        val badRules = layeringAllowlist.filter { it.rules.isEmpty() || !RULES.containsAll(it.rules) }
        assertEquals("rules must be a non-empty subset of $RULES", emptyList<Allowed>(), badRules)

        val notKept = layeringAllowlist.filterNot { it.removedBy == "kept" }
        assertEquals(
            "Every entry must be a deliberate \"kept\" exception; fix the violation instead of adding one:\n" +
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

        val viewModels = sources.flatMap { viewModelClasses(prepare(it.text)).map { vm -> vm.name } }
        assertTrue("found only $viewModels", viewModels.size >= 8)
        assertTrue("SyncViewModel, the one view model outside ui/, was not detected: $viewModels", "SyncViewModel" in viewModels)
        assertTrue("CalendarViewModel was not detected: $viewModels", "CalendarViewModel" in viewModels)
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
            "L1" to "ee.nano.sync.SyncService", "L2" to "ee.nano.sync.SyncService",
            declared = mapOf("ee.nano.sync" to setOf("SyncService")),
        )
        assertRefs("$MAIN/sync/S.kt", "package ee.nano.sync\n\nclass Helper(val s: SyncService)", declared = mapOf("ee.nano.sync" to setOf("SyncService")))
        assertRefs(UI, "import ee.nano.sync.SyncViewModel\nimport ee.nano.notification.NotificationChannels\nval t = ee.nano.sync.DIALOG_MESSAGE_TYPES")
    }

    @Test
    fun `L2 resolves constructor parameter types in every form`() {
        val vm = "class V(private val dao: DiaryDao) : ViewModel()"
        assertRefs(UI, "import ee.nano.data.local.DiaryDao\n$vm", "L1" to "ee.nano.data.local.DiaryDao", "L2" to "ee.nano.data.local.DiaryDao", "L4" to "ee.nano.data.local.DiaryDao")
        assertRefs(
            UI, "import ee.nano.data.local.*\n$vm",
            "L1" to "ee.nano.data.local.*", "L1" to "ee.nano.data.local.DiaryDao", "L2" to "ee.nano.data.local.DiaryDao", "L4" to "ee.nano.data.local.DiaryDao",
            declared = mapOf("ee.nano.data.local" to setOf("DiaryDao")),
        )
        assertRefs(
            UI, "class V(\n    val dao: ee.nano.data.local.DiaryDao,\n) : ViewModel()",
            "L1" to "ee.nano.data.local.DiaryDao", "L2" to "ee.nano.data.local.DiaryDao", "L4" to "ee.nano.data.local.DiaryDao",
        )
        assertRefs(UI, "class V(val thing: Unknown) : ViewModel()", "L2" to "Unknown")
    }

    @Test
    fun `L2 allows domain types, IClock, function types, primitives and strings`() {
        assertRefs(
            UI,
            """
            package ee.nano.ui.x

            import ee.nano.domain.repository.IOieRepository
            import ee.nano.util.IClock

            class V(
                private val repo: IOieRepository,
                @Suppress("x") private val clock: IClock,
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
        assertRefs(DOMAIN, "import retrofit2.http.GET", "L3" to "retrofit2.http.GET")
        assertRefs(DOMAIN, "import androidx.room.Entity\nimport ee.nano.util.AppLanguage\nimport ee.nano.domain.model.Symptom")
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
            NOTIFICATION, "import ee.nano.data.local.*\nval d: SymptomDao? = null",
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

    private fun assertRefs(path: String, code: String, vararg expected: Pair<String, String>, declared: Map<String, Set<String>> = emptyMap()) {
        val actual = violationsIn(path, code, declared).map { it.rule to it.ref }.toSet()
        assertEquals("violations in sample at $path:\n$code", expected.toSet(), actual)
    }

    private companion object {
        const val MAIN = "oie/src/main/kotlin/ee/nano"
        const val UI = "$MAIN/ui/x/S.kt"
        const val DOMAIN = "$MAIN/domain/x/S.kt"
        const val NOTIFICATION = "$MAIN/notification/S.kt"
        val RULES = setOf("L1", "L2", "L3", "L4")

        fun mainSources(): List<Source> {
            val root = repoFile("oie/src/main/kotlin")
            return root.walkTopDown().filter { it.isFile && it.extension == "kt" }
                .map { Source("oie/src/main/kotlin/" + it.relativeTo(root).invariantSeparatorsPath, it.readText()) }
                .sortedBy { it.path }
                .toList()
        }
    }
}

internal data class Source(val path: String, val text: String)

internal data class Violation(val file: String, val ref: String, val rule: String, val line: Int)

internal data class ViewModelClass(val name: String, val parameters: String)

private val DAOS = setOf("DiaryDao", "SymptomDao", "MedicationDao")

internal fun scan(sources: List<Source>): List<Violation> {
    val declared = sources.map { prepare(it.text) }.let(::declaredTypes)
    return sources.flatMap { violationsIn(it.path, it.text, declared) }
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

internal fun violationsIn(path: String, text: String, declared: Map<String, Set<String>>): List<Violation> {
    val code = prepare(text)
    val layer = path.substringAfter("/ee/nano/", "").substringBefore('/')
    val viewModels = viewModelClasses(code)
    val refs = references(code, declared)
    val violations = mutableListOf<Violation>()

    if (layer == "ui" || viewModels.isNotEmpty()) {
        refs.filter { isForbiddenInUi(it.ref) }.forEach { violations += Violation(path, it.ref, "L1", it.line) }
    }
    if (layer == "domain") {
        refs.filter { isForbiddenInDomain(it.ref) }.forEach { violations += Violation(path, it.ref, "L3", it.line) }
    }
    if (layer != "data" && layer != "di") {
        refs.filter { classSegment(it.ref) in DAOS || it.ref.endsWith("Dao()") }.forEach { violations += Violation(path, it.ref, "L4", it.line) }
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
private val QUALIFIED = Regex("""(?<![\w.])((?:ee\.nano|com\.google\.firebase|androidx|android)(?:\.\w+)+)""")
private val SIMPLE_NAME = Regex("""(?<![\w.])([A-Z]\w*)\b""")
private val DAO_ACCESSOR = Regex("""\b(diaryDao|symptomDao|medicationDao)\s*\(""")
private val TOP_LEVEL_TYPE = Regex(
    """^(?:(?:public|internal|private|data|sealed|abstract|open|enum|annotation|value|fun|inline)\s+)*(?:class|interface|object|typealias)\s+(\w+)""",
    RegexOption.MULTILINE,
)

private fun references(code: String, declared: Map<String, Set<String>>): List<Ref> {
    val refs = mutableListOf<Ref>()
    IMPORT.findAll(code).forEach { m ->
        val name = m.groupValues[1]
        val ref = if (m.groupValues[2].isNotEmpty()) "$name.*" else normalise(name)
        refs += Ref(ref, lineOf(code, m.range.first + m.value.indexOf("import")))
    }
    val body = HEADER_LINE.replace(code) { " ".repeat(it.value.length) }
    QUALIFIED.findAll(body).forEach { refs += Ref(normalise(it.groupValues[1]), lineOf(code, it.range.first)) }
    DAO_ACCESSOR.findAll(body).forEach { refs += Ref(it.groupValues[1] + "()", lineOf(code, it.range.first)) }

    val explicit = explicitImports(code)
    val own = packageOf(code)
    val wildcards = wildcardPackages(code)
    SIMPLE_NAME.findAll(body).forEach { m ->
        val name = m.groupValues[1]
        if ((name == "SyncService" || name.endsWith("Impl") || name in DAOS) && name !in explicit) {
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

private fun isForbiddenInUi(ref: String): Boolean =
    ref.startsWith("ee.nano.data.") ||
        ref.startsWith("com.google.firebase") ||
        ref == "ee.nano.sync.SyncService" ||
        ref == "android.app.Application" || ref == "android.app.*" ||
        (!ref.endsWith("()") && classSegment(ref).endsWith("Impl"))

private val DOMAIN_MAY_REFERENCE = listOf("ee.nano.domain.", "ee.nano.util.", "androidx.room.", "kotlin.", "kotlinx.", "java.")

private fun isForbiddenInDomain(ref: String): Boolean = DOMAIN_MAY_REFERENCE.none { ref.startsWith(it) }

private val PRIMITIVES = setOf("Int", "Long", "Short", "Byte", "Double", "Float", "Boolean", "Char", "String")

private val KOTLIN_CONTAINERS = setOf("List", "Set", "Map", "Collection", "Iterable", "Sequence", "Pair", "Triple")

private fun isAllowedViewModelDependency(type: String): Boolean =
    type.isEmpty() || type.startsWith("ee.nano.domain.") || type == "ee.nano.util.IClock" || type in PRIMITIVES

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
    type: String,
    imports: Map<String, String>,
    packageName: String?,
    wildcards: List<String>,
    declared: Map<String, Set<String>>,
): String {
    if (hasTopLevel(type, "->")) return ""
    val base = type.substringBefore('<').trim()
    if (base in PRIMITIVES) return base
    if (base in KOTLIN_CONTAINERS) {
        val arguments = splitTopLevel(type.substring(type.indexOf('<') + 1, type.lastIndexOf('>').coerceAtLeast(type.indexOf('<') + 1)), ',')
        return arguments.map { it.trim().removeSuffix("?") }.filter { it.isNotEmpty() && it != "*" }
            .map { resolveType(it, imports, packageName, wildcards, declared) }
            .firstOrNull { !isAllowedViewModelDependency(it) } ?: ""
    }
    if ('.' in base) return normalise(base)
    imports[base]?.let { return it }
    packageName?.takeIf { base in declared[it].orEmpty() }?.let { return "$it.$base" }
    wildcards.firstOrNull { base in declared[it].orEmpty() }?.let { return "$it.$base" }
    return base
}

internal fun viewModelClasses(code: String): List<ViewModelClass> =
    Regex("""\bclass\s+(\w+)(\s*<[^>]*>)?\s*((private|internal|public|protected)\s+)?(constructor\s*)?""").findAll(code).mapNotNull { m ->
        val afterHeader = m.range.last + 1
        val (parameters, rest) = if (code.getOrNull(afterHeader) == '(') {
            val close = matchingClose(code, afterHeader) ?: return@mapNotNull null
            code.substring(afterHeader + 1, close) to code.substring(close + 1)
        } else {
            "" to code.substring(afterHeader)
        }
        val supertypes = rest.substringBefore('{').substringBefore("\n\n")
        if (Regex("""^\s*:[^{]*?\b(Android)?ViewModel\s*\(""").containsMatchIn(supertypes)) ViewModelClass(m.groupValues[1], parameters) else null
    }.toList()

private fun matchingClose(code: String, open: Int): Int? {
    var depth = 0
    for (i in open until code.length) {
        when (code[i]) {
            '(', '[', '{' -> depth++
            ')', ']', '}' -> { depth--; if (depth == 0) return i }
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
            c == separator && depth == 0 -> { parts += text.substring(start, i); start = i + 1 }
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

private fun hasTopLevel(text: String, token: String): Boolean = indexOfTopLevel(text, token) != null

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
