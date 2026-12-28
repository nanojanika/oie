package ee.nano.quality

import ee.nano.testsupport.kotlinWithoutComments
import ee.nano.util.AppLanguage
import ee.nano.util.NicknameKind
import ee.nano.util.strings.AnalysisStrings
import ee.nano.util.strings.CommonStrings
import ee.nano.util.strings.DiaryStrings
import ee.nano.util.strings.EffectivenessStrings
import ee.nano.util.strings.OverlapFilterStrings
import ee.nano.util.strings.ForecastStrings
import ee.nano.util.strings.MedicationStrings
import ee.nano.util.strings.NavStrings
import ee.nano.util.strings.NotificationStrings
import ee.nano.util.strings.PollenStrings
import ee.nano.util.strings.SettingsStrings
import org.junit.Assert.assertTrue
import org.junit.Test

class SyncCopySourceTest {

    private val estonianLetter = Regex("[õäöüšžÕÄÖÜŠŽ]")

    private val literal = Regex(""""((?:[^"\\\n]|\\.)*)"""")

    private val estonianOnlyCopy: Set<String> = listOf(
        NavStrings, ForecastStrings, PollenStrings, DiaryStrings, MedicationStrings,
        AnalysisStrings, SettingsStrings, CommonStrings, NotificationStrings, EffectivenessStrings, OverlapFilterStrings
    ).flatMap { it.values }
        .mapNotNull { byLang -> byLang[AppLanguage.ET]?.takeIf { it != byLang[AppLanguage.EN] } }
        .toSet() + NicknameKind.entries.map { it.legacyFallback }

    @Test
    fun `sync sources hold no Estonian copy`() {
        var checked = 0
        val offenders = productionSourcesUnder("sync").asSequence().flatMap { file ->
            val code = kotlinWithoutComments(file.readText())
            literal.findAll(code).onEach { checked++ }
                .filter {
                    val text = it.groupValues[1]
                    estonianLetter.containsMatchIn(text) || text in estonianOnlyCopy
                }
                .map { "${file.name}:${code.substring(0, it.range.first).count { c -> c == '\n' } + 1} ${it.value}" }
        }.toList()

        assertTrue("Scan found too few literals; the pattern is probably broken ($checked)", checked > 200)
        assertTrue("Estonian copy in sync/ (store blank and label on display):\n" + offenders.joinToString("\n"), offenders.isEmpty())
    }
}
