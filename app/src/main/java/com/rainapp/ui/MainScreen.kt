package com.rainapp.ui

import android.Manifest
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.ExperimentalMaterialApi
import androidx.compose.material.pullrefresh.PullRefreshIndicator
import androidx.compose.material.pullrefresh.pullRefresh
import androidx.compose.material.pullrefresh.rememberPullRefreshState
import androidx.compose.material3.Button
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.Divider
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.platform.LocalLifecycleOwner
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.repeatOnLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import com.rainapp.data.Place
import com.rainapp.nowcast.Confidence
import com.rainapp.nowcast.headline
import com.rainapp.nowcast.notes
import kotlinx.coroutines.delay

private const val REFRESH_MS = 5 * 60 * 1000L

@OptIn(ExperimentalMaterialApi::class)
@Composable
fun MainScreen(model: MainViewModel = viewModel()) {
    val state by model.uiState.collectAsStateWithLifecycle()
    val permission = rememberLauncherForActivityResult(
        ActivityResultContracts.RequestMultiplePermissions()
    ) { model.refresh() }

    // Radar updates every five minutes; only poll while the screen is visible.
    val lifecycle = LocalLifecycleOwner.current.lifecycle
    LaunchedEffect(lifecycle) {
        lifecycle.repeatOnLifecycle(Lifecycle.State.RESUMED) {
            while (true) {
                model.refresh()
                delay(REFRESH_MS)
            }
        }
    }

    val pull = rememberPullRefreshState(state.pulled, onRefresh = { model.refresh(pulled = true) })

    Scaffold { padding ->
        Box(Modifier.padding(padding).fillMaxSize().pullRefresh(pull)) {
            Column(
                Modifier
                    .fillMaxSize()
                    .verticalScroll(rememberScrollState())
                    .padding(16.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                LocationBar(state, model)
                if (state.loading) LinearProgressIndicator(Modifier.fillMaxWidth())

                if (state.needsLocationPermission) {
                    Text("Allow location to forecast where you are, or search for a place above.")
                    Button(onClick = {
                        permission.launch(
                            arrayOf(Manifest.permission.ACCESS_FINE_LOCATION, Manifest.permission.ACCESS_COARSE_LOCATION)
                        )
                    }) { Text("Use my location") }
                }
                state.error?.let {
                    Text(it, color = MaterialTheme.colorScheme.error)
                    Button(onClick = { model.refresh() }) { Text("Try again") }
                }
                state.result?.let { result ->
                    val forecast = result.forecast
                    Text(forecast.headline(), style = MaterialTheme.typography.headlineSmall, fontWeight = FontWeight.Bold)
                    RainGraph(forecast)
                    val total = forecast.totalMm
                    val confidence = when (forecast.confidence) {
                        Confidence.HIGH -> "high"
                        Confidence.MEDIUM -> "medium"
                        Confidence.LOW -> "low"
                    }
                    Text(
                        (if (total < 0.05) "No measurable rain expected" else "About %.1f mm".format(total)) +
                            " in the next 90 min · $confidence confidence",
                        style = MaterialTheme.typography.titleSmall,
                    )
                    forecast.notes().forEach { Text(it, style = MaterialTheme.typography.bodyMedium) }
                    RadarLoop(result)
                    Row(horizontalArrangement = Arrangement.SpaceBetween, modifier = Modifier.fillMaxWidth()) {
                        Text(
                            "Radar: © Commonwealth of Australia, Bureau of Meteorology. Image at ${timeOfDay(forecast.radarTimeEpochSeconds)}.",
                            style = MaterialTheme.typography.bodySmall,
                            modifier = Modifier.weight(1f),
                        )
                        TextButton(onClick = { model.refresh() }) { Text("Refresh") }
                    }
                    Text(
                        "An estimate from radar movement, not an official forecast. Check BoM warnings in severe weather.",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            }
            PullRefreshIndicator(
                state.pulled,
                pull,
                Modifier.align(Alignment.TopCenter),
                backgroundColor = MaterialTheme.colorScheme.surfaceVariant,
                contentColor = MaterialTheme.colorScheme.primary,
            )
        }
    }
}

/** Dropdown of current and recent places, plus search by suburb or town. */
@Composable
private fun LocationBar(state: UiState, model: MainViewModel) {
    var menu by remember { mutableStateOf(false) }
    var query by remember { mutableStateOf("") }
    val focus = LocalFocusManager.current

    fun choose(place: Place?) {
        menu = false
        query = ""
        focus.clearFocus()
        model.select(place)
    }

    Box {
        OutlinedButton(onClick = { menu = true }, modifier = Modifier.fillMaxWidth()) {
            Text((state.selected?.name ?: "Current location") + "  ▾")
        }
        DropdownMenu(expanded = menu, onDismissRequest = { menu = false }) {
            DropdownMenuItem(text = { Text("Current location") }, onClick = { choose(null) })
            state.recent.forEach { place ->
                DropdownMenuItem(text = { PlaceLabel(place) }, onClick = { choose(place) })
            }
        }
    }
    OutlinedTextField(
        value = query,
        onValueChange = { query = it; model.search(it) },
        label = { Text("Search suburb or town") },
        singleLine = true,
        modifier = Modifier.fillMaxWidth(),
    )
    state.searchMessage?.let { Text(it) }
    if (state.suggestions.isNotEmpty()) {
        Column {
            state.suggestions.forEach { place ->
                Box(
                    Modifier.fillMaxWidth().clickable { choose(place) }.heightIn(min = 48.dp).padding(8.dp)
                ) { PlaceLabel(place) }
                Divider()
            }
        }
    }
}

@Composable
private fun PlaceLabel(place: Place) {
    Column {
        Text(place.name)
        if (place.region.isNotEmpty()) {
            Text(place.region, style = MaterialTheme.typography.bodySmall)
        }
    }
}
