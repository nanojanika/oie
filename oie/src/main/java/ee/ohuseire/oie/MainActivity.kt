package ee.ohuseire.oie

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.*
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import androidx.lifecycle.viewmodel.compose.viewModel

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContent {
            MaterialTheme {
                Surface(
                    modifier = Modifier.fillMaxSize(),
                    color = MaterialTheme.colorScheme.background
                ) {
                    OieScreen()
                }
            }
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun OieScreen(viewModel: OieViewModel = viewModel()) {
    val uiState by viewModel.uiState.collectAsState()

    Scaffold(
        topBar = {
            TopAppBar(title = { Text("Õhuseire - Õietolm") })
        }
    ) { padding ->
        Column(modifier = Modifier.padding(padding)) {
            when (val state = uiState) {
                is OieUiState.Loading -> {
                    Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                        CircularProgressIndicator()
                    }
                }
                is OieUiState.Success -> {
                    OieList(state.measurements)
                }
                is OieUiState.Error -> {
                    Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                        Text(text = "Error: ${state.message}", color = MaterialTheme.colorScheme.error)
                    }
                }
            }
        }
    }
}

@Composable
fun OieList(measurements: List<OieMeasurement>) {
    val grouped = measurements.groupBy { it.indicator }

    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(16.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        items(grouped.keys.toList()) { indicatorId ->
            val indicatorMeasure = grouped[indicatorId]?.maxByOrNull { it.measured }
            indicatorMeasure?.let {
                OieCard(it)
            }
        }
    }
}

@Composable
fun OieCard(measurement: OieMeasurement) {
    val indicator = OieIndicator.fromId(measurement.indicator)
    Card(
        modifier = Modifier.fillMaxWidth(),
    ) {
        Column(modifier = Modifier.padding(16.dp)) {
            Text(
                text = indicator?.displayNameEt ?: "Tundmatu (${measurement.indicator})",
                style = MaterialTheme.typography.headlineSmall
            )
            Spacer(modifier = Modifier.height(4.dp))
            Text(text = "Väärtus: ${measurement.value}", style = MaterialTheme.typography.bodyLarge)
            Text(text = "Aeg: ${measurement.measured}", style = MaterialTheme.typography.bodySmall)
        }
    }
}

@Preview(showBackground = true)
@Composable
fun OieCardPreview() {
    OieCard(
        measurement = OieMeasurement(
            id = null,
            measured = "2026-05-04 01:00:00",
            value = "9",
            station = 23,
            indicator = 48
        )
    )
}
