package ee.nano.domain.model



import androidx.room3.ColumnInfo
import androidx.room3.Entity
import androidx.room3.Index
import androidx.room3.PrimaryKey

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
