package com.antigravity.remote.shell.ui.theme

import android.content.Context
import android.graphics.Canvas
import android.graphics.ColorFilter
import android.graphics.ColorMatrix
import android.graphics.ColorMatrixColorFilter
import android.graphics.LinearGradient
import android.graphics.Paint
import android.graphics.PixelFormat
import android.graphics.RectF
import android.graphics.RenderEffect as AndroidRenderEffect
import android.graphics.RuntimeShader
import android.graphics.Shader
import android.graphics.drawable.Drawable
import android.os.Build
import android.util.Log
import android.view.Window
import android.view.WindowManager
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.BottomSheetDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.LocalContentColor
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.ProvideTextStyle
import androidx.compose.material3.SheetState
import androidx.compose.material3.Surface
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.compositionLocalOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.RenderEffect
import androidx.compose.ui.graphics.ShaderBrush
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.asComposeRenderEffect
import androidx.compose.ui.graphics.drawOutline
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import androidx.compose.ui.window.DialogWindowProvider
import androidx.core.view.WindowCompat
import com.antigravity.remote.shell.data.InstalledPlugin
import kotlinx.coroutines.CancellationException
import kotlin.math.min
import kotlin.math.roundToInt

enum class LiquidGlassLevel(val shaderIndex: Float) {
  BAR(0f),
  DRAWER(1f),
  SHEET(2f),
  DIALOG(3f),
  CARD(4f),
  PILL(5f),
}

data class LiquidGlassConfig(
  val enabled: Boolean = false,
  val variant: String = "regular",
  val refractionEnabled: Boolean = true,
  val refractionStrength: Float = 0.9f,
  val chromaticDispersion: Boolean = false,
  val applyToNativeChrome: Boolean = true,
  val reducedTransparency: Boolean = false,
) {
  val isNativeActive: Boolean
    get() = enabled && applyToNativeChrome

  val isClear: Boolean
    get() = variant.equals("clear", ignoreCase = true)
}

fun InstalledPlugin?.toLiquidGlassConfig(safeMode: Boolean): LiquidGlassConfig {
  if (safeMode || this == null || !enabled) return LiquidGlassConfig()
  val normalizedVariant = if (settingString("variant", "regular").equals("clear", ignoreCase = true)) {
    "clear"
  } else {
    "regular"
  }
  val rawStrength = settingDouble("refractionStrength", 0.9)
  val safeStrength = (if (rawStrength.isFinite()) rawStrength.toFloat() else 0.9f).coerceIn(0f, 1.5f)
  return LiquidGlassConfig(
    enabled = true,
    variant = normalizedVariant,
    refractionEnabled = settingBoolean("refractionEnabled", true),
    refractionStrength = safeStrength,
    chromaticDispersion = settingBoolean("chromaticDispersion", false),
    applyToNativeChrome = settingBoolean("applyToNativeChrome", true),
    reducedTransparency = settingBoolean("reducedTransparency", false),
  )
}

val LocalLiquidGlassConfig = compositionLocalOf { LiquidGlassConfig() }

private const val LIQUID_GLASS_TAG = "LiquidGlassStyle"
private const val SHADER_KEY_CHROME = "chrome"
private const val SHADER_KEY_WATER_OVERLAY = "water_overlay"
private const val SHADER_KEY_AMBIENT_MESH = "ambient_mesh"
private const val SHADER_KEY_BACKDROP_REFRACT = "backdrop_refract"

private fun sanitizeRefractionStrength(value: Float, fallback: Float = 0f): Float =
  if (value.isFinite()) value.coerceIn(0f, 1.5f) else fallback

private data class LiquidGlassFallbackColors(
  val topArgb: Int,
  val bottomArgb: Int,
  val rimArgb: Int,
)

private fun resolveLiquidGlassFallbackColors(
  level: LiquidGlassLevel,
  isClear: Boolean,
  isDark: Boolean,
  reducedTransparency: Boolean,
): LiquidGlassFallbackColors {
  val topArgb = when (level) {
    LiquidGlassLevel.DIALOG -> when {
      reducedTransparency -> if (isDark) 0xF81B1F27.toInt() else 0xF8FCFCFE.toInt()
      isClear -> if (isDark) 0xE0181D26.toInt() else 0xEAFAFCFF.toInt()
      else -> if (isDark) 0xEB181D26.toInt() else 0xF2F5F8FF.toInt()
    }
    LiquidGlassLevel.SHEET -> when {
      reducedTransparency -> if (isDark) 0xF41B1F27.toInt() else 0xF4FCFCFE.toInt()
      isClear -> if (isDark) 0xD41A1F29.toInt() else 0xE2F8FBFF.toInt()
      else -> if (isDark) 0xE01C212B.toInt() else 0xECF5F8FF.toInt()
    }
    LiquidGlassLevel.BAR, LiquidGlassLevel.DRAWER -> when {
      reducedTransparency -> if (isDark) 0xF01B1F27.toInt() else 0xF2FCFCFE.toInt()
      isClear -> if (isDark) 0x8F1A1F29.toInt() else 0xB8F6FAFF.toInt()
      else -> if (isDark) 0xB81C212B.toInt() else 0xD6F5F8FF.toInt()
    }
    LiquidGlassLevel.CARD, LiquidGlassLevel.PILL -> when {
      reducedTransparency -> if (isDark) 0xE8202024.toInt() else 0xE8FCFCFE.toInt()
      isClear -> if (isDark) 0x481D212A else 0x52F6FAFF
      else -> if (isDark) 0x881F232C.toInt() else 0x98F5F8FF.toInt()
    }
  }
  val bottomArgb = when (level) {
    LiquidGlassLevel.DIALOG -> when {
      reducedTransparency -> if (isDark) 0xF8161A21.toInt() else 0xF8F5F7FC.toInt()
      isClear -> if (isDark) 0xE0141820.toInt() else 0xEAF2F6FC.toInt()
      else -> if (isDark) 0xEB141820.toInt() else 0xF2EDF2FC.toInt()
    }
    LiquidGlassLevel.SHEET -> when {
      reducedTransparency -> if (isDark) 0xF4161A21.toInt() else 0xF4F5F7FC.toInt()
      isClear -> if (isDark) 0xD4161A22.toInt() else 0xE2EFF4FC.toInt()
      else -> if (isDark) 0xE0171B24.toInt() else 0xECECF2FC.toInt()
    }
    LiquidGlassLevel.BAR, LiquidGlassLevel.DRAWER -> when {
      reducedTransparency -> if (isDark) 0xF0161A21.toInt() else 0xF2F5F7FC.toInt()
      isClear -> if (isDark) 0x8F161A22.toInt() else 0xB8EFF4FC.toInt()
      else -> if (isDark) 0xB8171B24.toInt() else 0xD6ECF2FC.toInt()
    }
    LiquidGlassLevel.CARD, LiquidGlassLevel.PILL -> when {
      reducedTransparency -> if (isDark) 0xE6181A1F.toInt() else 0xE4F5F6FA.toInt()
      isClear -> if (isDark) 0x481A1D24 else 0x52ECF2FC
      else -> if (isDark) 0x6C1A1D24 else 0x78ECF2FC
    }
  }
  val rimArgb = if (isDark) 0x66A8CCFF else 0xCCFFFFFF.toInt()
  return LiquidGlassFallbackColors(topArgb = topArgb, bottomArgb = bottomArgb, rimArgb = rimArgb)
}

private val agslCacheLock = Any()
@Volatile
private var agslRuntimeUnavailable = false
private val failedAgslShaders = mutableSetOf<String>()

