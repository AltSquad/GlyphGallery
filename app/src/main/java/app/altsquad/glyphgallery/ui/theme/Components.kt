package app.altsquad.glyphgallery.ui.theme

import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.spring
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
import androidx.compose.material3.Text
import androidx.compose.foundation.border
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.offset
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import app.altsquad.glyphgallery.model.EffectsConfig
import app.altsquad.glyphgallery.model.GlyphDevice
import app.altsquad.glyphgallery.model.GlyphFrameData
import app.altsquad.glyphgallery.model.GlyphMatrixMask
import app.altsquad.glyphgallery.model.PlaybackDirection
import kotlinx.coroutines.delay
import kotlin.math.PI
import kotlin.math.roundToInt

/** MD3 Expressive segmented card shape: 24.dp outer corners, 6.dp inner corners. */
fun segmentedShape(index: Int, count: Int): Shape = when {
    count <= 1 -> RoundedCornerShape(24.dp)
    index == 0 -> RoundedCornerShape(topStart = 24.dp, topEnd = 24.dp, bottomStart = 6.dp, bottomEnd = 6.dp)
    index == count - 1 -> RoundedCornerShape(topStart = 6.dp, topEnd = 6.dp, bottomStart = 24.dp, bottomEnd = 24.dp)
    else -> RoundedCornerShape(6.dp)
}

@Composable
fun SectionLabel(text: String, modifier: Modifier = Modifier) {
    Text(
        text = text,
        style = MaterialTheme.typography.labelLarge,
        color = MaterialTheme.colorScheme.primary,
        fontWeight = FontWeight.SemiBold,
        modifier = modifier.padding(start = 8.dp, top = 16.dp, bottom = 8.dp)
    )
}

@Composable
fun SegmentedCard(
    index: Int,
    count: Int,
    modifier: Modifier = Modifier,
    color: Color = MaterialTheme.colorScheme.surfaceContainerHigh,
    onClick: (() -> Unit)? = null,
    content: @Composable () -> Unit
) {
    val shape = segmentedShape(index, count)
    Surface(
        modifier = modifier
            .fillMaxWidth()
            .then(if (onClick != null) Modifier.clip(shape).clickable(onClick = onClick) else Modifier),
        shape = shape,
        color = color
    ) {
        content()
    }
}

@Composable
fun ExpressiveSwitch(
    checked: Boolean,
    onCheckedChange: (Boolean) -> Unit,
    modifier: Modifier = Modifier
) {
    if (LocalUseNothingSwitch.current) {
        val bg = MaterialTheme.colorScheme.background
        val isDark = (0.299f * bg.red + 0.587f * bg.green + 0.114f * bg.blue) < 0.5f
        val trackColor by animateColorAsState(
            targetValue = if (checked) MaterialTheme.colorScheme.onSurface
            else MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.25f),
            label = "nothingTrack"
        )
        val thumbOffset by animateDpAsState(
            targetValue = if (checked) 14.dp else 2.dp,
            animationSpec = spring(dampingRatio = Spring.DampingRatioLowBouncy, stiffness = Spring.StiffnessMediumLow),
            label = "nothingThumbOffset"
        )
        val thumbColor = if (isDark) {
            lerp(MaterialTheme.colorScheme.surfaceContainerLowest, MaterialTheme.colorScheme.surfaceContainer, 0.35f)
        } else {
            MaterialTheme.colorScheme.surfaceContainerLowest
        }
        Box(
            modifier = modifier
                .size(width = 42.dp, height = 30.dp)
                .clip(CircleShape)
                .background(trackColor)
                .clickable(
                    interactionSource = remember { MutableInteractionSource() },
                    indication = null
                ) { onCheckedChange(!checked) },
            contentAlignment = Alignment.CenterStart
        ) {
            Box(
                modifier = Modifier
                    .offset(x = thumbOffset)
                    .size(26.dp)
                    .clip(CircleShape)
                    .background(thumbColor)
            )
        }
        return
    }
    Switch(
        checked = checked,
        onCheckedChange = onCheckedChange,
        modifier = modifier,
        colors = SwitchDefaults.colors(
            checkedThumbColor = MaterialTheme.colorScheme.onPrimary,
            checkedTrackColor = MaterialTheme.colorScheme.primary,
            checkedIconColor = MaterialTheme.colorScheme.primary,
            uncheckedThumbColor = MaterialTheme.colorScheme.outline,
            uncheckedTrackColor = MaterialTheme.colorScheme.surfaceContainerHighest,
            uncheckedBorderColor = MaterialTheme.colorScheme.outline,
            uncheckedIconColor = MaterialTheme.colorScheme.surfaceContainerHighest
        ),
        thumbContent = {
            Icon(
                imageVector = if (checked) Icons.Rounded.Check else Icons.Rounded.Close,
                contentDescription = null,
                modifier = Modifier.size(SwitchDefaults.IconSize)
            )
        }
    )
}

