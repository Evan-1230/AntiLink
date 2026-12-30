# ProGuard / R8 rules for AntiLink Android (io.github.evan1230.antilink)
# Prepared for v1.0.0 release hardening when isMinifyEnabled = true and isShrinkResources = true
# are enabled in app/build.gradle.kts after full R8 + device smoke testing.

# ---------------------------------------------------------------------------
# Metadata & Attributes
# ---------------------------------------------------------------------------
# Keep annotations (*Annotation* preserves @JavascriptInterface and other runtime annotations)
-keepattributes *Annotation*
-keepattributes Signature
-keepattributes InnerClasses
-keepattributes EnclosingMethod
-keepattributes SourceFile,LineNumberTable
-renamesourcefileattribute SourceFile

# Explicit @Keep annotations
-keep @androidx.annotation.Keep class * { *; }
-keepclassmembers class * {
    @androidx.annotation.Keep *;
}

# ---------------------------------------------------------------------------
# WebView JavaScript Bridges (@JavascriptInterface)
# ---------------------------------------------------------------------------
-keepclassmembers class * {
    @android.webkit.JavascriptInterface <methods>;
}

-keep class io.github.evan1230.antilink.plugin.AntigravityHostJsBridge {
    @android.webkit.JavascriptInterface <methods>;
    public *;
}
-keep class io.github.evan1230.antilink.plugin.AntigravityHostJsBridge$BridgeHostState { *; }

-keep class io.github.evan1230.antilink.plugin.PluginPanelJsBridge {
    @android.webkit.JavascriptInterface <methods>;
    public *;
}

# ---------------------------------------------------------------------------
# Android Entry Points & App Widgets
# ---------------------------------------------------------------------------
-keep class io.github.evan1230.antilink.MainActivity { *; }
-keep class io.github.evan1230.antilink.widget.QuotaWidgetConfigActivity { *; }
-keep class io.github.evan1230.antilink.widget.QuotaAppWidgetProvider { *; }
-keep class io.github.evan1230.antilink.widget.QuotaSquareAppWidgetProvider { *; }

-keep public class * extends android.appwidget.AppWidgetProvider {
    public <init>();
    public *;
}

# ---------------------------------------------------------------------------
# AndroidX WebKit / Chromium Support Library Boundary
# ---------------------------------------------------------------------------
-keep class androidx.webkit.** { *; }
-keep class org.chromium.support_lib_boundary.** { *; }
-dontwarn org.chromium.support_lib_boundary.**

# ---------------------------------------------------------------------------
# Jetpack Compose & Lifecycle ViewModel
# ---------------------------------------------------------------------------
# Note: Jetpack Compose ships its own consumer ProGuard rules for runtime/compiler internals.
# Do NOT blanket-keep @Composable methods or androidx.compose.material.icons.** so R8 can prune
# unused Material3 composables and material-icons-extended entries once minification is enabled.
-keepclassmembers class * extends androidx.lifecycle.ViewModel {
    public <init>();
    public <init>(android.app.Application);
}
-keep class io.github.evan1230.antilink.ui.ShellViewModel {
    public <init>(android.app.Application);
}

# ---------------------------------------------------------------------------
# CameraX & ZXing QR Decoding
# ---------------------------------------------------------------------------
-keep class androidx.camera.camera2.Camera2Config$DefaultProvider { *; }
-keep class androidx.camera.core.impl.MetadataHolderService { *; }
-keep class * implements androidx.camera.core.CameraXConfig$Provider {
    public <init>();
    public androidx.camera.core.CameraXConfig getCameraXConfig();
}
-dontwarn androidx.camera.**

-keep class com.google.zxing.** { *; }
-keepclassmembers enum com.google.zxing.** {
    public static **[] values();
    public static ** valueOf(java.lang.String);
}

# ---------------------------------------------------------------------------
# Enums & Data / JSON / State Models (reflection & serialization safety)
# ---------------------------------------------------------------------------
-keepclassmembers enum io.github.evan1230.antilink.** {
    public static **[] values();
    public static ** valueOf(java.lang.String);
}

# Core data, account, quota, permission, sidecar, and bridge wire models
-keep class io.github.evan1230.antilink.data.** { *; }

-keep class io.github.evan1230.antilink.bridge.BridgeTransportKind { *; }
-keep class io.github.evan1230.antilink.bridge.BridgeHealthResult { *; }
-keep class io.github.evan1230.antilink.bridge.BridgeDiscoverySource { *; }
-keep class io.github.evan1230.antilink.bridge.DiscoveredBridge { *; }
-keep class io.github.evan1230.antilink.bridge.BridgePairResult { *; }
-keep class io.github.evan1230.antilink.bridge.BridgeResolvedEndpoint { *; }
-keep class io.github.evan1230.antilink.bridge.BridgeWakeResult { *; }
-keep class io.github.evan1230.antilink.bridge.PcAccountCommandResult { *; }
-keep class io.github.evan1230.antilink.bridge.PermissionCommandResult { *; }

