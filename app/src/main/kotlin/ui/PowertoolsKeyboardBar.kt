package com.antigravity.remote.shell.ui

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.DeleteOutline
import androidx.compose.material.icons.rounded.Edit
import androidx.compose.material.icons.rounded.KeyboardArrowDown
import androidx.compose.material.icons.rounded.KeyboardArrowUp
import androidx.compose.material.icons.rounded.RestartAlt
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Slider
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.VerticalDivider
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.focusProperties
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.antigravity.remote.shell.R
import com.antigravity.remote.shell.data.InstalledPlugin
import com.antigravity.remote.shell.i18n.BuiltInPluginL10n
import com.antigravity.remote.shell.i18n.LocalAppResources
import com.antigravity.remote.shell.i18n.appString
import com.antigravity.remote.shell.plugin.BuiltInPlugins
import com.antigravity.remote.shell.plugin.PowertoolsShortcut
import com.antigravity.remote.shell.plugin.PowertoolsShortcuts
import com.antigravity.remote.shell.ui.theme.LiquidGlassAlertDialog
import com.antigravity.remote.shell.ui.theme.LiquidGlassLevel
import com.antigravity.remote.shell.ui.theme.LiquidGlassModalBottomSheet
import com.antigravity.remote.shell.ui.theme.LiquidGlassSurface
import com.antigravity.remote.shell.ui.theme.LocalLiquidGlassConfig
import com.antigravity.remote.shell.ui.theme.liquidGlassChrome
import kotlin.math.roundToInt

@Composable
fun PowertoolsKeyboardBar(
  shortcuts: List<PowertoolsShortcut>,
  onInsertShortcut: (PowertoolsShortcut) -> Unit,
  onOpenSettings: () -> Unit,
  modifier: Modifier = Modifier,
) {
  val lgConfig = LocalLiquidGlassConfig.current
  val isDarkSurface = MaterialTheme.colorScheme.surface.luminance() < 0.5f

  Surface(
    color = if (lgConfig.isNativeActive) {
      Color.Transparent
    } else {
      MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.96f)
    },
    tonalElevation = if (lgConfig.isNativeActive) 0.dp else 4.dp,
    shadowElevation = if (lgConfig.isNativeActive) 0.dp else 4.dp,
    modifier = modifier
      .fillMaxWidth()
      .liquidGlassChrome(
        topStart = 0.dp,
        topEnd = 0.dp,
        bottomEnd = 0.dp,
        bottomStart = 0.dp,
        level = LiquidGlassLevel.BAR,
        isDark = isDarkSurface,
        config = lgConfig,
      ),
  ) {
    Column(modifier = Modifier.fillMaxWidth()) {
      HorizontalDivider(color = MaterialTheme.colorScheme.outline.copy(alpha = 0.25f))
      Row(
        modifier = Modifier
          .fillMaxWidth()
          .height(44.dp),
        verticalAlignment = Alignment.CenterVertically,
      ) {
        if (shortcuts.isEmpty()) {
          Box(
            modifier = Modifier
              .weight(1f)
              .padding(horizontal = 12.dp),
            contentAlignment = Alignment.CenterStart,
          ) {
            Text(
              text = appString(R.string.powertools_kbd_empty_hint),
              style = MaterialTheme.typography.labelMedium,
              color = MaterialTheme.colorScheme.onSurfaceVariant,
              maxLines = 1,
              overflow = TextOverflow.Ellipsis,
            )
          }
        } else {
          LazyRow(
            modifier = Modifier
              .weight(1f)
              .focusProperties { canFocus = false },
            contentPadding = PaddingValues(horizontal = 8.dp, vertical = 6.dp),
            horizontalArrangement = Arrangement.spacedBy(6.dp),
            verticalAlignment = Alignment.CenterVertically,
          ) {
            items(shortcuts, key = { it.id }) { shortcut ->
              val isSlash = shortcut.label.trim().startsWith("/")
              LiquidGlassSurface(
                cornerRadius = 999.dp,
                level = LiquidGlassLevel.PILL,
                fallbackColor = MaterialTheme.colorScheme.surface,
                fallbackBorder = BorderStroke(0.8.dp, MaterialTheme.colorScheme.outline.copy(alpha = 0.40f)),
                modifier = Modifier
                  .clip(RoundedCornerShape(999.dp))
                  .focusProperties { canFocus = false }
                  .clickable { onInsertShortcut(shortcut) },
              ) {
                Text(
                  text = shortcut.label,
                  style = MaterialTheme.typography.labelMedium.copy(
                    fontWeight = FontWeight.SemiBold,
                    fontFamily = if (isSlash) FontFamily.Monospace else FontFamily.Default,
                  ),
                  color = MaterialTheme.colorScheme.onSurface,
                  maxLines = 1,
                  modifier = Modifier.padding(horizontal = 11.dp, vertical = 6.dp),
                )
              }
            }
          }
        }

        VerticalDivider(
          modifier = Modifier
            .height(22.dp)
            .padding(vertical = 2.dp),
          color = MaterialTheme.colorScheme.outline.copy(alpha = 0.30f),
        )

        IconButton(
          onClick = onOpenSettings,
          modifier = Modifier.size(42.dp),
        ) {
          Icon(
            imageVector = Icons.Rounded.Edit,
            contentDescription = null,
            tint = MaterialTheme.colorScheme.primary,
            modifier = Modifier.size(18.dp),
          )
        }
      }
    }
  }
}

