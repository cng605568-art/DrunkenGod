package io.github.cng605568art.dgrloader.ui.hud

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.gestures.waitForUpOrCancellation
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import io.github.cng605568art.dgrloader.domain.model.HudControl
import io.github.cng605568art.dgrloader.domain.model.HudControlKind
import io.github.cng605568art.dgrloader.domain.model.HudLayout
import io.github.cng605568art.dgrloader.domain.model.InputBinding
import io.github.cng605568art.dgrloader.domain.model.Keysyms
import io.github.cng605568art.dgrloader.domain.model.MouseButtons
import io.github.cng605568art.dgrloader.input.VirtualInputSink
import io.github.cng605568art.dgrloader.ui.icons.DgrIcons
import io.github.cng605568art.dgrloader.ui.theme.DgrColors
import kotlin.math.roundToInt

private val BUTTON_BASE = 64.dp
private val STICK_ZONE = 200.dp

/**
 * Low-latency translucent touch controls. Used live in the overlay window (with a [sink]) and
 * in the HUD editor (editMode = true, where dragging moves controls instead of sending input).
 *
 *  - Floating analog stick → W/A/S/D
 *  - Buttons → keys / mouse buttons
 *  - Any free area → touchpad-style mouse look; a quick tap = left click
 */
@Composable
fun TouchHud(
    layout: HudLayout,
    sink: VirtualInputSink?,
    modifier: Modifier = Modifier,
    editMode: Boolean = false,
    selectedId: String? = null,
    onSelect: (String) -> Unit = {},
    onMove: (String, Float, Float) -> Unit = { _, _, _ -> },
    collapsed: Boolean = false,
    onToggleCollapsed: (() -> Unit)? = null,
) {
    if (collapsed) {
        Box(modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
            HudToggleButton(collapsed = true, onClick = { onToggleCollapsed?.invoke() })
        }
        return
    }
    BoxWithConstraints(modifier.fillMaxSize()) {
        val widthPx = constraints.maxWidth.toFloat()
        val heightPx = constraints.maxHeight.toFloat()
        val liveSink = if (editMode) null else sink

        if (liveSink != null && layout.lookPadEnabled) {
            LookPad(liveSink, layout.lookSensitivity, Modifier.fillMaxSize())
        }

        layout.controls.forEach { control ->
            key(control.id) {
                HudControlNode(
                    control = control,
                    sink = liveSink,
                    widthPx = widthPx,
                    heightPx = heightPx,
                    editMode = editMode,
                    selected = control.id == selectedId,
                    onSelect = onSelect,
                    onMove = onMove,
                )
            }
        }

        if (onToggleCollapsed != null) {
            Box(Modifier.align(Alignment.TopCenter).padding(top = 6.dp)) {
                HudToggleButton(collapsed = false, onClick = onToggleCollapsed)
            }
        }
    }
}

@Composable
private fun HudControlNode(
    control: HudControl,
    sink: VirtualInputSink?,
    widthPx: Float,
    heightPx: Float,
    editMode: Boolean,
    selected: Boolean,
    onSelect: (String) -> Unit,
    onMove: (String, Float, Float) -> Unit,
) {
    val density = LocalDensity.current
    val base = if (control.kind == HudControlKind.STICK) STICK_ZONE else BUTTON_BASE
    val sizeDp = base * control.scale
    val sizePx = with(density) { sizeDp.toPx() }
    val latest by rememberUpdatedState(control)

    val editModifier = if (editMode) {
        Modifier
            .pointerInput(control.id, widthPx, heightPx) {
                var px = 0f
                var py = 0f
                detectDragGestures(
                    onDragStart = {
                        px = latest.x
                        py = latest.y
                        onSelect(latest.id)
                    },
                ) { change, drag ->
                    change.consume()
                    px = (px + drag.x / widthPx).coerceIn(0f, 1f)
                    py = (py + drag.y / heightPx).coerceIn(0f, 1f)
                    onMove(latest.id, px, py)
                }
            }
            .pointerInput(control.id) { detectTapGestures { onSelect(latest.id) } }
    } else {
        Modifier
    }

    Box(
        Modifier
            .offset {
                IntOffset(
                    (latest.x * widthPx - sizePx / 2f).roundToInt(),
                    (latest.y * heightPx - sizePx / 2f).roundToInt(),
                )
            }
            .size(sizeDp)
            .then(editModifier),
    ) {
        when (control.kind) {
            HudControlKind.STICK -> VirtualStick(control, sink, selected, editMode)
            HudControlKind.BUTTON -> HudButton(control, sink, selected)
        }
    }
}

@Composable
private fun HudButton(control: HudControl, sink: VirtualInputSink?, selected: Boolean) {
    var pressed by remember { mutableStateOf(false) }
    val haptics = LocalHapticFeedback.current
    val input = if (sink == null) {
        Modifier
    } else {
        Modifier.pointerInput(control.id, control.binding) {
            awaitEachGesture {
                awaitFirstDown(requireUnconsumed = false).consume()
                pressed = true
                haptics.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                send(sink, control.binding, true)
                try {
                    waitForUpOrCancellation()?.consume()
                } finally {
                    pressed = false
                    send(sink, control.binding, false)
                }
            }
        }
    }
    Box(
        Modifier
            .fillMaxSize()
            .then(input)
            .graphicsLayer { alpha = control.opacity }
            .clip(CircleShape)
            .background(if (pressed) DgrColors.Primary.copy(alpha = 0.6f) else Color(0x8812141D))
            .border(
                width = if (selected) 3.dp else 2.dp,
                color = if (selected) DgrColors.Secondary else Color.White.copy(alpha = 0.75f),
                shape = CircleShape,
            ),
        contentAlignment = Alignment.Center,
    ) {
        Text(
            control.label,
            color = Color.White,
            fontSize = (13 * control.scale).sp,
            fontWeight = FontWeight.Bold,
            maxLines = 1,
        )
    }
}

