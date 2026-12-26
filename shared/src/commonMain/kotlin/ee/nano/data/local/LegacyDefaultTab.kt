package ee.nano.data.local

import ee.nano.domain.enum.DiarySubTab
import ee.nano.domain.enum.StartView

internal class LegacyDefaultTab(key: String?) {

    val startView: StartView? = when (key) {
        "pollen" -> StartView.POLLEN
        "symptom", "allergy" -> StartView.DIARY
        else -> null
    }

    val diaryTab: DiarySubTab = if (key == "allergy") DiarySubTab.ALLERGY else DiarySubTab.DEFAULT
}