private fun createRuntimeShaderSafe(shaderKey: String, source: String): RuntimeShader? {
  if (Build.VERSION.SDK_INT < Build.VERSION_CODES.TIRAMISU || agslRuntimeUnavailable) {
    return null
  }
  synchronized(agslCacheLock) {
    if (agslRuntimeUnavailable || shaderKey in failedAgslShaders) {
      return null
    }
    return try {
      RuntimeShader(source)
    } catch (e: LinkageError) {
      agslRuntimeUnavailable = true
      Log.w(LIQUID_GLASS_TAG, "AGSL RuntimeShader unavailable on this runtime", e)
      null
    } catch (e: RuntimeException) {
      failedAgslShaders.add(shaderKey)
      Log.w(LIQUID_GLASS_TAG, "Failed to compile AGSL shader: $shaderKey", e)
      null
    }
  }
}

private fun isCrossWindowBlurEnabled(context: Context): Boolean {
  if (Build.VERSION.SDK_INT < Build.VERSION_CODES.S) return false
  return try {
    context.getSystemService(WindowManager::class.java)?.isCrossWindowBlurEnabled == true
  } catch (_: RuntimeException) {
    false
  }
}

private const val AGSL_SD_ROUNDED_BOX = """
float sdRoundedBox(float2 p, float2 b, float4 r) {
  r.xy = (p.x > 0.0) ? r.xy : r.zw;
  r.x = (p.y < 0.0) ? r.x : r.y;
  float2 q = abs(p) - b + r.x;
  return min(max(q.x, q.y), 0.0) + length(max(q, 0.0)) - r.x;
}
"""

const val LIQUID_GLASS_CHROME_AGSL = """
uniform float2 uSize;
uniform float4 uRadii;
uniform float uDark;
uniform float uClear;
uniform float uReduced;
uniform float uLevel;
uniform float uStrength;
uniform float uChromatic;
""" + AGSL_SD_ROUNDED_BOX + """
half4 main(float2 fragCoord) {
  float2 halfSize = max(uSize * 0.5, float2(1.0));
  float maxR = min(halfSize.x, halfSize.y);
  float4 r = clamp(uRadii, float4(0.0), float4(maxR));
  float2 center = fragCoord - halfSize;

  float d = sdRoundedBox(center, halfSize - float2(0.5), r);
  float shapeA = 1.0 - smoothstep(-0.75, 0.75, d);
  if (shapeA <= 0.001) {
    return half4(0.0);
  }

  float eps = 1.25;
  float gx = sdRoundedBox(center + float2(eps, 0.0), halfSize - float2(0.5), r) -
             sdRoundedBox(center - float2(eps, 0.0), halfSize - float2(0.5), r);
  float gy = sdRoundedBox(center + float2(0.0, eps), halfSize - float2(0.5), r) -
             sdRoundedBox(center - float2(0.0, eps), halfSize - float2(0.5), r);
  float2 grad = float2(gx, gy);
  float gLen = max(length(grad), 0.0001);
  float2 n = grad / gLen;

  float isCardOrPill = step(3.5, uLevel);
  float isDialog = step(2.5, uLevel) * (1.0 - isCardOrPill);
  float isSheet = step(1.5, uLevel) * (1.0 - step(2.5, uLevel));

  float regA = mix(0.84, 0.72, uDark);
  float clrA = mix(0.72, 0.56, uDark);
  float redA = mix(0.95, 0.94, uDark);

  if (isDialog > 0.5) {
    regA = mix(0.95, 0.92, uDark);
    clrA = mix(0.92, 0.88, uDark);
    redA = mix(0.98, 0.97, uDark);
  } else if (isSheet > 0.5) {
    regA = mix(0.92, 0.86, uDark);
    clrA = mix(0.88, 0.82, uDark);
    redA = mix(0.96, 0.95, uDark);
  } else if (isCardOrPill > 0.5) {
    regA = mix(0.56, 0.42, uDark);
    clrA = mix(0.38, 0.28, uDark);
    redA = mix(0.90, 0.88, uDark);
  }

  float bodyA = mix(regA, clrA, uClear);
  bodyA = mix(bodyA, redA, uReduced);

  float3 baseRgb = mix(float3(0.985, 0.992, 1.0), float3(0.105, 0.125, 0.165), uDark);
  float uNorm = clamp(fragCoord.x / max(uSize.x, 1.0), 0.0, 1.0);
  float vNorm = clamp(fragCoord.y / max(uSize.y, 1.0), 0.0, 1.0);

  // Clean translucent body without secondary dark inner recess frame
  float3 rgb = baseRgb;

  // 180-deg curved upper glass dome sheen + soft diagonal sweep
  float domeSheen = pow(max(clamp(1.0 - vNorm / 0.44, 0.0, 1.0), 0.0001), 1.55);
  float diagCoord = uNorm * 0.65 + vNorm * 0.35;
  float diagDelta = (diagCoord - 0.28) / 0.18;
  float diagBand = exp(-(diagDelta * diagDelta)) * 0.35;
  float sheenPower = mix(0.32, 0.21, uDark) * (1.0 - 0.65 * uReduced);
  float3 sheenColor = mix(float3(1.0), float3(0.84, 0.92, 1.0), uDark);
  rgb += sheenColor * ((domeSheen + diagBand) * sheenPower);

  // 135-deg directional uneven specular bevel rim + caustic bottom bounce
  float bezel = mix(11.0, 20.0, clamp(uStrength / 1.5, 0.0, 1.0));
  float inward = clamp(-d / max(bezel, 1.0), 0.0, 1.0);
  float fresnel = pow(max(1.0 - inward, 0.0001), 2.1) * (1.0 - 0.55 * uReduced);

  float2 lightDir = normalize(float2(-0.7071, -0.7071));
  float dirDot = dot(n, lightDir);
  float mainSpec = clamp(dirDot, 0.0, 1.0);
  float oppSpec = clamp(-dirDot, 0.0, 1.0) * 0.44;
  float bevelMask = 1.0 - smoothstep(0.0, 1.8, max(-d, 0.0));

  float3 rimTint = mix(float3(1.0), float3(0.659, 0.800, 1.0), uDark);
  float rimEnergy = (0.18 + 0.86 * mainSpec + oppSpec) * fresnel * (1.0 - 0.45 * uReduced);
  rgb += rimTint * (rimEnergy * mix(0.32, 0.34, uDark));

  if (uChromatic > 0.5 && uReduced < 0.5) {
    float outerBand = 1.0 - smoothstep(0.0, 3.0, max(-d, 0.0));
    float dispEdge = outerBand * clamp(uStrength, 0.0, 1.5) * 0.16;
    rgb += float3(n.x * dispEdge, (n.x - n.y) * dispEdge * 0.22, -n.x * dispEdge);
  }

  float rimAlphaBoost = bevelMask * (0.42 + 0.56 * mainSpec + 0.26 * oppSpec) * (1.0 - 0.55 * uReduced);
  float domeAlphaBoost = (domeSheen * 0.14 + diagBand * 0.08) * (1.0 - 0.55 * uReduced);
  float outA = clamp(max(bodyA + domeAlphaBoost, rimAlphaBoost), 0.0, 1.0) * shapeA;
  rgb = clamp(rgb, float3(0.0), float3(1.0));
  return half4(half3(rgb * outA), half(outA));
}
"""

