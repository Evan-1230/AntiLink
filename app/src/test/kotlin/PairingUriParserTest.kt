package com.antigravity.remote.shell

import com.antigravity.remote.shell.data.AccountRepository
import com.antigravity.remote.shell.data.AtomElement
import com.antigravity.remote.shell.data.PairingUriParser
import com.antigravity.remote.shell.data.RemoteAccount
import com.antigravity.remote.shell.data.TokenCipher
import com.antigravity.remote.shell.data.TokenFormatter
import com.antigravity.remote.shell.data.UrlPatternMatcher
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.io.File
import java.nio.charset.StandardCharsets
import java.util.Base64

class PairingUriParserTest {

  @Rule
  @JvmField
  val tempFolder = TemporaryFolder()

  private class SimpleReversibleCipher : TokenCipher {
    override fun needsReencryption(stored: String): Boolean =
      stored.isNotEmpty() && !stored.startsWith("enc:v1:")

    override fun encrypt(plaintext: String): String {
      if (plaintext.isEmpty()) return ""
      val xored = plaintext.toByteArray(StandardCharsets.UTF_8).map { (it.toInt() xor 0x3C).toByte() }.toByteArray()
      return "enc:v1:" + Base64.getEncoder().encodeToString(xored)
    }

    override fun decrypt(stored: String): String {
      if (stored.isEmpty()) return ""
      if (!stored.startsWith("enc:v1:")) return stored
      val decoded = Base64.getDecoder().decode(stored.removePrefix("enc:v1:"))
      return String(decoded.map { (it.toInt() xor 0x3C).toByte() }.toByteArray(), StandardCharsets.UTF_8)
    }
  }

  @Test
  fun parsesAgBridgeUriAndJsonFormats() {
    val uriParsed = PairingUriParser.parse("agbridge://192.168.1.42:18765?token=tok_abc_123")
    assertNotNull(uriParsed)
    assertEquals("http://192.168.1.42:18765", uriParsed!!.bridgeBaseUrl)
    assertEquals("tok_abc_123", uriParsed.bridgeToken)

    val httpsParsed = PairingUriParser.parse("agbridge://my-host.ts.net:18765?token=xyz&scheme=https")
    assertNotNull(httpsParsed)
    assertEquals("https://my-host.ts.net:18765", httpsParsed!!.bridgeBaseUrl)
    assertEquals("xyz", httpsParsed.bridgeToken)

    val tunnelParsed = PairingUriParser.parse("agbridge://my-quick-tunnel.trycloudflare.com?token=TestToken1234567890abcd&scheme=https")
    assertNotNull(tunnelParsed)
    assertEquals("https://my-quick-tunnel.trycloudflare.com", tunnelParsed!!.bridgeBaseUrl)
    assertEquals("TestToken1234567890abcd", tunnelParsed.bridgeToken)

    // Integrated dual-track URI (LAN + Cloudflare Relay)
    val integrated = PairingUriParser.parse(
      "agbridge://192.168.1.50:18765?token=tok_dual_123&relay=https%3A%2F%2Frelay.workers.dev%2Fc%2F0123456789abcdef",
    )
    assertNotNull(integrated)
    assertEquals("http://192.168.1.50:18765", integrated!!.bridgeBaseUrl)
    assertEquals("https://relay.workers.dev/c/0123456789abcdef", integrated.bridgeRelayUrl)
    assertEquals("tok_dual_123", integrated.bridgeToken)

    // Pure Cloudflare Relay QR URL preserves relay URL in both bridgeBaseUrl and bridgeRelayUrl
    val pureRelay = PairingUriParser.parse("https://relay.workers.dev/c/deadbeef12345678?token=tok_only_relay")
    assertNotNull(pureRelay)
    assertEquals("https://relay.workers.dev/c/deadbeef12345678", pureRelay!!.bridgeBaseUrl)
    assertEquals("https://relay.workers.dev/c/deadbeef12345678", pureRelay.bridgeRelayUrl)
    assertEquals("tok_only_relay", pureRelay.bridgeToken)

    // Non-HTTPS relay parameter must be ignored for security while keeping valid bridgeBaseUrl & token
    val unsafeRelay = PairingUriParser.parse("agbridge://192.168.1.50:18765?token=t1&relay=http%3A%2F%2Fevil.example.com%2Fc%2F123")
    assertNotNull(unsafeRelay)
    assertEquals("http://192.168.1.50:18765", unsafeRelay!!.bridgeBaseUrl)
    assertEquals("t1", unsafeRelay.bridgeToken)
    assertEquals("", unsafeRelay.bridgeRelayUrl)

    val jsonParsed = PairingUriParser.parse("""{"url":"10.0.2.2:18765","relayUrl":"https://relay.workers.dev/c/abc","token":"emu_tok"}""")
    assertNotNull(jsonParsed)
    assertEquals("http://10.0.2.2:18765", jsonParsed!!.bridgeBaseUrl)
    assertEquals("https://relay.workers.dev/c/abc", jsonParsed.bridgeRelayUrl)
    assertEquals("emu_tok", jsonParsed.bridgeToken)

    assertNull(PairingUriParser.parse("not-a-valid-pairing-string"))
  }

