package ee.nano.sync

import androidx.lifecycle.SavedStateHandle
import ee.nano.domain.enum.DateRangePreset
import ee.nano.domain.model.SelectedAppContext
import ee.nano.util.DateUtils

internal data class SavedPeriod(val preset: DateRangePreset, val custom: Custom?) {

    data class Custom(val startIso: String, val endIso: String)

    fun write(handle: SavedStateHandle) {
        handle[KEY_PRESET] = preset.name
        handle[KEY_START] = custom?.startIso
        handle[KEY_END] = custom?.endIso
    }

    fun matches(context: SelectedAppContext): Boolean = this == of(context)

    companion object {
        const val KEY_PRESET = "sync.periodPreset"
        const val KEY_START = "sync.periodStart"
        const val KEY_END = "sync.periodEnd"

        fun of(context: SelectedAppContext): SavedPeriod {
            val start = context.dateRange.startIso
            val end = context.dateRange.endIso
            val custom = if (context.useCustomRange && !start.isNullOrBlank() && !end.isNullOrBlank()) Custom(start, end) else null
            return SavedPeriod(context.dateRangePreset, custom)
        }

        fun read(handle: SavedStateHandle): SavedPeriod? {
            val presetName = handle.get<Any?>(KEY_PRESET) as? String ?: return null
            val preset = DateRangePreset.entries.firstOrNull { it.name == presetName } ?: DateRangePreset.DAYS_30
            val start = isoOrNull(handle.get<Any?>(KEY_START))
            val end = isoOrNull(handle.get<Any?>(KEY_END))
            val custom = if (start != null && end != null) Custom(minOf(start, end), maxOf(start, end)) else null
            return SavedPeriod(preset, custom)
        }

        private fun isoOrNull(value: Any?): String? =
            (value as? String)?.takeIf { iso ->
                iso.length == ISO_DATE_LENGTH && DateUtils.isoToUtcMillis(iso)?.let(DateUtils::utcMillisToIso) == iso
            }

        private const val ISO_DATE_LENGTH = 10
    }
}
