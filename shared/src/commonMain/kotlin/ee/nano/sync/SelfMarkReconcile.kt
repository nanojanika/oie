package ee.nano.sync

import ee.nano.domain.model.DayRecordMerge
import ee.nano.domain.model.SymptomMark

internal data class SelfMarkReconcile(val survivors: List<SymptomMark>, val loserIds: List<Long>)

internal fun planSelfMarkReconcile(local: List<SymptomMark>, remote: List<SymptomMark>): SelfMarkReconcile {
    val localByDate = local.associateBy { it.date }
    val losersByDate = remote
        .filter { r -> localByDate[r.date]?.let { it.id != r.id } == true }
        .groupBy { it.date }
    val survivors = losersByDate.map { (date, losers) ->
        val survivor = localByDate.getValue(date)
        survivor.copy(
            notes = DayRecordMerge.notes(listOf(survivor.notes) + losers.sortedBy { it.createdAt }.map { it.notes }),
            marked = survivor.marked || losers.any { it.marked }
        )
    }
    return SelfMarkReconcile(survivors, losersByDate.values.flatten().map { it.id })
}
