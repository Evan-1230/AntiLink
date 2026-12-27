package com.antigravity.remote.shell.security

import android.app.Activity
import android.app.KeyguardManager
import android.content.Context
import android.hardware.biometrics.BiometricManager
import android.hardware.biometrics.BiometricPrompt
import android.os.Build
import android.os.CancellationSignal
import android.os.Handler
import android.os.Looper
import android.security.keystore.KeyGenParameterSpec
import android.security.keystore.KeyPermanentlyInvalidatedException
import android.security.keystore.KeyProperties
import kotlinx.coroutines.CancellationException
import java.lang.ref.WeakReference
import java.security.GeneralSecurityException
import java.security.KeyStore
import java.security.ProviderException
import java.security.SecureRandom
import java.util.concurrent.atomic.AtomicBoolean
import javax.crypto.Cipher
import javax.crypto.KeyGenerator
import javax.crypto.SecretKey

enum class BiometricOutcome {
  SUCCESS,
  CANCELLED,
  FAILED,
  UNAVAILABLE,
}

/**
 * Dependency-free system biometric / device-credential prompt built strictly on Android platform APIs
 * (compatible with offline builds and ComponentActivity without androidx.biometric).
 *
 * Security notes:
 * - API 30+ (and app minSdk 33): prefers Class 3 [BiometricManager.Authenticators.BIOMETRIC_STRONG]
 *   (or `DEVICE_CREDENTIAL`) backed by an Android Keystore AES-GCM [BiometricPrompt.CryptoObject]
 *   so [BiometricOutcome.SUCCESS] requires an actual cryptographic operation on a fresh challenge.
 * - Only when no Class 3 / strong authenticator is available does API 30+ fall back to Class 2
 *   [BiometricManager.Authenticators.BIOMETRIC_WEAK], which cannot carry a CryptoObject and acts as
 *   a UI-level gate only.
 * - Legacy compatibility branches: API 29 checks platform biometric enrollment or device lock;
 *   API 28 supports enrolled fingerprint only (no device credential fallback).
 */
object BiometricAuthGate {
  private const val ANDROID_KEYSTORE = "AndroidKeyStore"
  private const val AES_GCM_TRANSFORMATION = "AES/GCM/NoPadding"
  private const val KEY_ALIAS_STRONG_CRED = "ag_bio_gate_strong_cred_v1"
  private const val KEY_ALIAS_STRONG = "ag_bio_gate_strong_v1"
  private const val KEY_ALIAS_CRED = "ag_bio_gate_cred_v1"
  private const val CHALLENGE_BYTES = 32

  private val mainHandler = Handler(Looper.getMainLooper())
  private val secureRandom = SecureRandom()
  private val stateLock = Any()

  private var activeGeneration: Long = 0L
  private var activeSignal: CancellationSignal? = null
  private var activeCancelNotifier: (() -> Unit)? = null

  @Volatile
  var lastErrorCode: Int = 0
    private set

  @Volatile
  var lastErrorMessage: String = ""
    private set

  private fun getKeyguardManager(context: Context): KeyguardManager? =
    context.getSystemService(Context.KEYGUARD_SERVICE) as? KeyguardManager

  private fun attachNegativeButton(
    builder: BiometricPrompt.Builder,
    activity: Activity,
    cancelLabel: String,
    onCancel: () -> Unit,
  ) {
    builder.setNegativeButton(
      cancelLabel,
      activity.mainExecutor,
    ) { _, _ -> onCancel() }
  }

  private fun resolveAllowedAuthenticatorsR(context: Context): Int {
    if (Build.VERSION.SDK_INT < Build.VERSION_CODES.R) return 0
    return try {
      val bm = context.getSystemService(BiometricManager::class.java) ?: return 0
      val strongAndCred = BiometricManager.Authenticators.BIOMETRIC_STRONG or
        BiometricManager.Authenticators.DEVICE_CREDENTIAL
      if (bm.canAuthenticate(strongAndCred) == BiometricManager.BIOMETRIC_SUCCESS) {
        return strongAndCred
      }
      val weakAndCred = BiometricManager.Authenticators.BIOMETRIC_WEAK or
        BiometricManager.Authenticators.DEVICE_CREDENTIAL
      if (bm.canAuthenticate(weakAndCred) == BiometricManager.BIOMETRIC_SUCCESS) {
        return weakAndCred
      }
      val credOnly = BiometricManager.Authenticators.DEVICE_CREDENTIAL
      if (bm.canAuthenticate(credOnly) == BiometricManager.BIOMETRIC_SUCCESS) {
        return credOnly
      }
      val strongOnly = BiometricManager.Authenticators.BIOMETRIC_STRONG
      if (bm.canAuthenticate(strongOnly) == BiometricManager.BIOMETRIC_SUCCESS) {
        return strongOnly
      }
      val weakOnly = BiometricManager.Authenticators.BIOMETRIC_WEAK
      if (bm.canAuthenticate(weakOnly) == BiometricManager.BIOMETRIC_SUCCESS) {
        return weakOnly
      }
      0
    } catch (e: CancellationException) {
      throw e
    } catch (_: SecurityException) {
      0
    } catch (_: IllegalStateException) {
      0
    } catch (_: IllegalArgumentException) {
      0
    }
  }

