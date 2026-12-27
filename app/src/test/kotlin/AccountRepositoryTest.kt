package com.antigravity.remote.shell

import com.antigravity.remote.shell.data.AccountRepository
import com.antigravity.remote.shell.data.NoOpTokenCipher
import com.antigravity.remote.shell.data.RemoteAccount
import com.antigravity.remote.shell.data.TokenCipher
import com.antigravity.remote.shell.data.TokenCipherException
import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.io.File
import java.nio.charset.StandardCharsets
import java.util.Base64
import java.util.concurrent.CountDownLatch
import java.util.concurrent.Executors
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicReference

class AccountRepositoryTest {

  @Rule
  @JvmField
  val tempFolder = TemporaryFolder()

  private class ReversibleTestCipher : TokenCipher {
    override fun needsReencryption(stored: String): Boolean =
      stored.isNotEmpty() && !stored.startsWith("enc:test:")

    override fun encrypt(plaintext: String): String {
      if (plaintext.isEmpty()) return ""
      val bytes = plaintext.toByteArray(StandardCharsets.UTF_8).map { (it.toInt() xor 0x5A).toByte() }.toByteArray()
      return "enc:test:" + Base64.getEncoder().encodeToString(bytes)
    }

    override fun decrypt(stored: String): String {
      if (stored.isEmpty()) return ""
      if (!stored.startsWith("enc:test:")) return stored
      val decoded = try {
        Base64.getDecoder().decode(stored.removePrefix("enc:test:"))
      } catch (e: IllegalArgumentException) {
        throw TokenCipherException("Bad base64", e)
      }
      val plainBytes = decoded.map { (it.toInt() xor 0x5A).toByte() }.toByteArray()
      return String(plainBytes, StandardCharsets.UTF_8)
    }
  }

  private fun newDir(name: String): File = tempFolder.newFolder(name)

  private fun newRepo(
    dir: File = tempFolder.newFolder(),
    cipher: TokenCipher = NoOpTokenCipher,
    profileRemover: (String) -> Unit = {},
  ): AccountRepository = AccountRepository(storageDir = dir, cipher = cipher, profileRemover = profileRemover)

  private fun seedWithSecondAccount(repo: AccountRepository) {
    repo.loadOrSeed()
    repo.upsertAccount(
      RemoteAccount(
        id = "acc_work",
        profileKey = "ag_profile_work",
        displayName = "Second",
        emailHint = "work@example.com",
        remoteUrl = "antigravity.google.com",
        accentColorHex = "#3DDB85",
        bridgeEnabled = true,
        bridgeBaseUrl = "192.168.1.50:18765",
        bridgeToken = "tok_work_secret",
        bridgePcProfile = "work-profile",
      ),
      makeActive = false,
    )
  }

  @Test
  fun loadOrSeedSeedsOnlyPrimaryAccount() {
    val repo = newRepo()
    val seeded = repo.loadOrSeed()
    assertEquals(listOf("acc_primary"), seeded.accounts.map { it.id })
    assertEquals("acc_primary", seeded.selectedAccountId)
    assertEquals("ag_profile_primary", seeded.accounts.single().profileKey)
  }