  @Test
  fun rejectsMalformedAndUnsafePairingInputs() {
    assertNull(PairingUriParser.parse(""))
    assertNull(PairingUriParser.parse("   \t\n "))
    assertNull(PairingUriParser.parse("{bad json"))
    assertNull(PairingUriParser.parse("""["not","an","object"]"""))
    assertNull(PairingUriParser.parse("ftp://192.168.1.50:18765?token=t1"))
    assertNull(PairingUriParser.parse("javascript:alert(1)"))
    assertNull(PairingUriParser.parse("file:///etc/passwd"))
    assertNull(PairingUriParser.parse("agbridge://?token=t1"))

    // Userinfo spoofing must be rejected
    assertNull(PairingUriParser.parse("agbridge://192.168.1.50@evil.com:18765?token=t1"))
    assertNull(PairingUriParser.parse("https://antigravity.google.com@evil.com/c/123456?token=t1"))

    // Malformed percent encoding must be rejected
    assertNull(PairingUriParser.parse("agbridge://192.168.1.50:18765?token=%ZZ"))
    assertNull(PairingUriParser.parse("agbridge://192.168.1.50:18765?token=abc%2"))

    // Unsupported scheme= query param never switches protocol to javascript/ftp; falls back safely
    val badSchemeParam = PairingUriParser.parse("agbridge://192.168.1.50:18765?token=t1&scheme=javascript")
    assertNotNull(badSchemeParam)
    assertEquals("http://192.168.1.50:18765", badSchemeParam!!.bridgeBaseUrl)

    val badPublicSchemeParam = PairingUriParser.parse("agbridge://my-tunnel.trycloudflare.com?token=t1&scheme=ftp")
    assertNotNull(badPublicSchemeParam)
    assertEquals("https://my-tunnel.trycloudflare.com", badPublicSchemeParam!!.bridgeBaseUrl)

    // Missing or empty token returns empty bridgeToken
    val missingTokenUri = PairingUriParser.parse("agbridge://192.168.1.50:18765")
    assertNotNull(missingTokenUri)
    assertEquals("", missingTokenUri!!.bridgeToken)

    val emptyTokenJson = PairingUriParser.parse("""{"url":"http://192.168.1.50:18765","token":"   "}""")
    assertNotNull(emptyTokenJson)
    assertEquals("", emptyTokenJson!!.bridgeToken)

    // JSON non-HTTPS/malicious relayUrl values must be dropped
    val jsonHttpRelay = PairingUriParser.parse(
      """{"url":"http://192.168.1.50:18765","relayUrl":"http://evil.example.com/c/123","token":"t1"}""",
    )
    assertNotNull(jsonHttpRelay)
    assertEquals("http://192.168.1.50:18765", jsonHttpRelay!!.bridgeBaseUrl)
    assertEquals("", jsonHttpRelay.bridgeRelayUrl)

    assertNull(PairingUriParser.parse("""{"relayUrl":"http://evil.example.com/c/123","token":"t1"}"""))
    assertNull(PairingUriParser.parse("""{"relayUrl":"javascript:alert(1)","token":"t1"}"""))
    assertNull(PairingUriParser.parse("""{"relayUrl":"file:///etc/passwd","token":"t1"}"""))

    // Overlong invalid input must return null quickly without crashing
    assertNull(PairingUriParser.parse("invalid-" + "x".repeat(16_384)))
  }

