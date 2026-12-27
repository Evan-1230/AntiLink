package com.antigravity.remote.shell.data

import android.security.keystore.KeyGenParameterSpec
import android.security.keystore.KeyPermanentlyInvalidatedException
import android.security.keystore.KeyProperties
import android.util.Base64
import androidx.annotation.VisibleForTesting
import androidx.annotation.WorkerThread
import java.io.IOException
import java.nio.charset.StandardCharsets
import java.security.GeneralSecurityException
import java.security.KeyStore
import java.security.ProviderException
import java.security.UnrecoverableKeyException
import javax.crypto.AEADBadTagException
import javax.crypto.Cipher
import javax.crypto.KeyGenerator
import javax.crypto.SecretKey
import javax.crypto.spec.GCMParameterSpec

class TokenCipherException(message: String, cause: Throwable? = null) : RuntimeException(message, cause)

interface TokenCipher {
  @WorkerThread
  fun encrypt(plaintext: String): String

  @WorkerThread
  fun decrypt(stored: String): String

  /** Returns true when a non-empty stored value uses a legacy format that should be re-encrypted. */
  fun needsReencryption(stored: String): Boolean = false
}

/**
 * Plaintext pass-through cipher strictly for JVM unit tests.
 * Do NOT wire into production Android runtime code.
 */
@VisibleForTesting
object NoOpTokenCipher : TokenCipher {
  override fun encrypt(plaintext: String): String = plaintext
  override fun decrypt(stored: String): String = stored
}

/**
 * Encrypts Companion Bridge pairing tokens using Android Keystore AES-256-GCM.
 * Never silently downgrades encrypted tokens to plaintext Base64.
 * All methods perform blocking Keystore/TEE IPC and must be called off the main thread.
 */
object AndroidKeystoreTokenCipher : TokenCipher {
  private const val ANDROID_KEYSTORE = "AndroidKeyStore"
  private const val KEY_ALIAS = "ag_remote_bridge_token_key_v1"
  private const val TRANSFORMATION = "AES/GCM/NoPadding"
  private const val PREFIX_ENC = "enc:v1:"
  private const val PREFIX_PLAIN = "plain:v1:"
  private const val GCM_IV_LEN = 12
  private const val GCM_TAG_BITS = 128
  private const val GCM_TAG_BYTES = GCM_TAG_BITS / 8
  private val keyLock = Any()

  override fun needsReencryption(stored: String): Boolean =
    stored.isNotEmpty() && !stored.startsWith(PREFIX_ENC)

  @WorkerThread
  override fun encrypt(plaintext: String): String {
    if (plaintext.isEmpty()) return ""
    return try {
      val key = getOrCreateSecretKey()
      val cipher = Cipher.getInstance(TRANSFORMATION)
      cipher.init(Cipher.ENCRYPT_MODE, key)
      val iv = cipher.iv
        ?: throw TokenCipherException("Android Keystore cipher returned a null IV")
      if (iv.size != GCM_IV_LEN) {
        throw TokenCipherException("Unexpected GCM IV length: ${iv.size}")
      }
      // Note: enc:v1: omits AAD to remain backwards compatible with existing stored tokens.
      // A future enc:v2: format should bind AAD to version prefix and account/slot context.
      val ciphertext = cipher.doFinal(plaintext.toByteArray(StandardCharsets.UTF_8))
      val combined = ByteArray(iv.size + ciphertext.size)
      System.arraycopy(iv, 0, combined, 0, iv.size)
      System.arraycopy(ciphertext, 0, combined, iv.size, ciphertext.size)
      PREFIX_ENC + Base64.encodeToString(combined, Base64.NO_WRAP)
    } catch (e: TokenCipherException) {
      throw e
    } catch (e: GeneralSecurityException) {
      throw TokenCipherException("Failed to encrypt pairing token (${e.javaClass.simpleName})", e)
    } catch (e: ProviderException) {
      throw TokenCipherException("Failed to encrypt pairing token (${e.javaClass.simpleName})", e)
    } catch (e: IOException) {
      throw TokenCipherException("Failed to encrypt pairing token (${e.javaClass.simpleName})", e)
    }
  }