  @Test
  fun upsertMakeActiveFalsePreservesSelectionAndReversibleCipherPersistsFieldsOnReload() {
    val dir = newDir("cipher_roundtrip")
    val cipher = ReversibleTestCipher()
    val repo = newRepo(dir = dir, cipher = cipher)
    repo.loadOrSeed()

    val afterUpsert = repo.upsertAccount(
      RemoteAccount(
        id = "acc_work",
        profileKey = "ag_profile_work",
        displayName = "Work Space",
        emailHint = "dev@example.com",
        remoteUrl = "antigravity.google.com",
        accentColorHex = "#3DDB85",
        bridgeEnabled = true,
        bridgeBaseUrl = "192.168.1.99:18765",
        bridgeToken = "secret_bridge_token_123",
        bridgeLegacyMode = true,
        bridgeChannelIdHash = "ch_hash_abc",
        bridgeRelayUrl = "https://relay.workers.dev/c/abc",
        bridgeLanUrls = listOf("192.168.1.99:18765", "10.0.2.2:18765"),
        bridgeAutoWake = true,
        bridgePcProfile = "pc-work",
      ),
      makeActive = false,
    )
    assertEquals("acc_primary", afterUpsert.selectedAccountId)
    assertEquals(listOf("acc_primary", "acc_work"), afterUpsert.accounts.map { it.id })

    val rawDiskText = File(dir, "accounts.json").readText()
    assertFalse("Plaintext token must never appear on disk", rawDiskText.contains("secret_bridge_token_123"))
    assertTrue("Encrypted token prefix must appear on disk", rawDiskText.contains("enc:test:"))

    val reloaded = AccountRepository(storageDir = dir, cipher = cipher).loadOrSeed()
    assertEquals("acc_primary", reloaded.selectedAccountId)
    val work = reloaded.accounts.first { it.id == "acc_work" }
    assertEquals("ag_profile_work", work.profileKey)
    assertEquals("Work Space", work.displayName)
    assertEquals("dev@example.com", work.emailHint)
    assertEquals("https://antigravity.google.com", work.remoteUrl)
    assertEquals("#3DDB85", work.accentColorHex)
    assertTrue(work.bridgeEnabled)
    assertEquals("http://192.168.1.99:18765", work.bridgeBaseUrl)
    assertEquals("secret_bridge_token_123", work.bridgeToken)
    assertTrue(work.bridgeLegacyMode)
    assertEquals("ch_hash_abc", work.bridgeChannelIdHash)
    assertEquals("https://relay.workers.dev/c/abc", work.bridgeRelayUrl)
    assertEquals(listOf("http://192.168.1.99:18765", "http://10.0.2.2:18765"), work.bridgeLanUrls)
    assertTrue(work.bridgeAutoWake)
    assertEquals("pc-work", work.bridgePcProfile)
    assertTrue(work.lastUsedEpochMs > 0L)
  }

  @Test
  fun reorderAccountsUpdatesAndPersistsOrderWithPreviousHistory() {
    val dir = newDir("reorder")
    val repo = newRepo(dir = dir)
    seedWithSecondAccount(repo)
    val seeded = repo.loadOrSeed()
    assertEquals(listOf("acc_primary", "acc_work"), seeded.accounts.map { it.id })
    assertEquals("acc_primary", seeded.selectedAccountId)

    val reordered = repo.reorderAccounts(listOf("acc_work", "acc_primary"))
    assertEquals(listOf("acc_work", "acc_primary"), reordered.accounts.map { it.id })
    assertEquals(listOf("acc_primary", "acc_work"), reordered.previousAccountOrder)
    assertEquals("acc_primary", reordered.selectedAccountId)

    val reloaded = newRepo(dir = dir).loadOrSeed()
    assertEquals(listOf("acc_work", "acc_primary"), reloaded.accounts.map { it.id })
    assertEquals(listOf("acc_primary", "acc_work"), reloaded.previousAccountOrder)
  }

  @Test
  fun reorderAccountsDeduplicatesIgnoresUnknownHandlesEmptyAndAppendsMissing() {
    val repo = newRepo()
    seedWithSecondAccount(repo)

    val unchangedFromEmpty = repo.reorderAccounts(emptyList())
    assertEquals(listOf("acc_primary", "acc_work"), unchangedFromEmpty.accounts.map { it.id })
    assertEquals(emptyList<String>(), unchangedFromEmpty.previousAccountOrder)

    val next = repo.reorderAccounts(listOf("acc_work", "acc_work", "acc_unknown"))
    assertEquals(listOf("acc_work", "acc_primary"), next.accounts.map { it.id })
    assertEquals(listOf("acc_primary", "acc_work"), next.previousAccountOrder)
  }

  @Test
  fun reorderAccountsWithUnchangedOrderPreservesPreviousHistory() {
    val repo = newRepo()
    seedWithSecondAccount(repo)
    repo.reorderAccounts(listOf("acc_work", "acc_primary"))

    val sameAgain = repo.reorderAccounts(listOf("acc_work", "acc_primary"))
    assertEquals(listOf("acc_work", "acc_primary"), sameAgain.accounts.map { it.id })
    assertEquals(listOf("acc_primary", "acc_work"), sameAgain.previousAccountOrder)
  }