  @Test
  fun formatsCompactTokensAcrossScalesAndBoundaries() {
    assertEquals("0", TokenFormatter.formatCompact(-1L))
    assertEquals("0", TokenFormatter.formatCompact(Long.MIN_VALUE))
    assertEquals("0", TokenFormatter.formatCompact(0))
    assertEquals("99,999", TokenFormatter.formatCompact(99_999))
    assertEquals("100.0K", TokenFormatter.formatCompact(100_000))
    assertEquals("999.9K", TokenFormatter.formatCompact(999_949))
    assertEquals("1.00M", TokenFormatter.formatCompact(999_950))
    assertEquals("1.00M", TokenFormatter.formatCompact(1_000_000))
    assertEquals("1.25M", TokenFormatter.formatCompact(1_250_000))
    assertEquals("999.99M", TokenFormatter.formatCompact(999_994_999))
    assertEquals("1.00B", TokenFormatter.formatCompact(999_995_000))
    assertEquals("2.50B", TokenFormatter.formatCompact(2_500_000_000))
    assertEquals("9223372036.85B", TokenFormatter.formatCompact(Long.MAX_VALUE))
  }

  @Test
  fun urlPatternMatcherSupportsWildcardsAndRejectsBypasses() {
    val patterns = listOf("https://antigravity.google/*", "https://antigravity.google.com/*")
    assertTrue(UrlPatternMatcher.matches("https://antigravity.google.com/dashboard", patterns))
    assertTrue(UrlPatternMatcher.matches("HTTPS://ANTIGRAVITY.GOOGLE.COM/Dashboard", patterns))
    assertTrue(UrlPatternMatcher.matches("https://antigravity.google/docs", patterns))
    assertFalse(UrlPatternMatcher.matches("https://example.com/", patterns))
    assertTrue(UrlPatternMatcher.matches("https://example.com/", listOf("*")))

    // Allowlist bypass & boundary negative cases
    assertFalse(UrlPatternMatcher.matches("https://antigravity.google.com.evil.com/dashboard", patterns))
    assertFalse(UrlPatternMatcher.matches("https://antigravity.google.com@evil.com/dashboard", patterns))
    assertFalse(UrlPatternMatcher.matches("http://antigravity.google.com/dashboard", patterns))
    assertFalse(UrlPatternMatcher.matches("https://antigravity.google.com/dashboard", emptyList()))
    assertFalse(UrlPatternMatcher.matches("", patterns))
    assertFalse(UrlPatternMatcher.matches("   ", patterns))
    assertFalse(UrlPatternMatcher.matches("https://antigravity.google.com/" + "a".repeat(4200), patterns))
    assertFalse(UrlPatternMatcher.matches("javascript:alert(1)", listOf("*://*/*")))
    assertFalse(UrlPatternMatcher.matches("file:///etc/passwd", listOf("*://*/*")))
  }