# Plugin manifest, storage, and declarative UI DSL models
-keep class io.github.evan1230.antilink.plugin.PluginUiButton { *; }
-keep class io.github.evan1230.antilink.plugin.PluginUiBlock** { *; }
-keep class io.github.evan1230.antilink.plugin.CustomPullCardModel { *; }
-keep class io.github.evan1230.antilink.plugin.CustomStatusBarSlotModel { *; }
-keep class io.github.evan1230.antilink.plugin.CustomHudMetricModel { *; }
-keep class io.github.evan1230.antilink.plugin.PluginActionDispatchEvent { *; }
-keep class io.github.evan1230.antilink.plugin.ManifestErrorCode { *; }
-keep class io.github.evan1230.antilink.plugin.ManifestValidationError { *; }
-keep class io.github.evan1230.antilink.plugin.ManifestParseResult** { *; }
-keep class io.github.evan1230.antilink.plugin.PluginStoreSnapshot { *; }
-keep class io.github.evan1230.antilink.plugin.PluginImportResult** { *; }
-keep class io.github.evan1230.antilink.plugin.PowertoolsShortcut { *; }

# Notification, HUD, Widget cache, i18n, translation, QR, security, theme & UI state models
-keep class io.github.evan1230.antilink.notification.PermissionGrantState { *; }
-keep class io.github.evan1230.antilink.notification.AppRuntimePermissionKind { *; }
-keep class io.github.evan1230.antilink.notification.NotificationMode { *; }
-keep class io.github.evan1230.antilink.notification.AgentEventType { *; }
-keep class io.github.evan1230.antilink.notification.NotificationPreferences { *; }
-keep class io.github.evan1230.antilink.notification.QuotaLowAlertEvent { *; }

-keep class io.github.evan1230.antilink.hud.HudQuotaPoolRow { *; }
-keep class io.github.evan1230.antilink.hud.HudCustomMetricRow { *; }
-keep class io.github.evan1230.antilink.hud.FloatingHudSnapshot { *; }
-keep class io.github.evan1230.antilink.hud.ExpandedHudCardLayout { *; }

-keep class io.github.evan1230.antilink.widget.QuotaWidgetWindowMode { *; }
-keep class io.github.evan1230.antilink.widget.QuotaWidgetConfig { *; }
-keep class io.github.evan1230.antilink.widget.QuotaWidgetLayoutMode { *; }
-keep class io.github.evan1230.antilink.widget.QuotaWidgetSnapshot { *; }
-keep class io.github.evan1230.antilink.widget.QuotaWidgetPresentation { *; }

-keep class io.github.evan1230.antilink.i18n.AppLanguageOption { *; }
-keep class io.github.evan1230.antilink.translation.TranslationPackMeta { *; }
-keep class io.github.evan1230.antilink.translation.TranslationPackBundle { *; }
-keep class io.github.evan1230.antilink.translation.TranslationPackImportResult** { *; }
-keep class io.github.evan1230.antilink.translation.TranslationPackBatchImportResult** { *; }

-keep class io.github.evan1230.antilink.qr.QrScanTarget { *; }
-keep class io.github.evan1230.antilink.qr.QrRouteError { *; }
-keep class io.github.evan1230.antilink.qr.QrRouteOutcome** { *; }
-keep class io.github.evan1230.antilink.security.BiometricOutcome { *; }

-keep class io.github.evan1230.antilink.ui.ShellRoute { *; }
-keep class io.github.evan1230.antilink.ui.BridgeSyncStatus { *; }
-keep class io.github.evan1230.antilink.ui.ShellUiState { *; }
-keep class io.github.evan1230.antilink.ui.MoreSubPage { *; }
-keep class io.github.evan1230.antilink.ui.TutorialTopicId { *; }
-keep class io.github.evan1230.antilink.ui.ReferencedOpenSourceProject { *; }
-keep class io.github.evan1230.antilink.ui.theme.LiquidGlassLevel { *; }
-keep class io.github.evan1230.antilink.ui.theme.LiquidGlassConfig { *; }

# Keep synthetic Parcelable / CREATOR if added in future
-keepclassmembers class * implements android.os.Parcelable {
    public static final android.os.Parcelable$Creator CREATOR;
}