const val LIQUID_GLASS_WATER_OVERLAY_AGSL = """
uniform float2 uSize;
uniform float4 uRadii;
uniform float uDark;
uniform float uReduced;
uniform float uStrength;
uniform float uChromatic;
""" + AGSL_SD_ROUNDED_BOX + """
half4 main(float2 fragCoord) {
  float2 halfSize = max(uSize * 0.5, float2(1.0));
  float maxR = min(halfSize.x, halfSize.y);
  float4 r = clamp(uRadii, float4(0.0), float4(maxR));
  float2 center = fragCoord - halfSize;
  float d = sdRoundedBox(center, halfSize - float2(0.5), r);
  float shapeA = 1.0 - smoothstep(-0.75, 0.75, d);
  if (shapeA <= 0.001) {
    return half4(0.0);
  }

  float eps = 1.25;
  float gx = sdRoundedBox(center + float2(eps, 0.0), halfSize - float2(0.5), r) -
             sdRoundedBox(center - float2(eps, 0.0), halfSize - float2(0.5), r);
  float gy = sdRoundedBox(center + float2(0.0, eps), halfSize - float2(0.5), r) -
             sdRoundedBox(center - float2(0.0, eps), halfSize - float2(0.5), r);
  float2 grad = float2(gx, gy);
  float2 n = grad / max(length(grad), 0.0001);

  float uNorm = clamp(fragCoord.x / max(uSize.x, 1.0), 0.0, 1.0);
  float vNorm = clamp(fragCoord.y / max(uSize.y, 1.0), 0.0, 1.0);
  float dome = pow(max(clamp(1.0 - vNorm / 0.42, 0.0, 1.0), 0.0001), 1.7) * mix(0.24, 0.16, uDark);
  float glossDelta = (uNorm * 0.55 + vNorm * 0.45 - 0.24) / 0.14;
  float glossStrip = exp(-(glossDelta * glossDelta)) * mix(0.16, 0.11, uDark);

  float2 lightDir = normalize(float2(-0.7071, -0.7071));
  float dirDot = dot(n, lightDir);
  float bevel = 1.0 - smoothstep(0.0, 2.3, max(-d, 0.0));
  float rimFactor = bevel * (0.24 + 0.72 * clamp(dirDot, 0.0, 1.0) + 0.30 * clamp(-dirDot, 0.0, 1.0));
  float redScale = 1.0 - 0.58 * uReduced;

  float3 rimTint = mix(float3(1.0), float3(0.659, 0.800, 1.0), uDark);
  float3 highlightRgb = rimTint * (dome + glossStrip + rimFactor * 0.55);

  if (uChromatic > 0.5 && uReduced < 0.5) {
    float edgeC = bevel * clamp(uStrength, 0.0, 1.5) * 0.24;
    highlightRgb += float3(n.x * edgeC, 0.0, -n.x * edgeC);
  }

  float outA = clamp((dome + glossStrip + rimFactor * 0.62) * redScale, 0.0, 0.85) * shapeA;
  highlightRgb = clamp(highlightRgb, float3(0.0), float3(1.0));
  return half4(half3(highlightRgb * outA), half(outA));
}
"""

const val LIQUID_GLASS_AMBIENT_MESH_AGSL = """
uniform float2 uSize;
uniform float uDark;
uniform float uReduced;

half4 main(float2 fragCoord) {
  float2 safeSize = max(uSize, float2(1.0));
  float2 uv = fragCoord / safeSize;

  float d1 = length((uv - float2(0.16, 0.14)) * float2(1.1, 0.72));
  float d2 = length((uv - float2(0.86, 0.28)) * float2(1.0, 0.75));
  float d3 = length((uv - float2(0.32, 0.84)) * float2(0.92, 0.68));
  float w1 = exp(-d1 * d1 * 4.2);
  float w2 = exp(-d2 * d2 * 3.8);
  float w3 = exp(-d3 * d3 * 4.5);

  float3 darkBase = float3(0.043, 0.067, 0.125);
  float3 darkOrb1 = float3(0.114, 0.306, 0.847);
  float3 darkOrb2 = float3(0.220, 0.741, 0.973);
  float3 darkOrb3 = float3(0.310, 0.275, 0.898);
  float3 darkCol = darkBase + darkOrb1 * (w1 * 0.48) + darkOrb2 * (w2 * 0.34) + darkOrb3 * (w3 * 0.40);

  float3 lightBase = float3(0.905, 0.938, 0.996);
  float3 lightOrb1 = float3(0.58, 0.78, 1.0);
  float3 lightOrb2 = float3(0.66, 0.91, 1.0);
  float3 lightOrb3 = float3(0.78, 0.74, 1.0);
  float3 lightCol = mix(lightBase, lightOrb1, w1 * 0.58);
  lightCol = mix(lightCol, lightOrb2, w2 * 0.52);
  lightCol = mix(lightCol, lightOrb3, w3 * 0.48);

  float3 target = mix(lightCol, darkCol, uDark);
  float3 flatNeutral = mix(float3(0.968, 0.974, 0.990), float3(0.075, 0.085, 0.112), uDark);
  float3 finalCol = clamp(mix(target, flatNeutral, uReduced * 0.72), float3(0.0), float3(1.0));
  return half4(half3(finalCol), half(1.0));
}
"""

const val LIQUID_GLASS_BACKDROP_REFRACT_AGSL = """
uniform shader content;
uniform float2 uSize;
uniform float uStrength;
uniform float uChromatic;

half4 main(float2 fragCoord) {
  float2 safeSize = max(uSize, float2(2.0));
  float2 uv = fragCoord / safeSize;
  float2 centered = uv - float2(0.5);
  float edge = clamp(length(centered) * 1.65, 0.0, 1.0);
  float mag = pow(max(edge, 0.0001), 1.8) * uStrength * 7.5;
  float2 dir = centered / max(length(centered), 0.0001);
  float2 baseOffset = -dir * mag;
  float2 maxCoord = safeSize - float2(1.0);

  float2 baseCoord = clamp(fragCoord + baseOffset, float2(0.0), maxCoord);
  if (uChromatic > 0.5) {
    float2 spread = dir * (uStrength * 1.45);
    half4 ga = content.eval(baseCoord);
    half r = content.eval(clamp(fragCoord + baseOffset + spread, float2(0.0), maxCoord)).r;
    half b = content.eval(clamp(fragCoord + baseOffset - spread, float2(0.0), maxCoord)).b;
    half3 rgb = clamp(half3(r, ga.g, b), half3(0.0), half3(ga.a));
    return half4(rgb, ga.a);
  }
  return content.eval(baseCoord);
}
"""

private data class BackdropFxKey(
  val widthPx: Int,
  val heightPx: Int,
  val blurPx: Int,
  val isDark: Boolean,
  val useRefraction: Boolean,
  val strengthBucket: Int,
  val chromaticDispersion: Boolean,
)

private const val BACKDROP_FX_CACHE_MAX_SIZE = 12
private const val BACKDROP_MAX_BLUR_PX = 72f

private val cachedRefractShaderLock = Any()
private var cachedRefractShader: RuntimeShader? = null
private var cachedSatEffectDark: AndroidRenderEffect? = null
private var cachedSatEffectLight: AndroidRenderEffect? = null
private val backdropFxCache = object : LinkedHashMap<BackdropFxKey, RenderEffect>(
  BACKDROP_FX_CACHE_MAX_SIZE,
  0.75f,
  true,
) {
  override fun removeEldestEntry(eldest: MutableMap.MutableEntry<BackdropFxKey, RenderEffect>?): Boolean =
    size > BACKDROP_FX_CACHE_MAX_SIZE
}

