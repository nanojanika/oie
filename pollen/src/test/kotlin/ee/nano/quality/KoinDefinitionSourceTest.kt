package ee.nano.quality

import ee.nano.data.repository.PollenForecastRepository
import ee.nano.sync.OutboxFlusher
import ee.nano.testsupport.kotlinWithoutCommentsAndLiterals
import ee.nano.testsupport.repoFile
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File
import java.lang.reflect.Modifier

class KoinDefinitionSourceTest {

    private val diDir = repoFile("pollen/src/main/kotlin/ee/nano/di")

    private val diSources: List<File> = diDir.walkTopDown().filter { it.isFile && it.extension == "kt" }.sortedBy { it.path }.toList()

    @Test
    fun `no koin module passes get positionally next to another argument`() {
        val known = File(diDir, "ViewModelModule.kt")
        assertTrue("The scan of $diDir missed $known", known in diSources)

        val offenders = diSources.flatMap { file ->
            val lines = file.readLines()
            positionalGets(file.readText()).map { "${file.relativeTo(diDir).path}:$it: ${lines[it - 1].trim()}" }
        }

        assertTrue(
            "Use singleOf/factoryOf/viewModelOf(::X), or pass each get() by name:\n${offenders.joinToString("\n")}",
            offenders.isEmpty()
        )
    }

    @Test
    fun `the scan finds positional gets in multi-argument calls only`() {
        val source = """
            single { A(get(), get()) }
            single { B(get(), name = get()) }
            single { C(name = get(), get()) }
            single { D(get(IO_DISPATCHER), x) }
            single { E(get()) }
            single { F(name = get(), other = get(IO_DISPATCHER)) }
            single { applicationScope(get(IO_DISPATCHER)) }
            single { G(drains = listOf(get<H>(), get<I>())) }
            // single { J(get(), get()) }
            single { K("get(), get()") }
            single { L(
                get(),
                other = get()
            ) }
            singleOf(::M) { bind<N>() }
            single { O(get(named("p")), get()) }
            single { P(get() as Q, r) }
            single { S(koin.get(), t) }
            single { U(getOrNull(), v) }
            single { W(get().x, y = z) }
            single { AA(bb = koin.get()) }
            single { CC(get()) { dd } }
        """.trimIndent()

        assertEquals(listOf(1, 1, 2, 3, 4, 12, 16, 16, 17, 18, 19, 20), positionalGets(source))
    }

    @Test
    fun `every constructor reference names a class with one constructor and no defaulted parameter`() {
        val targets = diSources.flatMap { constructorReferences(it.readText()) }
        assertTrue("The scan found no constructor references in $diDir: $targets", "AnalysisDataViewModel" in targets.map { it.simpleName })

        val offenders = targets.mapNotNull { target -> referenceProblem(target)?.let { "${target.name}: $it" } }

        assertTrue(
            "Define these with a lambda that passes its arguments by name:\n${offenders.joinToString("\n")}",
            offenders.isEmpty()
        )
    }

    @Test
    fun `the constructor check flags defaulted parameters and second constructors`() {
        assertEquals("a defaulted parameter", referenceProblem(DefaultedParameter::class.java))
        assertEquals("a defaulted parameter", referenceProblem(PollenForecastRepository::class.java))
        assertEquals("2 public constructors", referenceProblem(TwoConstructors::class.java))
        assertEquals(null, referenceProblem(OutboxFlusher::class.java))
    }

    private fun positionalGets(text: String): List<Int> {
        val code = kotlinWithoutCommentsAndLiterals(text)
        return Regex("""\b(?:get|getOrNull)\(""").findAll(code).mapNotNull { match ->
            var argumentStart = match.range.first
            while (argumentStart > 0 && code[argumentStart - 1] == '.') {
                argumentStart--
                while (argumentStart > 0 && (code[argumentStart - 1].isLetterOrDigit() || code[argumentStart - 1] == '_')) argumentStart--
            }
            val before = code.substring(0, argumentStart).trimEnd().lastOrNull()
            val positionalWithOthers = before == ',' || (before == '(' && argumentEnd(code, match.range.last) == ',')
            if (positionalWithOthers) lineOf(code, match.range.first) else null
        }.toList()
    }

    private fun argumentEnd(code: String, open: Int): Char {
        var depth = 0
        for (i in open until code.length) {
            when (val c = code[i]) {
                '(', '[', '{' -> depth++
                ')', ']', '}' -> if (depth == 0) return c else depth--
                ',' -> if (depth == 0) return c
            }
        }
        error("Unbalanced brackets after offset $open")
    }

    private fun constructorReferences(text: String): List<Class<*>> {
        val code = kotlinWithoutCommentsAndLiterals(text)
        val imports = Regex("""(?m)^import\s+([\w.]+)\s*$""").findAll(text).associate { it.groupValues[1].substringAfterLast('.') to it.groupValues[1] }
        return Regex("""\b(?:singleOf|factoryOf|viewModelOf)\(\s*::(\w+)\s*\)""").findAll(code).map { match ->
            val name = match.groupValues[1]
            Class.forName(imports[name] ?: "ee.nano.di.$name")
        }.toList()
    }

    private fun referenceProblem(type: Class<*>): String? {
        val constructors = type.declaredConstructors
        val public = constructors.filter { Modifier.isPublic(it.modifiers) && !it.isSynthetic }
        return when {
            constructors.any { it.parameterTypes.lastOrNull()?.name == "kotlin.jvm.internal.DefaultConstructorMarker" } -> "a defaulted parameter"
            public.size != 1 -> "${public.size} public constructors"
            else -> null
        }
    }

    private fun lineOf(code: String, offset: Int): Int = code.substring(0, offset).count { it == '\n' } + 1

    class DefaultedParameter(val id: Int, val name: String = "")

    class TwoConstructors(val name: String) {
        constructor(number: Int) : this(number.toString())
    }
}
