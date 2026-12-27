package com.antigravity.remote.shell.ui

import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Palette
import androidx.compose.material.icons.rounded.UnfoldMore
import androidx.compose.material3.Button
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import com.antigravity.remote.shell.ui.theme.LiquidGlassDialog
import com.antigravity.remote.shell.ui.theme.LiquidGlassLevel
import com.antigravity.remote.shell.ui.theme.LiquidGlassSurface
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.clipPath
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.positionInWindow
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import com.antigravity.remote.shell.R
import com.antigravity.remote.shell.data.ColorMath
import com.antigravity.remote.shell.data.HsvColor
import com.antigravity.remote.shell.data.RemoteAccount
import com.antigravity.remote.shell.i18n.appString
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlin.math.hypot
import kotlin.math.roundToInt

private enum class MagnifierTarget {
  SV_PANEL,
  HUE_BAR,
}

private enum class ColorReadoutFormat {
  HEX,
  RGB,
  HSL,
}

private val CHROME_HUE_STOPS = listOf(
  Color(0xFFFF0000),
  Color(0xFFFFFF00),
  Color(0xFF00FF00),
  Color(0xFF00FFFF),
  Color(0xFF0000FF),
  Color(0xFFFF00FF),
  Color(0xFFFF0000),
)

private val CHROME_QUICK_SWATCHES = (RemoteAccount.ACCENT_PALETTE + listOf(
  "#06B6D4",
  "#6366F1",
  "#F43F5E",
  "#84CC16",
)).distinct()