  @Suppress("DEPRECATION")
  fun canAuthenticate(context: Context): Boolean = try {
    when {
      Build.VERSION.SDK_INT >= Build.VERSION_CODES.R -> resolveAllowedAuthenticatorsR(context) != 0
      Build.VERSION.SDK_INT == Build.VERSION_CODES.Q -> {
        val hasCred = getKeyguardManager(context)?.isDeviceSecure == true
        val bm = context.getSystemService(BiometricManager::class.java)
        val hasBio = bm?.canAuthenticate() == BiometricManager.BIOMETRIC_SUCCESS
        hasCred || hasBio
      }
      Build.VERSION.SDK_INT == Build.VERSION_CODES.P -> {
        val fm = context.getSystemService(android.hardware.fingerprint.FingerprintManager::class.java)
        fm != null && fm.isHardwareDetected && fm.hasEnrolledFingerprints()
      }
      else -> false
    }
  } catch (e: CancellationException) {
    throw e
  } catch (_: SecurityException) {
    false
  } catch (_: IllegalStateException) {
    false
  } catch (_: IllegalArgumentException) {
    false
  }

  /** Cancels any in-flight biometric prompt and settles its callback as [BiometricOutcome.CANCELLED]. */
  fun cancel() {
    val signal: CancellationSignal?
    val notifier: (() -> Unit)?
    synchronized(stateLock) {
      activeGeneration += 1L
      signal = activeSignal
      notifier = activeCancelNotifier
      activeSignal = null
      activeCancelNotifier = null
    }
    signal?.cancel()
    notifier?.invoke()
  }

  fun authenticate(
    activity: Activity?,
    title: String,
    subtitle: String,
    cancelLabel: String,
    onResult: (BiometricOutcome) -> Unit,
  ) {
    authenticateCancellable(activity, title, subtitle, cancelLabel, onResult)
  }

