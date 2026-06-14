package ee.nano.domain.model

import ee.nano.util.*
import ee.nano.ui.theme.*
import ee.nano.domain.enum.*
import ee.nano.domain.model.*
import ee.nano.domain.analysis.*
import ee.nano.data.local.*
import ee.nano.data.remote.*
import ee.nano.sync.*
import ee.nano.sync.firestore.*
import ee.nano.notification.*
import ee.nano.ui.common.*
import ee.nano.ui.navigation.*
import ee.nano.ui.oie.*
import ee.nano.ui.diary.*
import ee.nano.ui.analysis.*
import ee.nano.ui.settings.*
import ee.nano.ui.auth.*
import ee.nano.app.*

import androidx.compose.ui.graphics.Color

data class DependentPerson(
    val id:         String,
    val nickname:   String,
    val avatar:     String,
    val colorIndex: Int
) {
    val color: Color get() = DEPENDENT_PALETTE.getOrElse(colorIndex) { DEPENDENT_PALETTE[0] }
}

val DEPENDENT_PALETTE = listOf(
    Color(0xFFF06292),
    Color(0xFFAB47BC),
    Color(0xFF26C6DA),
    Color(0xFFFF8A65),
    Color(0xFF8D6E63),
    Color(0xFF78909C),
    Color(0xFF9CCC65),
    Color(0xFFFFCA28)
)
