package ee.nano.domain.model



import androidx.room.ColumnInfo
import androidx.room.Entity
import androidx.room.Index
import androidx.room.PrimaryKey

@Entity(
    tableName = "custom_icons",
    indices   = [Index(value = ["icon"], unique = true)]
)
data class CustomIcon(
    @PrimaryKey(autoGenerate = true)
    val id: Long = 0,

    @ColumnInfo(name = "icon")
    val icon: String
)
