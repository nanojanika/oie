package ee.nano.app

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import ee.nano.domain.enum.DatabaseOpenFailure
import ee.nano.util.AppLanguage
import ee.nano.util.AppStrings
import kotlinx.coroutines.delay
import kotlin.time.Duration.Companion.milliseconds

sealed interface DatabaseGateState {
    data object Checking : DatabaseGateState

    data object Open : DatabaseGateState

    data class Failed(val failure: DatabaseOpenFailure) : DatabaseGateState
}

val SPINNER_DELAY = 500.milliseconds

@Composable
fun DatabaseGateContent(state: DatabaseGateState, language: AppLanguage, content: @Composable () -> Unit) {
    when (state) {
        DatabaseGateState.Checking -> DatabaseOpening(language)
        DatabaseGateState.Open -> content()
        is DatabaseGateState.Failed -> DatabaseFailureScreen(state.failure, language)
    }
}

@Composable
private fun DatabaseOpening(language: AppLanguage) {
    var showSpinner by remember { mutableStateOf(false) }
    LaunchedEffect(Unit) {
        delay(SPINNER_DELAY)
        showSpinner = true
    }
    if (!showSpinner) return
    val label = AppStrings.get("app.db_opening", language)
    Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
        CircularProgressIndicator(modifier = Modifier.semantics { contentDescription = label })
    }
}

@Composable
private fun DatabaseFailureScreen(failure: DatabaseOpenFailure, language: AppLanguage) {
    Column(
        modifier = Modifier.fillMaxSize().safeDrawingPadding().padding(24.dp),
        verticalArrangement = Arrangement.Center,
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        Text(
            text = AppStrings.get(failure.titleKey, language),
            style = MaterialTheme.typography.titleLarge,
            textAlign = TextAlign.Center,
            modifier = Modifier.semantics { heading() }
        )
        Text(
            text = AppStrings.get(failure.bodyKey, language),
            style = MaterialTheme.typography.bodyLarge,
            textAlign = TextAlign.Center,
            modifier = Modifier.padding(top = 12.dp)
        )
    }
}
