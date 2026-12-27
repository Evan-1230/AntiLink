package com.antigravity.remote.shell.plugin

import org.json.JSONArray
import org.json.JSONException
import org.json.JSONObject
import java.util.Locale

data class PluginUiButton(
  val actionId: String,
  val label: String,
  val style: String = "tonal",
  val payload: String = "",
)

sealed interface PluginUiBlock {
  data class MetricRow(
    val label: String,
    val value: String,
    val hint: String = "",
    val accentHex: String? = null,
  ) : PluginUiBlock

  data class ProgressBar(
    val label: String,
    val percent: Float,
    val valueText: String = "",
    val colorHex: String? = null,
    val style: String = "bar",
  ) : PluginUiBlock

  data class KeyValue(
    val label: String,
    val value: String,
    val monospace: Boolean = true,
  ) : PluginUiBlock

  data class TextBlock(
    val text: String,
    val muted: Boolean = false,
  ) : PluginUiBlock

  data object DividerBlock : PluginUiBlock

  data class ButtonRow(
    val buttons: List<PluginUiButton>,
  ) : PluginUiBlock
}

data class CustomPullCardModel(
  val title: String = "",
  val subtitle: String = "",
  val statusDotHex: String? = null,
  val blocks: List<PluginUiBlock> = emptyList(),
)

data class CustomStatusBarSlotModel(
  val pluginId: String,
  val text: String,
  val dotColorHex: String? = null,
  val side: String = "left",
)

data class CustomHudMetricModel(
  val pluginId: String,
  val label: String,
  val value: String,
  val accentHex: String? = null,
)

data class PluginActionDispatchEvent(
  val nonce: Long,
  val pluginId: String,
  val actionId: String,
  val payload: String = "",
)

/** Safe parser for Scheme A declarative native pull-menu card blocks and custom status bar slots. */
object PluginUiDslParser {
  private const val MAX_BLOCKS = 16
  private const val MAX_BUTTONS_PER_ROW = 4
  private const val MAX_RAW_JSON_CHARS = 32_768
  private val HEX_COLOR_REGEX = Regex("^#([0-9a-fA-F]{6}|[0-9a-fA-F]{8})$")

  private fun JSONObject.optCleanString(key: String, maxLen: Int, trim: Boolean = true): String {
    if (!has(key) || isNull(key)) return ""
    val value = opt(key) ?: return ""
    if (value == JSONObject.NULL) return ""
    val raw = value.toString()
    return (if (trim) raw.trim() else raw).take(maxLen)
  }

  private fun JSONObject.optHexColor(key: String): String? {
    val raw = optCleanString(key, maxLen = 16)
    return raw.takeIf { HEX_COLOR_REGEX.matches(it) }
  }

  fun parsePullCard(rawJson: String): CustomPullCardModel? {
    val clean = rawJson.trim()
    if (clean.isEmpty() || clean.length > MAX_RAW_JSON_CHARS) return null
    return try {
      if (clean.startsWith("[")) {
        val arr = JSONArray(clean)
        val blocks = parseBlocksArray(arr)
        CustomPullCardModel(blocks = blocks)
      } else {
        val obj = JSONObject(clean)
        val title = obj.optCleanString("title", maxLen = 64)
        val subtitle = obj.optCleanString("subtitle", maxLen = 96)
        val statusDotHex = obj.optHexColor("statusDotHex")
        val blocks = parseBlocksArray(obj.optJSONArray("blocks"))
        CustomPullCardModel(
          title = title,
          subtitle = subtitle,
          statusDotHex = statusDotHex,
          blocks = blocks,
        )
      }
    } catch (_: JSONException) {
      null
    }
  }

