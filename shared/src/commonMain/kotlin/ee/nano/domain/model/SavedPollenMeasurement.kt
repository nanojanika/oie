package ee.nano.domain.model

import androidx.room3.ColumnInfo
import androidx.room3.Entity

@Entity(tableName = "measured_pollen", primaryKeys = ["station", "indicator", "date"])
data class SavedPollenMeasurement(
    @ColumnInfo(name = "station")
    val station: Int,

    @ColumnInfo(name = "indicator")
    val indicator: Int,

    @ColumnInfo(name = "date")
    val date: String,

    @ColumnInfo(name = "measured")
    val measured: String,

    @ColumnInfo(name = "value")
    val value: String,

    @ColumnInfo(name = "remote_id")
    val remoteId: Int?,

    @ColumnInfo(name = "saved_at")
    val savedAt: Long
)
