package com.antigravity.remote.shell.hud

import com.antigravity.remote.shell.data.AgentPermissionPreset
import com.antigravity.remote.shell.data.RemoteSurfaceKind
import com.antigravity.remote.shell.data.WeeklyQuotaBucketTelemetry
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlin.math.roundToInt

data class HudQuotaPoolRow(
  val label: String,
  val fiveHourText: String,
  val weeklyText: String,
)

data class HudCustomMetricRow(
  val label: String,
  val value: String,
  val accentHex: String? = null,
)

data class FloatingHudSnapshot(
  val enabled: Boolean = false,
  val safeMode: Boolean = false,
  val appInForeground: Boolean = true,
  val displayMode: String = "auto_background",
  val dockStyle: String = "pill",
  val idleAlpha: Float = 0.70f,
  val tapAction: String = "expand_card",
  val accountLabel: String = "",
  val conversationTitle: String = "",
  val isRunning: Boolean = false,
  val awaitingApproval: Boolean = false,
  val approvalSummary: String = "",
  val tokensCompact: String = "--",
  val tpsText: String = "",
  val contextPct: Int = 0,
  val quotaLineText: String = "",
  val quotaRows: List<HudQuotaPoolRow> = emptyList(),
  val customMetrics: List<HudCustomMetricRow> = emptyList(),
  val bridgeConnected: Boolean = false,
  val legacyBridgeMode: Boolean = false,
  val permissionControlEnabled: Boolean = true,
  val permissionPreset: AgentPermissionPreset = AgentPermissionPreset.UNKNOWN,
  val allowRemotePermissionSwitch: Boolean = false,
  val supportedPermissionPresets: List<AgentPermissionPreset> = FloatingHudStateStore.DEFAULT_PRESETS,
  val useZhLabels: Boolean = true,
  val liquidGlassEnabled: Boolean = false,
  val liquidGlassVariant: String = "regular",
  val liquidGlassRefractionStrength: Float = 0.9f,
  val liquidGlassChromatic: Boolean = false,
  val liquidGlassReducedTransparency: Boolean = false,
)

data class ExpandedHudCardLayout(
  val cardX: Int,
  val cardY: Int,
  val adjustedPillY: Int,
  val pillSqueezed: Boolean,
  val openAbove: Boolean,
)

object FloatingHudLayoutMath {
  fun computeDockedPillX(
    screenW: Int,
    safeLeft: Int,
    safeRight: Int,
    pillW: Int,
    dockRight: Boolean,
  ): Int {
    val leftBound = safeLeft.coerceIn(0, (screenW - pillW).coerceAtLeast(0))
    val rightBound = (safeRight - pillW).coerceIn(leftBound, (screenW - pillW).coerceAtLeast(leftBound))
    return if (dockRight) rightBound else leftBound
  }

  fun computeExpandedLayout(
    screenW: Int,
    screenH: Int,
    safeTop: Int,
    safeBottom: Int,
    horizontalMargin: Int,
    gapPx: Int,
    pillX: Int,
    pillY: Int,
    pillW: Int,
    pillH: Int,
    cardW: Int,
    cardH: Int,
    safeLeft: Int = horizontalMargin,
    safeRight: Int = screenW - horizontalMargin,
  ): ExpandedHudCardLayout {
    val effSafeLeft = safeLeft.coerceAtLeast(0)
    val effSafeRight = safeRight.coerceAtLeast(effSafeLeft + cardW).coerceAtMost(screenW.coerceAtLeast(effSafeLeft + cardW))
    val maxCardX = (effSafeRight - cardW).coerceAtLeast(effSafeLeft)
    val alignedRight = pillX + pillW / 2 >= (effSafeLeft + effSafeRight) / 2
    val rawCardX = if (alignedRight) (pillX + pillW - cardW) else pillX
    var cardX = rawCardX.coerceIn(effSafeLeft, maxCardX)

    val effSafeTop = safeTop.coerceAtLeast(0)
    val effSafeBottom = safeBottom.coerceAtLeast(effSafeTop + pillH)
    val clampedPillY = pillY.coerceIn(effSafeTop, (effSafeBottom - pillH).coerceAtLeast(effSafeTop))

    val spaceBelow = effSafeBottom - (clampedPillY + pillH + gapPx)
    val spaceAbove = (clampedPillY - gapPx) - effSafeTop

    var openAbove = false
    var adjPillY = clampedPillY
    var cardY: Int

    if (spaceBelow >= cardH) {
      openAbove = false
      adjPillY = clampedPillY
      cardY = adjPillY + pillH + gapPx
    } else if (spaceAbove >= cardH) {
      openAbove = true
      adjPillY = clampedPillY
      cardY = adjPillY - gapPx - cardH
    } else if (cardH + gapPx + pillH <= (effSafeBottom - effSafeTop)) {
      openAbove = spaceAbove > spaceBelow
      if (!openAbove) {
        adjPillY = (effSafeBottom - cardH - gapPx - pillH).coerceAtLeast(effSafeTop)
        cardY = adjPillY + pillH + gapPx
      } else {
        adjPillY = (effSafeTop + cardH + gapPx).coerceAtMost((effSafeBottom - pillH).coerceAtLeast(effSafeTop))
        cardY = (adjPillY - gapPx - cardH).coerceAtLeast(effSafeTop)
      }
    } else {
      // Very tight vertical height (e.g. compact landscape): place card beside pill horizontally if it fits
      adjPillY = clampedPillY
      val availH = (effSafeBottom - effSafeTop).coerceAtLeast(cardH)
      cardY = effSafeTop + ((availH - cardH) / 2).coerceAtLeast(0)
      cardX = if (alignedRight) {
        (pillX - gapPx - cardW).coerceAtLeast(effSafeLeft)
      } else {
        (pillX + pillW + gapPx).coerceAtMost(maxCardX)
      }
    }

    return ExpandedHudCardLayout(
      cardX = cardX,
      cardY = cardY,
      adjustedPillY = adjPillY,
      pillSqueezed = adjPillY != pillY,
      openAbove = openAbove,
    )
  }
}