  @WorkerThread
  override fun decrypt(stored: String): String {
    if (stored.isEmpty()) return ""
    return try {
      when {
        stored.startsWith(PREFIX_ENC) -> {
          val raw = Base64.decode(stored.removePrefix(PREFIX_ENC), Base64.NO_WRAP)
          if (raw.size <= GCM_IV_LEN + GCM_TAG_BYTES) {
            throw TokenCipherException("Encrypted token payload is truncated")
          }
          val iv = raw.copyOfRange(0, GCM_IV_LEN)
          val ciphertext = raw.copyOfRange(GCM_IV_LEN, raw.size)
          val key = getExistingSecretKey()
            ?: throw TokenCipherException("Encryption key is missing from Android Keystore")
          val cipher = Cipher.getInstance(TRANSFORMATION)
          cipher.init(Cipher.DECRYPT_MODE, key, GCMParameterSpec(GCM_TAG_BITS, iv))
          String(cipher.doFinal(ciphertext), StandardCharsets.UTF_8)
        }
        stored.startsWith(PREFIX_PLAIN) -> {
          // Legacy migration read compatibility only; callers check needsReencryption() and
          // upgrade stored values to enc:v1:. New writes never emit PREFIX_PLAIN.
          String(Base64.decode(stored.removePrefix(PREFIX_PLAIN), Base64.NO_WRAP), StandardCharsets.UTF_8)
        }
        else -> {
          // Legacy unprefixed plaintext read compatibility only; callers upgrade to enc:v1:.
          stored
        }
      }
    } catch (e: TokenCipherException) {
      throw e
    } catch (e: KeyPermanentlyInvalidatedException) {
      throw TokenCipherException("Encryption key is permanently invalidated", e)
    } catch (e: UnrecoverableKeyException) {
      throw TokenCipherException("Encryption key is missing or unrecoverable", e)
    } catch (e: AEADBadTagException) {
      throw TokenCipherException("Stored pairing token failed authentication check", e)
    } catch (e: IllegalArgumentException) {
      throw TokenCipherException("Stored pairing token encoding is invalid", e)
    } catch (e: GeneralSecurityException) {
      throw TokenCipherException("Failed to decrypt stored pairing token (${e.javaClass.simpleName})", e)
    } catch (e: ProviderException) {
      throw TokenCipherException("Failed to decrypt stored pairing token (${e.javaClass.simpleName})", e)
    } catch (e: IOException) {
      throw TokenCipherException("Failed to decrypt stored pairing token (${e.javaClass.simpleName})", e)
    }
  }

  private fun getExistingSecretKey(): SecretKey? = synchronized(keyLock) {
    val ks = KeyStore.getInstance(ANDROID_KEYSTORE).apply { load(null) }
    ks.getKey(KEY_ALIAS, null) as? SecretKey
  }

  private fun getOrCreateSecretKey(): SecretKey = synchronized(keyLock) {
    val ks = KeyStore.getInstance(ANDROID_KEYSTORE).apply { load(null) }
    val existing = ks.getKey(KEY_ALIAS, null) as? SecretKey
    if (existing != null) return existing

    val generator = KeyGenerator.getInstance(KeyProperties.KEY_ALGORITHM_AES, ANDROID_KEYSTORE)
    val spec = KeyGenParameterSpec.Builder(
      KEY_ALIAS,
      KeyProperties.PURPOSE_ENCRYPT or KeyProperties.PURPOSE_DECRYPT,
    )
      .setBlockModes(KeyProperties.BLOCK_MODE_GCM)
      .setEncryptionPaddings(KeyProperties.ENCRYPTION_PADDING_NONE)
      .setKeySize(256)
      .build()
    generator.init(spec)
    return generator.generateKey()
  }
}