private fun createSaturationRenderEffect(saturation: Float): AndroidRenderEffect {
  val satMatrix = ColorMatrix().apply { setSaturation(saturation) }
  return AndroidRenderEffect.createColorFilterEffect(ColorMatrixColorFilter(satMatrix))
}

fun createLiquidGlassBackdropRenderEffect(
  widthPx: Float,
  heightPx: Float,
  progress: Float,
  config: LiquidGlassConfig,
  isDark: Boolean = true,
  density: Float = 3f,
): RenderEffect? {
  if (
    Build.VERSION.SDK_INT < Build.VERSION_CODES.S ||
    !config.isNativeActive ||
    config.reducedTransparency ||
    !progress.isFinite() ||
    progress <= 0.02f ||
    !widthPx.isFinite() ||
    !heightPx.isFinite() ||
    widthPx < 8f ||
    heightPx < 8f
  ) {
    return null
  }
  val p = ((progress.coerceIn(0f, 1f) * 20f).roundToInt() / 20f).coerceIn(0f, 1f)
  if (p <= 0.02f) return null
  val scale = (if (density.isFinite()) density else 3f).coerceIn(1.5f, 4.5f)
  val blurPxInt = ((if (config.isClear) 22f else 28f) * scale * p)
    .coerceIn(2f, BACKDROP_MAX_BLUR_PX)
    .roundToInt()
  val safeStrength = if (config.refractionEnabled) {
    sanitizeRefractionStrength(config.refractionStrength * p, 0f)
  } else {
    0f
  }
  val strengthBucket = (safeStrength * 20f).roundToInt()
  val canRefract = Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU &&
    config.refractionEnabled &&
    safeStrength > 0.05f
  val key = BackdropFxKey(
    widthPx = if (canRefract) widthPx.roundToInt() else 0,
    heightPx = if (canRefract) heightPx.roundToInt() else 0,
    blurPx = blurPxInt,
    isDark = isDark,
    useRefraction = canRefract,
    strengthBucket = if (canRefract) strengthBucket else 0,
    chromaticDispersion = canRefract && config.chromaticDispersion,
  )

  return synchronized(cachedRefractShaderLock) {
    backdropFxCache[key]?.let { return@synchronized it }
    try {
      val satEffect = if (isDark) {
        cachedSatEffectDark ?: createSaturationRenderEffect(1.55f).also { cachedSatEffectDark = it }
      } else {
        cachedSatEffectLight ?: createSaturationRenderEffect(1.70f).also { cachedSatEffectLight = it }
      }
      val blurFloat = blurPxInt.toFloat()
      val blurEffect = AndroidRenderEffect.createBlurEffect(blurFloat, blurFloat, Shader.TileMode.CLAMP)
      val satBlurChain = AndroidRenderEffect.createChainEffect(blurEffect, satEffect)

      val androidFx = if (key.useRefraction) {
        val shader = cachedRefractShader ?: createRuntimeShaderSafe(
          SHADER_KEY_BACKDROP_REFRACT,
          LIQUID_GLASS_BACKDROP_REFRACT_AGSL,
        )?.also { cachedRefractShader = it }
        if (shader != null) {
          shader.setFloatUniform("uSize", key.widthPx.toFloat(), key.heightPx.toFloat())
          shader.setFloatUniform("uStrength", (key.strengthBucket / 20f).coerceIn(0f, 1.5f))
          shader.setFloatUniform("uChromatic", if (key.chromaticDispersion) 1f else 0f)
          val refractEffect = AndroidRenderEffect.createRuntimeShaderEffect(shader, "content")
          AndroidRenderEffect.createChainEffect(refractEffect, satBlurChain)
        } else {
          satBlurChain
        }
      } else {
        satBlurChain
      }
      androidFx.asComposeRenderEffect().also { backdropFxCache[key] = it }
    } catch (e: LinkageError) {
      Log.w(LIQUID_GLASS_TAG, "Backdrop RenderEffect API unavailable", e)
      null
    } catch (e: RuntimeException) {
      Log.w(LIQUID_GLASS_TAG, "Failed to build backdrop RenderEffect", e)
      null
    }
  }
}

@Composable
fun Modifier.liquidGlassChrome(
  topStart: Dp = 16.dp,
  topEnd: Dp = 16.dp,
  bottomEnd: Dp = 16.dp,
  bottomStart: Dp = 16.dp,
  level: LiquidGlassLevel = LiquidGlassLevel.CARD,
  isDark: Boolean = MaterialTheme.colorScheme.surface.luminance() < 0.5f,
  config: LiquidGlassConfig = LocalLiquidGlassConfig.current,
): Modifier = liquidGlassChromeImpl(
  topStart = topStart,
  topEnd = topEnd,
  bottomEnd = bottomEnd,
  bottomStart = bottomStart,
  level = level,
  isDark = isDark,
  config = config,
  overrideShape = null,
  applyClip = true,
)

@Composable
private fun Modifier.liquidGlassChromeImpl(
  topStart: Dp,
  topEnd: Dp,
  bottomEnd: Dp,
  bottomStart: Dp,
  level: LiquidGlassLevel,
  isDark: Boolean,
  config: LiquidGlassConfig,
  overrideShape: Shape?,
  applyClip: Boolean,
): Modifier {
  if (!config.isNativeActive) return this

  val density = LocalDensity.current
  val tlPx = with(density) { topStart.toPx() }
  val trPx = with(density) { topEnd.toPx() }
  val brPx = with(density) { bottomEnd.toPx() }
  val blPx = with(density) { bottomStart.toPx() }
  val defaultShape = remember(topStart, topEnd, bottomEnd, bottomStart) {
    RoundedCornerShape(
      topStart = topStart,
      topEnd = topEnd,
      bottomEnd = bottomEnd,
      bottomStart = bottomStart,
    )
  }
  val shape = overrideShape ?: defaultShape
  val shader = remember {
    createRuntimeShaderSafe(SHADER_KEY_CHROME, LIQUID_GLASS_CHROME_AGSL)
  }
  val shaderBrush = remember(shader) { shader?.let { ShaderBrush(it) } }
  val clipped = if (applyClip) this.clip(shape) else this

  return clipped.drawWithCache {
    val fallbackColors = resolveLiquidGlassFallbackColors(
      level = level,
      isClear = config.isClear,
      isDark = isDark,
      reducedTransparency = config.reducedTransparency,
    )
    val rimFallback = Color(fallbackColors.rimArgb)
    val brush = Brush.verticalGradient(
      listOf(Color(fallbackColors.topArgb), Color(fallbackColors.bottomArgb)),
    )
    val outline = shape.createOutline(size, layoutDirection, this)
    val strokeStyle = Stroke(width = 1.dp.toPx())
    val safeStrength = if (config.refractionEnabled) {
      sanitizeRefractionStrength(config.refractionStrength, 0f)
    } else {
      0f
    }

    onDrawBehind {
      if (shader != null && shaderBrush != null && size.width > 1f && size.height > 1f) {
        shader.setFloatUniform("uSize", size.width, size.height)
        shader.setFloatUniform("uRadii", trPx, brPx, tlPx, blPx)
        shader.setFloatUniform("uDark", if (isDark) 1f else 0f)
        shader.setFloatUniform("uClear", if (config.isClear) 1f else 0f)
        shader.setFloatUniform("uReduced", if (config.reducedTransparency) 1f else 0f)
        shader.setFloatUniform("uLevel", level.shaderIndex)
        shader.setFloatUniform("uStrength", safeStrength)
        shader.setFloatUniform("uChromatic", if (config.chromaticDispersion) 1f else 0f)
        drawRect(brush = shaderBrush)
      } else {
        drawOutline(outline = outline, brush = brush)
        drawOutline(outline = outline, color = rimFallback, style = strokeStyle)
      }
    }
  }
}

