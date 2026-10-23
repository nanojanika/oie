package ee.nano.quality

import ee.nano.testsupport.kotlinWithoutCommentsAndLiterals
import ee.nano.testsupport.repoFile
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class TouchTargetSourceTest {

    private val root = repoFile("oie/src/main/kotlin")

    private val sources: List<Pair<String, String>> by lazy {
        root.walkTopDown()
            .filter { it.isFile && it.extension == "kt" }
            .map { it.relativeTo(root).path to it.readText() }
            .toList()
    }

    @Test
    fun `no button is sized below 48 dp`() {
        val offenders = sources.flatMap { (path, text) -> smallButtons(text).map { "$path:$it" } }
        assertTrue("Buttons sized below 48 dp (size the Icon inside instead): $offenders", offenders.isEmpty())
    }

    @Test
    fun `every lazy items call has a key`() {
        val offenders = sources.flatMap { (path, text) -> keylessItems(text).map { "$path:$it" } }
        assertTrue("Lazy items() without a stable key: $offenders", offenders.isEmpty())
    }

    @Test
    fun `switches and checkboxes delegate to their row`() {
        val offenders = sources.flatMap { (path, text) -> selfClickingToggles(text).map { "$path:$it" } }
        assertTrue("Switch/Checkbox with its own click or outside a toggleable row: $offenders", offenders.isEmpty())
    }

    @Test
    fun `the guard sees what it guards`() {
        val sample = """
            import androidx.compose.foundation.lazy.items
            val s = "IconButton(modifier = Modifier.size(8.dp))" + '(' + '"' + ""${'"'}raw ( " ""${'"'}
            fun ok() {
                IconButton(onClick = {}) { Icon(a, null, Modifier.size(16.dp)) }
                Button(onClick = {}, modifier = Modifier.heightIn(min = 48.dp)) { }
                LazyColumn { items(list, key = { it.id }) { }; items(list, { it.id }) { } }
                Row(Modifier.toggleable(on, role = Role.Switch) { }) { Text("x"); Switch(on, null) }
                DropdownMenuItem(text = { Row { androidx.compose.material3.Checkbox(checked = on, onCheckedChange = null) } }, onClick = {}, modifier = Modifier.checkableMenuItem(on))
                // IconButton(modifier = Modifier.size(1.dp))
            }
            fun bad() {
                IconButton(onClick = {}, modifier = Modifier.size(32.dp)) { }
                OutlinedButton(onClick = {}, modifier = Modifier.height(28.dp)) { }
                TextButton(onClick = {}, modifier = Modifier.heightIn(min = 48.dp, max = 40.dp)) { }
                LazyColumn { items(list) { val key = it } }
                Switch(checked = on, onCheckedChange = { on = it })
                Row { Checkbox(checked = on, onCheckedChange = null) }
                RadioButton(selected = on, onClick = {})
            }
        """.trimIndent()
        val badStart = sample.lines().indexOfFirst { it.startsWith("fun bad") } + 1
        assertEquals(listOf(badStart + 1, badStart + 2, badStart + 3), smallButtons(sample))
        assertEquals(listOf(badStart + 4), keylessItems(sample))
        assertEquals(listOf(badStart + 5, badStart + 6, badStart + 7), selfClickingToggles(sample))
        assertTrue(sources.size > 100)
    }

    private fun smallButtons(text: String): List<Int> {
        val code = mask(text)
        val button = Regex(
            """(?<![\w.])(?<!fun )(?:[A-Z]\w*Button|Tab|LeadingIconTab|[A-Z]\w*TabRow|NavigationBar|NavigationBarItem|""" +
                """NavigationRail|NavigationRailItem|NavigationDrawerItem|(?:Elevated)?(?:Filter|Input|Assist|Suggestion)Chip)\("""
        )
        val sizeCall = Regex("""\b(size|height|width|requiredSize|requiredHeight|requiredWidth|heightIn|widthIn|sizeIn|requiredSizeIn|defaultMinSize)\(""")
        val dp = Regex("""(\d+(\.\d+)?)\.dp\b""")
        return calls(code, button).filter { call ->
            val sized = if (call.name.endsWith("Button")) call.args
            else topLevelArgs(call.args).filter { Regex("""^modifier\s*=""").containsMatchIn(it) }.joinToString(",")
            calls(sized, sizeCall).any { size -> dp.findAll(cappingArgs(size)).any { it.groupValues[1].toFloat() < 48f } }
        }.map { it.line }
    }

    private fun cappingArgs(size: Call): String {
        val bounds = setOf("heightIn", "widthIn", "sizeIn", "requiredSizeIn")
        if (size.name == "defaultMinSize") return ""
        if (size.name !in bounds) return size.args
        val args = topLevelArgs(size.args)
        val firstMax = if (size.name == "heightIn" || size.name == "widthIn") 1 else 2
        return args.filterIndexed { i, arg ->
            val named = Regex("""^(\w+)\s*=""").find(arg)?.groupValues?.get(1)
            if (named != null) named.startsWith("max") else i >= firstMax
        }.joinToString(",")
    }

    @Test
    fun `the guard sees tabs and navigation items sized below 48 dp`() {
        val sample = """
            Tab(selected = a, onClick = {}, modifier = if (compact) Modifier.height(32.dp) else Modifier)
            NavigationBar(modifier = Modifier.height(40.dp + inset)) { }
            NavigationBarItem(selected = a, onClick = {}, icon = {}, modifier = Modifier.size(36.dp))
            Tab(selected = a, onClick = {}, modifier = Modifier.height(MIN_TOUCH_TARGET))
            NavigationBar(modifier = Modifier.height(MIN_TOUCH_TARGET + inset)) { }
            SecondaryTabRow(selectedTabIndex = 0, modifier = Modifier.height(30.dp)) { }
            FilterChip(selected = a, onClick = {}, label = {}, modifier = Modifier.height(40.dp))
            NavigationRail(modifier = Modifier.width(40.dp)) { }
            NavigationDrawerItem(label = {}, selected = a, onClick = {}, modifier = Modifier.heightIn(max = 40.dp))
            AssistChip(onClick = {}, label = {}, modifier = Modifier.heightIn(min = 40.dp))
            InputChip(selected = a, onClick = {}, label = {}, modifier = Modifier.heightIn(40.dp, 56.dp).defaultMinSize(minHeight = 32.dp))
            SpeciesLevelChip(icon = "x", name = "y", value = "1", severity = s, modifier = Modifier.height(20.dp))
            FilterChip(selected = a, onClick = {}, label = {}, leadingIcon = { Icon(i, null, Modifier.size(14.dp)) })
        """.trimIndent()
        assertEquals(listOf(1, 2, 3, 6, 7, 8, 9), smallButtons(sample))
    }

    @Test
    fun `calendar days take their click before their visual padding`() {
        val offenders = sources.filter { (path, _) -> isCalendarDayFile(path) }
            .flatMap { (path, text) -> paddedClicks(text).map { "$path:$it" } }
        assertTrue("Calendar day clicks behind a padding (click first, then pad the drawing): $offenders", offenders.isEmpty())
    }

    @Test
    fun `the calendar click guard sees what it guards`() {
        val sample = """
            Box(modifier = modifier.aspectRatio(r).clickable(onClick = c).padding(2.dp).clip(shape))
            Box(modifier.padding(horizontal = 8.dp))
            Box(Modifier.combinedClickable(onClick = c, onLongClick = l).then(if (a) Modifier.padding(1.dp) else Modifier))
            Box(modifier = modifier.aspectRatio(r).padding(2.dp).clip(shape).clickable(onClick = c))
            Box(modifier
                .padding(if (a) 1.dp else 2.dp)
                .then(if (b) Modifier else Click.combinedClickable(onClick = c, onLongClick = l)))
            Box(Modifier.padding(4.dp).selectable(selected = s, onClick = c))
        """.trimIndent()
        assertEquals(listOf(4, 7, 8), paddedClicks(sample))
        assertTrue(sources.count { (path, _) -> isCalendarDayFile(path) } >= 5)
    }

    private fun isCalendarDayFile(path: String): Boolean {
        val name = path.substringAfterLast('/')
        return "/ui/diary/" in path && ("Calendar" in name || "DayCell" in name)
    }

    private fun paddedClicks(text: String): List<Int> {
        val code = mask(text)
        return Regex("""\.(clickable|combinedClickable|selectable|toggleable)\(""").findAll(code).filter { match ->
            Regex("""\.padding\(""").containsMatchIn(chainBefore(code, match.range.first))
        }.map { match -> code.substring(0, match.range.first).count { it == '\n' } + 1 }.toList()
    }

    private fun chainBefore(code: String, at: Int): String {
        val out = StringBuilder()
        var i = at - 1
        var depth = 0
        while (i >= 0) {
            val c = code[i]
            when {
                c in ")}]" -> { if (depth == 0) out.append(c); depth++ }
                c in "({[" && depth > 0 -> { depth--; if (depth == 0) out.append(c) }
                c == '(' -> {
                    val before = code.substring(0, i).trimEnd()
                    if (!before.endsWith(".then")) break
                    i = before.length - ".then".length
                    continue
                }
                c in "{[" -> break
                depth == 0 && c in "=,;" -> break
                depth == 0 -> out.append(c)
            }
            i--
        }
        return out.reverse().toString()
    }

    private fun keylessItems(text: String): List<Int> {
        val code = mask(text)
        if ("androidx.compose.foundation.lazy" !in code) return emptyList()
        return calls(code, Regex("""(?<![\w.])items(Indexed)?\(""")).filter { call ->
            val args = topLevelArgs(call.args)
            val named = args.any { Regex("""^key\s*=""").containsMatchIn(it) }
            val positional = args.size >= 2 && !Regex("""^\w+\s*=[^=>]""").containsMatchIn(args[1])
            args.isNotEmpty() && !named && !positional
        }.map { it.line }
    }

    private fun selfClickingToggles(text: String): List<Int> {
        val code = mask(text)
        val control = Regex("""(?<![\w])(?<!fun )(Switch|Checkbox|TriStateCheckbox|RadioButton)\(""")
        val rowMarker = Regex("""\b(toggleable|triStateToggleable|selectable|checkableMenuItem|selectedMenuItem)\(""")
        return calls(code, control).filter { call ->
            val handler = if (call.name == "Switch" || call.name == "Checkbox") "onCheckedChange" else "onClick"
            val args = topLevelArgs(call.args)
            val noOwnClick = args.any { Regex("""^$handler\s*=\s*null$""").matches(it) } ||
                (args.size >= 2 && args[1] == "null")
            val inRow = enclosingCallArgs(code, call.start).any { rowMarker.containsMatchIn(it) }
            !(noOwnClick && inRow)
        }.map { it.line }
    }

    private data class Call(val name: String, val line: Int, val start: Int, val args: String)

    private fun calls(code: String, start: Regex): List<Call> = start.findAll(code).map { match ->
        val open = match.range.last
        val close = matching(code, open)
        val line = code.substring(0, match.range.first).count { it == '\n' } + 1
        check(close > 0) { "unterminated call at line $line" }
        Call(match.value.trimEnd('(').trimStart().substringAfterLast(' '), line, match.range.first, code.substring(open + 1, close).trim())
    }.toList()

    private fun matching(code: String, open: Int): Int {
        var depth = 0
        for (i in open until code.length) {
            when (code[i]) {
                '(', '{', '[' -> depth++
                ')', '}', ']' -> if (--depth == 0) return i
            }
        }
        return -1
    }

    private fun topLevelArgs(args: String): List<String> {
        val parts = mutableListOf<String>()
        var depth = 0
        var from = 0
        args.forEachIndexed { i, c ->
            when (c) {
                '(', '{', '[' -> depth++
                ')', '}', ']' -> depth--
                ',' -> if (depth == 0) { parts += args.substring(from, i).trim(); from = i + 1 }
            }
        }
        if (args.isNotBlank()) parts += args.substring(from).trim()
        return parts
    }

    private fun enclosingCallArgs(code: String, at: Int): List<String> {
        val opens = ArrayDeque<Int>()
        for (i in 0 until at) {
            when (code[i]) {
                '(', '{', '[' -> opens.addLast(i)
                ')', '}', ']' -> opens.removeLastOrNull()
            }
        }
        return opens.reversed().take(4).mapNotNull { open ->
            when (code[open]) {
                '(' -> matching(code, open).takeIf { it > 0 }?.let { code.substring(open, it) }
                '{' -> {
                    var j = open - 1
                    while (j >= 0 && code[j].isWhitespace()) j--
                    if (j >= 0 && code[j] == ')') findOpen(code, j)?.let { code.substring(it, j) } else null
                }
                else -> null
            }
        }
    }

    private fun findOpen(code: String, close: Int): Int? {
        var depth = 0
        for (i in close downTo 0) {
            when (code[i]) {
                ')', '}', ']' -> depth++
                '(', '{', '[' -> if (--depth == 0) return i
            }
        }
        return null
    }

    private fun mask(src: String): String = kotlinWithoutCommentsAndLiterals(src)
}
