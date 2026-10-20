package ee.nano.ui.pollen

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.wrapContentSize
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.res.vectorResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import ee.nano.domain.enum.PollenSeverity
import ee.nano.ui.theme.color
import ee.nano.ui.theme.style
import ee.nano.ui.theme.textColor
import ee.nano.ui.theme.SeverityTints
import ee.nano.util.AppLanguage
import ee.nano.util.AppStrings
import ee.nano.util.LocalAppLanguage

@Composable
fun OhuseirePollenLevelBadge(
    severity: PollenSeverity,
    modifier: Modifier = Modifier,
    sizeDp:   Int      = 22
) {
    val bgColor = severity.style.badgeColor
    val icon = severity.style.badgeIcon
    Box(
        modifier         = modifier
            .size(sizeDp.dp)
            .clip(CircleShape)
            .background(bgColor),
        contentAlignment = Alignment.Center
    ) {
        if (icon != null) {
            Icon(
                imageVector        = ImageVector.vectorResource(icon),
                contentDescription = null,
                tint               = Color.White,
                modifier           = Modifier.size((sizeDp * 0.55f).dp)
            )
        } else {
            Box(
                modifier = Modifier
                    .size((sizeDp * 0.35f).dp)
                    .clip(CircleShape)
                    .background(Color.White)
            )
        }
    }
}

@Composable
fun SeverityBadge(severity: PollenSeverity, modifier: Modifier = Modifier) {
    val lang = LocalAppLanguage.current
    Row(
        modifier              = modifier,
        verticalAlignment     = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(5.dp)
    ) {
        OhuseirePollenLevelBadge(severity = severity, sizeDp = 20)
        Surface(
            shape    = RoundedCornerShape(50),
            color    = severity.color.copy(alpha = SeverityTints.Badge),
            modifier = Modifier.wrapContentSize()
        ) {
            Text(
                text       = severity.label(lang),
                style      = MaterialTheme.typography.labelSmall,
                fontWeight = FontWeight.SemiBold,
                color      = severity.textColor(MaterialTheme.colorScheme),
                maxLines   = 1,
                softWrap   = false,
                modifier   = Modifier.padding(horizontal = 10.dp, vertical = 5.dp)
            )
        }
    }
}

@Composable
fun SeverityBar(severity: PollenSeverity, modifier: Modifier = Modifier) {
    Box(
        modifier = modifier
            .fillMaxWidth()
            .height(6.dp)
            .clip(RoundedCornerShape(3.dp))
            .background(MaterialTheme.colorScheme.surfaceVariant)
    ) {
        Box(
            modifier = Modifier
                .fillMaxWidth(severity.fraction.coerceIn(0.02f, 1f))
                .fillMaxHeight()
                .clip(RoundedCornerShape(3.dp))
                .background(severity.color)
        )
    }
}

fun dayTotalChipDescription(total: Int, severity: PollenSeverity, lang: AppLanguage): String =
    AppStrings.get("severity.day_total_cd", lang)
        .replace("{total}", total.toString())
        .replace("{level}", severity.label(lang))

fun speciesChipDescription(species: String, value: String, severity: PollenSeverity, lang: AppLanguage): String =
    AppStrings.get("severity.species_chip_cd", lang)
        .replace("{species}", species)
        .replace("{value}", spokenValue(value, lang))
        .replace("{level}", severity.label(lang))

fun spokenValue(value: String, lang: AppLanguage): String {
    val number = if (lang == AppLanguage.ET) value.replace('.', ',') else value
    return if (number.startsWith("<")) AppStrings.get("severity.under_cd", lang).replace("{value}", number.removePrefix("<")) else number
}