@Composable
fun Modifier.liquidGlassChrome(
  topStart: Dp = 16.dp,
  topEnd: Dp = 16.dp,
  bottomEnd: Dp = 16.dp,
  bottomStart: Dp = 16.dp,
  isTextHeavy: Boolean,
  isDark: Boolean = MaterialTheme.colorScheme.surface.luminance() < 0.5f,
  config: LiquidGlassConfig = LocalLiquidGlassConfig.current,
): Modifier = liquidGlassChrome(
  topStart = topStart,
  topEnd = topEnd,
  bottomEnd = bottomEnd,
  bottomStart = bottomStart,
  level = if (isTextHeavy) LiquidGlassLevel.CARD else LiquidGlassLevel.PILL,
  isDark = isDark,
  config = config,
)

@Composable
fun Modifier.liquidGlassWaterOverlay(
  cornerRadius: Dp = 14.dp,
  isDark: Boolean = MaterialTheme.colorScheme.surface.luminance() < 0.5f,
  config: LiquidGlassConfig = LocalLiquidGlassConfig.current,
): Modifier {
  if (!config.isNativeActive) return this
  val density = LocalDensity.current
  val rPx = with(density) { cornerRadius.toPx() }
  val shader = remember {
    createRuntimeShaderSafe(SHADER_KEY_WATER_OVERLAY, LIQUID_GLASS_WATER_OVERLAY_AGSL)
  }
  val shaderBrush = remember(shader) { shader?.let { ShaderBrush(it) } }
  val safeStrength = if (config.refractionEnabled) {
    sanitizeRefractionStrength(config.refractionStrength, 0f)
  } else {
    0f
  }
  return this.drawWithCache {
    onDrawWithContent {
      drawContent()
      if (shader != null && shaderBrush != null && size.width > 1f && size.height > 1f) {
        shader.setFloatUniform("uSize", size.width, size.height)
        shader.setFloatUniform("uRadii", rPx, rPx, rPx, rPx)
        shader.setFloatUniform("uDark", if (isDark) 1f else 0f)
        shader.setFloatUniform("uReduced", if (config.reducedTransparency) 1f else 0f)
        shader.setFloatUniform("uStrength", safeStrength)
        shader.setFloatUniform("uChromatic", if (config.chromaticDispersion) 1f else 0f)
        drawRect(brush = shaderBrush)
      }
    }
  }
}

@Composable
fun LiquidGlassScreenBackdrop(
  modifier: Modifier = Modifier,
  content: @Composable () -> Unit,
) {
  val lg = LocalLiquidGlassConfig.current
  val isDark = MaterialTheme.colorScheme.surface.luminance() < 0.5f
  val bgColor = MaterialTheme.colorScheme.background
  val isNative = lg.isNativeActive
  val isReduced = lg.reducedTransparency
  val meshShader = remember(isNative) {
    if (isNative) createRuntimeShaderSafe(SHADER_KEY_AMBIENT_MESH, LIQUID_GLASS_AMBIENT_MESH_AGSL) else null
  }
  val meshShaderBrush = remember(meshShader) { meshShader?.let { ShaderBrush(it) } }
  Box(
    modifier = modifier
      .fillMaxSize()
      .drawWithCache {
        val fallbackBrush = Brush.verticalGradient(
          colors = if (isDark) {
            listOf(Color(0xFF0A1124), Color(0xFF102042), Color(0xFF0B0F19))
          } else {
            listOf(Color(0xFFE6EFFD), Color(0xFFD9E8FF), Color(0xFFEDF2FE))
          },
        )
        onDrawBehind {
          if (!isNative) {
            drawRect(color = bgColor)
          } else if (meshShader != null && meshShaderBrush != null && size.width > 1f && size.height > 1f) {
            meshShader.setFloatUniform("uSize", size.width, size.height)
            meshShader.setFloatUniform("uDark", if (isDark) 1f else 0f)
            meshShader.setFloatUniform("uReduced", if (isReduced) 1f else 0f)
            drawRect(brush = meshShaderBrush)
          } else {
            drawRect(brush = fallbackBrush)
          }
        }
      },
  ) {
    CompositionLocalProvider(LocalContentColor provides MaterialTheme.colorScheme.onBackground) {
      content()
    }
  }
}

@Composable
fun LiquidGlassSurface(
  cornerRadius: Dp = 14.dp,
  level: LiquidGlassLevel = LiquidGlassLevel.CARD,
  modifier: Modifier = Modifier,
  fallbackColor: Color = MaterialTheme.colorScheme.surface,
  fallbackBorder: BorderStroke? = null,
  fallbackTonalElevation: Dp = 0.dp,
  fallbackShadowElevation: Dp = 0.dp,
  content: @Composable () -> Unit,
) {
  LiquidGlassSurface(
    shape = RoundedCornerShape(cornerRadius),
    topStart = cornerRadius,
    topEnd = cornerRadius,
    bottomEnd = cornerRadius,
    bottomStart = cornerRadius,
    level = level,
    modifier = modifier,
    fallbackColor = fallbackColor,
    fallbackBorder = fallbackBorder,
    fallbackTonalElevation = fallbackTonalElevation,
    fallbackShadowElevation = fallbackShadowElevation,
    content = content,
  )
}

@Composable
fun LiquidGlassSurface(
  shape: Shape,
  topStart: Dp,
  topEnd: Dp,
  bottomEnd: Dp,
  bottomStart: Dp,
  level: LiquidGlassLevel = LiquidGlassLevel.CARD,
  modifier: Modifier = Modifier,
  fallbackColor: Color = MaterialTheme.colorScheme.surface,
  fallbackBorder: BorderStroke? = null,
  fallbackTonalElevation: Dp = 0.dp,
  fallbackShadowElevation: Dp = 0.dp,
  content: @Composable () -> Unit,
) {
  val lg = LocalLiquidGlassConfig.current
  val isDark = MaterialTheme.colorScheme.surface.luminance() < 0.5f
  val surfaceModifier = if (lg.isNativeActive) {
    modifier.liquidGlassChromeImpl(
      topStart = topStart,
      topEnd = topEnd,
      bottomEnd = bottomEnd,
      bottomStart = bottomStart,
      level = level,
      isDark = isDark,
      config = lg,
      overrideShape = shape,
      applyClip = false,
    )
  } else {
    modifier
  }
  Surface(
    shape = shape,
    color = if (lg.isNativeActive) Color.Transparent else fallbackColor,
    contentColor = MaterialTheme.colorScheme.onSurface,
    border = if (lg.isNativeActive) null else fallbackBorder,
    tonalElevation = if (lg.isNativeActive) 0.dp else fallbackTonalElevation,
    shadowElevation = if (lg.isNativeActive) 0.dp else fallbackShadowElevation,
    modifier = surfaceModifier,
    content = content,
  )
}

private data class SavedDialogWindowState(
  val flags: Int,
  val dimAmount: Float,
  val blurBehindRadius: Int,
  val layoutInDisplayCutoutMode: Int,
  val statusBarColor: Int,
  val navigationBarColor: Int,
  val isStatusBarContrastEnforced: Boolean,
  val isNavigationBarContrastEnforced: Boolean,
)

