package ee.nano.ui.diary

import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import ee.nano.domain.model.LinkedChild
import ee.nano.domain.model.LinkedParent
import ee.nano.domain.model.MedicationEntry
import ee.nano.domain.model.MedicationTakenLog
import ee.nano.util.AppLanguage
import ee.nano.util.AppStrings
import ee.nano.util.LocalAppLanguage
import ee.nano.util.NicknameKind.CHILD
import ee.nano.util.NicknameKind.PARENT
import ee.nano.util.displayNickname
import ee.nano.util.ownDisplayName

data class EntryAuthors(
    val ownUid: String? = null,
    val ownNickname: String? = null,
    val children: Map<String, String> = emptyMap(),
    val parents: Map<String, String> = emptyMap()
) {
    fun nameOf(authorUid: String?, lang: AppLanguage): String? = when {
        authorUid.isNullOrBlank() -> null
        authorUid == ownUid -> ownDisplayName(ownNickname, lang)
        authorUid in children -> displayNickname(children[authorUid], CHILD, lang)
        authorUid in parents -> displayNickname(parents[authorUid], PARENT, lang)
        else -> AppStrings.get("entry.author.unknown", lang)
    }

    fun lineFor(authorUid: String?, lang: AppLanguage): String? =
        nameOf(authorUid, lang)?.let { "${AppStrings.get("entry.author", lang)} $it" }

    companion object {
        fun of(ownUid: String?, ownNickname: String?, children: List<LinkedChild>, parents: List<LinkedParent>) = EntryAuthors(
            ownUid = ownUid,
            ownNickname = ownNickname,
            children = children.associate { it.uid to it.nickname },
            parents = parents.associate { it.uid to it.nickname }
        )
    }
}

val LocalEntryAuthors = staticCompositionLocalOf { EntryAuthors() }

data class DoseTakers(
    val today: String = "",
    val takenTodayBy: Map<Long, String?> = emptyMap(),
    val localLogs: List<MedicationTakenLog> = emptyList(),
    val syncedLogs: List<MedicationTakenLog> = emptyList(),
    val courses: List<MedicationEntry> = emptyList()
) {
    fun takerOf(entryId: Long, date: String): String? {
        val local = takenTodayBy[entryId].takeIf { date == today }
            ?: localLogs.firstOrNull { it.date == date && it.medicationEntryId == entryId }?.takenByUid
        if (local != null) return local
        val course = courses.firstOrNull { it.id == entryId }
        return syncedLogs.firstOrNull { log ->
            log.date == date && (log.medicationEntryId == entryId || (course?.remoteId != null && log.medicationEntryId == course.remoteId))
        }?.takenByUid
    }
}

val LocalDoseTakers = staticCompositionLocalOf { DoseTakers() }

internal const val ENTRY_AUTHOR_TAG = "entry-author"

@Composable
internal fun EntryAuthorLine(authorUid: String?, modifier: Modifier = Modifier) {
    val line = LocalEntryAuthors.current.lineFor(authorUid, LocalAppLanguage.current) ?: return
    Text(
        text = line,
        style = MaterialTheme.typography.labelSmall,
        color = MaterialTheme.colorScheme.onSurface.copy(alpha = ENTRY_AUTHOR_ALPHA),
        modifier = modifier.testTag(ENTRY_AUTHOR_TAG)
    )
}

private const val ENTRY_AUTHOR_ALPHA = 0.65f
