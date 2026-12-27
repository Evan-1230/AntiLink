# ProGuard / R8 rules for AntiLink Android (com.antigravity.remote.shell)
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

-keep class com.antigravity.remote.shell.plugin.AntigravityHostJsBridge {
    @android.webkit.JavascriptInterface <methods>;
    public *;
}
-keep class com.antigravity.remote.shell.plugin.AntigravityHostJsBridge$BridgeHostState { *; }

-keep class com.antigravity.remote.shell.plugin.PluginPanelJsBridge {
    @android.webkit.JavascriptInterface <methods>;
    public *;
}

# ---------------------------------------------------------------------------
# Android Entry Points & App Widgets
# ---------------------------------------------------------------------------
-keep class com.antigravity.remote.shell.MainActivity { *; }
-keep class com.antigravity.remote.shell.widget.QuotaWidgetConfigActivity { *; }
-keep class com.antigravity.remote.shell.widget.QuotaAppWidgetProvider { *; }
-keep class com.antigravity.remote.shell.widget.QuotaSquareAppWidgetProvider { *; }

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
-keep class com.antigravity.remote.shell.ui.ShellViewModel {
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
-keepclassmembers enum com.antigravity.remote.shell.** {
    public static **[] values();
    public static ** valueOf(java.lang.String);
}

# Core data, account, quota, permission, sidecar, and bridge wire models
-keep class com.antigravity.remote.shell.data.** { *; }

-keep class com.antigravity.remote.shell.bridge.BridgeTransportKind { *; }
-keep class com.antigravity.remote.shell.bridge.BridgeHealthResult { *; }
-keep class com.antigravity.remote.shell.bridge.BridgeDiscoverySource { *; }
-keep class com.antigravity.remote.shell.bridge.DiscoveredBridge { *; }
-keep class com.antigravity.remote.shell.bridge.BridgePairResult { *; }
-keep class com.antigravity.remote.shell.bridge.BridgeResolvedEndpoint { *; }
-keep class com.antigravity.remote.shell.bridge.BridgeWakeResult { *; }
-keep class com.antigravity.remote.shell.bridge.PcAccountCommandResult { *; }
-keep class com.antigravity.remote.shell.bridge.PermissionCommandResult { *; }

# Plugin manifest, storage, and declarative UI DSL models
-keep class com.antigravity.remote.shell.plugin.PluginUiButton { *; }
-keep class com.antigravity.remote.shell.plugin.PluginUiBlock** { *; }
-keep class com.antigravity.remote.shell.plugin.CustomPullCardModel { *; }
-keep class com.antigravity.remote.shell.plugin.CustomStatusBarSlotModel { *; }
-keep class com.antigravity.remote.shell.plugin.CustomHudMetricModel { *; }
-keep class com.antigravity.remote.shell.plugin.PluginActionDispatchEvent { *; }
-keep class com.antigravity.remote.shell.plugin.ManifestErrorCode { *; }
-keep class com.antigravity.remote.shell.plugin.ManifestValidationError { *; }
-keep class com.antigravity.remote.shell.plugin.ManifestParseResult** { *; }
-keep class com.antigravity.remote.shell.plugin.PluginStoreSnapshot { *; }
-keep class com.antigravity.remote.shell.plugin.PluginImportResult** { *; }
-keep class com.antigravity.remote.shell.plugin.PowertoolsShortcut { *; }

# Notification, HUD, Widget cache, i18n, translation, QR, security, theme & UI state models
-keep class com.antigravity.remote.shell.notification.PermissionGrantState { *; }
-keep class com.antigravity.remote.shell.notification.AppRuntimePermissionKind { *; }
-keep class com.antigravity.remote.shell.notification.NotificationMode { *; }
-keep class com.antigravity.remote.shell.notification.AgentEventType { *; }
-keep class com.antigravity.remote.shell.notification.NotificationPreferences { *; }
-keep class com.antigravity.remote.shell.notification.QuotaLowAlertEvent { *; }

-keep class com.antigravity.remote.shell.hud.HudQuotaPoolRow { *; }
-keep class com.antigravity.remote.shell.hud.HudCustomMetricRow { *; }
-keep class com.antigravity.remote.shell.hud.FloatingHudSnapshot { *; }
-keep class com.antigravity.remote.shell.hud.ExpandedHudCardLayout { *; }

-keep class com.antigravity.remote.shell.widget.QuotaWidgetWindowMode { *; }
-keep class com.antigravity.remote.shell.widget.QuotaWidgetConfig { *; }
-keep class com.antigravity.remote.shell.widget.QuotaWidgetLayoutMode { *; }
-keep class com.antigravity.remote.shell.widget.QuotaWidgetSnapshot { *; }
-keep class com.antigravity.remote.shell.widget.QuotaWidgetPresentation { *; }

-keep class com.antigravity.remote.shell.i18n.AppLanguageOption { *; }
-keep class com.antigravity.remote.shell.translation.TranslationPackMeta { *; }
-keep class com.antigravity.remote.shell.translation.TranslationPackBundle { *; }
-keep class com.antigravity.remote.shell.translation.TranslationPackImportResult** { *; }
-keep class com.antigravity.remote.shell.translation.TranslationPackBatchImportResult** { *; }

-keep class com.antigravity.remote.shell.qr.QrScanTarget { *; }
-keep class com.antigravity.remote.shell.qr.QrRouteError { *; }
-keep class com.antigravity.remote.shell.qr.QrRouteOutcome** { *; }
-keep class com.antigravity.remote.shell.security.BiometricOutcome { *; }

-keep class com.antigravity.remote.shell.ui.ShellRoute { *; }
-keep class com.antigravity.remote.shell.ui.BridgeSyncStatus { *; }
-keep class com.antigravity.remote.shell.ui.ShellUiState { *; }
-keep class com.antigravity.remote.shell.ui.MoreSubPage { *; }
-keep class com.antigravity.remote.shell.ui.TutorialTopicId { *; }
-keep class com.antigravity.remote.shell.ui.ReferencedOpenSourceProject { *; }
-keep class com.antigravity.remote.shell.ui.theme.LiquidGlassLevel { *; }
-keep class com.antigravity.remote.shell.ui.theme.LiquidGlassConfig { *; }

# Keep synthetic Parcelable / CREATOR if added in future
-keepclassmembers class * implements android.os.Parcelable {
    public static final android.os.Parcelable$Creator CREATOR;
}