private class DialogWindowStateHolder(var saved: SavedDialogWindowState? = null)

private fun managedDialogWindowFlags(): Int {
  val base = WindowManager.LayoutParams.FLAG_DRAWS_SYSTEM_BAR_BACKGROUNDS or
    WindowManager.LayoutParams.FLAG_DIM_BEHIND
  return if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
    base or WindowManager.LayoutParams.FLAG_BLUR_BEHIND
  } else {
    base
  }
}

private fun captureDialogWindowState(window: Window): SavedDialogWindowState {
  val attrs = window.attributes
  @Suppress("DEPRECATION")
  val statusColor = window.statusBarColor
  @Suppress("DEPRECATION")
  val navColor = window.navigationBarColor
  val statusContrast = if (
    Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q &&
    Build.VERSION.SDK_INT < Build.VERSION_CODES.VANILLA_ICE_CREAM
  ) {
    @Suppress("DEPRECATION")
    window.isStatusBarContrastEnforced
  } else {
    false
  }
  val navContrast = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
    window.isNavigationBarContrastEnforced
  } else {
    false
  }
  val blurRadius = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) attrs.blurBehindRadius else 0
  val cutoutMode = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) attrs.layoutInDisplayCutoutMode else 0
  return SavedDialogWindowState(
    flags = attrs.flags,
    dimAmount = attrs.dimAmount,
    blurBehindRadius = blurRadius,
    layoutInDisplayCutoutMode = cutoutMode,
    statusBarColor = statusColor,
    navigationBarColor = navColor,
    isStatusBarContrastEnforced = statusContrast,
    isNavigationBarContrastEnforced = navContrast,
  )
}

private fun restoreDialogWindowState(window: Window, saved: SavedDialogWindowState) {
  try {
    val managed = managedDialogWindowFlags()
    window.setFlags(saved.flags, managed)
    @Suppress("DEPRECATION")
    window.statusBarColor = saved.statusBarColor
    @Suppress("DEPRECATION")
    window.navigationBarColor = saved.navigationBarColor
    if (
      Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q &&
      Build.VERSION.SDK_INT < Build.VERSION_CODES.VANILLA_ICE_CREAM
    ) {
      @Suppress("DEPRECATION")
      window.isStatusBarContrastEnforced = saved.isStatusBarContrastEnforced
    }
    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
      window.isNavigationBarContrastEnforced = saved.isNavigationBarContrastEnforced
    }
    window.attributes = window.attributes.apply {
      dimAmount = saved.dimAmount
      if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
        blurBehindRadius = saved.blurBehindRadius
      }
      if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
        layoutInDisplayCutoutMode = saved.layoutInDisplayCutoutMode
      }
    }
  } catch (e: LinkageError) {
    Log.w(LIQUID_GLASS_TAG, "Failed to restore dialog window attributes", e)
  } catch (e: RuntimeException) {
    Log.w(LIQUID_GLASS_TAG, "Failed to restore dialog window state", e)
  }
}

@Composable
fun ApplyLiquidGlassDialogWindowBlur(
  enabled: Boolean,
  isDark: Boolean,
  reduced: Boolean,
  radiusDp: Dp = 28.dp,
  applyWindowDim: Boolean = true,
) {
  val view = LocalView.current
  val density = LocalDensity.current
  val radiusPx = with(density) { radiusDp.roundToPx() }.coerceIn(8, 120)
  val stateHolder = remember(view) { DialogWindowStateHolder() }

  DisposableEffect(view) {
    onDispose {
      val window = (view.parent as? DialogWindowProvider)?.window
      val saved = stateHolder.saved
      if (window != null && saved != null) {
        restoreDialogWindowState(window, saved)
      }
      stateHolder.saved = null
    }
  }

  LaunchedEffect(view, enabled, isDark, reduced, radiusPx, applyWindowDim) {
    val window = (view.parent as? DialogWindowProvider)?.window ?: return@LaunchedEffect
    try {
      if (!enabled) {
        stateHolder.saved?.let { saved ->
          restoreDialogWindowState(window, saved)
          stateHolder.saved = null
        }
        return@LaunchedEffect
      }
      if (stateHolder.saved == null) {
        stateHolder.saved = captureDialogWindowState(window)
      }

      WindowCompat.setDecorFitsSystemWindows(window, false)
      window.addFlags(WindowManager.LayoutParams.FLAG_DRAWS_SYSTEM_BAR_BACKGROUNDS)
      @Suppress("DEPRECATION")
      window.statusBarColor = android.graphics.Color.TRANSPARENT
      @Suppress("DEPRECATION")
      window.navigationBarColor = android.graphics.Color.TRANSPARENT

      if (
        Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q &&
        Build.VERSION.SDK_INT < Build.VERSION_CODES.VANILLA_ICE_CREAM
      ) {
        @Suppress("DEPRECATION")
        window.isStatusBarContrastEnforced = false
      }
      if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
        window.isNavigationBarContrastEnforced = false
      }

      val crossWindowBlur = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
        window.setBackgroundBlurRadius(0)
        isCrossWindowBlurEnabled(view.context)
      } else {
        false
      }

      val wantBlur = !reduced && crossWindowBlur && Build.VERSION.SDK_INT >= Build.VERSION_CODES.S
      if (wantBlur) {
        window.addFlags(WindowManager.LayoutParams.FLAG_BLUR_BEHIND)
      } else if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
        window.clearFlags(WindowManager.LayoutParams.FLAG_BLUR_BEHIND)
      }

      val targetDim = when {
        !applyWindowDim -> 0f
        reduced -> 0.42f
        isDark -> 0.44f
        crossWindowBlur -> 0.28f
        else -> 0.38f
      }
      if (applyWindowDim) {
        window.addFlags(WindowManager.LayoutParams.FLAG_DIM_BEHIND)
      } else {
        window.clearFlags(WindowManager.LayoutParams.FLAG_DIM_BEHIND)
      }

      window.attributes = window.attributes.apply {
        dimAmount = targetDim
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
          blurBehindRadius = if (wantBlur) radiusPx else 0
        }
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
          layoutInDisplayCutoutMode = WindowManager.LayoutParams.LAYOUT_IN_DISPLAY_CUTOUT_MODE_ALWAYS
        }
      }
    } catch (ce: CancellationException) {
      throw ce
    } catch (e: LinkageError) {
      Log.w(LIQUID_GLASS_TAG, "Dialog window blur API unavailable", e)
    } catch (e: RuntimeException) {
      Log.w(LIQUID_GLASS_TAG, "Failed to apply dialog window blur", e)
    }
  }
}

internal fun computeSafeDialogMaxHeightDp(
  screenHeightDp: Int,
  heightFraction: Float = 0.78f,
): Float {
  val safeFraction = if (heightFraction.isFinite()) heightFraction.coerceIn(0.1f, 1f) else 0.78f
  return (screenHeightDp * safeFraction).coerceAtLeast(240f)
}