@Composable
fun PowertoolsSettingsSection(
  plugin: InstalledPlugin,
  onUpdateSetting: (pluginId: String, key: String, value: String) -> Unit,
  onChildDialogOpenChange: (Boolean) -> Unit = {},
) {
  val res = LocalAppResources.current
  val effective = plugin.effectiveSettings()
  val pluginId = plugin.manifest.id

  fun boolVal(key: String, def: Boolean): Boolean {
    val raw = effective[key] ?: return def
    return raw.equals("true", ignoreCase = true) || raw == "1"
  }

  fun intVal(key: String, def: Int, minV: Int, maxV: Int): Int {
    val parsed = effective[key]?.toDoubleOrNull()?.roundToInt() ?: def
    return parsed.coerceIn(minV, maxV)
  }

  val compactLayout = boolVal(PowertoolsShortcuts.SETTING_COMPACT_LAYOUT, true)
  val fontScale = intVal(PowertoolsShortcuts.SETTING_FONT_SCALE, 100, 80, 130)
  val codeFontScale = intVal(PowertoolsShortcuts.SETTING_CODE_FONT_SCALE, 92, 75, 120)
  val autoCollapseStages = boolVal(PowertoolsShortcuts.SETTING_AUTO_COLLAPSE_STAGES, true)
  val collapseCodeBlocks = boolVal(PowertoolsShortcuts.SETTING_COLLAPSE_CODE_BLOCKS, false)
  val keyboardBarEnabled = boolVal(PowertoolsShortcuts.SETTING_KEYBOARD_BAR_ENABLED, true)
  val autoAppendSpace = boolVal(PowertoolsShortcuts.SETTING_AUTO_APPEND_SPACE, true)

  val rawShortcutsJson = effective[PowertoolsShortcuts.SETTING_SHORTCUTS_JSON]
  val shortcuts = remember(rawShortcutsJson) { PowertoolsShortcuts.parse(rawShortcutsJson) }

  var editingTarget by remember { mutableStateOf<PowertoolsShortcut?>(null) }
  var isAddingNew by remember { mutableStateOf(false) }

  LaunchedEffect(isAddingNew, editingTarget) {
    onChildDialogOpenChange(isAddingNew || editingTarget != null)
  }
  DisposableEffect(Unit) {
    onDispose { onChildDialogOpenChange(false) }
  }

  fun saveShortcuts(next: List<PowertoolsShortcut>) {
    onUpdateSetting(pluginId, PowertoolsShortcuts.SETTING_SHORTCUTS_JSON, PowertoolsShortcuts.encode(next))
  }

  Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
    Text(
      text = appString(R.string.powertools_sec_layout_title),
      style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.Bold),
      color = MaterialTheme.colorScheme.primary,
    )

    PowertoolsToggleRow(
      label = appString(R.string.builtin_powertools_set_compact),
      checked = compactLayout,
      onCheckedChange = { onUpdateSetting(pluginId, PowertoolsShortcuts.SETTING_COMPACT_LAYOUT, it.toString()) },
    )

    PowertoolsToggleRow(
      label = appString(R.string.builtin_powertools_set_auto_collapse),
      checked = autoCollapseStages,
      onCheckedChange = { onUpdateSetting(pluginId, PowertoolsShortcuts.SETTING_AUTO_COLLAPSE_STAGES, it.toString()) },
    )

    PowertoolsToggleRow(
      label = appString(R.string.builtin_powertools_set_collapse_code),
      checked = collapseCodeBlocks,
      onCheckedChange = { onUpdateSetting(pluginId, PowertoolsShortcuts.SETTING_COLLAPSE_CODE_BLOCKS, it.toString()) },
    )

    PowertoolsPercentSliderRow(
      label = appString(R.string.builtin_powertools_set_font_scale),
      value = fontScale,
      min = 80,
      max = 130,
      step = 5,
      onValueChange = { onUpdateSetting(pluginId, PowertoolsShortcuts.SETTING_FONT_SCALE, it.toString()) },
    )

    PowertoolsPercentSliderRow(
      label = appString(R.string.builtin_powertools_set_code_scale),
      value = codeFontScale,
      min = 75,
      max = 120,
      step = 5,
      onValueChange = { onUpdateSetting(pluginId, PowertoolsShortcuts.SETTING_CODE_FONT_SCALE, it.toString()) },
    )

    HorizontalDivider(color = MaterialTheme.colorScheme.outline.copy(alpha = 0.25f))

    Text(
      text = appString(R.string.powertools_sec_keyboard_title),
      style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.Bold),
      color = MaterialTheme.colorScheme.primary,
    )

    PowertoolsToggleRow(
      label = appString(R.string.builtin_powertools_set_kbd_bar),
      checked = keyboardBarEnabled,
      onCheckedChange = { onUpdateSetting(pluginId, PowertoolsShortcuts.SETTING_KEYBOARD_BAR_ENABLED, it.toString()) },
    )

    PowertoolsToggleRow(
      label = appString(R.string.builtin_powertools_set_auto_space),
      checked = autoAppendSpace,
      onCheckedChange = { onUpdateSetting(pluginId, PowertoolsShortcuts.SETTING_AUTO_APPEND_SPACE, it.toString()) },
    )

    Spacer(Modifier.height(2.dp))

    Row(
      modifier = Modifier.fillMaxWidth(),
      horizontalArrangement = Arrangement.SpaceBetween,
      verticalAlignment = Alignment.CenterVertically,
    ) {
      Text(
        text = appString(R.string.powertools_shortcuts_header, shortcuts.size),
        style = MaterialTheme.typography.labelLarge.copy(fontWeight = FontWeight.SemiBold),
        color = MaterialTheme.colorScheme.onSurface,
      )
      Row(
        horizontalArrangement = Arrangement.spacedBy(4.dp),
        verticalAlignment = Alignment.CenterVertically,
      ) {
        TextButton(
          onClick = { saveShortcuts(PowertoolsShortcuts.defaultsForResources(res)) },
        ) {
          Text(appString(R.string.powertools_shortcuts_reset))
        }
        FilledTonalButton(
          onClick = {
            editingTarget = null
            isAddingNew = true
          },
          enabled = shortcuts.size < PowertoolsShortcuts.MAX_SHORTCUTS,
          contentPadding = PaddingValues(horizontal = 10.dp, vertical = 4.dp),
        ) {
          Icon(Icons.Rounded.Add, contentDescription = null, modifier = Modifier.size(16.dp))
          Spacer(Modifier.width(4.dp))
          Text(appString(R.string.powertools_shortcut_add))
        }
      }
    }

    if (shortcuts.isEmpty()) {
      val emptyHint = appString(R.string.powertools_shortcuts_list_empty)
      var emptyHintSp by remember(emptyHint) { mutableFloatStateOf(11.5f) }
      LiquidGlassSurface(
        cornerRadius = 10.dp,
        level = LiquidGlassLevel.CARD,
        fallbackColor = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.45f),
        fallbackBorder = BorderStroke(0.8.dp, MaterialTheme.colorScheme.outline.copy(alpha = 0.25f)),
        modifier = Modifier.fillMaxWidth(),
      ) {
        Text(
          text = emptyHint,
          style = MaterialTheme.typography.bodySmall,
          fontSize = androidx.compose.ui.unit.TextUnit(emptyHintSp, androidx.compose.ui.unit.TextUnitType.Sp),
          color = MaterialTheme.colorScheme.onSurfaceVariant,
          maxLines = 1,
          softWrap = false,
          overflow = TextOverflow.Ellipsis,
          onTextLayout = { layout ->
            if (layout.didOverflowWidth && emptyHintSp > 8.5f) {
              emptyHintSp = (emptyHintSp - 0.5f).coerceAtLeast(8.5f)
            }
          },
          modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 10.dp, vertical = 12.dp),
        )
      }
    } else {
      Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
        shortcuts.forEachIndexed { idx, item ->
          LiquidGlassSurface(
            cornerRadius = 10.dp,
            level = LiquidGlassLevel.CARD,
            fallbackColor = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.45f),
            fallbackBorder = BorderStroke(0.8.dp, MaterialTheme.colorScheme.outline.copy(alpha = 0.28f)),
            modifier = Modifier.fillMaxWidth(),
          ) {
            Row(
              modifier = Modifier
                .fillMaxWidth()
                .padding(start = 10.dp, end = 4.dp, top = 6.dp, bottom = 6.dp),
              verticalAlignment = Alignment.CenterVertically,
            ) {
              Column(modifier = Modifier.weight(1f)) {
                Text(
                  text = item.label,
                  style = MaterialTheme.typography.bodyMedium.copy(
                    fontWeight = FontWeight.SemiBold,
                    fontFamily = if (item.label.trim().startsWith("/")) FontFamily.Monospace else FontFamily.Default,
                  ),
                  color = MaterialTheme.colorScheme.onSurface,
                  maxLines = 1,
                  overflow = TextOverflow.Ellipsis,
                )
                if (item.text != item.label) {
                  Text(
                    text = item.text,
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                  )
                }
              }
              IconButton(
                onClick = {
                  if (idx > 0) {
                    val m = shortcuts.toMutableList()
                    val moved = m.removeAt(idx)
                    m.add(idx - 1, moved)
                    saveShortcuts(m)
                  }
                },
                enabled = idx > 0,
                modifier = Modifier.size(30.dp),
              ) {
                Icon(
                  Icons.Rounded.KeyboardArrowUp,
                  contentDescription = null,
                  modifier = Modifier.size(18.dp),
                )
              }
              IconButton(
                onClick = {
                  if (idx < shortcuts.lastIndex) {
                    val m = shortcuts.toMutableList()
                    val moved = m.removeAt(idx)
                    m.add(idx + 1, moved)
                    saveShortcuts(m)
                  }
                },
                enabled = idx < shortcuts.lastIndex,
                modifier = Modifier.size(30.dp),
              ) {
                Icon(
                  Icons.Rounded.KeyboardArrowDown,
                  contentDescription = null,
                  modifier = Modifier.size(18.dp),
                )
              }
              IconButton(
                onClick = {
                  isAddingNew = false
                  editingTarget = item
                },
                modifier = Modifier.size(30.dp),
              ) {
                Icon(
                  Icons.Rounded.Edit,
                  contentDescription = null,
                  modifier = Modifier.size(16.dp),
                )
              }
              IconButton(
                onClick = {
                  val m = shortcuts.toMutableList()
                  m.removeAt(idx)
                  saveShortcuts(m)
                },
                modifier = Modifier.size(30.dp),
              ) {
                Icon(
                  Icons.Rounded.DeleteOutline,
                  contentDescription = null,
                  tint = MaterialTheme.colorScheme.error,
                  modifier = Modifier.size(17.dp),
                )
              }
            }
          }
        }
      }
    }
  }

  if (isAddingNew || editingTarget != null) {
    val existing = editingTarget
    var draftLabel by remember(existing, isAddingNew) { mutableStateOf(existing?.label ?: "") }
    var draftText by remember(existing, isAddingNew) { mutableStateOf(existing?.text ?: "") }

    LiquidGlassAlertDialog(
      onDismissRequest = {
        isAddingNew = false
        editingTarget = null
      },
      title = {
        Text(
          text = appString(
            if (existing == null) R.string.powertools_shortcut_dialog_add
            else R.string.powertools_shortcut_dialog_edit
          ),
        )
      },
      text = {
        Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
          OutlinedTextField(
            value = draftLabel,
            onValueChange = { draftLabel = it.take(32) },
            label = { Text(appString(R.string.powertools_shortcut_label_hint)) },
            singleLine = true,
            modifier = Modifier.fillMaxWidth(),
          )
          OutlinedTextField(
            value = draftText,
            onValueChange = { draftText = it.take(300) },
            label = { Text(appString(R.string.powertools_shortcut_text_hint)) },
            minLines = 2,
            maxLines = 4,
            modifier = Modifier.fillMaxWidth(),
          )
        }
      },
      confirmButton = {
        Button(
          onClick = {
            val cleanLabel = draftLabel.trim()
            val cleanText = draftText.trim().ifEmpty { cleanLabel }
            if (cleanLabel.isNotEmpty() && cleanText.isNotEmpty()) {
              val nextList = shortcuts.toMutableList()
              if (existing == null) {
                val newId = "sc_${System.currentTimeMillis()}_${nextList.size}"
                nextList += PowertoolsShortcut(id = newId, label = cleanLabel, text = cleanText)
              } else {
                val idx = nextList.indexOfFirst { it.id == existing.id }
                if (idx >= 0) {
                  nextList[idx] = existing.copy(label = cleanLabel, text = cleanText)
                }
              }
              saveShortcuts(nextList)
            }
            isAddingNew = false
            editingTarget = null
          },
          enabled = draftLabel.trim().isNotEmpty(),
        ) {
          Text(appString(R.string.powertools_shortcut_save))
        }
      },
      dismissButton = {
        TextButton(
          onClick = {
            isAddingNew = false
            editingTarget = null
          },
        ) {
          Text(appString(R.string.api_quota_detail_close))
        }
      },
    )
  }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun PowertoolsSettingsBottomSheet(
  plugin: InstalledPlugin,
  onUpdateSetting: (pluginId: String, key: String, value: String) -> Unit,
  onResetBuiltIn: (pluginId: String) -> Unit,
  onDismiss: () -> Unit,
) {
  val res = LocalAppResources.current
  var shortcutDialogOpen by remember { mutableStateOf(false) }
  LiquidGlassModalBottomSheet(
    onDismissRequest = onDismiss,
    sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true),
    childOverlayActive = shortcutDialogOpen,
  ) {
    Column(
      modifier = Modifier
        .fillMaxWidth()
        .heightIn(max = 640.dp)
        .navigationBarsPadding()
        .padding(horizontal = 16.dp, vertical = 8.dp),
    ) {
      Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically,
      ) {
        Column(modifier = Modifier.weight(1f)) {
          Text(
            text = BuiltInPluginL10n.pluginName(plugin.manifest, res),
            style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.Bold),
          )
          Text(
            text = appString(R.string.powertools_sheet_subtitle),
            style = MaterialTheme.typography.labelSmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
          )
        }
        IconButton(onClick = onDismiss) {
          Icon(
            imageVector = Icons.Rounded.Close,
            contentDescription = appString(R.string.api_quota_detail_close),
          )
        }
      }

      Spacer(Modifier.height(10.dp))

      Column(
        modifier = Modifier
          .fillMaxWidth()
          .weight(1f, fill = false)
          .verticalScroll(rememberScrollState()),
      ) {
        PowertoolsSettingsSection(
          plugin = plugin,
          onUpdateSetting = onUpdateSetting,
          onChildDialogOpenChange = { shortcutDialogOpen = it },
        )
        Spacer(Modifier.height(14.dp))
      }

      HorizontalDivider(color = MaterialTheme.colorScheme.outline.copy(alpha = 0.25f))
      Spacer(Modifier.height(10.dp))

      Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.spacedBy(10.dp),
      ) {
        OutlinedButton(
          onClick = { onResetBuiltIn(BuiltInPlugins.ID_AGY_POWERTOOLS) },
          modifier = Modifier.weight(1f),
        ) {
          Icon(Icons.Rounded.RestartAlt, contentDescription = null, modifier = Modifier.size(18.dp))
          Spacer(Modifier.width(6.dp))
          Text(appString(R.string.plugins_reset_default_btn))
        }
        Button(
          onClick = onDismiss,
          modifier = Modifier.weight(1f),
        ) {
          Text(appString(R.string.plugins_settings_done_btn))
        }
      }

      Spacer(Modifier.height(10.dp))
    }
  }
}

