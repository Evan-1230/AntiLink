package com.antigravity.remote.shell.hud

import android.animation.Animator
import android.animation.AnimatorListenerAdapter
import android.animation.ObjectAnimator
import android.animation.ValueAnimator
import android.annotation.SuppressLint
import android.app.NotificationManager
import android.content.ComponentCallbacks
import android.content.Context
import android.content.Intent
import android.content.res.Configuration
import android.content.res.Resources
import android.graphics.Color
import android.graphics.PixelFormat
import android.graphics.Typeface
import android.graphics.drawable.GradientDrawable
import android.hardware.display.DisplayManager
import android.os.Build
import android.os.Handler
import android.os.Looper
import android.provider.Settings
import android.text.TextUtils
import android.util.DisplayMetrics
import android.util.Log
import android.util.TypedValue
import android.view.Display
import android.view.Gravity
import android.view.HapticFeedbackConstants
import android.view.MotionEvent
import android.view.View
import android.view.ViewConfiguration
import android.view.WindowInsets
import android.view.WindowManager
import android.view.animation.AccelerateDecelerateInterpolator
import android.view.animation.AccelerateInterpolator
import android.view.animation.DecelerateInterpolator
import android.view.animation.OvershootInterpolator
import android.widget.Button
import android.widget.FrameLayout
import android.widget.LinearLayout
import android.widget.TableLayout
import android.widget.TableRow
import android.widget.TextView
import com.antigravity.remote.shell.MainActivity
import com.antigravity.remote.shell.R
import com.antigravity.remote.shell.data.AgentPermissionPreset
import com.antigravity.remote.shell.i18n.AppLanguageRepository
import com.antigravity.remote.shell.ui.theme.LiquidGlassLevel
import com.antigravity.remote.shell.ui.theme.LiquidGlassShaderDrawable
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.util.concurrent.atomic.AtomicLong
import kotlin.math.abs

/**
 * Notification-free WindowManager overlay controller for the AGY Floating HUD.
 * Runs inside the app process via TYPE_APPLICATION_OVERLAY without creating a
 * foreground service notification, leaving all Agent notification channels intact.
 */
object FloatingHudService {
  private const val LEGACY_CHANNEL_ID = "ag_floating_hud_channel"
  private const val LEGACY_NOTIF_ID = 44013

  private val mainHandler = Handler(Looper.getMainLooper())
  private val syncGeneration = AtomicLong(0L)
  private var host: FloatingHudOverlayHost? = null
  private var legacyCleanupDone = false

  fun syncService(context: Context, shouldRun: Boolean) {
    val appCtx = context.applicationContext
    val generation = syncGeneration.incrementAndGet()
    val runOnMain = Runnable {
      if (generation != syncGeneration.get()) return@Runnable
      if (!legacyCleanupDone) {
        legacyCleanupDone = true
        cleanupLegacyHudNotification(appCtx)
      }
      if (shouldRun && Settings.canDrawOverlays(appCtx)) {
        val current = host
        if (current == null || current.isStopped()) {
          val created = FloatingHudOverlayHost(appCtx) { stoppedHost ->
            if (host === stoppedHost) {
              host = null
            }
          }
          host = created
          created.start()
        } else {
          current.refreshNow()
        }
      } else {
        host?.stop()
        host = null
      }
    }
    if (Looper.myLooper() == Looper.getMainLooper()) {
      runOnMain.run()
    } else {
      mainHandler.post(runOnMain)
    }
  }

  private fun cleanupLegacyHudNotification(appCtx: Context) {
    val nm = appCtx.getSystemService(Context.NOTIFICATION_SERVICE) as? NotificationManager ?: return
    runCatching { nm.cancel(LEGACY_NOTIF_ID) }
    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
      runCatching { nm.deleteNotificationChannel(LEGACY_CHANNEL_ID) }
    }
  }
}

