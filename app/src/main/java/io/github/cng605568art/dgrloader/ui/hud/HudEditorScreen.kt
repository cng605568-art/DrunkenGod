package io.github.cng605568art.dgrloader.ui.hud

import android.app.Activity
import android.content.pm.ActivityInfo
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Slider
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.lifecycle.ViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewModelScope
import androidx.lifecycle.viewmodel.compose.viewModel
import io.github.cng605568art.dgrloader.appContainer
import io.github.cng605568art.dgrloader.data.SettingsRepository
import io.github.cng605568art.dgrloader.domain.model.HudControl
import io.github.cng605568art.dgrloader.domain.model.HudLayout
import io.github.cng605568art.dgrloader.ui.icons.DgrIcons
import io.github.cng605568art.dgrloader.ui.theme.DgrColors
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch

class HudEditorViewModel(private val settings: SettingsRepository) : ViewModel() {
    private val _layout = MutableStateFlow<HudLayout?>(null)
    val layout: StateFlow<HudLayout?> = _layout.asStateFlow()
    private val _selected = MutableStateFlow<String?>(null)
    val selected: StateFlow<String?> = _selected.asStateFlow()
    private val _dirty = MutableStateFlow(false)
    val dirty: StateFlow<Boolean> = _dirty.asStateFlow()

    init {
        viewModelScope.launch { _layout.value = settings.current().hudLayout }
    }

    fun select(id: String) {
        _selected.value = id
    }

    fun move(id: String, x: Float, y: Float) = edit { it.update(id) { c -> c.copy(x = x, y = y) } }

    fun setScale(value: Float) = editSelected { it.copy(scale = value.coerceIn(HudControl.MIN_SCALE, HudControl.MAX_SCALE)) }

    fun setOpacity(value: Float) = editSelected { it.copy(opacity = value.coerceIn(HudControl.MIN_OPACITY, HudControl.MAX_OPACITY)) }

    fun setLookPad(enabled: Boolean) = edit { it.copy(lookPadEnabled = enabled) }

    fun setSensitivity(value: Float) = edit { it.copy(lookSensitivity = value) }

    fun reset() {
        _layout.value = HudLayout.DEFAULT
        _selected.value = null
        _dirty.value = true
    }

    fun save(onSaved: () -> Unit) {
        val current = _layout.value ?: return
        viewModelScope.launch {
            settings.saveHudLayout(current)
            _dirty.value = false
            onSaved()
        }
    }

    private fun edit(transform: (HudLayout) -> HudLayout) {
        val current = _layout.value ?: return
        _layout.value = transform(current)
        _dirty.value = true
    }

    private fun editSelected(transform: (HudControl) -> HudControl) {
        val id = _selected.value ?: return
        edit { it.update(id, transform) }
    }
}

@Composable
fun HudEditorScreen(onBack: () -> Unit) {
    val container = LocalContext.current.appContainer
    val vm: HudEditorViewModel = viewModel { HudEditorViewModel(container.settings) }
    val layout by vm.layout.collectAsStateWithLifecycle()
    val selectedId by vm.selected.collectAsStateWithLifecycle()
    val dirty by vm.dirty.collectAsStateWithLifecycle()
    var panelAtTop by remember { mutableStateOf(true) }
    var confirmExit by remember { mutableStateOf(false) }

    val activity = LocalContext.current as? Activity
    DisposableEffect(activity) {
        val previous = activity?.requestedOrientation ?: ActivityInfo.SCREEN_ORIENTATION_UNSPECIFIED
        activity?.requestedOrientation = ActivityInfo.SCREEN_ORIENTATION_SENSOR_LANDSCAPE
        onDispose { activity?.requestedOrientation = previous }
    }

    val exit: () -> Unit = {
        if (dirty) {
            confirmExit = true
        } else {
            onBack()
        }
    }
    BackHandler(onBack = exit)

    Box(
        Modifier
            .fillMaxSize()
            .background(Color(0xFF07080C)),
    ) {
        EditorGrid()
        layout?.let { current ->
            TouchHud(
                layout = current,
                sink = null,
                editMode = true,
                selectedId = selectedId,
                onSelect = vm::select,
                onMove = vm::move,
            )
            val selected = current.controls.firstOrNull { it.id == selectedId }
            EditorPanel(
                modifier = Modifier
                    .align(if (panelAtTop) Alignment.TopCenter else Alignment.BottomCenter)
                    .padding(10.dp),
                layout = current,
                selected = selected,
                dirty = dirty,
                onScale = vm::setScale,
                onOpacity = vm::setOpacity,
                onLookPad = vm::setLookPad,
                onSensitivity = vm::setSensitivity,
                onReset = vm::reset,
                onSave = { vm.save(onBack) },
                onBack = exit,
                onMovePanel = { panelAtTop = !panelAtTop },
            )
        }
    }

    if (confirmExit) {
        AlertDialog(
            onDismissRequest = { confirmExit = false },
            title = { Text("Discard changes?") },
            text = { Text("Your HUD layout changes have not been saved.") },
            confirmButton = {
                TextButton(onClick = {
                    confirmExit = false
                    onBack()
                }) { Text("Discard") }
            },
            dismissButton = { TextButton(onClick = { confirmExit = false }) { Text("Keep editing") } },
        )
    }
}

