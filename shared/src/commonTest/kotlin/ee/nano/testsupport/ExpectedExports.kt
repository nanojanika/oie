package ee.nano.testsupport

internal object ExpectedExports {
    private const val BOM = "\uFEFF"

    const val ANALYSIS_EXPORT_SELF_CHILD_DEPENDENT: String = BOM + """Date,Station,Data type,Birch,Grasses,🦊 Ann - Symptom,🦊 Ann - Marked day,🦊 Ann - Marked-day note,🦊 Ann - Symptoms,🦊 Ann - Allergens,🦊 Ann - Quick marks,🦊 Ann - Medication periods,🦊 Ann - Medication taken,🦊 Ann - Location,Kid - Symptom,Kid - Marked day,Kid - Marked-day note,Kid - Symptoms,Kid - Allergens,Kid - Quick marks,Kid - Medication periods,Kid - Medication taken,Kid - Location,Dep - Symptom,Dep - Marked day,Dep - Marked-day note,Dep - Symptoms,Dep - Allergens,Dep - Quick marks,Dep - Medication periods,Dep - Medication taken,Dep - Location
01.06.2026,Tallinn,Measured,19,20,No,No,,,,,Testravim 01.06.2026–05.06.2026 Active,,,No,No,,,,,Lapseravim 01.06.2026–03.06.2026 Active,,,No,No,,,,,,,
02.06.2026,Tallinn,Measured,20,21,No,Yes,,,,,"Testravim 01.06.2026–05.06.2026 Active; Peegelravim 02.06.2026–04.06.2026 Active",,Tartu,No,Yes,"köhib, öösel",,,,Lapseravim 01.06.2026–03.06.2026 Active,Lapseravim,Jõhvi,No,No,,,,,,,
03.06.2026,Tallinn,Measured,21,22,Yes (4/5),No,,"🤒 Testsümptom; ❔ Unknown symptom",Kask (3/5),,"Testravim 01.06.2026–05.06.2026 Active; Peegelravim 02.06.2026–04.06.2026 Active",Peegelravim,Kuressaare,Yes (3/5),No,,🤒 Testsümptom,Lepp (2/5),,Lapseravim 01.06.2026–03.06.2026 Active,,Tartu,No,Yes,,,,,Sõltlase peegel 03.06.2026–05.06.2026 Active,,Tallinn
04.06.2026,Tallinn,Measured,22,23,No,No,,,,😷 Full day,"Testravim 01.06.2026–05.06.2026 Active; Peegelravim 02.06.2026–04.06.2026 Active",,Pärnu,No,No,,,,🤧 Morning,,,Pärnu,Yes (3/5),No,,🤒 Testsümptom,,,Sõltlase peegel 03.06.2026–05.06.2026 Active,Sõltlase peegel,Tallinn
05.06.2026,Tallinn,Measured,23,24,No,No,,,,,Testravim 01.06.2026–05.06.2026 Active,,,No,No,,,,,,,,No,Yes,,,,,Sõltlase peegel 03.06.2026–05.06.2026 Active,,Pärnu
06.06.2026,Tallinn,Measured,24,25,No,Yes,,,,,,,Jõhvi,No,No,ainult märkus,,,,,,Tartu,No,No,,,,😴 Full day,,,Tartu
07.06.2026,Tallinn,Measured,25,26,No,No,,,,,,,,No,No,,,,,,,,No,No,,,,,,,
"""

    const val POLLEN_BASELINE_FULL_ET: String = BOM + """Kuupäev,Jaam,Andmete tüüp,Kask,Kõrrelised,Kai - Sümptom,Kai - Päevamärge,Kai - Päevamärke märkus,Kai - Sümptomid,Kai - Allergeenid,Kai - Kiirmärgised,Kai - Ravimiperioodid,Kai - Ravim võetud,Kai - Asukoht
21.06.2026,Tallinn,Mõõdetud,12,,Jah (4/5),Ei,,"Aevastamine; Nohu, tugev","Kass (3/5); Tolm ""kodu"" (1/5)",,Tsetirisiin (Zyrtec) 20.06.2026–30.06.2026 Aktiivne,Tsetirisiin (Zyrtec),Tallinn
22.06.2026,Tallinn,Mõõdetud,41,,Jah (2/5),Ei,ainult märkus,Köha,,"🤧 Hommik; 😴 14:00",Tsetirisiin (Zyrtec) 20.06.2026–30.06.2026 Aktiivne,,"Tallinn; Tartu"
23.06.2026,Tallinn,,,,Ei,Jah,"Õhtul hullem, köha",,,,Tsetirisiin (Zyrtec) 20.06.2026–30.06.2026 Aktiivne,,Tallinn
"""

    const val POLLEN_BASELINE_MULTI: String = BOM + """Date,Station,Data type,Birch,Parent - Symptom,Parent - Marked day,Parent - Marked-day note,Parent - Symptoms,Parent - Allergens,Parent - Quick marks,Parent - Medication periods,Parent - Medication taken,Parent - Location,Child - Symptom,Child - Marked day,Child - Marked-day note,Child - Symptoms,Child - Allergens,Child - Quick marks,Child - Medication periods,Child - Medication taken,Child - Location
21.06.2026,Tallinn,Measured,12,No,No,,,,,,,,No,No,,,,,,,
"""

    const val POLLEN_BASELINE_SINGLE: String = BOM + """Date,Station,Data type,Birch,Mari - Symptom,Mari - Marked day,Mari - Marked-day note,Mari - Symptoms,Mari - Allergens,Mari - Quick marks,Mari - Medication periods,Mari - Medication taken,Mari - Location
21.06.2026,Tallinn,Measured,12,No,No,,,,,,,
"""

    fun text(name: String): String = when (name) {
        "analysis_export_self_child_dependent.csv" -> ANALYSIS_EXPORT_SELF_CHILD_DEPENDENT
        "pollen_baseline_full_et.csv" -> POLLEN_BASELINE_FULL_ET
        "pollen_baseline_multi.csv" -> POLLEN_BASELINE_MULTI
        "pollen_baseline_single.csv" -> POLLEN_BASELINE_SINGLE
        else -> error("No golden file expected_exports/$name in ExpectedExports")
    }
}