  @Test
  fun deleteAccountHandlesSelectedMissingLastAndProfileCleanup() {
    val dir = newDir("delete_cases")
    val removedProfiles = mutableListOf<String>()
    val repo = newRepo(dir = dir, profileRemover = { removedProfiles += it })
    seedWithSecondAccount(repo)
    repo.reorderAccounts(listOf("acc_work", "acc_primary"))
    val selectedWork = repo.selectAccount("acc_work")
    assertEquals("acc_work", selectedWork.selectedAccountId)

    // Deleting unknown account is a no-op
    val afterUnknown = repo.deleteAccount("acc_does_not_exist")
    assertEquals(listOf("acc_work", "acc_primary"), afterUnknown.accounts.map { it.id })
    assertEquals("acc_work", afterUnknown.selectedAccountId)
    assertTrue(removedProfiles.isEmpty())

    // Deleting active account falls back selectedAccountId to remaining account and cleans profile
    val afterDelete = repo.deleteAccount("acc_work")
    assertEquals(listOf("acc_primary"), afterDelete.accounts.map { it.id })
    assertEquals(listOf("acc_primary"), afterDelete.previousAccountOrder)
    assertEquals("acc_primary", afterDelete.selectedAccountId)
    assertEquals(listOf("ag_profile_work"), removedProfiles)

    // Deleting the last remaining account is refused
    val afterLastDelete = repo.deleteAccount("acc_primary")
    assertEquals(listOf("acc_primary"), afterLastDelete.accounts.map { it.id })
    assertEquals("acc_primary", afterLastDelete.selectedAccountId)
    assertEquals(listOf("ag_profile_work"), removedProfiles)

    val reloaded = newRepo(dir = dir).loadOrSeed()
    assertEquals(listOf("acc_primary"), reloaded.accounts.map { it.id })
    assertEquals("acc_primary", reloaded.selectedAccountId)
  }

  @Test
  fun corruptJsonIsBackedUpAndDoesNotOverwriteExistingFile() {
    val dir = newDir("corrupt_json")
    val accountsFile = File(dir, "accounts.json")
    val corruptPayload = """{"selectedAccountId": "acc_primary", "accounts": ["""
    accountsFile.writeText(corruptPayload)

    val repo = newRepo(dir = dir)
    val recovered = repo.loadOrSeed()
    assertEquals(listOf("acc_primary"), recovered.accounts.map { it.id })
    assertEquals("acc_primary", recovered.selectedAccountId)

    val backups = dir.listFiles { _, name ->
      name.startsWith("accounts.json.corrupt.") && name.endsWith(".bak")
    }.orEmpty()
    assertTrue("Expected corrupt backup file", backups.isNotEmpty())
    assertEquals(corruptPayload, accountsFile.readText())
  }

  @Test
  fun cipherDecryptFailurePreservesCiphertextWhileKeepingOtherAccountsUsable() {
    val dir = newDir("cipher_failure")
    val realCipher = ReversibleTestCipher()
    val writer = newRepo(dir = dir, cipher = realCipher)
    writer.loadOrSeed()
    writer.upsertAccount(
      RemoteAccount(
        id = "acc_locked",
        profileKey = "ag_profile_locked",
        displayName = "Locked",
        bridgeToken = "cannot_decrypt_me",
      ),
      makeActive = false,
    )

    val failingCipher = object : TokenCipher {
      override fun encrypt(plaintext: String): String = realCipher.encrypt(plaintext)
      override fun decrypt(stored: String): String {
        if (stored.startsWith("enc:test:")) {
          throw TokenCipherException("Simulated keystore failure")
        }
        return stored
      }
    }

    val reader = newRepo(dir = dir, cipher = failingCipher)
    val loaded = reader.loadOrSeed()
    assertEquals(listOf("acc_primary", "acc_locked"), loaded.accounts.map { it.id })
    assertEquals("", loaded.accounts.first { it.id == "acc_locked" }.bridgeToken)

    // Subsequent unrelated write must preserve acc_locked's original ciphertext
    reader.selectAccount("acc_primary")
    val rawAfter = JSONObject(File(dir, "accounts.json").readText())
    val arr = rawAfter.getJSONArray("accounts")
    val lockedObj = (0 until arr.length()).map { arr.getJSONObject(it) }.first { it.getString("id") == "acc_locked" }
    assertTrue(lockedObj.getString("bridgeTokenEnc").startsWith("enc:test:"))

    // Once real cipher returns, acc_locked decrypts cleanly again
    val recovered = newRepo(dir = dir, cipher = realCipher).loadOrSeed()
    assertEquals("cannot_decrypt_me", recovered.accounts.first { it.id == "acc_locked" }.bridgeToken)
  }

