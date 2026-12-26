package ee.nano.data.local

import ee.nano.domain.enum.DiarySubTab
import ee.nano.domain.enum.StartView
import ee.nano.domain.enum.StartView.DIARY
import ee.nano.domain.enum.StartView.POLLEN

internal class LegacyDefaultTab(key: String?) {

    val startView: StartView? = when (key) {
        "pollen" -> POLLEN
        "symptom", "allergy" -> DIARY
        else -> null
    }

    val diaryTab: DiarySubTab = if (key == "allergy") DiarySubTab.ALLERGY else DiarySubTab.DEFAULT
}