@Composable
private fun VirtualStick(control: HudControl, sink: VirtualInputSink?, selected: Boolean, editMode: Boolean) {
    var origin by remember { mutableStateOf<Offset?>(null) }
    var knob by remember { mutableStateOf(Offset.Zero) }
    val wasd = remember(sink) { WasdState(sink) }
    val input = if (sink == null) {
        Modifier
    } else {
        Modifier.pointerInput(control.id) {
            val radius = size.width * RING_FRACTION
            awaitEachGesture {
                val down = awaitFirstDown(requireUnconsumed = false)
                down.consume()
                origin = down.position
                knob = Offset.Zero
                try {
                    while (true) {
                        val event = awaitPointerEvent()
                        val change = event.changes.firstOrNull { it.id == down.id } ?: break
                        if (!change.pressed) {
                            change.consume()
                            break
                        }
                        change.consume()
                        val raw = change.position - (origin ?: change.position)
                        val distance = raw.getDistance()
                        val clamped = if (distance > radius) raw * (radius / distance) else raw
                        knob = clamped
                        wasd.update(clamped.x / radius, clamped.y / radius)
                    }
                } finally {
                    origin = null
                    knob = Offset.Zero
                    wasd.update(0f, 0f)
                }
            }
        }
    }
    Canvas(
        Modifier
            .fillMaxSize()
            .then(input)
            .graphicsLayer { alpha = control.opacity },
    ) {
        val radius = size.width * RING_FRACTION
        val center = origin ?: Offset(size.width / 2f, size.height / 2f)
        if (editMode) {
            drawCircle(
                color = Color.White.copy(alpha = 0.12f),
                radius = size.width / 2f,
                style = Stroke(width = 1.5.dp.toPx()),
            )
        }
        drawCircle(color = Color(0x5512141D), radius = radius, center = center)
        drawCircle(
            color = if (selected) DgrColors.Secondary else Color.White.copy(alpha = 0.7f),
            radius = radius,
            center = center,
            style = Stroke(width = 3.dp.toPx()),
        )
        drawCircle(
            color = DgrColors.Primary.copy(alpha = if (origin != null) 0.9f else 0.55f),
            radius = radius * 0.45f,
            center = center + knob,
        )
    }
}

@Composable
private fun LookPad(sink: VirtualInputSink, sensitivity: Float, modifier: Modifier) {
    val tapSlop = with(LocalDensity.current) { 10.dp.toPx() }
    Box(
        modifier.pointerInput(sensitivity) {
            awaitEachGesture {
                val down = awaitFirstDown(requireUnconsumed = false)
                val startTime = down.uptimeMillis
                var last = down.position
                var travelled = 0f
                var accX = 0f
                var accY = 0f
                while (true) {
                    val event = awaitPointerEvent()
                    val change = event.changes.firstOrNull { it.id == down.id } ?: break
                    if (!change.pressed) {
                        if (travelled < tapSlop && change.uptimeMillis - startTime < TAP_TIMEOUT_MS) {
                            sink.mouseButton(MouseButtons.LEFT, true)
                            sink.mouseButton(MouseButtons.LEFT, false)
                        }
                        change.consume()
                        break
                    }
                    val delta = change.position - last
                    last = change.position
                    travelled += delta.getDistance()
                    accX += delta.x * sensitivity
                    accY += delta.y * sensitivity
                    val dx = accX.toInt()
                    val dy = accY.toInt()
                    accX -= dx
                    accY -= dy
                    if (dx != 0 || dy != 0) sink.mouseMove(dx, dy)
                    change.consume()
                }
            }
        },
    )
}

@Composable
private fun HudToggleButton(collapsed: Boolean, onClick: () -> Unit) {
    Box(
        Modifier
            .size(44.dp)
            .clip(CircleShape)
            .background(Color(0xAA12141D))
            .border(1.5.dp, Color.White.copy(alpha = 0.6f), CircleShape)
            .clickable(onClick = onClick),
        contentAlignment = Alignment.Center,
    ) {
        Icon(
            if (collapsed) DgrIcons.Eye else DgrIcons.EyeOff,
            contentDescription = if (collapsed) "Show touch controls" else "Hide touch controls",
            tint = Color.White,
            modifier = Modifier.size(22.dp),
        )
    }
}

private fun send(sink: VirtualInputSink, binding: InputBinding, pressed: Boolean) {
    when (binding) {
        is InputBinding.Key -> sink.key(binding.keysym, pressed)
        is InputBinding.Mouse -> sink.mouseButton(binding.button, pressed)
        InputBinding.Wasd -> Unit
    }
}

/** Translates stick deflection into held W/A/S/D keys (8-way), pressing/releasing only on change. */
private class WasdState(private val sink: VirtualInputSink?) {
    private val held = mutableSetOf<Int>()

    fun update(x: Float, y: Float) {
        val wanted = buildSet {
            if (y < -THRESHOLD) add(Keysyms.KEY_W)
            if (y > THRESHOLD) add(Keysyms.KEY_S)
            if (x < -THRESHOLD) add(Keysyms.KEY_A)
            if (x > THRESHOLD) add(Keysyms.KEY_D)
        }
        (held - wanted).forEach { sink?.key(it, false) }
        (wanted - held).forEach { sink?.key(it, true) }
        held.clear()
        held.addAll(wanted)
    }

    private companion object {
        const val THRESHOLD = 0.35f
    }
}

private const val RING_FRACTION = 0.28f
private const val TAP_TIMEOUT_MS = 250L