  /**
   * Starts a single-flight biometric / device-credential prompt and returns its [CancellationSignal].
   * Starting a new prompt supersedes and cancels any previous in-flight prompt.
   */
  fun authenticateCancellable(
    activity: Activity?,
    title: String,
    subtitle: String,
    cancelLabel: String,
    onResult: (BiometricOutcome) -> Unit,
  ): CancellationSignal {
    val signal = CancellationSignal()
    val settled = AtomicBoolean(false)
    val generation: Long
    val previousSignal: CancellationSignal?
    val previousNotifier: (() -> Unit)?

    val emitOnce: (BiometricOutcome) -> Unit = { outcome ->
      val deliver = Runnable {
        if (settled.compareAndSet(false, true)) {
          onResult(outcome)
        }
      }
      if (Looper.myLooper() == Looper.getMainLooper()) {
        deliver.run()
      } else {
        mainHandler.post(deliver)
      }
    }

    synchronized(stateLock) {
      previousSignal = activeSignal
      previousNotifier = activeCancelNotifier
      activeGeneration += 1L
      generation = activeGeneration
      activeSignal = signal
      activeCancelNotifier = { emitOnce(BiometricOutcome.CANCELLED) }
    }

    previousSignal?.cancel()
    previousNotifier?.invoke()

    val activityRef = WeakReference(activity)
    val clearIfCurrent = {
      synchronized(stateLock) {
        if (activeGeneration == generation) {
          activeSignal = null
          activeCancelNotifier = null
        }
      }
    }
    val finishOnce: (BiometricOutcome) -> Unit = { outcome ->
      clearIfCurrent()
      emitOnce(outcome)
    }
    val isCurrent: () -> Boolean = {
      synchronized(stateLock) { activeGeneration == generation }
    }

    val startRunnable = Runnable {
      try {
        if (!isCurrent() || signal.isCanceled) {
          finishOnce(BiometricOutcome.CANCELLED)
          return@Runnable
        }
        lastErrorCode = 0
        lastErrorMessage = ""

        val act = activityRef.get()
        if (act == null || act.isFinishing || act.isDestroyed) {
          finishOnce(BiometricOutcome.UNAVAILABLE)
          return@Runnable
        }
        if (title.isBlank() || cancelLabel.isBlank()) {
          lastErrorCode = -1
          lastErrorMessage = "Biometric prompt title and cancelLabel must be non-blank"
          finishOnce(BiometricOutcome.FAILED)
          return@Runnable
        }
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.P) {
          finishOnce(BiometricOutcome.UNAVAILABLE)
          return@Runnable
        }

        val builder = BiometricPrompt.Builder(act)
          .setTitle(title)
          .setSubtitle(subtitle)

        var cryptoObject: BiometricPrompt.CryptoObject? = null
        var challenge: ByteArray? = null

        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
          val allowed = resolveAllowedAuthenticatorsR(act)
          if (allowed == 0) {
            finishOnce(BiometricOutcome.UNAVAILABLE)
            return@Runnable
          }
          builder.setAllowedAuthenticators(allowed)
          if ((allowed and BiometricManager.Authenticators.DEVICE_CREDENTIAL) == 0) {
            attachNegativeButton(builder, act, cancelLabel) {
              finishOnce(BiometricOutcome.CANCELLED)
            }
          }
          cryptoObject = createCryptoObjectR(allowed)
          if (cryptoObject != null) {
            challenge = ByteArray(CHALLENGE_BYTES).also { secureRandom.nextBytes(it) }
          }
        } else {
          if (!canAuthenticate(act)) {
            finishOnce(BiometricOutcome.UNAVAILABLE)
            return@Runnable
          }
          if (Build.VERSION.SDK_INT == Build.VERSION_CODES.Q && getKeyguardManager(act)?.isDeviceSecure == true) {
            @Suppress("DEPRECATION")
            builder.setDeviceCredentialAllowed(true)
          } else {
            attachNegativeButton(builder, act, cancelLabel) {
              finishOnce(BiometricOutcome.CANCELLED)
            }
          }
        }

        if (!isCurrent() || signal.isCanceled || act.isFinishing || act.isDestroyed) {
          finishOnce(BiometricOutcome.CANCELLED)
          return@Runnable
        }

        val prompt = builder.build()
        val expectedChallenge = challenge
        val expectsCrypto = cryptoObject != null
        val callback = object : BiometricPrompt.AuthenticationCallback() {
          override fun onAuthenticationSucceeded(result: BiometricPrompt.AuthenticationResult?) {
            if (!isCurrent()) return
            if (expectsCrypto && expectedChallenge != null) {
              val cipher = result?.cryptoObject?.cipher
              if (cipher == null) {
                lastErrorCode = -1
                lastErrorMessage = "Missing CryptoObject cipher on authentication success"
                finishOnce(BiometricOutcome.FAILED)
                return
              }
              try {
                val proof = cipher.doFinal(expectedChallenge)
                if (proof.isEmpty()) {
                  lastErrorCode = -1
                  lastErrorMessage = "Empty CryptoObject authentication proof"
                  finishOnce(BiometricOutcome.FAILED)
                  return
                }
              } catch (e: GeneralSecurityException) {
                lastErrorCode = -1
                lastErrorMessage = e.message.orEmpty()
                finishOnce(BiometricOutcome.FAILED)
                return
              } catch (e: IllegalStateException) {
                lastErrorCode = -1
                lastErrorMessage = e.message.orEmpty()
                finishOnce(BiometricOutcome.FAILED)
                return
              }
            }
            lastErrorCode = 0
            lastErrorMessage = ""
            finishOnce(BiometricOutcome.SUCCESS)
          }

          override fun onAuthenticationError(errorCode: Int, errString: CharSequence?) {
            if (!isCurrent()) return
            lastErrorCode = errorCode
            lastErrorMessage = errString?.toString().orEmpty()
            val mapped = when {
              errorCode == BiometricPrompt.BIOMETRIC_ERROR_CANCELED ||
                errorCode == BiometricPrompt.BIOMETRIC_ERROR_USER_CANCELED -> BiometricOutcome.CANCELLED
              errorCode == BiometricPrompt.BIOMETRIC_ERROR_HW_NOT_PRESENT ||
                errorCode == BiometricPrompt.BIOMETRIC_ERROR_HW_UNAVAILABLE ||
                errorCode == BiometricPrompt.BIOMETRIC_ERROR_NO_BIOMETRICS ||
                errorCode == BiometricPrompt.BIOMETRIC_ERROR_NO_DEVICE_CREDENTIAL ||
                (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S &&
                  errorCode == BiometricPrompt.BIOMETRIC_ERROR_SECURITY_UPDATE_REQUIRED) -> BiometricOutcome.UNAVAILABLE
              else -> BiometricOutcome.FAILED
            }
            finishOnce(mapped)
          }

          override fun onAuthenticationFailed() {
            // System UI stays open and allows retry; do not settle yet.
          }
        }

        if (cryptoObject != null) {
          prompt.authenticate(cryptoObject, signal, act.mainExecutor, callback)
        } else {
          prompt.authenticate(signal, act.mainExecutor, callback)
        }
      } catch (e: CancellationException) {
        clearIfCurrent()
        throw e
      } catch (e: SecurityException) {
        lastErrorCode = -1
        lastErrorMessage = e.message.orEmpty()
        finishOnce(BiometricOutcome.FAILED)
      } catch (e: IllegalStateException) {
        lastErrorCode = -1
        lastErrorMessage = e.message.orEmpty()
        finishOnce(BiometricOutcome.FAILED)
      } catch (e: IllegalArgumentException) {
        lastErrorCode = -1
        lastErrorMessage = e.message.orEmpty()
        finishOnce(BiometricOutcome.FAILED)
      } catch (e: GeneralSecurityException) {
        lastErrorCode = -1
        lastErrorMessage = e.message.orEmpty()
        finishOnce(BiometricOutcome.FAILED)
      } catch (e: ProviderException) {
        lastErrorCode = -1
        lastErrorMessage = e.message.orEmpty()
        finishOnce(BiometricOutcome.FAILED)
      }
    }

    if (Looper.myLooper() == Looper.getMainLooper()) {
      startRunnable.run()
    } else {
      mainHandler.post(startRunnable)
    }
    return signal
  }

  private fun createCryptoObjectR(allowed: Int): BiometricPrompt.CryptoObject? {
    if (Build.VERSION.SDK_INT < Build.VERSION_CODES.R) return null
    val strongAndCred = BiometricManager.Authenticators.BIOMETRIC_STRONG or
      BiometricManager.Authenticators.DEVICE_CREDENTIAL
    val (alias, authTypes, includeBiometric) = when (allowed) {
      strongAndCred -> Triple(
        KEY_ALIAS_STRONG_CRED,
        KeyProperties.AUTH_BIOMETRIC_STRONG or KeyProperties.AUTH_DEVICE_CREDENTIAL,
        true,
      )
      BiometricManager.Authenticators.BIOMETRIC_STRONG -> Triple(
        KEY_ALIAS_STRONG,
        KeyProperties.AUTH_BIOMETRIC_STRONG,
        true,
      )
      BiometricManager.Authenticators.DEVICE_CREDENTIAL -> Triple(
        KEY_ALIAS_CRED,
        KeyProperties.AUTH_DEVICE_CREDENTIAL,
        false,
      )
      // Class 2 BIOMETRIC_WEAK does not support CryptoObject on Android.
      else -> return null
    }

    val keyStore = KeyStore.getInstance(ANDROID_KEYSTORE).apply { load(null) }
    val secretKey = getOrCreateKeyR(keyStore, alias, authTypes, includeBiometric)
    val cipher = try {
      Cipher.getInstance(AES_GCM_TRANSFORMATION).apply {
        init(Cipher.ENCRYPT_MODE, secretKey)
      }
    } catch (_: KeyPermanentlyInvalidatedException) {
      keyStore.deleteEntry(alias)
      val regenerated = getOrCreateKeyR(keyStore, alias, authTypes, includeBiometric)
      Cipher.getInstance(AES_GCM_TRANSFORMATION).apply {
        init(Cipher.ENCRYPT_MODE, regenerated)
      }
    }
    return BiometricPrompt.CryptoObject(cipher)
  }

  private fun getOrCreateKeyR(
    keyStore: KeyStore,
    alias: String,
    authTypes: Int,
    includeBiometric: Boolean,
  ): SecretKey {
    if (Build.VERSION.SDK_INT < Build.VERSION_CODES.R) {
      throw IllegalStateException("Keystore user auth parameters require API 30+")
    }
    val existing = keyStore.getKey(alias, null) as? SecretKey
    if (existing != null) return existing
    val keyGenerator = KeyGenerator.getInstance(KeyProperties.KEY_ALGORITHM_AES, ANDROID_KEYSTORE)
    val spec = KeyGenParameterSpec.Builder(
      alias,
      KeyProperties.PURPOSE_ENCRYPT or KeyProperties.PURPOSE_DECRYPT,
    )
      .setBlockModes(KeyProperties.BLOCK_MODE_GCM)
      .setEncryptionPaddings(KeyProperties.ENCRYPTION_PADDING_NONE)
      .setKeySize(256)
      .setUserAuthenticationRequired(true)
      .setInvalidatedByBiometricEnrollment(includeBiometric)
      .setUserAuthenticationParameters(0, authTypes)
      .build()
    keyGenerator.init(spec)
    return keyGenerator.generateKey()
  }
}