  private fun parseBlocksArray(arr: JSONArray?): List<PluginUiBlock> {
    if (arr == null || arr.length() == 0) return emptyList()
    val result = mutableListOf<PluginUiBlock>()
    val count = minOf(arr.length(), MAX_BLOCKS)
    for (i in 0 until count) {
      val item = arr.optJSONObject(i) ?: continue
      val type = item.optCleanString("type", maxLen = 32).lowercase(Locale.ROOT)
      when (type) {
        "metric", "metric_row" -> {
          val label = item.optCleanString("label", maxLen = 48)
          val value = item.optCleanString("value", maxLen = 48)
          val hint = item.optCleanString("hint", maxLen = 64)
          val accent = item.optHexColor("accentHex")
          if (label.isNotEmpty() || value.isNotEmpty()) {
            result += PluginUiBlock.MetricRow(label = label, value = value, hint = hint, accentHex = accent)
          }
        }
        "progress", "progress_bar" -> {
          val label = item.optCleanString("label", maxLen = 48)
          val rawPct = item.optDouble("percent", 0.0)
          val pct = if (rawPct.isNaN() || rawPct.isInfinite()) 0f else rawPct.toFloat().coerceIn(0f, 100f)
          val valueText = item.optCleanString("valueText", maxLen = 32)
          val colorHex = item.optHexColor("colorHex")
          val style = if (item.optCleanString("style", maxLen = 16).equals("water", ignoreCase = true)) "water" else "bar"
          result += PluginUiBlock.ProgressBar(
            label = label,
            percent = pct,
            valueText = valueText,
            colorHex = colorHex,
            style = style,
          )
        }
        "kv", "key_value" -> {
          val label = item.optCleanString("label", maxLen = 48)
          val value = item.optCleanString("value", maxLen = 64)
          val monospace = item.optBoolean("monospace", true)
          if (label.isNotEmpty() || value.isNotEmpty()) {
            result += PluginUiBlock.KeyValue(label = label, value = value, monospace = monospace)
          }
        }
        "text", "paragraph" -> {
          val text = item.optCleanString("text", maxLen = 280)
          val muted = item.optBoolean("muted", false)
          if (text.isNotEmpty()) {
            result += PluginUiBlock.TextBlock(text = text, muted = muted)
          }
        }
        "divider" -> result += PluginUiBlock.DividerBlock
        "button_row", "buttons" -> {
          val btnArr = item.optJSONArray("buttons") ?: continue
          val btns = mutableListOf<PluginUiButton>()
          val btnCount = minOf(btnArr.length(), MAX_BUTTONS_PER_ROW)
          for (j in 0 until btnCount) {
            val bObj = btnArr.optJSONObject(j) ?: continue
            val actionId = bObj.optCleanString("actionId", maxLen = 64)
            val label = bObj.optCleanString("label", maxLen = 32)
            if (actionId.isEmpty() || label.isEmpty()) continue
            val styleRaw = bObj.optCleanString("style", maxLen = 16).lowercase(Locale.ROOT)
            val style = when (styleRaw) {
              "filled", "outlined", "tonal" -> styleRaw
              else -> "tonal"
            }
            val payload = bObj.optCleanString("payload", maxLen = 256, trim = false)
            btns += PluginUiButton(actionId = actionId, label = label, style = style, payload = payload)
          }
          if (btns.isNotEmpty()) {
            result += PluginUiBlock.ButtonRow(btns)
          }
        }
      }
    }
    return result
  }

  fun parseStatusBarSlot(pluginId: String, rawJson: String): CustomStatusBarSlotModel? {
    val clean = rawJson.trim()
    if (clean.isEmpty() || clean.length > MAX_RAW_JSON_CHARS) return null
    return try {
      val obj = JSONObject(clean)
      val text = obj.optCleanString("text", maxLen = 20)
      if (text.isEmpty()) return null
      val dotHex = obj.optHexColor("dotColorHex")
      val sideRaw = obj.optCleanString("side", maxLen = 16).lowercase(Locale.ROOT)
      val side = if (sideRaw == "right") "right" else "left"
      CustomStatusBarSlotModel(
        pluginId = pluginId,
        text = text,
        dotColorHex = dotHex,
        side = side,
      )
    } catch (_: JSONException) {
      null
    }
  }

  fun parseHudMetric(pluginId: String, rawJson: String): CustomHudMetricModel? {
    val clean = rawJson.trim()
    if (clean.isEmpty() || clean.length > MAX_RAW_JSON_CHARS) return null
    return try {
      val obj = JSONObject(clean)
      val label = obj.optCleanString("label", maxLen = 18)
      val value = obj.optCleanString("value", maxLen = 24)
      if (label.isEmpty() || value.isEmpty()) return null
      val accentHex = obj.optHexColor("accentHex")
      CustomHudMetricModel(
        pluginId = pluginId,
        label = label,
        value = value,
        accentHex = accentHex,
      )
    } catch (_: JSONException) {
      null
    }
  }
}