@Composable
fun ExpressivePillTabs(
    titles: List<String>,
    selectedIndex: Int,
    onSelect: (Int) -> Unit,
    modifier: Modifier = Modifier
) {
    Row(
        modifier = modifier
            .fillMaxWidth()
            .clip(CircleShape)
            .background(MaterialTheme.colorScheme.surfaceContainer)
            .padding(4.dp),
        horizontalArrangement = Arrangement.spacedBy(4.dp)
    ) {
        titles.forEachIndexed { idx, title ->
            val selected = idx == selectedIndex
            val bg by animateColorAsState(
                targetValue = if (selected) MaterialTheme.colorScheme.primaryContainer else Color.Transparent,
                animationSpec = spring(stiffness = Spring.StiffnessMediumLow),
                label = "pillBg"
            )
            val fg by animateColorAsState(
                targetValue = if (selected) MaterialTheme.colorScheme.onPrimaryContainer else MaterialTheme.colorScheme.onSurfaceVariant,
                label = "pillFg"
            )
            val radius by animateDpAsState(
                targetValue = if (selected) 28.dp else 14.dp,
                animationSpec = spring(dampingRatio = Spring.DampingRatioNoBouncy, stiffness = Spring.StiffnessMedium),
                label = "pillRadius"
            )
            val horizontalPad = if (titles.size > 4) 2.dp else 6.dp
            val labelStyle = if (titles.size > 4) {
                MaterialTheme.typography.labelMedium
            } else {
                MaterialTheme.typography.labelLarge
            }
            Box(
                modifier = Modifier
                    .weight(1f)
                    .clip(RoundedCornerShape(radius.coerceAtLeast(0.dp)))
                    .background(bg)
                    .clickable { onSelect(idx) }
                    .padding(vertical = 10.dp, horizontal = horizontalPad),
                contentAlignment = Alignment.Center
            ) {
                Text(
                    text = title,
                    color = fg,
                    style = labelStyle,
                    fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Medium,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }
        }
    }
}

/**
 * Circular Nothing-style LED Matrix preview renderer.
 * Supports both animated playback and interactive drawing (when [onCellInteract] is provided).
 */
@Composable
fun GlyphMatrixCanvas(
    device: GlyphDevice,
    frames: List<GlyphFrameData>,
    modifier: Modifier = Modifier,
    isPlaying: Boolean = true,
    fixedFrameIndex: Int? = null,
    onionFrame: GlyphFrameData? = null,
    speed: Float = 1f,
    direction: PlaybackDirection = PlaybackDirection.FORWARD,
    effects: EffectsConfig = EffectsConfig(),
    ledGapFactor: Float = 0.22f,
    showOffLeds: Boolean = true,
    showGlow: Boolean = true,
    discColor: Color = Color(0xFF0A0A0C),
    ledColor: Color = Color(0xFFF6F6F8),
    offLedColor: Color = Color(0xFF232328),
    innerPadding: Dp = 8.dp,
    onDragStart: (() -> Unit)? = null,
    onCellInteract: ((x: Int, y: Int) -> Unit)? = null
) {
    var frameIdx by remember(frames, direction) { mutableIntStateOf(0) }
    var pingDir by remember { mutableIntStateOf(1) }
    var breathePhase by remember { mutableStateOf(0f) }

    val activeIdx = fixedFrameIndex ?: frameIdx.coerceIn(0, (frames.size - 1).coerceAtLeast(0))

    LaunchedEffect(frames, isPlaying, fixedFrameIndex, speed, direction, effects.breathe) {
        if (fixedFrameIndex != null || !isPlaying || (frames.size <= 1 && !effects.breathe)) return@LaunchedEffect
        while (true) {
            val current = frames.getOrNull(frameIdx.coerceIn(0, frames.lastIndex)) ?: break
            val waitMs = (current.d / speed.coerceIn(0.25f, 3f)).roundToInt().coerceIn(20, 4000)
            delay(waitMs.toLong())
            breathePhase += (PI.toFloat() / 10f)
            if (frames.size > 1) {
                when (direction) {
                    PlaybackDirection.FORWARD -> frameIdx = (frameIdx + 1) % frames.size
                    PlaybackDirection.REVERSE -> frameIdx = if (frameIdx - 1 < 0) frames.lastIndex else frameIdx - 1
                    PlaybackDirection.PING_PONG -> {
                        var next = frameIdx + pingDir
                        if (next >= frames.size) {
                            pingDir = -1
                            next = (frames.size - 2).coerceAtLeast(0)
                        } else if (next < 0) {
                            pingDir = 1
                            next = 1.coerceAtMost(frames.lastIndex)
                        }
                        frameIdx = next
                    }
                }
            }
        }
    }

    val rawFrame = frames.getOrNull(activeIdx) ?: GlyphMatrixMask.blankFrame(device)
    val displayFrame = remember(rawFrame, device, effects, breathePhase) {
        GlyphMatrixMask.applyEffects(rawFrame, device, effects, breathePhase)
    }

    val coords = remember(device) { GlyphMatrixMask.coordsFor(device) }
    val side = device.side

    val interactiveModifier = if (onCellInteract != null) {
        Modifier
            .pointerInput(device, onCellInteract) {
                detectTapGestures { offset ->
                    val pad = innerPadding.toPx()
                    val usable = (size.width.coerceAtMost(size.height) - pad * 2f).coerceAtLeast(1f)
                    val step = usable / side
                    val ox = (size.width - usable) / 2f
                    val oy = (size.height - usable) / 2f
                    val gx = ((offset.x - ox) / step).toInt()
                    val gy = ((offset.y - oy) / step).toInt()
                    if (GlyphMatrixMask.ledIndex(device, gx, gy) >= 0) {
                        onDragStart?.invoke()
                        onCellInteract(gx, gy)
                    }
                }
            }
            .pointerInput(device, onCellInteract) {
                detectDragGestures(
                    onDragStart = { offset ->
                        val pad = innerPadding.toPx()
                        val usable = (size.width.coerceAtMost(size.height) - pad * 2f).coerceAtLeast(1f)
                        val step = usable / side
                        val ox = (size.width - usable) / 2f
                        val oy = (size.height - usable) / 2f
                        val gx = ((offset.x - ox) / step).toInt()
                        val gy = ((offset.y - oy) / step).toInt()
                        onDragStart?.invoke()
                        if (GlyphMatrixMask.ledIndex(device, gx, gy) >= 0) {
                            onCellInteract(gx, gy)
                        }
                    },
                    onDrag = { change, _ ->
                        change.consume()
                        val offset = change.position
                        val pad = innerPadding.toPx()
                        val usable = (size.width.coerceAtMost(size.height) - pad * 2f).coerceAtLeast(1f)
                        val step = usable / side
                        val ox = (size.width - usable) / 2f
                        val oy = (size.height - usable) / 2f
                        val gx = ((offset.x - ox) / step).toInt()
                        val gy = ((offset.y - oy) / step).toInt()
                        if (GlyphMatrixMask.ledIndex(device, gx, gy) >= 0) {
                            onCellInteract(gx, gy)
                        }
                    }
                )
            }
    } else Modifier

    val useMonetMatrix = LocalUseMonetMatrix.current
    val resolvedDiscColor = if (useMonetMatrix && discColor == Color(0xFF0A0A0C)) {
        lerp(MaterialTheme.colorScheme.surfaceContainerLowest, MaterialTheme.colorScheme.primaryContainer, 0.32f)
    } else discColor
    val resolvedLedColor = if (useMonetMatrix && ledColor == Color(0xFFF6F6F8)) {
        lerp(MaterialTheme.colorScheme.onSurface, MaterialTheme.colorScheme.primary, 0.20f)
    } else ledColor
    val resolvedOffLedColor = if (useMonetMatrix && offLedColor == Color(0xFF232328)) {
        MaterialTheme.colorScheme.onSurface.copy(alpha = 0.14f)
    } else offLedColor

    Box(
        modifier = modifier
            .aspectRatio(1f)
            .clip(CircleShape)
            .background(resolvedDiscColor)
            .then(interactiveModifier),
        contentAlignment = Alignment.Center
    ) {
        Canvas(modifier = Modifier.fillMaxSize()) {
            if (side <= 0 || size.width <= 0f || size.height <= 0f) return@Canvas
            val pad = innerPadding.toPx()
            val usable = (size.width.coerceAtMost(size.height) - pad * 2f).coerceAtLeast(1f)
            val step = usable / side
            val radius = (step * (1f - ledGapFactor.coerceIn(0.05f, 0.55f)) * 0.5f).coerceAtLeast(1f)
            val ox = (size.width - usable) / 2f
            val oy = (size.height - usable) / 2f

            val pixels = displayFrame.p
            val onion = onionFrame?.p

            for (i in coords.indices) {
                val (gx, gy) = coords[i]
                val cx = ox + (gx + 0.5f) * step
                val cy = oy + (gy + 0.5f) * step
                val bright = pixels.getOrElse(i) { 0 }.coerceIn(0, 255)
                val onionBright = onion?.getOrElse(i) { 0 } ?: 0

                if (bright == 0) {
                    if (onionBright > 30) {
                        drawCircle(
                            color = resolvedLedColor.copy(alpha = 0.16f),
                            radius = radius,
                            center = Offset(cx, cy)
                        )
                    } else if (showOffLeds) {
                        drawCircle(
                            color = resolvedOffLedColor,
                            radius = radius * 0.88f,
                            center = Offset(cx, cy)
                        )
                    }
                } else {
                    val alpha = (bright / 255f).coerceIn(0.08f, 1f)
                    if (showGlow && bright > 110) {
                        drawCircle(
                            color = resolvedLedColor.copy(alpha = alpha * 0.22f),
                            radius = radius * 1.48f,
                            center = Offset(cx, cy)
                        )
                    }
                    drawCircle(
                        color = resolvedLedColor.copy(alpha = alpha),
                        radius = radius,
                        center = Offset(cx, cy)
                    )
                }
            }
        }
    }
}

@Composable
fun SegmentedSettingRow(
    index: Int,
    count: Int,
    title: String,
    subtitle: String? = null,
    leadingIcon: @Composable (() -> Unit)? = null,
    trailing: @Composable (() -> Unit)? = null,
    onClick: (() -> Unit)? = null
) {
    SegmentedCard(index = index, count = count, onClick = onClick) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 16.dp, vertical = 14.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            if (leadingIcon != null) {
                leadingIcon()
                Spacer(Modifier.width(14.dp))
            }
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = title,
                    style = MaterialTheme.typography.bodyLarge,
                    fontWeight = FontWeight.Medium,
                    color = MaterialTheme.colorScheme.onSurface
                )
                if (!subtitle.isNullOrBlank()) {
                    Text(
                        text = subtitle,
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }
            if (trailing != null) {
                Spacer(Modifier.width(12.dp))
                trailing()
            }
        }
    }
}