  @Test
  fun blankLongAndPathTraversalInputsStaySafelyContained() {
    val dir = newDir("boundary_inputs")
    val repo = newRepo(dir = dir)
    repo.loadOrSeed()

    val blankNormalized = repo.upsertAccount(
      RemoteAccount(
        id = "   ",
        profileKey = "  ",
        displayName = "  ",
        accentColorHex = "not-a-color",
      ),
      makeActive = false,
    )
    val generated = blankNormalized.accounts.last()
    assertTrue(generated.id.startsWith("acc_"))
    assertEquals("ag_profile_${generated.id}", generated.profileKey)
    assertEquals("Unnamed Account", generated.displayName)
    assertEquals("#4C8DF6", generated.accentColorHex)

    val longName = "N".repeat(256)
    val traversal = repo.upsertAccount(
      RemoteAccount(
        id = "../evil_id",
        profileKey = "../../etc/passwd",
        displayName = longName,
      ),
      makeActive = false,
    )
    val storedTraversal = traversal.accounts.last()
    assertEquals("../evil_id", storedTraversal.id)
    assertEquals("../../etc/passwd", storedTraversal.profileKey)
    assertEquals(longName, storedTraversal.displayName)

    val dirEntries = dir.list().orEmpty().toList()
    assertTrue(dirEntries.all { it == "accounts.json" || it.startsWith("accounts.json.") })
  }

  @Test
  fun concurrentReadWriteOperationsRemainConsistent() {
    val dir = newDir("concurrent")
    val cipher = ReversibleTestCipher()
    val repo = newRepo(dir = dir, cipher = cipher)
    repo.loadOrSeed()

    val threads = 4
    val iterations = 15
    val pool = Executors.newFixedThreadPool(threads)
    val startLatch = CountDownLatch(1)
    val doneLatch = CountDownLatch(threads)
    val failure = AtomicReference<Throwable?>(null)

    for (t in 0 until threads) {
      pool.submit {
        try {
          startLatch.await()
          for (i in 0 until iterations) {
            val id = "acc_t${t}_${i % 3}"
            repo.upsertAccount(
              RemoteAccount(
                id = id,
                profileKey = "ag_profile_$id",
                displayName = "Thread $t #$i",
                bridgeToken = "tok_${t}_$i",
              ),
              makeActive = (i % 2 == 0),
            )
            repo.loadOrSeed()
            if (i % 5 == 0) {
              repo.reorderAccounts(listOf("acc_primary", id))
            }
          }
        } catch (err: Throwable) {
          failure.compareAndSet(null, err)
        } finally {
          doneLatch.countDown()
        }
      }
    }

    startLatch.countDown()
    assertTrue("Timed out waiting for concurrent account ops", doneLatch.await(20, TimeUnit.SECONDS))
    pool.shutdownNow()
    val err = failure.get()
    if (err != null) throw AssertionError("Concurrent operation failed", err)

    val finalSnap = AccountRepository(storageDir = dir, cipher = cipher).loadOrSeed()
    assertTrue(finalSnap.accounts.any { it.id == "acc_primary" })
    assertTrue(finalSnap.accounts.any { it.id == finalSnap.selectedAccountId })
  }
}