/**
 * Chrome DevTools-inspired color picker dialog featuring a 2D Saturation-Value gradient,
 * rainbow Hue spectrum bar, HEX/RGB/HSL readout switcher, Before/After swatch, and a
 * floating 2.5x optical follow-finger magnifier loupe shown during hold or drag.
 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
fun ChromeColorPickerDialog(
  initialHex: String,
  onDismiss: () -> Unit,
  onConfirm: (String) -> Unit,
) {
  val density = LocalDensity.current
  val haptics = LocalHapticFeedback.current
  val scope = rememberCoroutineScope()

  val initialRgb = remember(initialHex) {
    ColorMath.parseHexToRgb(initialHex) ?: ColorMath.parseHexToRgb("#4C8DF6")!!
  }
  val initialColor = Color(initialRgb.r, initialRgb.g, initialRgb.b)
  var hsv by remember(initialHex) {
    mutableStateOf(ColorMath.rgbToHsv(initialRgb.r, initialRgb.g, initialRgb.b))
  }
  var hexInput by remember(initialHex) {
    mutableStateOf(ColorMath.rgbToHex(initialRgb.r, initialRgb.g, initialRgb.b))
  }
  var readoutFormat by remember { mutableStateOf(ColorReadoutFormat.HEX) }

  // Root and sub-panel window positions for clipping-free magnifier placement
  var dialogRootOriginInWindow by remember { mutableStateOf(Offset.Zero) }
  var dialogRootSizePx by remember { mutableStateOf(IntSize.Zero) }
  var svOriginInWindow by remember { mutableStateOf(Offset.Zero) }
  var hueOriginInWindow by remember { mutableStateOf(Offset.Zero) }

  var showMagnifier by remember { mutableStateOf(false) }
  var magnifierTarget by remember { mutableStateOf(MagnifierTarget.SV_PANEL) }
  var magnifierAnchorInDialog by remember { mutableStateOf(Offset.Zero) }
  var activeTouchToken by remember { mutableIntStateOf(0) }

  val currentRgb = ColorMath.hsvToRgb(hsv.hue, hsv.saturation, hsv.value)
  val currentColor = Color(currentRgb.r, currentRgb.g, currentRgb.b)
  val currentHex = ColorMath.rgbToHex(currentRgb.r, currentRgb.g, currentRgb.b)
  val currentHsl = ColorMath.rgbToHsl(currentRgb.r, currentRgb.g, currentRgb.b)
  val pureHueRgb = ColorMath.hsvToRgb(hsv.hue, 1f, 1f)
  val pureHueColor = Color(pureHueRgb.r, pureHueRgb.g, pureHueRgb.b)

  val loupeScale by animateFloatAsState(
    targetValue = if (showMagnifier) 1f else 0.72f,
    animationSpec = spring(dampingRatio = 0.78f, stiffness = 520f),
    label = "loupeScale",
  )
  val loupeAlpha by animateFloatAsState(
    targetValue = if (showMagnifier) 1f else 0f,
    animationSpec = spring(dampingRatio = 1f, stiffness = 600f),
    label = "loupeAlpha",
  )

  fun updateHsvFromTouch(nextHsv: HsvColor) {
    hsv = nextHsv
    hexInput = ColorMath.hsvToHex(nextHsv)
  }

  LiquidGlassDialog(
    onDismissRequest = onDismiss,
    properties = DialogProperties(
      usePlatformDefaultWidth = false,
      dismissOnClickOutside = true,
    ),
    maxHeightFraction = 0.94f,
    verticalPadding = 8.dp,
  ) {
    // Full-screen overlay Box so the floating magnifier loupe never gets clipped by card bounds
    Box(
      modifier = Modifier
        .fillMaxSize()
        .onGloballyPositioned { coords ->
          dialogRootOriginInWindow = coords.positionInWindow()
          dialogRootSizePx = coords.size
        }
        .clickable(
          interactionSource = remember { MutableInteractionSource() },
          indication = null,
          onClick = onDismiss,
        ),
      contentAlignment = Alignment.Center,
    ) {
      LiquidGlassSurface(
        cornerRadius = 22.dp,
        level = LiquidGlassLevel.DIALOG,
        fallbackColor = MaterialTheme.colorScheme.surface,
        fallbackTonalElevation = 10.dp,
        fallbackShadowElevation = 14.dp,
        fallbackBorder = BorderStroke(1.dp, MaterialTheme.colorScheme.outline.copy(alpha = 0.45f)),
        modifier = Modifier
          .fillMaxWidth()
          .padding(horizontal = 16.dp, vertical = 10.dp)
          .clickable(
            interactionSource = remember { MutableInteractionSource() },
            indication = null,
            onClick = {},
          ),
      ) {
        Column(
          modifier = Modifier
            .padding(horizontal = 16.dp, vertical = 14.dp)
            .verticalScroll(rememberScrollState()),
        ) {
          // Header
          Row(
            verticalAlignment = Alignment.CenterVertically,
            modifier = Modifier.fillMaxWidth(),
          ) {
            Icon(
              imageVector = Icons.Rounded.Palette,
              contentDescription = null,
              tint = currentColor,
              modifier = Modifier.size(22.dp),
            )
            Spacer(Modifier.width(8.dp))
            Text(
              text = appString(R.string.color_picker_title),
              style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.Bold),
              modifier = Modifier.weight(1f),
            )
            Surface(
              shape = RoundedCornerShape(999.dp),
              color = currentColor.copy(alpha = 0.16f),
              border = BorderStroke(1.dp, currentColor.copy(alpha = 0.65f)),
            ) {
              Text(
                text = currentHex,
                style = MaterialTheme.typography.labelMedium.copy(
                  fontFamily = FontFamily.Monospace,
                  fontWeight = FontWeight.Bold,
                ),
                color = MaterialTheme.colorScheme.onSurface,
                modifier = Modifier.padding(horizontal = 10.dp, vertical = 4.dp),
              )
            }
          }

          Spacer(Modifier.height(8.dp))

          // 2D Saturation-Value Chrome Gradient Canvas
          Box(
            modifier = Modifier
              .fillMaxWidth()
              .height(184.dp)
              .clip(RoundedCornerShape(14.dp))
              .border(1.dp, MaterialTheme.colorScheme.outline.copy(alpha = 0.55f), RoundedCornerShape(14.dp))
              .onGloballyPositioned { coords ->
                svOriginInWindow = coords.positionInWindow()
              }
              .pointerInput(Unit) {
                val dragSlopPx = with(density) { 3.dp.toPx() }
                awaitEachGesture {
                  val down = awaitFirstDown(requireUnconsumed = false)
                  down.consume()

                  val w = size.width.toFloat().coerceAtLeast(1f)
                  val h = size.height.toFloat().coerceAtLeast(1f)
                  fun applySvPoint(pos: Offset) {
                    val cx = pos.x.coerceIn(0f, w)
                    val cy = pos.y.coerceIn(0f, h)
                    updateHsvFromTouch(
                      hsv.copy(
                        saturation = (cx / w).coerceIn(0f, 1f),
                        value = (1f - cy / h).coerceIn(0f, 1f),
                      ),
                    )
                    magnifierTarget = MagnifierTarget.SV_PANEL
                    magnifierAnchorInDialog = Offset(
                      x = svOriginInWindow.x - dialogRootOriginInWindow.x + cx,
                      y = svOriginInWindow.y - dialogRootOriginInWindow.y + cy,
                    )
                  }

                  applySvPoint(down.position)
                  activeTouchToken += 1
                  val myToken = activeTouchToken
                  var movedPastSlop = false
                  val holdJob = scope.launch {
                    delay(90L)
                    if (activeTouchToken == myToken && !showMagnifier) {
                      showMagnifier = true
                      haptics.performHapticFeedback(HapticFeedbackType.LongPress)
                    }
                  }

                  try {
                    while (true) {
                      val event = awaitPointerEvent()
                      val change = event.changes.firstOrNull { it.id == down.id }
                        ?: event.changes.firstOrNull()
                        ?: break
                      if (!change.pressed) {
                        change.consume()
                        break
                      }
                      change.consume()
                      applySvPoint(change.position)
                      if (!movedPastSlop) {
                        val dist = hypot(
                          change.position.x - down.position.x,
                          change.position.y - down.position.y,
                        )
                        if (dist > dragSlopPx) {
                          movedPastSlop = true
                          if (!showMagnifier) {
                            showMagnifier = true
                          }
                        }
                      }
                    }
                  } finally {
                    holdJob.cancel()
                    if (activeTouchToken == myToken) {
                      showMagnifier = false
                    }
                  }
                }
              },
          ) {
            Canvas(modifier = Modifier.fillMaxSize()) {
              drawRect(brush = Brush.horizontalGradient(listOf(Color.White, pureHueColor)))
              drawRect(brush = Brush.verticalGradient(listOf(Color.Transparent, Color.Black)))

              val markerX = (hsv.saturation.coerceIn(0f, 1f) * size.width)
              val markerY = ((1f - hsv.value.coerceIn(0f, 1f)) * size.height)
              val center = Offset(markerX, markerY)
              drawCircle(
                color = Color.Black.copy(alpha = 0.55f),
                radius = 10.dp.toPx(),
                center = center,
                style = Stroke(width = 3.dp.toPx()),
              )
              drawCircle(
                color = Color.White,
                radius = 8.5.dp.toPx(),
                center = center,
                style = Stroke(width = 2.dp.toPx()),
              )
              drawCircle(
                color = currentColor,
                radius = 6.dp.toPx(),
                center = center,
              )
            }
          }

          Spacer(Modifier.height(8.dp))

          // Chrome Rainbow Hue Spectrum Bar
          Box(
            modifier = Modifier
              .fillMaxWidth()
              .height(34.dp)
              .onGloballyPositioned { coords ->
                hueOriginInWindow = coords.positionInWindow()
              }
              .pointerInput(Unit) {
                val dragSlopPx = with(density) { 3.dp.toPx() }
                awaitEachGesture {
                  val down = awaitFirstDown(requireUnconsumed = false)
                  down.consume()

                  val w = size.width.toFloat().coerceAtLeast(1f)
                  val centerY = size.height / 2f
                  fun applyHuePoint(pos: Offset) {
                    val cx = pos.x.coerceIn(0f, w)
                    val newHue = ((cx / w) * 360f).coerceIn(0f, 360f)
                    updateHsvFromTouch(hsv.copy(hue = newHue))
                    magnifierTarget = MagnifierTarget.HUE_BAR
                    magnifierAnchorInDialog = Offset(
                      x = hueOriginInWindow.x - dialogRootOriginInWindow.x + cx,
                      y = hueOriginInWindow.y - dialogRootOriginInWindow.y + centerY,
                    )
                  }

                  applyHuePoint(down.position)
                  activeTouchToken += 1
                  val myToken = activeTouchToken
                  var movedPastSlop = false
                  val holdJob = scope.launch {
                    delay(90L)
                    if (activeTouchToken == myToken && !showMagnifier) {
                      showMagnifier = true
                      haptics.performHapticFeedback(HapticFeedbackType.LongPress)
                    }
                  }

                  try {
                    while (true) {
                      val event = awaitPointerEvent()
                      val change = event.changes.firstOrNull { it.id == down.id }
                        ?: event.changes.firstOrNull()
                        ?: break
                      if (!change.pressed) {
                        change.consume()
                        break
                      }
                      change.consume()
                      applyHuePoint(change.position)
                      if (!movedPastSlop) {
                        val dist = hypot(
                          change.position.x - down.position.x,
                          change.position.y - down.position.y,
                        )
                        if (dist > dragSlopPx) {
                          movedPastSlop = true
                          if (!showMagnifier) {
                            showMagnifier = true
                          }
                        }
                      }
                    }
                  } finally {
                    holdJob.cancel()
                    if (activeTouchToken == myToken) {
                      showMagnifier = false
                    }
                  }
                }
              },
            contentAlignment = Alignment.Center,
          ) {
            Canvas(modifier = Modifier.fillMaxSize()) {
              val barHeight = 16.dp.toPx()
              val barTop = (size.height - barHeight) / 2f
              drawRoundRect(
                brush = Brush.horizontalGradient(CHROME_HUE_STOPS),
                topLeft = Offset(0f, barTop),
                size = Size(size.width, barHeight),
                cornerRadius = CornerRadius(barHeight / 2f, barHeight / 2f),
              )
              drawRoundRect(
                color = Color.White.copy(alpha = 0.28f),
                topLeft = Offset(0f, barTop),
                size = Size(size.width, barHeight),
                cornerRadius = CornerRadius(barHeight / 2f, barHeight / 2f),
                style = Stroke(width = 1.dp.toPx()),
              )

              val thumbRadius = 11.dp.toPx()
              val thumbX = ((hsv.hue / 360f).coerceIn(0f, 1f) * size.width)
                .coerceIn(thumbRadius, (size.width - thumbRadius).coerceAtLeast(thumbRadius))
              val thumbCenter = Offset(thumbX, size.height / 2f)
              drawCircle(
                color = Color.Black.copy(alpha = 0.4f),
                radius = thumbRadius + 1.5.dp.toPx(),
                center = thumbCenter,
              )
              drawCircle(
                color = Color.White,
                radius = thumbRadius,
                center = thumbCenter,
              )
              drawCircle(
                color = pureHueColor,
                radius = thumbRadius - 2.5.dp.toPx(),
                center = thumbCenter,
              )
            }
          }

          Text(
            text = appString(R.string.color_picker_hint),
            style = MaterialTheme.typography.labelSmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
          )

          Spacer(Modifier.height(8.dp))

          // Before/After Swatch + HEX / RGB / HSL Switcher Row
          Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(10.dp),
          ) {
            Box(
              modifier = Modifier
                .size(46.dp)
                .clip(RoundedCornerShape(12.dp))
                .border(1.dp, MaterialTheme.colorScheme.outline.copy(alpha = 0.6f), RoundedCornerShape(12.dp)),
            ) {
              Canvas(modifier = Modifier.fillMaxSize()) {
                drawRect(
                  color = initialColor,
                  topLeft = Offset.Zero,
                  size = Size(size.width / 2f, size.height),
                )
                drawRect(
                  color = currentColor,
                  topLeft = Offset(size.width / 2f, 0f),
                  size = Size(size.width / 2f, size.height),
                )
              }
            }

            when (readoutFormat) {
              ColorReadoutFormat.HEX -> {
                OutlinedTextField(
                  value = hexInput,
                  onValueChange = { raw ->
                    hexInput = raw
                    val parsed = ColorMath.parseHexToRgb(raw)
                    if (parsed != null) {
                      hsv = ColorMath.rgbToHsv(parsed.r, parsed.g, parsed.b)
                    }
                  },
                  label = { Text(appString(R.string.color_picker_hex_label)) },
                  singleLine = true,
                  textStyle = MaterialTheme.typography.bodyMedium.copy(
                    fontFamily = FontFamily.Monospace,
                    fontWeight = FontWeight.SemiBold,
                  ),
                  modifier = Modifier.weight(1f),
                )
              }

              ColorReadoutFormat.RGB -> {
                Row(
                  modifier = Modifier.weight(1f),
                  horizontalArrangement = Arrangement.spacedBy(6.dp),
                ) {
                  ChannelBadge("R", currentRgb.r.toString(), Modifier.weight(1f))
                  ChannelBadge("G", currentRgb.g.toString(), Modifier.weight(1f))
                  ChannelBadge("B", currentRgb.b.toString(), Modifier.weight(1f))
                }
              }

              ColorReadoutFormat.HSL -> {
                Row(
                  modifier = Modifier.weight(1f),
                  horizontalArrangement = Arrangement.spacedBy(6.dp),
                ) {
                  ChannelBadge("H", "${currentHsl.h}°", Modifier.weight(1f))
                  ChannelBadge("S", "${currentHsl.s}%", Modifier.weight(1f))
                  ChannelBadge("L", "${currentHsl.l}%", Modifier.weight(1f))
                }
              }
            }

            Column(horizontalAlignment = Alignment.CenterHorizontally) {
              IconButton(
                onClick = {
                  readoutFormat = when (readoutFormat) {
                    ColorReadoutFormat.HEX -> ColorReadoutFormat.RGB
                    ColorReadoutFormat.RGB -> ColorReadoutFormat.HSL
                    ColorReadoutFormat.HSL -> ColorReadoutFormat.HEX
                  }
                },
                modifier = Modifier.size(36.dp),
              ) {
                Icon(
                  imageVector = Icons.Rounded.UnfoldMore,
                  contentDescription = null,
                )
              }
              Text(
                text = readoutFormat.name,
                style = MaterialTheme.typography.labelSmall.copy(
                  fontSize = 10.sp,
                  fontWeight = FontWeight.Bold,
                ),
                color = MaterialTheme.colorScheme.onSurfaceVariant,
              )
            }
          }

          Spacer(Modifier.height(8.dp))

          // Quick Swatches
          Text(
            text = appString(R.string.color_picker_presets),
            style = MaterialTheme.typography.labelSmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
          )
          Spacer(Modifier.height(6.dp))
          FlowRow(
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp),
          ) {
            CHROME_QUICK_SWATCHES.forEach { hex ->
              val swatchColor = parseHexColor(hex)
              val isSelected = hex.equals(currentHex, ignoreCase = true)
              Box(
                modifier = Modifier
                  .size(26.dp)
                  .clip(CircleShape)
                  .background(swatchColor)
                  .border(
                    width = if (isSelected) 2.5.dp else 1.dp,
                    color = if (isSelected) MaterialTheme.colorScheme.onSurface else Color.White.copy(alpha = 0.25f),
                    shape = CircleShape,
                  )
                  .clickable {
                    val rgb = ColorMath.parseHexToRgb(hex) ?: return@clickable
                    hsv = ColorMath.rgbToHsv(rgb.r, rgb.g, rgb.b)
                    hexInput = ColorMath.rgbToHex(rgb.r, rgb.g, rgb.b)
                  },
              )
            }
          }

          Spacer(Modifier.height(10.dp))

          // Footer Buttons
          Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.End,
            verticalAlignment = Alignment.CenterVertically,
          ) {
            TextButton(onClick = onDismiss) {
              Text(appString(R.string.action_cancel))
            }
            Spacer(Modifier.width(8.dp))
            Button(
              onClick = { onConfirm(currentHex) },
              contentPadding = PaddingValues(horizontal = 14.dp, vertical = 8.dp),
            ) {
              Box(
                modifier = Modifier
                  .size(12.dp)
                  .clip(CircleShape)
                  .background(currentColor)
                  .border(1.dp, Color.White.copy(alpha = 0.85f), CircleShape),
              )
              Spacer(Modifier.width(6.dp))
              Text(appString(R.string.color_picker_apply))
            }
          }
        }
      }

      // Floating Follow-Finger Optical Magnifier Loupe
      if (loupeAlpha > 0.01f && dialogRootSizePx.width > 0) {
        val loupeWidthPx = with(density) { 104.dp.toPx() }
        val loupeHeightPx = with(density) { 126.dp.toPx() }
        val fingerClearancePx = with(density) { 26.dp.toPx() }
        val horizontalMarginPx = with(density) { 6.dp.toPx() }

        val targetLeftPx = (magnifierAnchorInDialog.x - loupeWidthPx / 2f)
          .coerceIn(horizontalMarginPx, (dialogRootSizePx.width - loupeWidthPx - horizontalMarginPx).coerceAtLeast(horizontalMarginPx))
        val targetTopPx = (magnifierAnchorInDialog.y - loupeHeightPx - fingerClearancePx)
          .coerceAtLeast(with(density) { 8.dp.toPx() })

        ColorMagnifierLoupe(
          hsv = hsv,
          currentColor = currentColor,
          currentHex = currentHex,
          isLightSample = ColorMath.isLightColor(currentRgb),
          target = magnifierTarget,
          modifier = Modifier
            .align(Alignment.TopStart)
            .offset { IntOffset(targetLeftPx.roundToInt(), targetTopPx.roundToInt()) }
            .graphicsLayer {
              scaleX = loupeScale
              scaleY = loupeScale
              alpha = loupeAlpha
            },
        )
      }
    }
  }
}

@Composable
private fun ChannelBadge(
  label: String,
  value: String,
  modifier: Modifier = Modifier,
) {
  Surface(
    shape = RoundedCornerShape(10.dp),
    color = MaterialTheme.colorScheme.surfaceVariant,
    border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline.copy(alpha = 0.35f)),
    modifier = modifier,
  ) {
    Column(
      horizontalAlignment = Alignment.CenterHorizontally,
      modifier = Modifier.padding(horizontal = 6.dp, vertical = 6.dp),
    ) {
      Text(
        text = label,
        style = MaterialTheme.typography.labelSmall,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
      )
      Text(
        text = value,
        style = MaterialTheme.typography.labelLarge.copy(
          fontFamily = FontFamily.Monospace,
          fontWeight = FontWeight.Bold,
        ),
        color = MaterialTheme.colorScheme.onSurface,
      )
    }
  }
}

@Composable
private fun ColorMagnifierLoupe(
  hsv: HsvColor,
  currentColor: Color,
  currentHex: String,
  isLightSample: Boolean,
  target: MagnifierTarget,
  modifier: Modifier = Modifier,
) {
  val pureHueRgb = ColorMath.hsvToRgb(hsv.hue, 1f, 1f)
  val pureHueColor = Color(pureHueRgb.r, pureHueRgb.g, pureHueRgb.b)
  val pillTextColor = if (isLightSample) Color(0xFF111827) else Color.White
  val reticleStrokeColor = if (isLightSample) Color(0xFF111827) else Color.White

  Column(
    horizontalAlignment = Alignment.CenterHorizontally,
    modifier = modifier.width(104.dp),
  ) {
    // Live HEX Pill Header
    Surface(
      shape = RoundedCornerShape(999.dp),
      color = currentColor,
      border = BorderStroke(1.5.dp, Color.White),
      shadowElevation = 8.dp,
    ) {
      Text(
        text = currentHex,
        style = MaterialTheme.typography.labelMedium.copy(
          fontFamily = FontFamily.Monospace,
          fontWeight = FontWeight.Bold,
        ),
        color = pillTextColor,
        modifier = Modifier.padding(horizontal = 10.dp, vertical = 4.dp),
      )
    }

    Spacer(Modifier.height(4.dp))

    // Optical 2.5x Magnifier Lens + Pointed Stem
    Canvas(modifier = Modifier.size(width = 86.dp, height = 94.dp)) {
      val lensRadius = 38.dp.toPx()
      val center = Offset(size.width / 2f, lensRadius + 4.dp.toPx())
      val ringWidth = 7.dp.toPx()
      val innerRadius = (lensRadius - ringWidth).coerceAtLeast(10f)

      // Subtle shadow behind lens and pointer
      drawCircle(
        color = Color.Black.copy(alpha = 0.35f),
        radius = lensRadius + 3.dp.toPx(),
        center = center.copy(y = center.y + 2.dp.toPx()),
      )

      // Pointer triangle aiming down toward the finger
      val pointerBaseHalf = 8.dp.toPx()
      val pointerTipY = center.y + lensRadius + 9.dp.toPx()
      val pointerPath = Path().apply {
        moveTo(center.x - pointerBaseHalf, center.y + lensRadius - 2.dp.toPx())
        lineTo(center.x + pointerBaseHalf, center.y + lensRadius - 2.dp.toPx())
        lineTo(center.x, pointerTipY)
        close()
      }
      drawPath(path = pointerPath, color = Color.White)

      // Outer white & live-color bezel
      drawCircle(color = Color.White, radius = lensRadius, center = center)
      drawCircle(
        color = currentColor,
        radius = lensRadius - 2.dp.toPx(),
        center = center,
      )
      drawCircle(
        color = Color.Black.copy(alpha = 0.28f),
        radius = lensRadius,
        center = center,
        style = Stroke(width = 1.dp.toPx()),
      )

      // Magnified 2.5x interior gradient centered strictly on the sampled coordinate
      val innerClip = Path().apply {
        addOval(Rect(center = center, radius = innerRadius))
      }
      clipPath(innerClip) {
        drawCircle(color = Color(0xFF161A23), radius = innerRadius, center = center)
        val zoomW = innerRadius * 2f * 4.0f
        val zoomH = innerRadius * 2f * 2.7f
        when (target) {
          MagnifierTarget.SV_PANEL -> {
            val left = center.x - hsv.saturation.coerceIn(0f, 1f) * zoomW
            val top = center.y - (1f - hsv.value.coerceIn(0f, 1f)) * zoomH
            val fieldTopLeft = Offset(left, top)
            val fieldSize = Size(zoomW, zoomH)
            drawRect(
              brush = Brush.horizontalGradient(
                colors = listOf(Color.White, pureHueColor),
                startX = left,
                endX = left + zoomW,
              ),
              topLeft = fieldTopLeft,
              size = fieldSize,
            )
            drawRect(
              brush = Brush.verticalGradient(
                colors = listOf(Color.Transparent, Color.Black),
                startY = top,
                endY = top + zoomH,
              ),
              topLeft = fieldTopLeft,
              size = fieldSize,
            )
          }

          MagnifierTarget.HUE_BAR -> {
            val hueFraction = (hsv.hue / 360f).coerceIn(0f, 1f)
            val hueSpan = innerRadius * 2f * 3.0f
            val left = center.x - hueFraction * hueSpan
            drawRect(
              brush = Brush.horizontalGradient(
                colors = CHROME_HUE_STOPS,
                startX = left,
                endX = left + hueSpan,
              ),
              topLeft = Offset(left, center.y - innerRadius),
              size = Size(hueSpan, innerRadius * 2f),
            )
          }
        }

        // Subtle contrasting crosshair
        val crossArm = 11.dp.toPx()
        val gap = 4.dp.toPx()
        drawLine(
          color = Color.Black.copy(alpha = 0.45f),
          start = Offset(center.x - crossArm, center.y),
          end = Offset(center.x - gap, center.y),
          strokeWidth = 2.dp.toPx(),
        )
        drawLine(
          color = Color.Black.copy(alpha = 0.45f),
          start = Offset(center.x + gap, center.y),
          end = Offset(center.x + crossArm, center.y),
          strokeWidth = 2.dp.toPx(),
        )
        drawLine(
          color = Color.Black.copy(alpha = 0.45f),
          start = Offset(center.x, center.y - crossArm),
          end = Offset(center.x, center.y - gap),
          strokeWidth = 2.dp.toPx(),
        )
        drawLine(
          color = Color.Black.copy(alpha = 0.45f),
          start = Offset(center.x, center.y + gap),
          end = Offset(center.x, center.y + crossArm),
          strokeWidth = 2.dp.toPx(),
        )

        // Exact center sampling target circle
        drawCircle(
          color = reticleStrokeColor,
          radius = 4.5.dp.toPx(),
          center = center,
          style = Stroke(width = 1.6.dp.toPx()),
        )
        drawCircle(
          color = currentColor,
          radius = 2.8.dp.toPx(),
          center = center,
        )
      }

      drawCircle(
        color = Color.White.copy(alpha = 0.9f),
        radius = innerRadius,
        center = center,
        style = Stroke(width = 1.4.dp.toPx()),
      )
    }
  }
}