@Composable
fun LiquidGlassDialog(
  onDismissRequest: () -> Unit,
  properties: DialogProperties = DialogProperties(decorFitsSystemWindows = false),
  maxHeightFraction: Float = 0.78f,
  verticalPadding: Dp = 20.dp,
  content: @Composable () -> Unit,
) {
  val lg = LocalLiquidGlassConfig.current
  val isDark = MaterialTheme.colorScheme.surface.luminance() < 0.5f
  val maxDialogHeight = computeSafeDialogMaxHeightDp(LocalConfiguration.current.screenHeightDp, maxHeightFraction).dp
  val effectiveProperties = remember(properties) {
    DialogProperties(
      dismissOnBackPress = properties.dismissOnBackPress,
      dismissOnClickOutside = properties.dismissOnClickOutside,
      securePolicy = properties.securePolicy,
      usePlatformDefaultWidth = properties.usePlatformDefaultWidth,
      decorFitsSystemWindows = false,
    )
  }
  Dialog(
    onDismissRequest = onDismissRequest,
    properties = effectiveProperties,
  ) {
    ApplyLiquidGlassDialogWindowBlur(
      enabled = lg.isNativeActive,
      isDark = isDark,
      reduced = lg.reducedTransparency,
      radiusDp = if (lg.isClear) 24.dp else 30.dp,
    )
    Box(
      modifier = Modifier
        .statusBarsPadding()
        .navigationBarsPadding()
        .imePadding()
        .padding(vertical = verticalPadding)
        .heightIn(max = maxDialogHeight),
      contentAlignment = Alignment.Center,
    ) {
      content()
    }
  }
}

