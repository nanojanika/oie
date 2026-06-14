package ee.nano.domain.usecase

import ee.nano.domain.enum.DateRangePreset
import ee.nano.util.DateUtils

class EffectiveDateRangeUseCase {

    operator fun invoke(
        useCustomRange: Boolean,
        customStart:    String?,
        customEnd:      String?,
        preset:         DateRangePreset
    ): Pair<String, String> {
        return if (useCustomRange && customStart != null && customEnd != null) {
            customStart to customEnd
        } else {
            DateUtils.daysAgo(preset.days) to DateUtils.today()
        }
    }

    operator fun invoke(preset: DateRangePreset): Pair<String, String> =
        DateUtils.daysAgo(preset.days) to DateUtils.today()
}