@Composable
private fun PowertoolsToggleRow(
  label: String,
  checked: Boolean,
  onCheckedChange: (Boolean) -> Unit,
  subtitle: String? = null,
) {
  Row(
    modifier = Modifier
      .fillMaxWidth()
      .padding(vertical = 4.dp),
    horizontalArrangement = Arrangement.SpaceBetween,
    verticalAlignment = Alignment.CenterVertically,
  ) {
    Column(modifier = Modifier.weight(1f).padding(end = 12.dp)) {
      Text(label, style = MaterialTheme.typography.bodyMedium)
      if (!subtitle.isNullOrBlank()) {
        Text(
          text = subtitle,
          style = MaterialTheme.typography.labelSmall,
          color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
      }
    }
    Switch(checked = checked, onCheckedChange = onCheckedChange)
  }
}

@Composable
private fun PowertoolsPercentSliderRow(
  label: String,
  value: Int,
  min: Int,
  max: Int,
  step: Int,
  onValueChange: (Int) -> Unit,
) {
  Column(modifier = Modifier.fillMaxWidth().padding(vertical = 2.dp)) {
    Row(
      modifier = Modifier.fillMaxWidth(),
      horizontalArrangement = Arrangement.SpaceBetween,
      verticalAlignment = Alignment.CenterVertically,
    ) {
      Text(label, style = MaterialTheme.typography.labelLarge, fontWeight = FontWeight.SemiBold)
      Text(
        text = "$value%",
        style = MaterialTheme.typography.labelLarge.copy(fontFamily = FontFamily.Monospace),
        color = MaterialTheme.colorScheme.primary,
      )
    }
    val stepsCount = ((max - min) / step - 1).coerceAtLeast(0)
    Slider(
      value = value.toFloat(),
      onValueChange = { raw ->
        val snapped = ((raw / step).roundToInt() * step).coerceIn(min, max)
        if (snapped != value) {
          onValueChange(snapped)
        }
      },
      valueRange = min.toFloat()..max.toFloat(),
      steps = stepsCount,
    )
  }
}