@Composable
fun Modifier.liquidGlassBackdropBlur(
  active: Boolean,
  progressOverride: Float? = null,
  config: LiquidGlassConfig = LocalLiquidGlassConfig.current,
  isDark: Boolean = MaterialTheme.colorScheme.surface.luminance() < 0.5f,
): Modifier {
  val targetRaw = progressOverride ?: if (active) 1f else 0f
  val safeTarget = if (targetRaw.isFinite()) targetRaw.coerceIn(0f, 1f) else 0f
  val progressState = animateFloatAsState(
    targetValue = if (config.isNativeActive && !config.reducedTransparency) safeTarget else 0f,
    label = "liquidGlassBackdropBlurMod",
  )
  val boxSizeState = remember { mutableStateOf(IntSize.Zero) }
  val density = LocalDensity.current.density
  return this
    .onSizeChanged { boxSizeState.value = it }
    .graphicsLayer {
      val animatedProgress = progressState.value
      val boxSize = boxSizeState.value
      val fx = if (
        config.isNativeActive &&
        !config.reducedTransparency &&
        animatedProgress > 0.02f &&
        boxSize.width > 0 &&
        boxSize.height > 0
      ) {
        createLiquidGlassBackdropRenderEffect(
          widthPx = boxSize.width.toFloat(),
          heightPx = boxSize.height.toFloat(),
          progress = animatedProgress,
          config = config,
          isDark = isDark,
          density = density,
        )
      } else {
        null
      }
      if (renderEffect != fx) {
        renderEffect = fx
      }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun LiquidGlassModalBottomSheet(
  onDismissRequest: () -> Unit,
  modifier: Modifier = Modifier,
  sheetState: SheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true),
  childOverlayActive: Boolean = false,
  content: @Composable ColumnScope.() -> Unit,
) {
  val lg = LocalLiquidGlassConfig.current
  val isDark = MaterialTheme.colorScheme.surface.luminance() < 0.5f
  val context = LocalView.current.context
  val crossWindowBlurEnabled = remember(context, lg.isNativeActive) {
    lg.isNativeActive && isCrossWindowBlurEnabled(context)
  }
  val childFadeAlphaState = animateFloatAsState(
    targetValue = if (childOverlayActive) 0.34f else 1f,
    label = "lgSheetChildFade",
  )

  ModalBottomSheet(
    onDismissRequest = onDismissRequest,
    sheetState = sheetState,
    shape = RoundedCornerShape(topStart = 26.dp, topEnd = 26.dp),
    containerColor = if (lg.isNativeActive) Color.Transparent else BottomSheetDefaults.ContainerColor,
    contentColor = MaterialTheme.colorScheme.onSurface,
    scrimColor = if (lg.isNativeActive) {
      Color.Black.copy(
        alpha = when {
          lg.reducedTransparency -> 0.42f
          isDark -> 0.40f
          crossWindowBlurEnabled -> 0.28f
          else -> 0.38f
        },
      )
    } else {
      BottomSheetDefaults.ScrimColor
    },
    dragHandle = if (lg.isNativeActive) {
      null
    } else {
      { BottomSheetDefaults.DragHandle() }
    },
    modifier = modifier
      .statusBarsPadding()
      .padding(top = 10.dp),
  ) {
    if (lg.isNativeActive) {
      ApplyLiquidGlassDialogWindowBlur(
        enabled = true,
        isDark = isDark,
        reduced = lg.reducedTransparency,
        radiusDp = if (lg.isClear) 24.dp else 30.dp,
        applyWindowDim = false,
      )
    }
    val sheetChromeModifier = if (lg.isNativeActive) {
      Modifier.liquidGlassChrome(
        topStart = 26.dp,
        topEnd = 26.dp,
        bottomEnd = 0.dp,
        bottomStart = 0.dp,
        level = LiquidGlassLevel.SHEET,
        isDark = isDark,
        config = lg,
      )
    } else {
      Modifier
    }
    Box(
      modifier = Modifier
        .fillMaxWidth()
        .then(sheetChromeModifier),
    ) {
      Column(
        modifier = Modifier
          .fillMaxWidth()
          .liquidGlassBackdropBlur(active = childOverlayActive)
          .graphicsLayer { alpha = childFadeAlphaState.value },
      ) {
        if (lg.isNativeActive) {
          // Material3 DragHandle provides localized accessibility semantics and a 48dp touch height.
          BottomSheetDefaults.DragHandle(
            modifier = Modifier.align(Alignment.CenterHorizontally),
            width = 38.dp,
            height = 4.dp,
            shape = RoundedCornerShape(999.dp),
            color = if (isDark) Color(0x88B8D0FF) else Color(0x55334155),
          )
        }
        content()
      }
    }
  }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun LiquidGlassAlertDialog(
  onDismissRequest: () -> Unit,
  confirmButton: @Composable () -> Unit,
  modifier: Modifier = Modifier,
  dismissButton: (@Composable () -> Unit)? = null,
  icon: (@Composable () -> Unit)? = null,
  title: (@Composable () -> Unit)? = null,
  text: (@Composable () -> Unit)? = null,
  properties: DialogProperties = DialogProperties(),
  scrollableText: Boolean = false,
) {
  val lg = LocalLiquidGlassConfig.current
  val maxDialogHeight = computeSafeDialogMaxHeightDp(LocalConfiguration.current.screenHeightDp, 0.78f).dp
  val wrappedText: (@Composable () -> Unit)? = if (text != null && scrollableText) {
    {
      Box(modifier = Modifier.verticalScroll(rememberScrollState())) {
        text()
      }
    }
  } else {
    text
  }
  if (!lg.isNativeActive) {
    AlertDialog(
      onDismissRequest = onDismissRequest,
      confirmButton = confirmButton,
      modifier = modifier
        .padding(vertical = 20.dp)
        .heightIn(max = maxDialogHeight),
      dismissButton = dismissButton,
      icon = icon,
      title = title,
      text = wrappedText,
      properties = properties,
    )
    return
  }

  val isDark = MaterialTheme.colorScheme.surface.luminance() < 0.5f
  val effectiveProperties = remember(properties) {
    DialogProperties(
      dismissOnBackPress = properties.dismissOnBackPress,
      dismissOnClickOutside = properties.dismissOnClickOutside,
      securePolicy = properties.securePolicy,
      usePlatformDefaultWidth = false,
      decorFitsSystemWindows = false,
    )
  }
  Dialog(
    onDismissRequest = onDismissRequest,
    properties = effectiveProperties,
  ) {
    ApplyLiquidGlassDialogWindowBlur(
      enabled = true,
      isDark = isDark,
      reduced = lg.reducedTransparency,
      radiusDp = if (lg.isClear) 24.dp else 30.dp,
    )
    Box(
      modifier = Modifier
        .fillMaxWidth()
        .statusBarsPadding()
        .navigationBarsPadding()
        .imePadding()
        .padding(horizontal = 20.dp, vertical = 20.dp),
      contentAlignment = Alignment.Center,
    ) {
      LiquidGlassSurface(
        cornerRadius = 24.dp,
        level = LiquidGlassLevel.DIALOG,
        modifier = modifier
          .widthIn(min = 280.dp, max = 520.dp)
          .heightIn(max = maxDialogHeight)
          .fillMaxWidth(),
      ) {
        Column(
          modifier = Modifier
            .fillMaxWidth()
            .padding(22.dp),
        ) {
          if (icon != null) {
            Box(
              modifier = Modifier
                .align(Alignment.CenterHorizontally)
                .padding(bottom = 12.dp),
            ) {
              icon()
            }
          }
          if (title != null) {
            ProvideTextStyle(
              MaterialTheme.typography.titleLarge.copy(color = MaterialTheme.colorScheme.onSurface),
            ) {
              title()
            }
            Spacer(Modifier.height(12.dp))
          }
          if (wrappedText != null) {
            // Note: scrollableText defaults to false because several existing callers already wrap text in verticalScroll().
            Box(
              modifier = Modifier
                .weight(1f, fill = false)
                .fillMaxWidth(),
            ) {
              ProvideTextStyle(
                MaterialTheme.typography.bodyMedium.copy(color = MaterialTheme.colorScheme.onSurfaceVariant),
              ) {
                wrappedText()
              }
            }
            Spacer(Modifier.height(18.dp))
          }
          FlowRow(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(8.dp, Alignment.End),
            verticalArrangement = Arrangement.spacedBy(6.dp),
          ) {
            if (dismissButton != null) {
              dismissButton()
            }
            confirmButton()
          }
        }
      }
    }
  }
}

class LiquidGlassShaderDrawable(
  private val cornerRadiusPx: Float,
  private val isDark: Boolean = true,
  private val variant: String = "regular",
  private val refractionStrength: Float = 0.9f,
  private val chromaticDispersion: Boolean = false,
  private val reducedTransparency: Boolean = false,
  private val isTextHeavy: Boolean = false,
  private val level: LiquidGlassLevel? = null,
  private val strokeWidthPx: Float = -1f,
) : Drawable() {

  private val paint = Paint(Paint.ANTI_ALIAS_FLAG)
  private val fallbackStrokePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
    style = Paint.Style.STROKE
  }
  private val rectF = RectF()
  private var shader: RuntimeShader? = null
  private var shaderAttempted = false
  private var cachedFallbackGradient: LinearGradient? = null
  private var cachedFallbackGradHeight: Float = -1f
  private var cachedFallbackGradTop: Int = 0
  private var cachedFallbackGradBottom: Int = 0
  private var externalAlpha: Int = 255

  private fun resolveFallbackStrokeWidthPx(): Float {
    if (strokeWidthPx.isFinite() && strokeWidthPx > 0f) return strokeWidthPx
    return try {
      android.content.res.Resources.getSystem().displayMetrics.density.coerceAtLeast(1f)
    } catch (_: RuntimeException) {
      2f
    }
  }

  override fun draw(canvas: Canvas) {
    val b = bounds
    val w = b.width().toFloat()
    val h = b.height().toFloat()
    if (w <= 1f || h <= 1f) return

    if (!shaderAttempted) {
      shaderAttempted = true
      shader = createRuntimeShaderSafe(SHADER_KEY_CHROME, LIQUID_GLASS_CHROME_AGSL)
    }

    val effectiveLevel = level ?: if (isTextHeavy) LiquidGlassLevel.CARD else LiquidGlassLevel.PILL
    val safeCornerR = if (cornerRadiusPx.isFinite()) cornerRadiusPx else 0f
    val clampedR = safeCornerR.coerceIn(0f, min(w, h) * 0.5f)
    val isClear = variant.equals("clear", ignoreCase = true)
    val activeShader = shader
    if (activeShader != null) {
      activeShader.setFloatUniform("uSize", w, h)
      activeShader.setFloatUniform("uRadii", clampedR, clampedR, clampedR, clampedR)
      activeShader.setFloatUniform("uDark", if (isDark) 1f else 0f)
      activeShader.setFloatUniform("uClear", if (isClear) 1f else 0f)
      activeShader.setFloatUniform("uReduced", if (reducedTransparency) 1f else 0f)
      activeShader.setFloatUniform("uLevel", effectiveLevel.shaderIndex)
      activeShader.setFloatUniform("uStrength", sanitizeRefractionStrength(refractionStrength, 0f))
      activeShader.setFloatUniform("uChromatic", if (chromaticDispersion) 1f else 0f)
      paint.shader = activeShader
      paint.alpha = externalAlpha
      val saved = canvas.save()
      canvas.translate(b.left.toFloat(), b.top.toFloat())
      canvas.drawRect(0f, 0f, w, h, paint)
      canvas.restoreToCount(saved)
    } else {
      val fallbackColors = resolveLiquidGlassFallbackColors(
        level = effectiveLevel,
        isClear = isClear,
        isDark = isDark,
        reducedTransparency = reducedTransparency,
      )
      if (
        cachedFallbackGradient == null ||
        cachedFallbackGradHeight != h ||
        cachedFallbackGradTop != fallbackColors.topArgb ||
        cachedFallbackGradBottom != fallbackColors.bottomArgb
      ) {
        cachedFallbackGradHeight = h
        cachedFallbackGradTop = fallbackColors.topArgb
        cachedFallbackGradBottom = fallbackColors.bottomArgb
        cachedFallbackGradient = LinearGradient(
          0f,
          0f,
          0f,
          h,
          fallbackColors.topArgb,
          fallbackColors.bottomArgb,
          Shader.TileMode.CLAMP,
        )
      }
      paint.shader = cachedFallbackGradient
      paint.alpha = externalAlpha
      val rimBaseAlpha = (fallbackColors.rimArgb ushr 24) and 0xFF
      fallbackStrokePaint.strokeWidth = resolveFallbackStrokeWidthPx()
      fallbackStrokePaint.color = fallbackColors.rimArgb
      fallbackStrokePaint.alpha = (externalAlpha * rimBaseAlpha) / 255

      rectF.set(0f, 0f, w, h)
      val saved = canvas.save()
      canvas.translate(b.left.toFloat(), b.top.toFloat())
      canvas.drawRoundRect(rectF, clampedR, clampedR, paint)
      canvas.drawRoundRect(rectF, clampedR, clampedR, fallbackStrokePaint)
      canvas.restoreToCount(saved)
    }
  }

  override fun setAlpha(alpha: Int) {
    externalAlpha = alpha.coerceIn(0, 255)
    invalidateSelf()
  }

  override fun getAlpha(): Int = externalAlpha

  override fun setColorFilter(colorFilter: ColorFilter?) {
    paint.colorFilter = colorFilter
    fallbackStrokePaint.colorFilter = colorFilter
    invalidateSelf()
  }

  @Deprecated("Deprecated in Java")
  override fun getOpacity(): Int = PixelFormat.TRANSLUCENT
}