private class FloatingHudOverlayHost(
  private val appContext: Context,
  private val onStopped: (FloatingHudOverlayHost) -> Unit,
) : ComponentCallbacks {
  private val hostScope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
  private var collectJob: Job? = null
  private val mainHandler = Handler(Looper.getMainLooper())
  private val uiContext: Context = createOverlayUiContext(appContext)
  private val windowManager: WindowManager? =
    uiContext.getSystemService(Context.WINDOW_SERVICE) as? WindowManager

  private var started: Boolean = false
  private var stopped: Boolean = false
  private var callbacksRegistered: Boolean = false

  private var pillView: LinearLayout? = null
  private var pillDot: View? = null
  private var pillLabel: TextView? = null
  private var pillParams: WindowManager.LayoutParams? = null
  private var pillAlertBorderDrawable: GradientDrawable? = null
  private var pillMoveAnimator: ValueAnimator? = null
  private var savedPillYBeforeExpand: Int? = null
  private var lastDockedPillY: Int? = null
  private var lastAlignedScreenW: Int = 0
  private var lastAlignedScreenH: Int = 0
  private var lastAlignedPillW: Int = 0
  private var lastAlignedPillH: Int = 0
  private var lastAlignedOrientation: Int = Configuration.ORIENTATION_UNDEFINED
  private var pendingAlignRunnable: Runnable? = null
  private var cachedSelectedLangTag: String? = null
  private var cachedUiResKey: String = ""
  private var cachedUiRes: Resources? = null
  private val locationBuf = IntArray(2)
  private var activeDragMetrics: ScreenMetricsInfo? = null

  private fun refreshLanguageTagAsync() {
    if (stopped) return
    hostScope.launch(Dispatchers.IO) {
      val tag = try {
        AppLanguageRepository(appContext).loadSelectedTag()
      } catch (e: CancellationException) {
        throw e
      } catch (e: Exception) {
        Log.w(TAG, "Failed to load selected app language tag", e)
        ""
      }
      withContext(Dispatchers.Main.immediate) {
        if (!stopped && cachedSelectedLangTag != tag) {
          cachedSelectedLangTag = tag
          cachedUiResKey = ""
          cachedUiRes = null
          if (pillView != null) {
            updatePillContent(currentSnap)
          }
          if (isCardExpanded && cardView != null) {
            updateCardContent(currentSnap)
          }
        }
      }
    }
  }

  private fun localizedRes(): Resources {
    val selectedTag = cachedSelectedLangTag ?: run {
      val platformTag = runCatching { AppLanguageRepository.readPlatformLocaleTag(appContext) }
        .getOrNull()
        .orEmpty()
      cachedSelectedLangTag = platformTag
      platformTag
    }
    val sysTags = appContext.resources.configuration.locales.toLanguageTags()
    val cacheKey = "$selectedTag|$sysTags"
    val existing = cachedUiRes
    if (existing != null && cachedUiResKey == cacheKey) return existing
    val resolved = runCatching {
      AppLanguageRepository.createLocalizedContext(appContext, selectedTag).resources
    }.getOrDefault(appContext.resources)
    cachedUiResKey = cacheKey
    cachedUiRes = resolved
    return resolved
  }

  private data class ScreenMetricsInfo(
    val width: Int,
    val height: Int,
    val insetLeft: Int,
    val insetTop: Int,
    val insetRight: Int,
    val insetBottom: Int,
  )

  private data class PermissionPresetUiSpec(
    val shortLabel: String,
    val badgeLabelRes: Int?,
    val badgeFg: Int,
    val badgeBg: Int,
    val selFg: Int,
    val selBg: Int,
    val selStroke: Int,
  )

  private var cardBackdropView: FrameLayout? = null
  private var cardBackdropParams: WindowManager.LayoutParams? = null
  private var cardView: LinearLayout? = null
  private var lastPillGlassSig: String = ""
  private var lastCardGlassSig: String = ""
  private var cardTitleTv: TextView? = null
  private var cardApprovalTv: TextView? = null
  private var cardTelemetryLine1Tv: TextView? = null
  private var cardQuotaLine2Tv: TextView? = null
  private var cardQuotaTable: TableLayout? = null
  private var lastRenderedQuotaRows: List<HudQuotaPoolRow> = emptyList()
  private var cardCustomMetricsContainer: LinearLayout? = null
  private var lastRenderedCustomMetrics: List<HudCustomMetricRow> = emptyList()
  private var cardPermDivider: View? = null
  private var cardPermRow: LinearLayout? = null
  private var cardPermLabelTv: TextView? = null
  private var cardConvTitleTv: TextView? = null
  private var cardPermBadgeTv: TextView? = null
  private var cardPermOptionsRow: LinearLayout? = null
  private var cardPermHintTv: TextView? = null
  private var cardOpenAppBtn: Button? = null
  private val optionButtonsByPreset = linkedMapOf<AgentPermissionPreset, Button>()
  private var lastRenderedPresets: List<AgentPermissionPreset> = emptyList()

  private var dismissContainerView: FrameLayout? = null
  private var dismissCircleView: TextView? = null
  private var dismissColorAnimator: ValueAnimator? = null
  private var dismissMoveAnimator: ValueAnimator? = null
  private var isNearDismiss: Boolean = false
  private var isDockedRight: Boolean = true
  private var isDraggingPill: Boolean = false
  private var pillGestureActive: Boolean = false
  private var isDismissingHud: Boolean = false

  private var pulseAnimator: ObjectAnimator? = null
  private var isCardExpanded: Boolean = false
  private var currentSnap: FloatingHudSnapshot = FloatingHudSnapshot()

  private val idleDimRunnable = Runnable {
    if (!isCardExpanded && !currentSnap.awaitingApproval) {
      pillView?.animate()?.alpha(currentSnap.idleAlpha.coerceIn(0.35f, 1.0f))?.setDuration(220L)?.start()
    }
  }

  fun isStopped(): Boolean = stopped

  fun start() {
    if (stopped || started) return
    started = true
    if (!Settings.canDrawOverlays(appContext)) {
      stop()
      return
    }
    if (!callbacksRegistered) {
      runCatching { appContext.registerComponentCallbacks(this) }
        .onSuccess { callbacksRegistered = true }
        .onFailure { Log.w(TAG, "Failed to register ComponentCallbacks", it) }
    }
    refreshLanguageTagAsync()
    currentSnap = FloatingHudStateStore.state.value
    applySnapshot(currentSnap)
    if (stopped) return
    collectJob = hostScope.launch {
      FloatingHudStateStore.state.collectLatest { snap ->
        currentSnap = snap
        applySnapshot(snap)
      }
    }
  }

  fun refreshNow() {
    if (stopped) return
    if (!Settings.canDrawOverlays(appContext)) {
      stop()
      return
    }
    refreshLanguageTagAsync()
    currentSnap = FloatingHudStateStore.state.value
    applySnapshot(currentSnap)
  }

  fun stop() {
    if (stopped) return
    stopped = true
    started = false
    collectJob?.cancel()
    collectJob = null
    pendingAlignRunnable = null
    mainHandler.removeCallbacksAndMessages(null)
    pulseAnimator?.cancel()
    pulseAnimator = null
    cancelPillMoveAnimator()
    cancelDismissColorAnimator()
    cancelDismissMoveAnimator()
    if (callbacksRegistered) {
      runCatching { appContext.unregisterComponentCallbacks(this) }
      callbacksRegistered = false
    }
    removeAllOverlayViews()
    hostScope.cancel()
    onStopped(this)
  }

  @Suppress("OVERRIDE_DEPRECATION")
  override fun onLowMemory() = Unit

  override fun onConfigurationChanged(newConfig: Configuration) {
    if (stopped || isDismissingHud) return
    cachedUiResKey = ""
    cachedUiRes = null
    refreshLanguageTagAsync()
    if (isCardExpanded) {
      isCardExpanded = false
      savedPillYBeforeExpand = null
      removeCardBackdropOnly()
    }
    if (isDraggingPill || pillGestureActive) {
      isDraggingPill = false
      pillGestureActive = false
      activeDragMetrics = null
      pillView?.animate()?.scaleX(1f)?.scaleY(1f)?.setDuration(100L)?.start()
    }
    cancelPillMoveAnimator()
    hideDismissViewImmediate()
    alignPillAfterOrientationChange()
    pendingAlignRunnable?.let { mainHandler.removeCallbacks(it) }
    val delayedAlign = Runnable {
      pendingAlignRunnable = null
      if (!stopped && !isDraggingPill && !isDismissingHud && !isPillMoveAnimating()) {
        alignPillAfterOrientationChange()
      }
    }
    pendingAlignRunnable = delayedAlign
    mainHandler.postDelayed(delayedAlign, 70L)
  }

  private fun dp(value: Int): Int =
    TypedValue.applyDimension(TypedValue.COMPLEX_UNIT_DIP, value.toFloat(), uiContext.resources.displayMetrics).toInt()

  private fun systemBarHeight(dimenName: String, fallbackDp: Int): Int {
    val res = uiContext.resources
    val id = res.getIdentifier(dimenName, "dimen", "android")
    val px = if (id > 0) res.getDimensionPixelSize(id) else 0
    return if (px > 0) px else dp(fallbackDp)
  }

  @Suppress("DEPRECATION")
  private fun readScreenMetrics(): ScreenMetricsInfo {
    val wm = windowManager
    val res = uiContext.resources
    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R && wm != null) {
      val metrics = wm.currentWindowMetrics
      val bounds = metrics.bounds
      val insets = metrics.windowInsets.getInsetsIgnoringVisibility(
        WindowInsets.Type.systemBars() or WindowInsets.Type.displayCutout(),
      )
      return ScreenMetricsInfo(
        width = bounds.width().coerceAtLeast(1),
        height = bounds.height().coerceAtLeast(1),
        insetLeft = insets.left.coerceAtLeast(0),
        insetTop = insets.top.coerceAtLeast(0),
        insetRight = insets.right.coerceAtLeast(0),
        insetBottom = insets.bottom.coerceAtLeast(0),
      )
    }
    val realDm = DisplayMetrics()
    if (wm != null) {
      runCatching { wm.defaultDisplay.getRealMetrics(realDm) }
    }
    val w = if (realDm.widthPixels > 0) realDm.widthPixels else res.displayMetrics.widthPixels
    val h = if (realDm.heightPixels > 0) realDm.heightPixels else res.displayMetrics.heightPixels
    val topBar = systemBarHeight("status_bar_height", 28)
    val navH = systemBarHeight("navigation_bar_height", 24)
    val isLandscape = res.configuration.orientation == Configuration.ORIENTATION_LANDSCAPE
    return ScreenMetricsInfo(
      width = w.coerceAtLeast(1),
      height = h.coerceAtLeast(1),
      insetLeft = 0,
      insetTop = topBar,
      insetRight = if (isLandscape) navH else 0,
      insetBottom = if (isLandscape) dp(12) else navH,
    )
  }

  private fun applyShortEdgesCutoutMode(lp: WindowManager.LayoutParams) {
    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
      lp.layoutInDisplayCutoutMode = WindowManager.LayoutParams.LAYOUT_IN_DISPLAY_CUTOUT_MODE_SHORT_EDGES
    }
  }

  private fun safeLeftPx(sm: ScreenMetricsInfo): Int = sm.insetLeft + dp(2)

  private fun safeRightPx(sm: ScreenMetricsInfo): Int =
    (sm.width - sm.insetRight - dp(2)).coerceAtLeast(safeLeftPx(sm) + dp(80))

  private fun safeTopPx(sm: ScreenMetricsInfo = readScreenMetrics()): Int = sm.insetTop + dp(8)

  private fun safeBottomPx(sm: ScreenMetricsInfo = readScreenMetrics()): Int =
    (sm.height - sm.insetBottom - dp(10)).coerceAtLeast(safeTopPx(sm) + dp(120))

  private fun applySnapshot(snap: FloatingHudSnapshot) {
    if (stopped || isDismissingHud) return
    if (!snap.enabled || snap.safeMode || !Settings.canDrawOverlays(appContext)) {
      stop()
      return
    }
    val shouldShow = FloatingHudStateStore.shouldShowOverlay(snap)
    if (!shouldShow) {
      isCardExpanded = false
      removeCardBackdropOnly()
      hidePillView()
      savedPillYBeforeExpand = null
      hideDismissViewImmediate()
      return
    }

    ensurePillView()
    applyPillGlassBackground(snap)
    updatePillContent(snap)
    if (isCardExpanded) {
      ensureCardBackdropAndView()
      if (cardBackdropView == null || cardView == null) {
        isCardExpanded = false
      } else {
        applyCardGlassBackground(snap)
        updateCardContent(snap)
        repositionCardRelativeToPill()
      }
    } else {
      removeCardBackdropOnly()
    }
  }

  @SuppressLint("ClickableViewAccessibility")
  private fun ensurePillView() {
    if (pillView != null) {
      pillView?.visibility = View.VISIBLE
      return
    }
    val wm = windowManager ?: return
    val root = LinearLayout(uiContext).apply {
      orientation = LinearLayout.HORIZONTAL
      gravity = Gravity.CENTER_VERTICAL
      setPadding(dp(10), dp(7), dp(11), dp(7))
      background = createMatteBackgroundDrawable(999, COLOR_PILL_BG, COLOR_PILL_STROKE)
      elevation = dp(6).toFloat()
    }
    val dot = View(uiContext).apply {
      val sz = dp(9)
      layoutParams = LinearLayout.LayoutParams(sz, sz)
      background = GradientDrawable().apply {
        shape = GradientDrawable.OVAL
        setColor(COLOR_BLUE_DOT)
      }
    }
    val lbl = TextView(uiContext).apply {
      setTextColor(Color.WHITE)
      setTextSize(TypedValue.COMPLEX_UNIT_SP, 12f)
      typeface = Typeface.create(Typeface.MONOSPACE, Typeface.BOLD)
      maxLines = 1
      val lp = LinearLayout.LayoutParams(LinearLayout.LayoutParams.WRAP_CONTENT, LinearLayout.LayoutParams.WRAP_CONTENT)
      lp.marginStart = dp(6)
      layoutParams = lp
    }
    root.addView(dot)
    root.addView(lbl)

    val sm = readScreenMetrics()
    val initialY = (lastDockedPillY ?: (sm.height * 0.28f).toInt()).coerceIn(safeTopPx(sm), safeBottomPx(sm) - dp(44))
    lastDockedPillY = initialY
    val lp = WindowManager.LayoutParams(
      WindowManager.LayoutParams.WRAP_CONTENT,
      WindowManager.LayoutParams.WRAP_CONTENT,
      WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY,
      WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE or WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN,
      PixelFormat.TRANSLUCENT,
    ).apply {
      gravity = Gravity.TOP or Gravity.START
      applyShortEdgesCutoutMode(this)
      x = FloatingHudLayoutMath.computeDockedPillX(
        screenW = sm.width,
        safeLeft = safeLeftPx(sm),
        safeRight = safeRightPx(sm),
        pillW = dp(96),
        dockRight = isDockedRight,
      )
      y = initialY
    }

    val touchSlop = ViewConfiguration.get(uiContext).scaledTouchSlop
    var downRawX = 0f
    var downRawY = 0f
    var startX = 0
    var startY = 0

    root.setOnTouchListener { _, event ->
      if (isDismissingHud) return@setOnTouchListener false
      val p = pillParams ?: return@setOnTouchListener false
      when (event.actionMasked) {
        MotionEvent.ACTION_DOWN -> {
          mainHandler.removeCallbacks(idleDimRunnable)
          cancelPillMoveAnimator()
          root.animate().alpha(1f).setDuration(100L).start()
          downRawX = event.rawX
          downRawY = event.rawY
          startX = p.x
          startY = p.y
          pillGestureActive = true
          isDraggingPill = false
          activeDragMetrics = readScreenMetrics()
          true
        }
        MotionEvent.ACTION_MOVE -> {
          if (!pillGestureActive) return@setOnTouchListener false
          val dx = event.rawX - downRawX
          val dy = event.rawY - downRawY
          if (!isDraggingPill && (abs(dx) > touchSlop || abs(dy) > touchSlop)) {
            isDraggingPill = true
            if (isCardExpanded) {
              isCardExpanded = false
              savedPillYBeforeExpand = null
              removeCardBackdropOnly()
            }
            savedPillYBeforeExpand = null
            showDismissView()
          }
          if (isDraggingPill) {
            val metrics = activeDragMetrics ?: readScreenMetrics().also { activeDragMetrics = it }
            val w = root.width.coerceAtLeast(dp(44))
            val h = root.height.coerceAtLeast(dp(36))
            val (offX, offY) = pillWindowOriginOffset(root, p)
            val sLeft = (safeLeftPx(metrics) - offX).coerceAtLeast(0)
            val sRight = (safeRightPx(metrics) - w - offX).coerceAtLeast(sLeft)
            val sTop = (safeTopPx(metrics) - offY).coerceAtLeast(0)
            val sBot = (safeBottomPx(metrics) - h - offY).coerceAtLeast(sTop)
            p.x = (startX + dx.toInt()).coerceIn(sLeft, sRight)
            p.y = (startY + dy.toInt()).coerceIn(sTop, sBot)
            runCatching { wm.updateViewLayout(root, p) }
            updateDismissHighlight(isNearDismissTarget(event.rawX, event.rawY))
          }
          true
        }
        MotionEvent.ACTION_UP, MotionEvent.ACTION_CANCEL -> {
          val wasGestureActive = pillGestureActive
          val wasDragging = isDraggingPill
          pillGestureActive = false
          isDraggingPill = false
          activeDragMetrics = null
          if (!wasGestureActive) return@setOnTouchListener true
          if (wasDragging) {
            val shouldDismiss = event.actionMasked == MotionEvent.ACTION_UP &&
              isNearDismissTarget(event.rawX, event.rawY)
            if (shouldDismiss) {
              animateDismissAndStop(root, p)
            } else {
              hideDismissViewAnimated()
              root.animate().scaleX(1f).scaleY(1f).setDuration(140L).start()
              snapPillToEdge(root, p)
              scheduleIdleDim()
            }
          } else if (event.actionMasked == MotionEvent.ACTION_UP) {
            onPillClicked()
            scheduleIdleDim()
          }
          true
        }
        else -> false
      }
    }

    root.addOnLayoutChangeListener { v, left, top, right, bottom, oldLeft, oldTop, oldRight, oldBottom ->
      if (pillView !== v || isDraggingPill || isDismissingHud || isPillMoveAnimating()) {
        return@addOnLayoutChangeListener
      }
      if ((right - left) != (oldRight - oldLeft) || (bottom - top) != (oldBottom - oldTop)) {
        v.post {
          if (pillView === v && !isDraggingPill && !isDismissingHud && !isPillMoveAnimating()) {
            alignPillAfterOrientationChange()
          }
        }
      }
    }

    val added = runCatching { wm.addView(root, lp) }
      .onFailure { Log.w(TAG, "Failed to add floating HUD pill overlay", it) }
      .isSuccess
    if (!added) return
    pillView = root
    pillDot = dot
    pillLabel = lbl
    pillParams = lp
    lastAlignedScreenW = 0
    lastAlignedScreenH = 0
    lastAlignedPillW = 0
    lastAlignedPillH = 0
    lastAlignedOrientation = Configuration.ORIENTATION_UNDEFINED
    root.post {
      if (pillView === root && !isDraggingPill && !isDismissingHud && !isPillMoveAnimating()) {
        alignPillAfterOrientationChange()
      }
    }
    scheduleIdleDim()
  }

  private fun pillWindowOriginOffset(root: View, lp: WindowManager.LayoutParams): Pair<Int, Int> {
    if (!root.isAttachedToWindow || root.width <= 0) return 0 to 0
    root.getLocationOnScreen(locationBuf)
    return (locationBuf[0] - lp.x) to (locationBuf[1] - lp.y)
  }

  private fun isPillMoveAnimating(): Boolean = pillMoveAnimator?.isRunning == true

  private fun cancelPillMoveAnimator() {
    val anim = pillMoveAnimator
    pillMoveAnimator = null
    anim?.cancel()
  }

  private fun cancelDismissColorAnimator() {
    val anim = dismissColorAnimator
    dismissColorAnimator = null
    anim?.cancel()
  }

  private fun cancelDismissMoveAnimator() {
    val anim = dismissMoveAnimator
    dismissMoveAnimator = null
    anim?.cancel()
  }

  private fun alignPillAfterOrientationChange() {
    val wm = windowManager ?: return
    val root = pillView ?: return
    val lp = pillParams ?: return
    if (isDraggingPill || isDismissingHud || isPillMoveAnimating()) return
    val sm = readScreenMetrics()
    val viewW = root.width.coerceAtLeast(dp(44))
    val viewH = root.height.coerceAtLeast(dp(36))
    lastAlignedScreenW = sm.width
    lastAlignedScreenH = sm.height
    lastAlignedPillW = root.width
    lastAlignedPillH = root.height
    lastAlignedOrientation = uiContext.resources.configuration.orientation
    val (offX, offY) = pillWindowOriginOffset(root, lp)
    val screenTargetX = FloatingHudLayoutMath.computeDockedPillX(
      screenW = sm.width,
      safeLeft = safeLeftPx(sm),
      safeRight = safeRightPx(sm),
      pillW = viewW,
      dockRight = isDockedRight,
    )
    val targetX = (screenTargetX - offX).coerceAtLeast(0)
    val minY = (safeTopPx(sm) - offY).coerceAtLeast(0)
    val maxY = (safeBottomPx(sm) - viewH - offY).coerceAtLeast(minY)
    val targetY = lp.y.coerceIn(minY, maxY)
    if (savedPillYBeforeExpand == null) {
      lastDockedPillY = targetY
    }
    if (lp.x != targetX || lp.y != targetY) {
      lp.x = targetX
      lp.y = targetY
      runCatching { wm.updateViewLayout(root, lp) }
    }
  }

  private fun snapPillToEdge(root: View, lp: WindowManager.LayoutParams) {
    val wm = windowManager ?: return
    val sm = readScreenMetrics()
    val viewW = root.width.coerceAtLeast(dp(44))
    val (offX, _) = pillWindowOriginOffset(root, lp)
    val sLeft = safeLeftPx(sm)
    val sRight = safeRightPx(sm)
    val pillScreenCenterX = lp.x + offX + viewW / 2
    isDockedRight = pillScreenCenterX >= (sLeft + sRight) / 2
    val screenTargetX = FloatingHudLayoutMath.computeDockedPillX(
      screenW = sm.width,
      safeLeft = sLeft,
      safeRight = sRight,
      pillW = viewW,
      dockRight = isDockedRight,
    )
    val targetX = (screenTargetX - offX).coerceAtLeast(0)
    if (savedPillYBeforeExpand == null) {
      lastDockedPillY = lp.y
    }
    cancelPillMoveAnimator()
    var canceled = false
    val animator = ValueAnimator.ofInt(lp.x, targetX).apply {
      duration = 200L
      interpolator = DecelerateInterpolator(1.6f)
      addUpdateListener { anim ->
        if (canceled || stopped || pillView !== root) return@addUpdateListener
        lp.x = anim.animatedValue as Int
        runCatching { wm.updateViewLayout(root, lp) }
      }
      addListener(
        object : AnimatorListenerAdapter() {
          override fun onAnimationCancel(animation: Animator) {
            canceled = true
          }

          override fun onAnimationEnd(animation: Animator) {
            if (pillMoveAnimator === animation) {
              pillMoveAnimator = null
            }
          }
        },
      )
    }
    pillMoveAnimator = animator
    animator.start()
  }

  private fun animatePillYTo(targetY: Int, durationMs: Long = 165L) {
    val wm = windowManager ?: return
    val root = pillView ?: return
    val lp = pillParams ?: return
    if (lp.y == targetY) return
    cancelPillMoveAnimator()
    var canceled = false
    val animator = ValueAnimator.ofInt(lp.y, targetY).apply {
      duration = durationMs
      interpolator = DecelerateInterpolator()
      addUpdateListener { anim ->
        if (canceled || stopped || pillView !== root) return@addUpdateListener
        lp.y = anim.animatedValue as Int
        runCatching { wm.updateViewLayout(root, lp) }
      }
      addListener(
        object : AnimatorListenerAdapter() {
          override fun onAnimationCancel(animation: Animator) {
            canceled = true
          }

          override fun onAnimationEnd(animation: Animator) {
            if (pillMoveAnimator === animation) {
              pillMoveAnimator = null
            }
            if (!canceled && !stopped && pillView === root && savedPillYBeforeExpand == null) {
              lastDockedPillY = lp.y
            }
          }
        },
      )
    }
    pillMoveAnimator = animator
    animator.start()
  }

  private fun onPillClicked() {
    if (currentSnap.tapAction.equals("open_app", ignoreCase = true)) {
      openMainApp()
      return
    }
    if (!isCardExpanded) {
      expandCard()
    } else {
      collapseCard(restorePill = true)
    }
  }

  private fun expandCard() {
    isCardExpanded = true
    mainHandler.removeCallbacks(idleDimRunnable)
    pillView?.animate()?.alpha(1f)?.setDuration(100L)?.start()
    ensureCardBackdropAndView()
    val backdrop = cardBackdropView
    val card = cardView
    if (backdrop == null || card == null) {
      isCardExpanded = false
      return
    }
    applyCardGlassBackground(currentSnap)
    updateCardContent(currentSnap)
    card.animate().cancel()
    if (backdrop.width <= 0) {
      // Defer exact placement until backdrop's real on-screen origin is measured
      card.alpha = 0f
      backdrop.post {
        if (isCardExpanded && cardView === card) {
          repositionCardRelativeToPill()
          card.alpha = 0f
          card.scaleX = 0.94f
          card.scaleY = 0.94f
          card.animate()
            .alpha(1f)
            .scaleX(1f)
            .scaleY(1f)
            .setDuration(155L)
            .setInterpolator(DecelerateInterpolator(1.4f))
            .start()
        }
      }
    } else {
      repositionCardRelativeToPill()
      if (card.alpha < 0.99f) {
        card.scaleX = 0.94f
        card.scaleY = 0.94f
        card.animate()
          .alpha(1f)
          .scaleX(1f)
          .scaleY(1f)
          .setDuration(155L)
          .setInterpolator(DecelerateInterpolator(1.4f))
          .start()
      }
    }
  }

  private fun collapseCard(restorePill: Boolean) {
    isCardExpanded = false
    val origY = savedPillYBeforeExpand
    savedPillYBeforeExpand = null
    if (restorePill && origY != null) {
      animatePillYTo(origY, durationMs = 175L)
    }
    val backdrop = cardBackdropView
    val card = cardView
    if (backdrop != null && card != null) {
      backdrop.isClickable = false
      card.animate().cancel()
      card.animate()
        .alpha(0f)
        .scaleX(0.94f)
        .scaleY(0.94f)
        .setDuration(115L)
        .setInterpolator(AccelerateInterpolator(1.2f))
        .withEndAction {
          if (!isCardExpanded && cardView === card) {
            removeCardBackdropOnly()
          }
        }
        .start()
    } else {
      removeCardBackdropOnly()
    }
    scheduleIdleDim()
  }

  private fun applyPillAwaitingBorder(root: View, snap: FloatingHudSnapshot) {
    val bg = root.background
    if (bg is GradientDrawable) {
      bg.setStroke(dp(1), if (snap.awaitingApproval) COLOR_AMBER_SOLID else COLOR_PILL_STROKE)
      if (root.foreground != null) root.foreground = null
    } else if (snap.awaitingApproval) {
      val border = pillAlertBorderDrawable ?: GradientDrawable().apply {
        shape = GradientDrawable.RECTANGLE
        cornerRadius = dp(999).toFloat()
        setColor(Color.TRANSPARENT)
        setStroke(dp(1), COLOR_AMBER_SOLID)
      }.also { pillAlertBorderDrawable = it }
      if (root.foreground !== border) root.foreground = border
    } else if (root.foreground != null) {
      root.foreground = null
    }
  }

  private fun updatePillContent(snap: FloatingHudSnapshot) {
    val root = pillView ?: return
    val dot = pillDot ?: return
    val lbl = pillLabel ?: return

    val dotColor = when {
      snap.awaitingApproval -> COLOR_AMBER_SOLID
      !snap.bridgeConnected -> COLOR_DISCONNECTED_DOT
      snap.isRunning -> COLOR_RUNNING_DOT
      else -> COLOR_BLUE_DOT
    }
    (dot.background as? GradientDrawable)?.setColor(dotColor)
    applyPillAwaitingBorder(root, snap)

    val isDotOnly = snap.dockStyle.equals("dot", ignoreCase = true)
    if (isDotOnly && !snap.awaitingApproval) {
      lbl.visibility = View.GONE
      root.setPadding(dp(11), dp(11), dp(11), dp(11))
    } else {
      lbl.visibility = View.VISIBLE
      root.setPadding(dp(10), dp(7), dp(11), dp(7))
      lbl.text = when {
        snap.awaitingApproval -> localizedRes().getString(R.string.hud_status_awaiting_short)
        isDotOnly -> "!"
        snap.isRunning -> "▶ ${snap.tokensCompact}"
        else -> snap.tokensCompact
      }
    }

    if (snap.isRunning || snap.awaitingApproval) {
      if (pulseAnimator == null) {
        pulseAnimator = ObjectAnimator.ofFloat(dot, View.ALPHA, 1f, 0.25f, 1f).apply {
          duration = 1100L
          repeatCount = ValueAnimator.INFINITE
          start()
        }
      }
      mainHandler.removeCallbacks(idleDimRunnable)
      root.alpha = 1f
    } else {
      pulseAnimator?.cancel()
      pulseAnimator = null
      dot.alpha = 1f
      scheduleIdleDim()
    }
    if (!isDraggingPill && !isDismissingHud && !isPillMoveAnimating()) {
      val sm = readScreenMetrics()
      val orient = uiContext.resources.configuration.orientation
      if (sm.width != lastAlignedScreenW || sm.height != lastAlignedScreenH || orient != lastAlignedOrientation) {
        root.post {
          if (pillView === root && !isDraggingPill && !isDismissingHud && !isPillMoveAnimating()) {
            alignPillAfterOrientationChange()
          }
        }
      }
    }
  }

  private fun scheduleIdleDim() {
    mainHandler.removeCallbacks(idleDimRunnable)
    if (!isCardExpanded && !currentSnap.isRunning && !currentSnap.awaitingApproval) {
      mainHandler.postDelayed(idleDimRunnable, 2800L)
    }
  }

  private fun resolveCardWidthPx(sm: ScreenMetricsInfo = readScreenMetrics()): Int {
    val usableW = (safeRightPx(sm) - safeLeftPx(sm) - dp(8)).coerceAtLeast(dp(220))
    return minOf(dp(320), usableW).coerceAtLeast(dp(220))
  }

  private fun ensureCardBackdropAndView() {
    if (cardBackdropView != null && cardView != null) {
      cardBackdropView?.visibility = View.VISIBLE
      return
    }
    val wm = windowManager ?: return
    val cardWidth = resolveCardWidthPx()

    val backdrop = FrameLayout(uiContext).apply {
      setBackgroundColor(resolveBackdropColor(currentSnap))
      isClickable = true
      setOnClickListener { collapseCard(restorePill = true) }
    }

    val card = LinearLayout(uiContext).apply {
      orientation = LinearLayout.VERTICAL
      isClickable = true
      setPadding(dp(13), dp(11), dp(13), dp(11))
      background = createMatteBackgroundDrawable(16, COLOR_CARD_BG, COLOR_CARD_STROKE)
      elevation = dp(12).toFloat()
    }

    // Header row: Account Name + Close
    val header = LinearLayout(uiContext).apply {
      orientation = LinearLayout.HORIZONTAL
      gravity = Gravity.CENTER_VERTICAL
    }
    val titleTv = TextView(uiContext).apply {
      setTextColor(Color.WHITE)
      setTextSize(TypedValue.COMPLEX_UNIT_SP, 13.5f)
      typeface = Typeface.DEFAULT_BOLD
      maxLines = 1
      ellipsize = TextUtils.TruncateAt.END
      layoutParams = LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f)
    }
    val closeBtn = TextView(uiContext).apply {
      text = "✕"
      setTextColor(COLOR_CLOSE_ICON)
      setTextSize(TypedValue.COMPLEX_UNIT_SP, 14f)
      setPadding(dp(8), dp(2), dp(4), dp(2))
      setOnClickListener { collapseCard(restorePill = true) }
    }
    header.addView(titleTv)
    header.addView(closeBtn)
    card.addView(header)

    val approvalTv = TextView(uiContext).apply {
      setTextColor(COLOR_AMBER_TEXT)
      setTextSize(TypedValue.COMPLEX_UNIT_SP, 12f)
      setPadding(dp(10), dp(6), dp(10), dp(6))
      background = GradientDrawable().apply {
        shape = GradientDrawable.RECTANGLE
        cornerRadius = dp(10).toFloat()
        setColor(COLOR_AMBER_BG)
      }
      val lp = LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT)
      lp.topMargin = dp(7)
      layoutParams = lp
      visibility = View.GONE
    }
    card.addView(approvalTv)

    // Line 1: Tok / TPS / Ctx
    val line1Tv = TextView(uiContext).apply {
      setTextColor(COLOR_TEXT_PRIMARY)
      setTextSize(TypedValue.COMPLEX_UNIT_SP, 12f)
      typeface = Typeface.MONOSPACE
      maxLines = 1
      ellipsize = TextUtils.TruncateAt.END
      val lp = LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT)
      lp.topMargin = dp(7)
      layoutParams = lp
    }
    card.addView(line1Tv)

    // Line 2: Quota / Usage (fallback TextView + strictly aligned TableLayout)
    val line2Tv = TextView(uiContext).apply {
      setTextColor(COLOR_QUOTA_TEXT)
      setTextSize(TypedValue.COMPLEX_UNIT_SP, 10.5f)
      typeface = Typeface.MONOSPACE
      maxLines = 2
      setLineSpacing(dp(2).toFloat(), 1.0f)
      ellipsize = TextUtils.TruncateAt.END
      val lp = LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT)
      lp.topMargin = dp(4)
      layoutParams = lp
      visibility = View.GONE
    }
    card.addView(line2Tv)

    val quotaTable = TableLayout(uiContext).apply {
      isShrinkAllColumns = false
      isStretchAllColumns = false
      setColumnShrinkable(1, true)
      val lp = LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT)
      lp.topMargin = dp(4)
      layoutParams = lp
      visibility = View.GONE
    }
    card.addView(quotaTable)

    val customMetricsContainer = LinearLayout(uiContext).apply {
      orientation = LinearLayout.VERTICAL
      val lp = LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT)
      lp.topMargin = dp(4)
      layoutParams = lp
      visibility = View.GONE
    }
    card.addView(customMetricsContainer)

    // Divider
    val divider = View(uiContext).apply {
      setBackgroundColor(COLOR_DIVIDER)
      val lp = LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, dp(1))
      lp.topMargin = dp(9)
      lp.bottomMargin = dp(8)
      layoutParams = lp
    }
    card.addView(divider)

    // #16 Permission row: Label + Ellipsized Conversation Title + Active Mode Badge
    val permRow = LinearLayout(uiContext).apply {
      orientation = LinearLayout.HORIZONTAL
      gravity = Gravity.CENTER_VERTICAL
    }
    val permLabelTv = TextView(uiContext).apply {
      setTextColor(COLOR_TEXT_MUTED)
      setTextSize(TypedValue.COMPLEX_UNIT_SP, 11.5f)
      maxLines = 1
      layoutParams = LinearLayout.LayoutParams(LinearLayout.LayoutParams.WRAP_CONTENT, LinearLayout.LayoutParams.WRAP_CONTENT)
    }
    val convTitleTv = TextView(uiContext).apply {
      setTextColor(COLOR_TEXT_SECONDARY)
      setTextSize(TypedValue.COMPLEX_UNIT_SP, 11.5f)
      maxLines = 1
      ellipsize = TextUtils.TruncateAt.END
      val lp = LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f)
      lp.marginStart = dp(6)
      lp.marginEnd = dp(6)
      layoutParams = lp
    }
    val permBadgeTv = TextView(uiContext).apply {
      setTextSize(TypedValue.COMPLEX_UNIT_SP, 11f)
      typeface = Typeface.DEFAULT_BOLD
      maxLines = 1
      setPadding(dp(8), dp(3), dp(8), dp(3))
      background = GradientDrawable().apply {
        shape = GradientDrawable.RECTANGLE
        cornerRadius = dp(999).toFloat()
        setColor(COLOR_BADGE_DEFAULT_INIT_BG)
      }
    }
    permRow.addView(permLabelTv)
    permRow.addView(convTitleTv)
    permRow.addView(permBadgeTv)
    card.addView(permRow)

    // Evenly distributed permission options row (4 for Desktop App, 3 for CLI)
    val optionsRow = LinearLayout(uiContext).apply {
      orientation = LinearLayout.HORIZONTAL
      val lp = LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT)
      lp.topMargin = dp(8)
      layoutParams = lp
    }
    card.addView(optionsRow)

    val hintTv = TextView(uiContext).apply {
      setTextColor(COLOR_TEXT_MUTED)
      setTextSize(TypedValue.COMPLEX_UNIT_SP, 10.5f)
      val lp = LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT)
      lp.topMargin = dp(5)
      layoutParams = lp
      visibility = View.GONE
    }
    card.addView(hintTv)

    val openAppBtn = Button(uiContext, null, android.R.attr.borderlessButtonStyle).apply {
      isAllCaps = false
      setTextColor(Color.WHITE)
      setTextSize(TypedValue.COMPLEX_UNIT_SP, 12.5f)
      typeface = Typeface.DEFAULT_BOLD
      minHeight = 0
      minimumHeight = 0
      setPadding(dp(10), dp(8), dp(10), dp(8))
      background = GradientDrawable().apply {
        shape = GradientDrawable.RECTANGLE
        cornerRadius = dp(10).toFloat()
        setColor(COLOR_OPEN_APP_BG)
      }
      val lp = LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT)
      lp.topMargin = dp(9)
      layoutParams = lp
      setOnClickListener {
        collapseCard(restorePill = true)
        openMainApp()
      }
    }
    card.addView(openAppBtn)

    val cardLp = FrameLayout.LayoutParams(cardWidth, FrameLayout.LayoutParams.WRAP_CONTENT).apply {
      gravity = Gravity.TOP or Gravity.START
    }
    backdrop.addView(card, cardLp)

    val backdropLp = WindowManager.LayoutParams(
      WindowManager.LayoutParams.MATCH_PARENT,
      WindowManager.LayoutParams.MATCH_PARENT,
      WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY,
      WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE or WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN,
      PixelFormat.TRANSLUCENT,
    ).apply {
      gravity = Gravity.TOP or Gravity.START
      applyShortEdgesCutoutMode(this)
      applyBackdropBlur(this, wm, currentSnap)
    }

    val added = runCatching { wm.addView(backdrop, backdropLp) }
      .onFailure { Log.w(TAG, "Failed to add floating HUD card overlay", it) }
      .isSuccess
    if (!added) {
      isCardExpanded = false
      return
    }
    cardBackdropView = backdrop
    cardBackdropParams = backdropLp
    cardView = card
    lastCardGlassSig = ""
    cardTitleTv = titleTv
    cardApprovalTv = approvalTv
    cardTelemetryLine1Tv = line1Tv
    cardQuotaLine2Tv = line2Tv
    cardQuotaTable = quotaTable
    lastRenderedQuotaRows = emptyList()
    cardCustomMetricsContainer = customMetricsContainer
    lastRenderedCustomMetrics = emptyList()
    cardPermDivider = divider
    cardPermRow = permRow
    cardPermLabelTv = permLabelTv
    cardConvTitleTv = convTitleTv
    cardPermBadgeTv = permBadgeTv
    cardPermOptionsRow = optionsRow
    cardPermHintTv = hintTv
    cardOpenAppBtn = openAppBtn
    lastRenderedPresets = emptyList()
    optionButtonsByPreset.clear()
  }

  private fun rebuildCustomMetrics(rows: List<HudCustomMetricRow>) {
    val container = cardCustomMetricsContainer ?: return
    val capped = rows.take(3)
    if (capped.isEmpty()) {
      container.visibility = View.GONE
      return
    }
    container.visibility = View.VISIBLE
    if (capped == lastRenderedCustomMetrics && container.childCount == capped.size) return
    container.removeAllViews()
    lastRenderedCustomMetrics = capped.toList()
    for (rowData in capped) {
      val row = LinearLayout(uiContext).apply {
        orientation = LinearLayout.HORIZONTAL
        gravity = Gravity.CENTER_VERTICAL
        val lp = LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT)
        lp.topMargin = dp(2)
        layoutParams = lp
      }
      val labelTv = TextView(uiContext).apply {
        text = rowData.label
        setTextColor(COLOR_TEXT_MUTED)
        setTextSize(TypedValue.COMPLEX_UNIT_SP, 10.5f)
        maxLines = 1
        ellipsize = TextUtils.TruncateAt.END
        layoutParams = LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f)
      }
      val accentColor = rowData.accentHex?.let { hex ->
        runCatching { Color.parseColor(hex) }.getOrNull()
      } ?: COLOR_TEXT_PRIMARY
      val valTv = TextView(uiContext).apply {
        text = rowData.value
        setTextColor(accentColor)
        setTextSize(TypedValue.COMPLEX_UNIT_SP, 10.5f)
        typeface = Typeface.MONOSPACE
        maxLines = 1
        ellipsize = TextUtils.TruncateAt.END
        layoutParams = LinearLayout.LayoutParams(LinearLayout.LayoutParams.WRAP_CONTENT, LinearLayout.LayoutParams.WRAP_CONTENT)
      }
      row.addView(labelTv)
      row.addView(valTv)
      container.addView(row)
    }
  }

  private fun rebuildQuotaTable(rows: List<HudQuotaPoolRow>) {
    val table = cardQuotaTable ?: return
    table.visibility = View.VISIBLE
    if (rows == lastRenderedQuotaRows && table.childCount == rows.size) return
    table.removeAllViews()
    lastRenderedQuotaRows = rows.toList()

    fun makeCell(textStr: String, gravity: Int, endPadDp: Int, ellipsizeEnd: Boolean = false): TextView {
      return TextView(uiContext).apply {
        text = textStr
        setTextColor(COLOR_QUOTA_TEXT)
        setTextSize(TypedValue.COMPLEX_UNIT_SP, 10.5f)
        typeface = Typeface.MONOSPACE
        fontFeatureSettings = "tnum"
        includeFontPadding = false
        maxLines = 1
        if (ellipsizeEnd) {
          ellipsize = TextUtils.TruncateAt.END
        }
        this.gravity = gravity
        layoutParams = TableRow.LayoutParams(
          TableRow.LayoutParams.WRAP_CONTENT,
          TableRow.LayoutParams.WRAP_CONTENT,
        )
        setPadding(0, dp(1), dp(endPadDp), dp(1))
      }
    }

    val anyHas5h = rows.any { it.fiveHourText.isNotEmpty() }
    val anyHasWeekly = rows.any { it.weeklyText.isNotEmpty() }

    for (idx in rows.indices) {
      val rowData = rows[idx]
      val tr = TableRow(uiContext).apply {
        layoutParams = TableLayout.LayoutParams(
          TableLayout.LayoutParams.MATCH_PARENT,
          TableLayout.LayoutParams.WRAP_CONTENT,
        )
      }
      tr.addView(makeCell(if (idx == 0) "Usage:" else "", Gravity.START, 6))
      tr.addView(makeCell(rowData.label, Gravity.START, 10, ellipsizeEnd = true))
      if (anyHas5h) {
        tr.addView(makeCell(rowData.fiveHourText.trim(), Gravity.END, if (anyHasWeekly) 8 else 0))
      }
      if (anyHasWeekly) {
        tr.addView(makeCell(rowData.weeklyText.trim(), Gravity.END, 0))
      }
      table.addView(tr)
    }
    table.requestLayout()
  }

  private fun rebuildPermissionOptionsRow(presets: List<AgentPermissionPreset>) {
    val row = cardPermOptionsRow ?: return
    if (presets == lastRenderedPresets && optionButtonsByPreset.size == presets.size) return
    row.removeAllViews()
    optionButtonsByPreset.clear()
    lastRenderedPresets = presets.toList()

    for (idx in presets.indices) {
      val preset = presets[idx]
      val spec = permissionPresetUiSpec(preset)
      val btn = Button(uiContext, null, android.R.attr.borderlessButtonStyle).apply {
        text = spec.shortLabel
        isAllCaps = false
        filterTouchesWhenObscured = true
        setTextSize(TypedValue.COMPLEX_UNIT_SP, 10.5f)
        maxLines = 1
        ellipsize = TextUtils.TruncateAt.END
        gravity = Gravity.CENTER
        minWidth = 0
        minimumWidth = 0
        minHeight = 0
        minimumHeight = 0
        setPadding(dp(4), dp(7), dp(4), dp(7))
        background = GradientDrawable().apply {
          shape = GradientDrawable.RECTANGLE
          cornerRadius = dp(9).toFloat()
        }
        val lp = LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f)
        if (idx < presets.lastIndex) lp.marginEnd = dp(4)
        layoutParams = lp
        setOnClickListener {
          val needsForegroundAuth = FloatingHudStateStore.onSelectPermissionPreset?.invoke(preset) ?: false
          if (needsForegroundAuth) {
            collapseCard(restorePill = true)
            openMainApp()
          }
        }
      }
      optionButtonsByPreset[preset] = btn
      row.addView(btn)
    }
  }

  private fun repositionCardRelativeToPill() {
    val card = cardView ?: return
    val backdrop = cardBackdropView ?: return
    val pill = pillView ?: return
    val p = pillParams ?: return

    val sm = readScreenMetrics()
    val cardW = resolveCardWidthPx(sm)
    card.measure(
      View.MeasureSpec.makeMeasureSpec(cardW, View.MeasureSpec.EXACTLY),
      View.MeasureSpec.makeMeasureSpec(0, View.MeasureSpec.UNSPECIFIED),
    )
    val cardH = card.measuredHeight.coerceAtLeast(dp(140))
    val pillW = pill.width.takeIf { it > 0 } ?: dp(96)
    val pillH = pill.height.takeIf { it > 0 } ?: dp(34)

    val (pillOffX, pillOffY) = pillWindowOriginOffset(pill, p)
    val anchorParamY = savedPillYBeforeExpand ?: p.y
    val pillScreenX = p.x + pillOffX
    val anchorPillScreenY = anchorParamY + pillOffY
    val sLeft = safeLeftPx(sm)
    val sRight = safeRightPx(sm)
    val sTop = safeTopPx(sm)
    val sBot = safeBottomPx(sm)
    val gapPx = dp(8)

    val layout = FloatingHudLayoutMath.computeExpandedLayout(
      screenW = sm.width,
      screenH = sm.height,
      safeTop = sTop,
      safeBottom = sBot,
      horizontalMargin = dp(8),
      gapPx = gapPx,
      pillX = pillScreenX,
      pillY = anchorPillScreenY,
      pillW = pillW,
      pillH = pillH,
      cardW = cardW,
      cardH = cardH,
      safeLeft = sLeft,
      safeRight = sRight,
    )

    val targetPillParamY = (layout.adjustedPillY - pillOffY).coerceAtLeast(0)
    if (layout.pillSqueezed) {
      if (savedPillYBeforeExpand == null) {
        savedPillYBeforeExpand = anchorParamY
      }
      animatePillYTo(targetPillParamY, durationMs = 150L)
    } else {
      val restoreY = savedPillYBeforeExpand
      if (restoreY != null) {
        savedPillYBeforeExpand = null
        animatePillYTo(restoreY, durationMs = 150L)
      }
    }

    val hasBackdropBounds = backdrop.isAttachedToWindow && backdrop.width > 0 && backdrop.height > 0
    val backdropLocX: Int
    val backdropLocY: Int
    if (hasBackdropBounds) {
      backdrop.getLocationOnScreen(locationBuf)
      backdropLocX = locationBuf[0]
      backdropLocY = locationBuf[1]
    } else {
      backdropLocX = 0
      backdropLocY = 0
    }
    val localMaxX = if (hasBackdropBounds) (backdrop.width - cardW).coerceAtLeast(0) else Int.MAX_VALUE
    val localMaxY = if (hasBackdropBounds) (backdrop.height - cardH).coerceAtLeast(0) else Int.MAX_VALUE
    val desiredLeft = (layout.cardX - backdropLocX).coerceIn(0, localMaxX)
    var desiredTop = (layout.cardY - backdropLocY).coerceIn(0, localMaxY)

    // Strict zero-overlap guard in real screen coordinates even if OEM insets shift backdrop origin
    if (hasBackdropBounds) {
      val targetPillScreenTop = layout.adjustedPillY
      val targetPillScreenBot = targetPillScreenTop + pillH
      val actualCardScreenTop = backdropLocY + desiredTop
      val actualCardScreenBot = actualCardScreenTop + cardH
      val horizOverlap = layout.cardX < (pillScreenX + pillW) && (layout.cardX + cardW) > pillScreenX
      if (horizOverlap) {
        if (layout.openAbove && actualCardScreenBot > targetPillScreenTop - gapPx) {
          val maxTopAbove = (targetPillScreenTop - gapPx - cardH - backdropLocY).coerceAtLeast(0)
          desiredTop = minOf(desiredTop, maxTopAbove)
        } else if (!layout.openAbove && actualCardScreenTop < targetPillScreenBot + gapPx) {
          val minTopBelow = (targetPillScreenBot + gapPx - backdropLocY).coerceIn(0, localMaxY)
          desiredTop = maxOf(desiredTop, minTopBelow)
        }
      }
    }

    val cardLp = card.layoutParams as? FrameLayout.LayoutParams
    if (cardLp != null && (cardLp.width != cardW || cardLp.leftMargin != desiredLeft || cardLp.topMargin != desiredTop)) {
      cardLp.width = cardW
      cardLp.leftMargin = desiredLeft
      cardLp.topMargin = desiredTop
      card.layoutParams = cardLp
    }
  }

  private fun updateCardContent(snap: FloatingHudSnapshot) {
    val uiRes = localizedRes()
    val stroke1dp = dp(1)
    cardTitleTv?.text = snap.accountLabel.ifBlank { "Antigravity" }

    cardApprovalTv?.apply {
      if (snap.awaitingApproval) {
        visibility = View.VISIBLE
        text = snap.approvalSummary.ifBlank {
          uiRes.getString(R.string.hud_card_awaiting_body)
        }
      } else {
        visibility = View.GONE
      }
    }

    cardTelemetryLine1Tv?.text = if (snap.bridgeConnected) {
      val parts = mutableListOf("Tok ${snap.tokensCompact}")
      if (snap.tpsText.isNotBlank()) parts += snap.tpsText
      if (snap.contextPct > 0) parts += "Ctx ${snap.contextPct}%"
      parts.joinToString(" · ")
    } else {
      uiRes.getString(R.string.hud_card_bridge_offline)
    }

    val quotaRows = snap.quotaRows
    if (snap.bridgeConnected && quotaRows.isNotEmpty()) {
      cardQuotaLine2Tv?.visibility = View.GONE
      rebuildQuotaTable(quotaRows)
    } else if (snap.bridgeConnected && snap.quotaLineText.isNotBlank()) {
      cardQuotaTable?.visibility = View.GONE
      cardQuotaLine2Tv?.apply {
        visibility = View.VISIBLE
        text = snap.quotaLineText
      }
    } else {
      cardQuotaTable?.visibility = View.GONE
      cardQuotaLine2Tv?.visibility = View.GONE
    }

    if (!snap.safeMode && snap.customMetrics.isNotEmpty()) {
      rebuildCustomMetrics(snap.customMetrics)
    } else {
      cardCustomMetricsContainer?.visibility = View.GONE
    }

    if (snap.legacyBridgeMode) {
      cardPermDivider?.visibility = View.GONE
      cardPermRow?.visibility = View.GONE
      cardPermOptionsRow?.visibility = View.GONE
      cardPermHintTv?.visibility = View.GONE
    } else {
      cardPermDivider?.visibility = View.VISIBLE
      cardPermRow?.visibility = View.VISIBLE
      cardPermOptionsRow?.visibility = View.VISIBLE
      cardPermLabelTv?.text = uiRes.getString(R.string.hud_card_current_chat)
      cardConvTitleTv?.apply {
        if (snap.conversationTitle.isNotBlank()) {
          visibility = View.VISIBLE
          text = snap.conversationTitle
        } else {
          visibility = View.INVISIBLE
          text = ""
        }
      }

      val badgeSpec = permissionPresetUiSpec(snap.permissionPreset)
      cardPermBadgeTv?.apply {
        text = badgeSpec.badgeLabelRes?.let { uiRes.getString(it) } ?: "--"
        setTextColor(badgeSpec.badgeFg)
        (background as? GradientDrawable)?.setColor(badgeSpec.badgeBg)
      }

      val presets = snap.supportedPermissionPresets.ifEmpty { FloatingHudStateStore.DEFAULT_PRESETS }
      rebuildPermissionOptionsRow(presets)

      val canRemoteSwitch = snap.bridgeConnected && snap.allowRemotePermissionSwitch && snap.permissionControlEnabled
      for ((preset, btn) in optionButtonsByPreset) {
        val isSel = preset == snap.permissionPreset
        btn.isEnabled = canRemoteSwitch
        btn.alpha = if (canRemoteSwitch) 1f else 0.45f
        btn.typeface = if (isSel) Typeface.DEFAULT_BOLD else Typeface.DEFAULT
        val spec = permissionPresetUiSpec(preset)
        val fgColor = if (isSel) spec.selFg else COLOR_TEXT_SECONDARY
        val fillColor = if (isSel) spec.selBg else COLOR_BTN_UNSEL_BG
        val strokeColor = if (isSel) spec.selStroke else COLOR_BTN_UNSEL_STROKE
        btn.setTextColor(fgColor)
        (btn.background as? GradientDrawable)?.apply {
          setColor(fillColor)
          setStroke(stroke1dp, strokeColor)
        }
      }

      cardPermHintTv?.apply {
        if (!canRemoteSwitch) {
          visibility = View.VISIBLE
          text = when {
            !snap.permissionControlEnabled ->
              uiRes.getString(R.string.hud_card_perm_disabled)
            !snap.bridgeConnected ->
              uiRes.getString(R.string.hud_card_perm_connect_hint)
            else ->
              uiRes.getString(R.string.hud_card_perm_pc_toggle_hint)
          }
        } else {
          visibility = View.GONE
        }
      }
    }

    cardOpenAppBtn?.apply {
      if (snap.appInForeground) {
        visibility = View.GONE
      } else {
        visibility = View.VISIBLE
        text = uiRes.getString(R.string.hud_card_open_app)
      }
    }
  }

  private fun showDismissView() {
    val wm = windowManager ?: return
    val sm = readScreenMetrics()
    if (dismissContainerView == null || dismissCircleView == null) {
      val containerSz = dp(92)
      val circleSz = dp(54)
      val circle = TextView(uiContext).apply {
        text = "✕"
        gravity = Gravity.CENTER
        setTextColor(Color.WHITE)
        setTextSize(TypedValue.COMPLEX_UNIT_SP, 20f)
        background = GradientDrawable().apply {
          shape = GradientDrawable.OVAL
          setColor(COLOR_DISMISS_BG)
          setStroke(dp(1), COLOR_DISMISS_STROKE)
        }
        elevation = dp(8).toFloat()
      }
      val container = FrameLayout(uiContext).apply {
        clipChildren = false
        clipToPadding = false
        addView(
          circle,
          FrameLayout.LayoutParams(circleSz, circleSz, Gravity.CENTER),
        )
      }
      val lp = WindowManager.LayoutParams(
        containerSz,
        containerSz,
        WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY,
        WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE or WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN,
        PixelFormat.TRANSLUCENT,
      ).apply {
        gravity = Gravity.BOTTOM or Gravity.CENTER_HORIZONTAL
        y = sm.insetBottom + dp(20)
        applyShortEdgesCutoutMode(this)
      }
      val added = runCatching { wm.addView(container, lp) }
        .onFailure { Log.w(TAG, "Failed to add floating HUD dismiss overlay", it) }
        .isSuccess
      if (!added) return
      dismissContainerView = container
      dismissCircleView = circle
    } else {
      val lp = dismissContainerView?.layoutParams as? WindowManager.LayoutParams
      if (lp != null) {
        val targetBottom = sm.insetBottom + dp(20)
        if (lp.y != targetBottom) {
          lp.y = targetBottom
          runCatching { dismissContainerView?.let { wm.updateViewLayout(it, lp) } }
        }
      }
    }

    isNearDismiss = false
    val container = dismissContainerView ?: return
    val circle = dismissCircleView ?: return
    (circle.background as? GradientDrawable)?.setColor(COLOR_DISMISS_BG)
    circle.animate().cancel()
    container.visibility = View.VISIBLE
    circle.translationY = dp(48).toFloat()
    circle.scaleX = 0.65f
    circle.scaleY = 0.65f
    circle.alpha = 0f
    circle.animate()
      .translationY(0f)
      .scaleX(1f)
      .scaleY(1f)
      .alpha(1f)
      .setDuration(210L)
      .setInterpolator(DecelerateInterpolator(2.0f))
      .start()
  }

  private fun updateDismissHighlight(near: Boolean) {
    if (isNearDismiss == near) return
    isNearDismiss = near
    val circle = dismissCircleView ?: return
    val bg = circle.background as? GradientDrawable
    if (near) {
      runCatching { pillView?.performHapticFeedback(HapticFeedbackConstants.CLOCK_TICK) }
    }
    cancelDismissColorAnimator()
    val fromColor = if (near) COLOR_DISMISS_BG else COLOR_DISMISS_BG_NEAR
    val toColor = if (near) COLOR_DISMISS_BG_NEAR else COLOR_DISMISS_BG
    val animator = ValueAnimator.ofArgb(fromColor, toColor).apply {
      duration = 160L
      addUpdateListener { anim ->
        bg?.setColor(anim.animatedValue as Int)
      }
      addListener(
        object : AnimatorListenerAdapter() {
          override fun onAnimationEnd(animation: Animator) {
            if (dismissColorAnimator === animation) {
              dismissColorAnimator = null
            }
          }
        },
      )
    }
    dismissColorAnimator = animator
    animator.start()
    circle.animate().cancel()
    circle.animate()
      .scaleX(if (near) 1.20f else 1.0f)
      .scaleY(if (near) 1.20f else 1.0f)
      .setDuration(170L)
      .setInterpolator(if (near) OvershootInterpolator(1.5f) else DecelerateInterpolator())
      .start()

    pillView?.animate()?.apply {
      cancel()
      scaleX(if (near) 0.88f else 1.0f)
      scaleY(if (near) 0.88f else 1.0f)
      setDuration(140L)
      setInterpolator(DecelerateInterpolator())
      start()
    }
  }

  private fun resolveDismissCenterScreen(): Pair<Float, Float> {
    val circle = dismissCircleView
    if (circle != null && circle.isAttachedToWindow && circle.width > 0 && circle.height > 0) {
      circle.getLocationOnScreen(locationBuf)
      return (locationBuf[0] + circle.width / 2f) to (locationBuf[1] + circle.height / 2f)
    }
    val sm = readScreenMetrics()
    return (sm.width / 2f) to (sm.height - sm.insetBottom - dp(66).toFloat())
  }

  private fun isNearDismissTarget(rawX: Float, rawY: Float): Boolean {
    val container = dismissContainerView
    val circle = dismissCircleView
    if (container == null || container.visibility != View.VISIBLE || circle == null || !circle.isAttachedToWindow) {
      return false
    }
    val (targetX, targetY) = resolveDismissCenterScreen()
    val dx = rawX - targetX
    val dy = rawY - targetY
    return (dx * dx + dy * dy) <= (dp(64) * dp(64))
  }

  private fun animateDismissAndStop(root: View, lp: WindowManager.LayoutParams) {
    if (isDismissingHud) return
    val wm = windowManager
    if (wm == null) {
      removeAllOverlayViews()
      FloatingHudStateStore.onUserDismissedHud?.invoke()
      stop()
      return
    }
    isDismissingHud = true
    cancelPillMoveAnimator()
    cancelDismissMoveAnimator()

    val (centerX, centerY) = resolveDismissCenterScreen()
    val (offX, offY) = pillWindowOriginOffset(root, lp)
    val pillW = root.width.coerceAtLeast(dp(44))
    val pillH = root.height.coerceAtLeast(dp(36))
    val startX = lp.x
    val startY = lp.y
    val targetX = (centerX - offX - pillW / 2f).toInt()
    val targetY = (centerY - offY - pillH / 2f).toInt()

    root.animate().cancel()
    root.animate()
      .scaleX(0.18f)
      .scaleY(0.18f)
      .alpha(0f)
      .setDuration(185L)
      .setInterpolator(AccelerateInterpolator(1.2f))
      .start()

    dismissCircleView?.animate()?.apply {
      cancel()
      scaleX(0.42f)
      scaleY(0.42f)
      translationY(dp(28).toFloat())
      alpha(0f)
      setDuration(195L)
      setInterpolator(AccelerateInterpolator(1.2f))
      start()
    }

    var canceled = false
    val animator = ValueAnimator.ofFloat(0f, 1f).apply {
      duration = 190L
      interpolator = AccelerateDecelerateInterpolator()
      addUpdateListener { anim ->
        if (canceled || stopped) return@addUpdateListener
        val t = anim.animatedValue as Float
        lp.x = (startX + (targetX - startX) * t).toInt()
        lp.y = (startY + (targetY - startY) * t).toInt()
        runCatching { if (pillView === root) wm.updateViewLayout(root, lp) }
      }
      addListener(
        object : AnimatorListenerAdapter() {
          override fun onAnimationCancel(animation: Animator) {
            canceled = true
          }

          override fun onAnimationEnd(animation: Animator) {
            if (dismissMoveAnimator === animation) {
              dismissMoveAnimator = null
            }
            if (canceled || stopped) return
            isDismissingHud = false
            removeAllOverlayViews()
            FloatingHudStateStore.onUserDismissedHud?.invoke()
            stop()
          }
        },
      )
    }
    dismissMoveAnimator = animator
    animator.start()
  }

  private fun openMainApp() {
    val intent = Intent(appContext, MainActivity::class.java).apply {
      flags = Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_SINGLE_TOP or Intent.FLAG_ACTIVITY_REORDER_TO_FRONT
    }
    runCatching { appContext.startActivity(intent) }
      .onFailure { Log.w(TAG, "Failed to open MainActivity from floating HUD", it) }
  }

  private fun hidePillView() {
    mainHandler.removeCallbacks(idleDimRunnable)
    pulseAnimator?.cancel()
    pulseAnimator = null
    cancelPillMoveAnimator()
    val unsqueezedY = savedPillYBeforeExpand ?: pillParams?.y
    if (unsqueezedY != null) {
      lastDockedPillY = unsqueezedY
    }
    pillView?.let { v ->
      v.animate().cancel()
      runCatching { windowManager?.removeViewImmediate(v) }
    }
    pillView = null
    pillDot = null
    pillLabel = null
    pillParams = null
    pillAlertBorderDrawable = null
    lastPillGlassSig = ""
    lastAlignedScreenW = 0
    lastAlignedScreenH = 0
    lastAlignedPillW = 0
    lastAlignedPillH = 0
    lastAlignedOrientation = Configuration.ORIENTATION_UNDEFINED
  }

  private fun buildGlassSignature(snap: FloatingHudSnapshot): String =
    if (snap.liquidGlassEnabled) {
      "lg|${snap.liquidGlassVariant}|${snap.liquidGlassRefractionStrength}|${snap.liquidGlassChromatic}|${snap.liquidGlassReducedTransparency}"
    } else {
      "matte"
    }

  private fun createMatteBackgroundDrawable(
    cornerRadiusDp: Int,
    fillColor: Int,
    strokeColor: Int,
  ): GradientDrawable = GradientDrawable().apply {
    shape = GradientDrawable.RECTANGLE
    cornerRadius = dp(cornerRadiusDp).toFloat()
    setColor(fillColor)
    setStroke(dp(1), strokeColor)
  }

  private fun resolveBackdropColor(snap: FloatingHudSnapshot): Int =
    if (snap.liquidGlassEnabled) {
      Color.argb(if (snap.liquidGlassReducedTransparency) 110 else 64, 6, 10, 18)
    } else {
      Color.argb(44, 0, 0, 0)
    }

  private fun applyBackdropBlur(
    lp: WindowManager.LayoutParams,
    wm: WindowManager,
    snap: FloatingHudSnapshot,
  ): Boolean {
    if (Build.VERSION.SDK_INT < Build.VERSION_CODES.S) return false
    val wantBlur = snap.liquidGlassEnabled &&
      !snap.liquidGlassReducedTransparency &&
      runCatching { wm.isCrossWindowBlurEnabled }.getOrDefault(false)
    val hasBlur = (lp.flags and WindowManager.LayoutParams.FLAG_BLUR_BEHIND) != 0
    val targetRadius = dp(24)
    return if (wantBlur && (!hasBlur || lp.blurBehindRadius != targetRadius)) {
      lp.flags = lp.flags or WindowManager.LayoutParams.FLAG_BLUR_BEHIND
      lp.blurBehindRadius = targetRadius
      true
    } else if (!wantBlur && (hasBlur || lp.blurBehindRadius != 0)) {
      lp.flags = lp.flags and WindowManager.LayoutParams.FLAG_BLUR_BEHIND.inv()
      lp.blurBehindRadius = 0
      true
    } else {
      false
    }
  }

  private fun applyPillGlassBackground(snap: FloatingHudSnapshot) {
    val root = pillView ?: return
    val sig = buildGlassSignature(snap)
    if (sig == lastPillGlassSig) return
    lastPillGlassSig = sig
    if (snap.liquidGlassEnabled) {
      root.background = LiquidGlassShaderDrawable(
        cornerRadiusPx = dp(999).toFloat(),
        isDark = true,
        variant = snap.liquidGlassVariant,
        refractionStrength = snap.liquidGlassRefractionStrength,
        chromaticDispersion = snap.liquidGlassChromatic,
        reducedTransparency = snap.liquidGlassReducedTransparency,
        isTextHeavy = false,
        level = LiquidGlassLevel.SHEET,
      )
    } else {
      root.background = createMatteBackgroundDrawable(
        cornerRadiusDp = 999,
        fillColor = COLOR_PILL_BG,
        strokeColor = if (snap.awaitingApproval) COLOR_AMBER_SOLID else COLOR_PILL_STROKE,
      )
    }
    applyPillAwaitingBorder(root, snap)
  }

  private fun applyCardGlassBackground(snap: FloatingHudSnapshot) {
    val card = cardView ?: return
    val backdrop = cardBackdropView
    val backdropLp = cardBackdropParams
    val wm = windowManager
    if (backdrop != null && backdropLp != null && wm != null) {
      backdrop.setBackgroundColor(resolveBackdropColor(snap))
      if (applyBackdropBlur(backdropLp, wm, snap)) {
        runCatching { wm.updateViewLayout(backdrop, backdropLp) }
      }
    }

    val sig = buildGlassSignature(snap)
    if (sig == lastCardGlassSig) return
    lastCardGlassSig = sig
    if (snap.liquidGlassEnabled) {
      card.background = LiquidGlassShaderDrawable(
        cornerRadiusPx = dp(16).toFloat(),
        isDark = true,
        variant = snap.liquidGlassVariant,
        refractionStrength = snap.liquidGlassRefractionStrength,
        chromaticDispersion = snap.liquidGlassChromatic,
        reducedTransparency = snap.liquidGlassReducedTransparency,
        isTextHeavy = true,
        level = LiquidGlassLevel.DIALOG,
      )
    } else {
      card.background = createMatteBackgroundDrawable(16, COLOR_CARD_BG, COLOR_CARD_STROKE)
    }
  }

  private fun removeCardBackdropOnly() {
    cardView?.animate()?.cancel()
    cardBackdropView?.let { runCatching { windowManager?.removeViewImmediate(it) } }
    cardBackdropView = null
    cardBackdropParams = null
    cardView = null
    lastCardGlassSig = ""
    cardTitleTv = null
    cardApprovalTv = null
    cardTelemetryLine1Tv = null
    cardQuotaLine2Tv = null
    cardQuotaTable = null
    lastRenderedQuotaRows = emptyList()
    cardCustomMetricsContainer = null
    lastRenderedCustomMetrics = emptyList()
    cardPermDivider = null
    cardPermRow = null
    cardPermLabelTv = null
    cardConvTitleTv = null
    cardPermBadgeTv = null
    cardPermOptionsRow = null
    cardPermHintTv = null
    cardOpenAppBtn = null
    optionButtonsByPreset.clear()
    lastRenderedPresets = emptyList()
  }

  private fun hideDismissViewAnimated() {
    isNearDismiss = false
    cancelDismissColorAnimator()
    val container = dismissContainerView ?: return
    val circle = dismissCircleView ?: run {
      hideDismissViewImmediate()
      return
    }
    circle.animate().cancel()
    circle.animate()
      .translationY(dp(48).toFloat())
      .scaleX(0.65f)
      .scaleY(0.65f)
      .alpha(0f)
      .setDuration(180L)
      .setInterpolator(AccelerateInterpolator(1.3f))
      .withEndAction {
        if (!isDraggingPill && !isDismissingHud && dismissContainerView === container) {
          hideDismissViewImmediate()
        }
      }
      .start()
  }

  private fun hideDismissViewImmediate() {
    isNearDismiss = false
    cancelDismissColorAnimator()
    dismissCircleView?.animate()?.cancel()
    dismissContainerView?.let { runCatching { windowManager?.removeViewImmediate(it) } }
    dismissContainerView = null
    dismissCircleView = null
  }

  private fun removeAllOverlayViews() {
    pendingAlignRunnable?.let { mainHandler.removeCallbacks(it) }
    pendingAlignRunnable = null
    cancelDismissMoveAnimator()
    activeDragMetrics = null
    pillGestureActive = false
    isDraggingPill = false
    isDismissingHud = false
    removeCardBackdropOnly()
    hidePillView()
    savedPillYBeforeExpand = null
    hideDismissViewImmediate()
    lastCardGlassSig = ""
    isCardExpanded = false
  }

  companion object {
    private const val TAG = "FloatingHudService"

    private const val COLOR_PILL_STROKE = 0x44FFFFFF
    private const val COLOR_CARD_STROKE = 0x38FFFFFF
    private const val COLOR_AMBER_BG = 0x33F59E0B
    private const val COLOR_DIVIDER = 0x22FFFFFF
    private const val COLOR_BADGE_DEFAULT_INIT_BG = 0x2A3B82F6
    private const val COLOR_BTN_UNSEL_BG = 0x14FFFFFF
    private const val COLOR_BTN_UNSEL_STROKE = 0x2BFFFFFF

    private val COLOR_PILL_BG = 0xEC181A1F.toInt()
    private val COLOR_CARD_BG = 0xF51B1D22.toInt()
    private val COLOR_BLUE_DOT = 0xFF60A5FA.toInt()
    private val COLOR_AMBER_SOLID = 0xFFF59E0B.toInt()
    private val COLOR_DISCONNECTED_DOT = 0xFF6B7280.toInt()
    private val COLOR_RUNNING_DOT = 0xFF22C55E.toInt()
    private val COLOR_CLOSE_ICON = 0xFFB0B5C0.toInt()
    private val COLOR_AMBER_TEXT = 0xFFFDE68A.toInt()
    private val COLOR_TEXT_PRIMARY = 0xFFE5E7EB.toInt()
    private val COLOR_TEXT_SECONDARY = 0xFFD1D5DB.toInt()
    private val COLOR_TEXT_MUTED = 0xFF9CA3AF.toInt()
    private val COLOR_QUOTA_TEXT = 0xFF93C5FD.toInt()
    private val COLOR_OPEN_APP_BG = 0xFF3B82F6.toInt()
    private val COLOR_DISMISS_BG = 0xB81F2937.toInt()
    private val COLOR_DISMISS_BG_NEAR = 0xEFDC2626.toInt()
    private val COLOR_DISMISS_STROKE = 0x88FFFFFF.toInt()

    private val PRESET_SPEC_REVIEW = PermissionPresetUiSpec(
      shortLabel = "Review",
      badgeLabelRes = R.string.perm_mode_review_title,
      badgeFg = 0xFFBAE6FD.toInt(),
      badgeBg = 0x2B0284C7,
      selFg = 0xFFBAE6FD.toInt(),
      selBg = 0x380284C7,
      selStroke = 0x8838BDF8.toInt(),
    )
    private val PRESET_SPEC_DEFAULT = PermissionPresetUiSpec(
      shortLabel = "Default",
      badgeLabelRes = R.string.perm_mode_default_title,
      badgeFg = 0xFFBBF7D0.toInt(),
      badgeBg = 0x2B16A34A,
      selFg = 0xFFBBF7D0.toInt(),
      selBg = 0x3816A34A,
      selStroke = 0x884ADE80.toInt(),
    )
    private val PRESET_SPEC_AUTO = PermissionPresetUiSpec(
      shortLabel = "Auto",
      badgeLabelRes = R.string.perm_mode_auto_title,
      badgeFg = 0xFFBFDBFE.toInt(),
      badgeBg = 0x2E2563EB,
      selFg = 0xFFBFDBFE.toInt(),
      selBg = 0x3D2563EB,
      selStroke = 0x8860A5FA.toInt(),
    )
    private val PRESET_SPEC_TURBO = PermissionPresetUiSpec(
      shortLabel = "Turbo",
      badgeLabelRes = R.string.perm_mode_turbo_title,
      badgeFg = 0xFFFDE68A.toInt(),
      badgeBg = 0x38D97706,
      selFg = 0xFFFDE68A.toInt(),
      selBg = 0x42D97706,
      selStroke = 0x99FBBF24.toInt(),
    )
    private val PRESET_SPEC_UNKNOWN = PermissionPresetUiSpec(
      shortLabel = "--",
      badgeLabelRes = null,
      badgeFg = COLOR_TEXT_SECONDARY,
      badgeBg = 0x26FFFFFF,
      selFg = COLOR_TEXT_PRIMARY,
      selBg = 0x26FFFFFF,
      selStroke = COLOR_PILL_STROKE,
    )

    private fun permissionPresetUiSpec(preset: AgentPermissionPreset): PermissionPresetUiSpec =
      when (preset) {
        AgentPermissionPreset.REQUEST_REVIEW -> PRESET_SPEC_REVIEW
        AgentPermissionPreset.DEFAULT -> PRESET_SPEC_DEFAULT
        AgentPermissionPreset.AUTO -> PRESET_SPEC_AUTO
        AgentPermissionPreset.TURBO -> PRESET_SPEC_TURBO
        AgentPermissionPreset.UNKNOWN -> PRESET_SPEC_UNKNOWN
      }

    private fun createOverlayUiContext(base: Context): Context {
      if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
        val dm = base.getSystemService(Context.DISPLAY_SERVICE) as? DisplayManager
        val display = dm?.getDisplay(Display.DEFAULT_DISPLAY)
        if (display != null) {
          val created = runCatching {
            base.createDisplayContext(display)
              .createWindowContext(WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY, null)
          }.onFailure {
            Log.w(TAG, "Failed to create overlay WindowContext; falling back to appContext", it)
          }.getOrNull()
          if (created != null) return created
        }
      }
      return base
    }
  }
}