@Composable
private fun EditorGrid() {
    Canvas(Modifier.fillMaxSize()) {
        val step = 48.dp.toPx()
        var x = 0f
        while (x < size.width) {
            drawLine(Color.White.copy(alpha = 0.04f), Offset(x, 0f), Offset(x, size.height))
            x += step
        }
        var y = 0f
        while (y < size.height) {
            drawLine(Color.White.copy(alpha = 0.04f), Offset(0f, y), Offset(size.width, y))
            y += step
        }
    }
}

@Composable
private fun EditorPanel(
    modifier: Modifier,
    layout: HudLayout,
    selected: HudControl?,
    dirty: Boolean,
    onScale: (Float) -> Unit,
    onOpacity: (Float) -> Unit,
    onLookPad: (Boolean) -> Unit,
    onSensitivity: (Float) -> Unit,
    onReset: () -> Unit,
    onSave: () -> Unit,
    onBack: () -> Unit,
    onMovePanel: () -> Unit,
) {
    Card(
        modifier = modifier.widthIn(max = 640.dp),
        shape = RoundedCornerShape(18.dp),
        colors = CardDefaults.cardColors(containerColor = DgrColors.Surface.copy(alpha = 0.94f)),
    ) {
        Column(Modifier.padding(horizontal = 14.dp, vertical = 10.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                IconButton(onClick = onBack) { Icon(DgrIcons.Back, contentDescription = "Back") }
                Text(
                    if (selected != null) "Editing: ${selected.label}" else "Drag a control · tap to select",
                    style = MaterialTheme.typography.titleSmall,
                    modifier = Modifier.weight(1f),
                )
                TextButton(onClick = onMovePanel) { Text("Move panel") }
                TextButton(onClick = onReset) { Text("Reset") }
                Button(onClick = onSave, enabled = dirty) { Text("Save") }
            }
            if (selected != null) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text("Scale ${(selected.scale * 100).toInt()}%", Modifier.width(110.dp), style = MaterialTheme.typography.bodySmall)
                    Slider(
                        value = selected.scale,
                        onValueChange = onScale,
                        valueRange = HudControl.MIN_SCALE..HudControl.MAX_SCALE,
                        modifier = Modifier.weight(1f),
                    )
                }
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text("Opacity ${(selected.opacity * 100).toInt()}%", Modifier.width(110.dp), style = MaterialTheme.typography.bodySmall)
                    Slider(
                        value = selected.opacity,
                        onValueChange = onOpacity,
                        valueRange = HudControl.MIN_OPACITY..HudControl.MAX_OPACITY,
                        modifier = Modifier.weight(1f),
                    )
                }
            } else {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text("Touchpad mouse look", style = MaterialTheme.typography.bodySmall, modifier = Modifier.weight(1f))
                    Switch(checked = layout.lookPadEnabled, onCheckedChange = onLookPad)
                    Spacer(Modifier.size(12.dp))
                    Text("Sensitivity ${"%.1f".format(layout.lookSensitivity)}×", Modifier.width(120.dp), style = MaterialTheme.typography.bodySmall)
                    Slider(
                        value = layout.lookSensitivity,
                        onValueChange = onSensitivity,
                        valueRange = 0.5f..4f,
                        modifier = Modifier.weight(1f),
                    )
                }
            }
        }
    }
}