  @Test
  fun elementMappingAndAccountPersistence() {
    assertEquals(AtomElement.NEON, AtomElement.fromWire("Neon"))
    assertEquals(AtomElement.ARGON, AtomElement.fromWire("ar"))
    assertEquals(AtomElement.UNSUPPORTED, AtomElement.fromWire("Claude"))

    val tmpDir = tempFolder.newFolder("acc_persist")
    val cipher = SimpleReversibleCipher()
    val repo = AccountRepository(tmpDir, cipher)
    val snap = repo.loadOrSeed()
    assertEquals(1, snap.accounts.size)
    assertEquals("acc_primary", snap.selectedAccountId)

    val added = repo.upsertAccount(
      RemoteAccount(
        id = "acc_custom",
        profileKey = "ag_profile_custom",
        displayName = "測試帳號",
        remoteUrl = "antigravity.google.com",
        bridgeEnabled = true,
        bridgeBaseUrl = "10.0.2.2:18765",
        bridgeToken = "t123_secret",
        bridgePcProfile = "work-long-name",
      ),
      makeActive = true,
    )
    assertEquals(2, added.accounts.size)
    assertEquals("acc_custom", added.selectedAccountId)
    assertEquals("https://antigravity.google.com", added.accounts.last().remoteUrl)
    assertEquals("http://10.0.2.2:18765", added.accounts.last().bridgeBaseUrl)
    assertEquals("work-long-name", added.accounts.last().bridgePcProfile)

    // Verify true disk serialization with a fresh AccountRepository instance
    val rawJson = File(tmpDir, "accounts.json").readText()
    assertFalse(rawJson.contains("t123_secret"))
    val reloadedAfterAdd = AccountRepository(tmpDir, cipher).loadOrSeed()
    assertEquals("acc_custom", reloadedAfterAdd.selectedAccountId)
    assertEquals(listOf("acc_primary", "acc_custom"), reloadedAfterAdd.accounts.map { it.id })
    val reloadedCustom = reloadedAfterAdd.accounts.first { it.id == "acc_custom" }
    assertEquals("測試帳號", reloadedCustom.displayName)
    assertEquals("https://antigravity.google.com", reloadedCustom.remoteUrl)
    assertEquals("http://10.0.2.2:18765", reloadedCustom.bridgeBaseUrl)
    assertEquals("t123_secret", reloadedCustom.bridgeToken)
    assertEquals("work-long-name", reloadedCustom.bridgePcProfile)

    // Deleting unknown account leaves state intact; deleting active account falls back to primary
    val afterUnknownDelete = repo.deleteAccount("acc_nonexistent")
    assertEquals(2, afterUnknownDelete.accounts.size)
    assertEquals("acc_custom", afterUnknownDelete.selectedAccountId)

    val afterDelete = repo.deleteAccount("acc_custom")
    assertEquals(1, afterDelete.accounts.size)
    assertEquals("acc_primary", afterDelete.selectedAccountId)
    assertEquals("acc_primary", afterDelete.accounts.single().id)

    // Deleting the sole primary account is rejected
    val afterPrimaryDelete = repo.deleteAccount("acc_primary")
    assertEquals(1, afterPrimaryDelete.accounts.size)
    assertEquals("acc_primary", afterPrimaryDelete.selectedAccountId)

    // Verify deletion persisted on disk
    val reloadedAfterDelete = AccountRepository(tmpDir, cipher).loadOrSeed()
    assertEquals(listOf("acc_primary"), reloadedAfterDelete.accounts.map { it.id })
    assertEquals("acc_primary", reloadedAfterDelete.selectedAccountId)

    // Verify corrupt accounts.json fallback and backup creation
    val corruptDir = tempFolder.newFolder("acc_corrupt")
    File(corruptDir, "accounts.json").writeText("{broken-json")
    val corruptSnap = AccountRepository(corruptDir, cipher).loadOrSeed()
    assertEquals(listOf("acc_primary"), corruptSnap.accounts.map { it.id })
    val backups = corruptDir.listFiles { _, name ->
      name.startsWith("accounts.json.corrupt.") && name.endsWith(".bak")
    }.orEmpty()
    assertTrue("Expected corrupt backup file", backups.isNotEmpty())
  }

  @Test
  fun parsePairingProfileQueryAndJson() {
    val qrUri = "agbridge://192.168.1.50:18765?token=tok_abc&relay=https%3A%2F%2Frelay.example.workers.dev%2Fc%2F0123456789abcdef0123456789abcdef&profile=work-long-name"
    val parsedUri = PairingUriParser.parse(qrUri)
    assertNotNull(parsedUri)
    assertEquals("work-long-name", parsedUri!!.pcProfile)

    val noProfile = PairingUriParser.parse("agbridge://192.168.1.50:18765?token=tok_abc")
    assertNotNull(noProfile)
    assertEquals("", noProfile!!.pcProfile)

    val jsonParsed = PairingUriParser.parse("""{"url":"http://192.168.1.50:18765","token":"tok_abc","pcProfile":"team-a"}""")
    assertNotNull(jsonParsed)
    assertEquals("team-a", jsonParsed!!.pcProfile)
  }
}
