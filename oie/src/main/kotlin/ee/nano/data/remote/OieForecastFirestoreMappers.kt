package ee.nano.data.remote

import com.google.firebase.Timestamp
import com.google.firebase.firestore.DocumentSnapshot
import ee.nano.domain.enum.OieForecastLocation
import ee.nano.domain.enum.OieForecastRiskLevel
import ee.nano.domain.model.OieForecastDay
import ee.nano.domain.model.OieForecastSnapshot
import ee.nano.domain.model.OieForecastSpecies
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import java.util.TimeZone

fun DocumentSnapshot.toOieForecastSnapshot(): OieForecastSnapshot? =
    data?.toOieForecastSnapshot(id)

fun Map<String, Any?>.toOieForecastSnapshot(locationIdFallback: String): OieForecastSnapshot? {
    val locationMap = this["location"].asMap()
    val locationId = locationMap?.get("locationId").asString()
        ?: this["locationId"].asString()
        ?: locationIdFallback
    val fallbackLocation = OieForecastLocation.fromLocationId(locationId)
    val locationName = locationMap?.get("displayName").asString()
        ?: locationMap?.get("nameEt").asString()
        ?: fallbackLocation?.displayName
        ?: locationId

    val days = this["days"].asList()
        .mapNotNull { it.asMap()?.toForecastDay() }
        .sortedBy { it.date }

    return OieForecastSnapshot(
        locationId = locationId,
        locationName = locationName,
        source = this["source"].asString() ?: "Open-Meteo/CAMS",
        runId = this["runId"].asString(),
        modelRunAt = this["modelRunAt"].asInstantString(),
        generatedAt = this["generatedAt"].asInstantString(),
        updatedAt = this["updatedAt"].asInstantString(),
        expectedNextUpdateAt = this["expectedNextUpdateAt"].asInstantString(),
        staleAfter = this["staleAfter"].asInstantString(),
        hardExpiresAt = this["hardExpiresAt"].asInstantString(),
        validFrom = this["validFrom"].asInstantString(),
        validTo = this["validTo"].asInstantString(),
        isStale = this["isStale"] as? Boolean ?: false,
        staleReason = this["staleReason"].asString(),
        aggregationMethod = this["aggregationMethod"].asString(),
        thresholdVersion = this["thresholdVersion"].asString(),
        disclaimerEt = this["disclaimer"].asMap()?.get("et").asString(),
        disclaimerEn = this["disclaimer"].asMap()?.get("en").asString(),
        coverageStatus = this["coverageStatus"].asString(),
        partial = this["partial"] as? Boolean ?: false,
        speciesDispositions = this["speciesDispositions"].asStringMap(),
        missingSpecies = this["missingSpecies"].asStringList(),
        failedSpecies = this["failedSpecies"].asStringList(),
        failedLocations = this["failedLocations"].asStringList(),
        days = days
    )
}

private fun Map<String, Any?>.toForecastDay(): OieForecastDay? {
    val date = this["date"].asString() ?: return null
    val species = this["species"].asList()
        .mapNotNull { it.asMap()?.toForecastSpecies() }

    return OieForecastDay(
        date = date,
        validFrom = this["validFrom"].asInstantString(),
        validTo = this["validTo"].asInstantString(),
        species = species
    )
}

private fun Map<String, Any?>.toForecastSpecies(): OieForecastSpecies? {
    val speciesKey = this["speciesKey"].asString() ?: return null
    val value = this["value"].asDoubleOrNull()
    val severityName = this["severity"].asString()
    val riskLevel = if (severityName != null) {
        OieForecastRiskLevel.fromSeverityName(severityName)
    } else {
        OieForecastRiskLevel.fromConcentration(this["value"])
    }

    return OieForecastSpecies(
        speciesKey = speciesKey,
        labelEt = this["labelEt"].asString() ?: speciesKey,
        labelEn = this["labelEn"].asString() ?: speciesKey,
        value = value,
        unit = this["unit"].asString(),
        riskLevel = riskLevel,
        trend = this["trend"].asString(),
        quality = this["quality"].asString(),
        isAvailable = (this["isAvailable"] as? Boolean) ?: (value != null),
        disposition = this["disposition"].asString(),
        visibility = this["visibility"].asString() ?: "visible",
        forecastLabel = this["forecastLabel"].asString(),
        unavailableReason = this["unavailableReason"].asString()
    )
}

@Suppress("UNCHECKED_CAST")
private fun Any?.asMap(): Map<String, Any?>? = this as? Map<String, Any?>

private fun Any?.asList(): List<Any?> = this as? List<Any?> ?: emptyList()

private fun Any?.asString(): String? = this as? String

private fun Any?.asStringList(): List<String> =
    asList().mapNotNull { it.asString() }

private fun Any?.asStringMap(): Map<String, String> =
    asMap()?.mapNotNull { (key, value) ->
        val stringValue = value.asString() ?: return@mapNotNull null
        key to stringValue
    }?.toMap().orEmpty()

private fun Any?.asDoubleOrNull(): Double? = when (this) {
    is Number -> toDouble()
    is String -> toDoubleOrNull()
    else -> null
}

private fun Any?.asInstantString(): String? = when (this) {
    is String -> this
    is Timestamp -> this.toIsoInstantString()
    is Date -> this.toIsoInstantString()
    else -> null
}

private fun Timestamp.toIsoInstantString(): String =
    Date(seconds * 1000L + nanoseconds / 1_000_000L).toIsoInstantString()

private fun Date.toIsoInstantString(): String =
    SimpleDateFormat("yyyy-MM-dd'T'HH:mm:ss'Z'", Locale.US).apply {
        timeZone = TimeZone.getTimeZone("UTC")
    }.format(this)