object FloatingHudStateStore {
  val DEFAULT_PRESETS = listOf(
    AgentPermissionPreset.REQUEST_REVIEW,
    AgentPermissionPreset.DEFAULT,
    AgentPermissionPreset.AUTO,
    AgentPermissionPreset.TURBO,
  )

  private val CLI_PRESETS = listOf(
    AgentPermissionPreset.REQUEST_REVIEW,
    AgentPermissionPreset.DEFAULT,
    AgentPermissionPreset.TURBO,
  )

  private val GENERIC_SHELL_TITLE_RE = Regex(
    """^(?:jetski\s*web|antigravity(?:\s+remote(?:\s+control)?)?|google\s+antigravity|remote\s+control)$""",
    RegexOption.IGNORE_CASE,
  )

  private val _state = MutableStateFlow(FloatingHudSnapshot())
  val state: StateFlow<FloatingHudSnapshot> = _state.asStateFlow()

  @Volatile
  var onSelectPermissionPreset: ((AgentPermissionPreset) -> Boolean)? = null

  @Volatile
  var onUserDismissedHud: (() -> Unit)? = null

  fun update(transform: (FloatingHudSnapshot) -> FloatingHudSnapshot) {
    _state.update(transform)
  }

  fun sanitizeConversationTitle(raw: String?): String {
    val clean = raw?.trim()?.replace(Regex("""\s+"""), " ").orEmpty()
    if (clean.isEmpty()) return ""
    return if (GENERIC_SHELL_TITLE_RE.matches(clean)) "" else clean
  }

  fun supportedPresetsForSurface(surface: RemoteSurfaceKind): List<AgentPermissionPreset> =
    if (surface == RemoteSurfaceKind.CLI) CLI_PRESETS else DEFAULT_PRESETS

  fun buildQuotaRows(
    claudeGpt: WeeklyQuotaBucketTelemetry,
    gemini: WeeklyQuotaBucketTelemetry,
  ): List<HudQuotaPoolRow> {
    fun buildRow(label: String, bucket: WeeklyQuotaBucketTelemetry): HudQuotaPoolRow? {
      val hasWeekly = bucket.quotaDetected || bucket.isWeeklyExhausted
      val has5h = bucket.fiveHourQuotaDetected || bucket.isWeeklyExhausted || hasWeekly
      if (!has5h && !hasWeekly) return null
      val fhPct = bucket.effectiveFiveHourUsedPercent.roundToInt().coerceIn(0, 100)
      val wkPct = (if (bucket.isWeeklyExhausted) 100.0 else bucket.clampedUsedPercent).roundToInt().coerceIn(0, 100)
      return HudQuotaPoolRow(
        label = label,
        fiveHourText = if (has5h) "${fhPct.toString().padStart(3, ' ')}%/5h" else "",
        weeklyText = if (hasWeekly) "${wkPct.toString().padStart(3, ' ')}%/wk" else "",
      )
    }

    return buildList {
      buildRow("Gemini", gemini)?.let { add(it) }
      buildRow("Claude & GPT", claudeGpt)?.let { add(it) }
    }
  }

  fun formatQuotaLine(
    claudeGpt: WeeklyQuotaBucketTelemetry,
    gemini: WeeklyQuotaBucketTelemetry,
    @Suppress("UNUSED_PARAMETER") useZh: Boolean = false,
  ): String {
    val rows = buildQuotaRows(claudeGpt, gemini)
    if (rows.isEmpty()) return ""
    val anyHas5h = rows.any { it.fiveHourText.isNotEmpty() }
    val anyHasWeekly = rows.any { it.weeklyText.isNotEmpty() }
    val labelWidth = if (rows.size > 1) rows.maxOf { it.label.length } else rows[0].label.length

    return rows.mapIndexed { idx, row ->
      val prefix = if (idx == 0) "Usage: " else "       "
      val paddedLabel = row.label.padEnd(labelWidth, ' ')
      when {
        anyHas5h && anyHasWeekly -> {
          val col5h = row.fiveHourText.ifEmpty { "       " }
          val colWk = row.weeklyText
          if (colWk.isNotEmpty()) "$prefix$paddedLabel $col5h $colWk" else "$prefix$paddedLabel $col5h".trimEnd()
        }
        anyHas5h -> "$prefix$paddedLabel ${row.fiveHourText}"
        else -> "$prefix$paddedLabel ${row.weeklyText}"
      }
    }.joinToString("\n")
  }

  fun shouldShowOverlay(snap: FloatingHudSnapshot): Boolean {
    if (!snap.enabled || snap.safeMode) return false
    return when (snap.displayMode.trim().lowercase()) {
      "always" -> true
      "running_only" -> !snap.appInForeground && (snap.isRunning || snap.awaitingApproval)
      else -> !snap.appInForeground
    }
  }
}
