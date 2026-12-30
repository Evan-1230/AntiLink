package io.github.evan1230.antilink.data

import androidx.annotation.WorkerThread
import kotlinx.coroutines.CancellationException
import org.json.JSONException
import org.json.JSONObject
import java.io.File
import java.io.IOException
import java.util.Locale

enum class AgentPermissionPreset(val wireId: String) {
  REQUEST_REVIEW("request_review"),
  DEFAULT("default"),
  AUTO("auto"),
  TURBO("turbo"),
  UNKNOWN("unknown");

  companion object {
    fun fromWire(raw: String?): AgentPermissionPreset {
      val clean = raw.orEmpty().trim()
      if (clean.isEmpty()) return UNKNOWN
      return when (clean.uppercase(Locale.ROOT)) {
        "REQUEST_REVIEW",
        "REQUEST-REVIEW",
        "REVIEW",
        "AGENT_PERMISSION_PRESET_REQUEST_REVIEW",
        "CASCADE_COMMANDS_AUTO_EXECUTION_OFF",
        -> REQUEST_REVIEW
        "DEFAULT",
        "PROCEED-IN-SANDBOX",
        "PROCEED_IN_SANDBOX",
        "AGENT_PERMISSION_PRESET_DEFAULT",
        "CASCADE_COMMANDS_AUTO_EXECUTION_PROCEED_IN_SANDBOX",
        -> DEFAULT
        "AUTO",
        "AGENT_PERMISSION_PRESET_AUTO",
        "CASCADE_COMMANDS_AUTO_EXECUTION_AUTO",
        -> AUTO
        "TURBO",
        "ALWAYS-PROCEED",
        "ALWAYS_PROCEED",
        "EAGER",
        "AGENT_PERMISSION_PRESET_TURBO",
        "CASCADE_COMMANDS_AUTO_EXECUTION_EAGER",
        -> TURBO
        else -> UNKNOWN
      }
    }
  }
}

enum class RemoteSurfaceKind(val wireId: String) {
  APP("app"),
  CLI("cli"),
  UNKNOWN("unknown");

  companion object {
    fun fromWire(raw: String?): RemoteSurfaceKind = when (raw.orEmpty().trim().lowercase(Locale.ROOT)) {
      "app", "desktop", "ide" -> APP
      "cli", "terminal" -> CLI
      else -> UNKNOWN
    }
  }
}

data class PermissionPolicyTelemetry(
  val effectivePreset: AgentPermissionPreset = AgentPermissionPreset.UNKNOWN,
  val defaultPreset: AgentPermissionPreset = AgentPermissionPreset.DEFAULT,
  val effectiveSource: String = "global",
  val conversationId: String = "",
  val projectId: String = "",
  val projectName: String = "",
  val hasProjectOverride: Boolean = false,
  val hasProjectFile: Boolean = false,
  val cliConfigPresent: Boolean = false,
  val cliPreset: AgentPermissionPreset = AgentPermissionPreset.UNKNOWN,
  val allowRemoteSwitch: Boolean = false,
) {
  val hasNamedProject: Boolean
    get() = projectId.isNotBlank() && !projectId.equals("outside-of-project", ignoreCase = true)
}

data class PermissionControlPrefs(
  val enabled: Boolean = true,
  val injectComposerPill: Boolean = false,
  val turboSkipBiometric: Boolean = false,
)

data class PendingPermissionSwitchRequest(
  val nonce: Long,
  val preset: AgentPermissionPreset,
  val scope: String = "conversation",
)

/**
 * Persists permission control preferences atomically via [AtomicJsonStore].
 *
 * Security note: `turboSkipBiometric` is currently stored in plaintext JSON for `storageDir`-only
 * constructor and JVM unit-test compatibility (mitigated at app level by `android:allowBackup="false"`).
 * Migrating this security flag to EncryptedSharedPreferences / Keystore integrity protection is
 * deferred until a `Context`/cipher migration path is introduced.
 */
class PermissionControlPrefsRepository(private val storageDir: File) {
  private val file = File(storageDir, "permission_control_prefs.json")

  @Volatile
  var lastLoadError: String? = null
    private set

  @WorkerThread
  fun load(): PermissionControlPrefs = AtomicJsonStore.withFileLock(file) {
    val text = when (val res = AtomicJsonStore.readTextSafe(file)) {
      is DiskReadResult.Missing -> {
        lastLoadError = null
        return@withFileLock PermissionControlPrefs()
      }
      is DiskReadResult.Error -> {
        val cause = res.cause
        if (cause is CancellationException || cause is Error) throw cause
        if (cause is IOException || cause is SecurityException || cause is IllegalStateException) {
          lastLoadError = cause.message ?: cause.javaClass.simpleName
          System.err.println("[PermissionControlPrefsRepository] Failed to read ${file.name}: $lastLoadError")
          return@withFileLock PermissionControlPrefs()
        }
        throw cause
      }
      is DiskReadResult.Ok -> res.content
    }
    try {
      val obj = JSONObject(text)
      lastLoadError = null
      PermissionControlPrefs(
        enabled = obj.optBoolean("enabled", true),
        injectComposerPill = obj.optBoolean("injectComposerPill", false),
        turboSkipBiometric = obj.optBoolean("turboSkipBiometric", false),
      )
    } catch (e: JSONException) {
      lastLoadError = e.message ?: e.javaClass.simpleName
      System.err.println("[PermissionControlPrefsRepository] Corrupt ${file.name}, backing up: $lastLoadError")
      AtomicJsonStore.backupCorruptFile(file)
      PermissionControlPrefs()
    }
  }

  @WorkerThread
  fun save(prefs: PermissionControlPrefs): PermissionControlPrefs = AtomicJsonStore.withFileLock(file) {
    if (!storageDir.exists() && !storageDir.mkdirs() && !storageDir.exists()) {
      throw IOException("Failed to create permission prefs directory: ${storageDir.absolutePath}")
    }
    val obj = JSONObject().apply {
      put("enabled", prefs.enabled)
      put("injectComposerPill", prefs.injectComposerPill)
      put("turboSkipBiometric", prefs.turboSkipBiometric)
    }
    AtomicJsonStore.writeTextAtomic(file, obj.toString(2))
    lastLoadError = null
    prefs
  }
}

object BiometricPolicyEvaluator {
  /** Turning ON "Turbo Skip Biometric" ALWAYS requires biometric verification first. */
  fun requiresBiometricForTurboBypassEnable(targetEnabled: Boolean): Boolean = targetEnabled

  /** Switching to TURBO requires biometric unless the user has explicitly enabled Turbo bypass. */
  fun requiresBiometricForPresetSwitch(
    targetPreset: AgentPermissionPreset,
    turboSkipBiometric: Boolean,
  ): Boolean = targetPreset == AgentPermissionPreset.TURBO && !turboSkipBiometric
}
