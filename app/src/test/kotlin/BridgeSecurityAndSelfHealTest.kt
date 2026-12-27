package com.antigravity.remote.shell

import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Cloud
import androidx.compose.material.icons.rounded.Hub
import com.antigravity.remote.shell.bridge.BridgeTransportKind
import com.antigravity.remote.shell.bridge.CompanionBridgeClient
import com.antigravity.remote.shell.data.AccountRepository
import com.antigravity.remote.shell.data.BridgeUrlNormalizer
import com.antigravity.remote.shell.data.LegacyBridgePrefs
import com.antigravity.remote.shell.data.LegacyBridgePrefsRepository
import com.antigravity.remote.shell.data.NoOpTokenCipher
import com.antigravity.remote.shell.data.PairingUriParser
import com.antigravity.remote.shell.data.RemoteAccount
import com.antigravity.remote.shell.data.TokenCipher
import com.antigravity.remote.shell.data.TokenCipherException
import com.antigravity.remote.shell.data.TokenScope
import com.antigravity.remote.shell.ui.bridgeConnectionIcon
import com.sun.net.httpserver.HttpServer
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.runBlocking
import org.json.JSONArray
import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File
import java.net.InetAddress
import java.net.InetSocketAddress
import java.net.ServerSocket
import java.nio.charset.StandardCharsets
import java.nio.file.Files
import java.util.Collections
import java.util.concurrent.Callable
import java.util.concurrent.Executors
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicBoolean
import java.util.concurrent.atomic.AtomicInteger

class BridgeSecurityAndSelfHealTest {
  @Test
  fun urlNormalizerAndLegacyModeValidation() {
    // Public domains default to HTTPS; local/private IPs default to HTTP
    assertEquals("https://bridge.example.com", BridgeUrlNormalizer.normalize("bridge.example.com/"))
    assertEquals("https://abc-123.trycloudflare.com", BridgeUrlNormalizer.normalize("abc-123.trycloudflare.com"))
    assertEquals("http://192.168.1.55:18765", BridgeUrlNormalizer.normalize("192.168.1.55:18765"))
    assertEquals("http://100.88.1.5:18765", BridgeUrlNormalizer.normalize("100.88.1.5:18765"))
    assertEquals("http://127.0.0.1:18765", BridgeUrlNormalizer.normalize("127.0.0.1:18765"))

    // Strict mode allows HTTPS & USB loopback, blocks LAN plaintext HTTP
    assertNull(BridgeUrlNormalizer.validateAllowedForMode("https://abc.trycloudflare.com", legacyLanMode = false))
    assertNull(BridgeUrlNormalizer.validateAllowedForMode("http://127.0.0.1:18765", legacyLanMode = false))
    assertNotNull(BridgeUrlNormalizer.validateAllowedForMode("http://192.168.1.55:18765", legacyLanMode = false))
    assertNull(BridgeUrlNormalizer.validateAllowedForMode("http://192.168.1.55:18765", legacyLanMode = true))

    // External non-HTTPS domains are always blocked even when legacy LAN mode is on
    assertNotNull(BridgeUrlNormalizer.validateAllowedForMode("http://evil.example.com:18765", legacyLanMode = true))

    // Dangerous schemes, userinfo spoofing, invalid ports, IPv6/RFC1918 boundaries
    for (bad in listOf(
      "",
      "   \n  ",
      "javascript:alert(1)",
      "file:///etc/passwd",
      "data:text/html,hi",
      "ftp://bridge.example.com",
      "https://127.0.0.1@evil.com:18765",
      "http://127.0.0.1@evil.com:18765",
      "https://bridge.example.com:0",
      "https://bridge.example.com:65536",
      "https://bridge.example.com:abc",
    )) {
      assertNotNull("Expected rejection for '$bad'", BridgeUrlNormalizer.validateAllowedForMode(bad, legacyLanMode = true))
    }
    assertTrue(BridgeUrlNormalizer.isLoopbackHost("[::1]"))
    assertTrue(BridgeUrlNormalizer.isLoopbackHost("[0:0:0:0:0:0:0:1]"))
    assertTrue(BridgeUrlNormalizer.isLoopbackHost("localhost"))
    assertTrue(BridgeUrlNormalizer.isLocalOrPrivateHost("[fc00::1]"))
    assertTrue(BridgeUrlNormalizer.isLocalOrPrivateHost("[fe80::1]"))
    assertFalse(BridgeUrlNormalizer.isLocalOrPrivateHost("0.0.0.0"))
    assertTrue(BridgeUrlNormalizer.isLocalOrPrivateHost("10.0.0.1"))
    assertTrue(BridgeUrlNormalizer.isLocalOrPrivateHost("192.168.0.1"))
    assertTrue(BridgeUrlNormalizer.isLocalOrPrivateHost("172.16.0.1"))
    assertTrue(BridgeUrlNormalizer.isLocalOrPrivateHost("172.31.255.254"))
    assertFalse(BridgeUrlNormalizer.isLocalOrPrivateHost("172.32.0.1"))
    assertNull(BridgeUrlNormalizer.validateAllowedForMode("http://[::1]:18765", legacyLanMode = false))
    assertNotNull(BridgeUrlNormalizer.validateAllowedForMode("http://0.0.0.0:18765", legacyLanMode = true))
  }

  @Test
  fun accountRepositoryPersistsLegacyModeAndChannelHash() {
    val tmpDir = Files.createTempDirectory("ag_acc_legacy_test").toFile()
    try {
      val repo = AccountRepository(tmpDir, NoOpTokenCipher)
      val initial = repo.loadOrSeed()
      assertFalse(initial.accounts.first().bridgeLegacyMode)
      assertEquals("", initial.accounts.first().bridgeChannelIdHash)

      val updated = initial.accounts.first().copy(
        bridgeEnabled = true,
        bridgeBaseUrl = "192.168.1.10:18765",
        bridgeToken = "tok-xyz",
        bridgeLegacyMode = true,
        bridgeChannelIdHash = "0123456789abcdef",
        bridgeRelayUrl = "https://antigravity-bridge-relay.demo.workers.dev/c/0011223344556677",
        bridgeLanUrls = listOf("http://192.168.1.10:18765", "http://192.168.2.20:18765"),
        bridgeAutoWake = true,
      )
      repo.upsertAccount(updated, makeActive = true)

      val reloaded = AccountRepository(tmpDir, NoOpTokenCipher).loadOrSeed()
      val acc = reloaded.accounts.first { it.id == updated.id }
      assertTrue(acc.bridgeLegacyMode)
      assertEquals("0123456789abcdef", acc.bridgeChannelIdHash)
      assertEquals("https://antigravity-bridge-relay.demo.workers.dev/c/0011223344556677", acc.bridgeRelayUrl)
      assertEquals(listOf("http://192.168.1.10:18765", "http://192.168.2.20:18765"), acc.bridgeLanUrls)
      assertTrue(acc.bridgeAutoWake)

      repo.upsertAccount(acc.copy(bridgeLegacyMode = false), makeActive = true)
      val reloadedCloud = AccountRepository(tmpDir, NoOpTokenCipher).loadOrSeed()
      assertFalse(reloadedCloud.accounts.first { it.id == updated.id }.bridgeLegacyMode)
    } finally {
      tmpDir.deleteRecursively()
    }
  }

  @Test
  fun bridgeConnectionIconSwitchesBetweenCloudAndLegacyHub() {
    assertEquals(Icons.Rounded.Cloud, bridgeConnectionIcon(legacyMode = false))
    assertEquals(Icons.Rounded.Hub, bridgeConnectionIcon(legacyMode = true))
  }

  @Test
  fun companionClientHealthMetadataEtag304AndModeGuard() = runBlocking {
    val telemetryCalls = AtomicInteger(0)
    val receivedInmHeaders = Collections.synchronizedList(mutableListOf<String?>())
    val authHeaderFailures = AtomicInteger(0)
    val methodFailures = AtomicInteger(0)
    val server = HttpServer.create(InetSocketAddress("127.0.0.1", 0), 0)
    val port = server.address.port
    val etag = "\"abcd1234efgh5678\""
    val expectedAuth = "Bearer tok-secret"

    server.createContext("/api/v1/health") { ex ->
      if (ex.requestMethod != "GET") methodFailures.incrementAndGet()
      if (ex.requestHeaders.getFirst("Authorization") != expectedAuth) authHeaderFailures.incrementAndGet()
      val body = JSONObject()
        .put("ok", true)
        .put("hostName", "WORKSTATION-PC")
        .put("version", "1.0.0")
        .put("activeConversationId", "conv-123")
        .put("antigravityRunning", true)
        .put("lanEndpoints", JSONArray(listOf("http://192.168.1.50:$port")))
        .put("channelIdHash", "feedface12345678")
        .toString()
        .toByteArray(StandardCharsets.UTF_8)
      ex.responseHeaders.set("Content-Type", "application/json; charset=utf-8")
      ex.sendResponseHeaders(200, body.size.toLong())
      ex.responseBody.use { it.write(body) }
    }

    server.createContext("/api/v1/telemetry") { ex ->
      if (ex.requestMethod != "GET") methodFailures.incrementAndGet()
      if (ex.requestHeaders.getFirst("Authorization") != expectedAuth) authHeaderFailures.incrementAndGet()
      val count = telemetryCalls.incrementAndGet()
      val inm = ex.requestHeaders.getFirst("If-None-Match")
      receivedInmHeaders.add(inm)
      if (inm == etag) {
        ex.responseHeaders.set("ETag", etag)
        ex.sendResponseHeaders(304, -1)
        ex.close()
        return@createContext
      }
      val payload = JSONObject()
        .put("ok", true)
        .put("hostName", "WORKSTATION-PC")
        .put("themeMode", "dark")
        .put("activeConversationId", "conv-123")
        .put("tokens", JSONObject().put("totalTokens", 12345L))
        .put("model", JSONObject().put("isRunning", count == 1))
        .toString()
        .toByteArray(StandardCharsets.UTF_8)
      ex.responseHeaders.set("Content-Type", "application/json; charset=utf-8")
      ex.responseHeaders.set("ETag", etag)
      ex.sendResponseHeaders(200, payload.size.toLong())
      ex.responseBody.use { it.write(payload) }
    }

    server.start()
    try {
      val client = CompanionBridgeClient()
      val baseUrl = "http://127.0.0.1:$port"

      // 1. Health parses v1.0.0 self-heal fields
      val health = client.checkHealth(baseUrl, "tok-secret")
      assertTrue(health.ok)
      assertEquals("1.0.0", health.version)
      assertTrue(health.antigravityRunning)
      assertEquals("feedface12345678", health.channelIdHash)
      assertEquals(listOf("http://192.168.1.50:$port"), health.lanEndpoints)

      // 2. First telemetry fetch caches ETag; second gets 304 and serves cached snapshot (isRunning stays true)
      val first = client.fetchTelemetry(baseUrl, "tok-secret", TokenScope.SESSION, true).getOrThrow()
      assertEquals(12345L, first.tokens.totalTokens)
      assertTrue(first.model.isRunning)

      val second = client.fetchTelemetry(baseUrl, "tok-secret", TokenScope.SESSION, true).getOrThrow()
      assertEquals(12345L, second.tokens.totalTokens)
      assertTrue("304 cache hit must preserve first snapshot's model.isRunning=true", second.model.isRunning)
      assertEquals(2, telemetryCalls.get())
      assertEquals(listOf(null, etag), receivedInmHeaders.toList())

      // 3. Reload self-heal clears ETag cache & confirms endpoint
      val resolved = client.reloadAndResolveBestEndpoint(
        savedBaseUrl = baseUrl,
        token = "tok-secret",
        expectedChannelIdHash = "feedface12345678",
        legacyLanMode = true,
        port = port,
      )
      assertNotNull(resolved)
      assertFalse(resolved!!.switched)
      assertEquals("feedface12345678", resolved.channelIdHash)

      val thirdAfterReload = client.fetchTelemetry(baseUrl, "tok-secret", TokenScope.SESSION, true).getOrThrow()
      assertEquals(3, telemetryCalls.get())
      assertNull("ETag cache must be cleared after reload", receivedInmHeaders[2])
      assertFalse("Fresh 200 after cache clear has count==3 so isRunning=false", thirdAfterReload.model.isRunning)

      // 4. Legacy mode OFF blocks LAN non-loopback HTTP before making network calls
      val callsBeforeBlocked = telemetryCalls.get()
      val blocked = client.fetchTelemetry(
        baseUrl = "http://192.168.1.50:18765",
        token = "tok-secret",
        scope = TokenScope.SESSION,
        includeSubagents = true,
        legacyLanMode = false,
      )
      assertTrue(blocked.isFailure)
      val blockedErr = blocked.exceptionOrNull()
      assertTrue(blockedErr is IllegalStateException)
      assertTrue(blockedErr!!.message.orEmpty().contains("Legacy LAN", ignoreCase = true))
      assertEquals(callsBeforeBlocked, telemetryCalls.get())

      // 5. Mismatched expectedChannelIdHash MUST be rejected (C1)
      val mismatched = client.reloadAndResolveBestEndpoint(
        savedBaseUrl = baseUrl,
        token = "tok-secret",
        expectedChannelIdHash = "0000000000000000",
        legacyLanMode = true,
        port = port,
      )
      assertNull(mismatched)

      assertEquals("All requests must use expected HTTP method", 0, methodFailures.get())
      assertEquals("All requests must send exact Bearer token", 0, authHeaderFailures.get())

      // 6. Malicious URL normalization bypasses (P1)
      assertFalse(BridgeUrlNormalizer.isLoopbackHost("127.evil.com"))
      assertFalse(BridgeUrlNormalizer.isLocalOrPrivateHost("127.evil.com"))
      assertFalse(BridgeUrlNormalizer.isLocalOrPrivateHost("0x7f000001"))
      assertFalse(BridgeUrlNormalizer.isLocalOrPrivateHost("2130706433"))
      assertTrue(BridgeUrlNormalizer.isLoopbackHost("[::1]"))
      assertTrue(BridgeUrlNormalizer.isLocalOrPrivateHost("[fe80::1]"))
      assertEquals("", BridgeUrlNormalizer.extractHost("https://user:pass@127.0.0.1:18765/api"))
      assertNotNull(BridgeUrlNormalizer.validateAllowedForMode("https://user:pass@example.com", legacyLanMode = false))

      // 7. AccountRepository never overwrites corrupt accounts.json on read failure (C2)
      val tmpRepoDir = kotlin.io.path.createTempDirectory("antilink_corrupt_acc_test").toFile()
      try {
        val accFile = File(tmpRepoDir, "accounts.json")
        val corruptText = "{not-valid-json-keep-me"
        accFile.writeText(corruptText, StandardCharsets.UTF_8)
        val repo = AccountRepository(tmpRepoDir, NoOpTokenCipher)
        val fallback = repo.loadOrSeed()
        assertTrue(fallback.accounts.isNotEmpty())
        assertEquals(corruptText, accFile.readText(StandardCharsets.UTF_8))
        val bakFiles = tmpRepoDir.listFiles { _, name -> name.startsWith("accounts.json.corrupt.") && name.endsWith(".bak") }
        assertTrue(!bakFiles.isNullOrEmpty())
      } finally {
        tmpRepoDir.deleteRecursively()
      }
    } finally {
      server.stop(0)
    }
  }

  @Test
  fun relayFailoverForceRefreshPcOfflineAndRemoteWakeWork() = runBlocking {
    val sawForceRefresh = AtomicInteger(0)
    val wakePollCount = AtomicInteger(0)
    val mockPcOnline = AtomicBoolean(true)
    val authFailures = AtomicInteger(0)
    val methodFailures = AtomicInteger(0)
    val expectedRelayAuth = "Bearer tok-relay-secret"

    val closedLoopbackPort = ServerSocket(0, 0, InetAddress.getByName("127.0.0.1")).use { it.localPort }
    val relayServer = HttpServer.create(InetSocketAddress("127.0.0.1", 0), 0)
    val relayPort = relayServer.address.port
    val relayUrl = "http://127.0.0.1:$relayPort/c/0123456789abcdef"

    relayServer.createContext("/c/0123456789abcdef/api/v1/health") { ex ->
      if (ex.requestMethod != "GET") methodFailures.incrementAndGet()
      if (ex.requestHeaders.getFirst("Authorization") != expectedRelayAuth) authFailures.incrementAndGet()
      val queryParams = ex.requestURI.rawQuery?.split('&').orEmpty()
      if (queryParams.contains("forceRefresh=1")) {
        sawForceRefresh.incrementAndGet()
      }
      val online = mockPcOnline.get()
      val body = JSONObject()
        .put("ok", true)
        .put("viaRelay", true)
        .put("pcOnline", online)
        .put("hostName", "DESKTOP-HOME")
        .put("version", "2.0.0")
        .put("antigravityRunning", false)
        .put("allowRemoteWake", true)
        .put("lanEndpoints", JSONArray())
        .put("channelIdHash", "aabbccdd11223344")
        .put("lastSyncedAtEpochSec", 1790000123L)
        .toString()
        .toByteArray(StandardCharsets.UTF_8)
      ex.responseHeaders.set("Content-Type", "application/json; charset=utf-8")
      ex.sendResponseHeaders(200, body.size.toLong())
      ex.responseBody.use { it.write(body) }
    }

    relayServer.createContext("/c/0123456789abcdef/api/v1/telemetry") { ex ->
      if (ex.requestMethod != "GET") methodFailures.incrementAndGet()
      if (ex.requestHeaders.getFirst("Authorization") != expectedRelayAuth) authFailures.incrementAndGet()
      val online = mockPcOnline.get()
      val body = JSONObject()
        .put("ok", true)
        .put("viaRelay", true)
        .put("pcOnline", online)
        .put("hasSnapshot", online)
        .put("antigravityRunning", false)
        .put("allowRemoteWake", true)
        .put("lastSyncedAtEpochSec", 1790000123L)
        .put("tokens", JSONObject().put("totalTokens", 900L))
        .toString()
        .toByteArray(StandardCharsets.UTF_8)
      ex.responseHeaders.set("Content-Type", "application/json; charset=utf-8")
      ex.sendResponseHeaders(200, body.size.toLong())
      ex.responseBody.use { it.write(body) }
    }

    relayServer.createContext("/c/0123456789abcdef/api/v1/wake-app") { ex ->
      if (ex.requestMethod != "POST") methodFailures.incrementAndGet()
      if (ex.requestHeaders.getFirst("Authorization") != expectedRelayAuth) authFailures.incrementAndGet()
      val body = JSONObject()
        .put("ok", true)
        .put("cmdId", "cmd-wake-1")
        .put("status", "pending")
        .toString()
        .toByteArray(StandardCharsets.UTF_8)
      ex.responseHeaders.set("Content-Type", "application/json; charset=utf-8")
      ex.sendResponseHeaders(202, body.size.toLong())
      ex.responseBody.use { it.write(body) }
    }

    relayServer.createContext("/c/0123456789abcdef/api/v1/wake-app/cmd-wake-1") { ex ->
      if (ex.requestMethod != "GET") methodFailures.incrementAndGet()
      if (ex.requestHeaders.getFirst("Authorization") != expectedRelayAuth) authFailures.incrementAndGet()
      val pollN = wakePollCount.incrementAndGet()
      val st = if (pollN >= 2) "launched" else "pending"
      val body = JSONObject()
        .put("ok", true)
        .put("cmdId", "cmd-wake-1")
        .put("status", st)
        .put("message", "Launched Antigravity.exe")
        .toString()
        .toByteArray(StandardCharsets.UTF_8)
      ex.responseHeaders.set("Content-Type", "application/json; charset=utf-8")
      ex.sendResponseHeaders(200, body.size.toLong())
      ex.responseBody.use { it.write(body) }
    }

    relayServer.start()
    try {
      val client = CompanionBridgeClient()
      // Unreachable closed local port + reachable loopback test relay
      val resolved = client.reloadAndResolveBestEndpoint(
        savedBaseUrl = "http://127.0.0.1:$closedLoopbackPort",
        token = "tok-relay-secret",
        legacyLanMode = false,
        port = closedLoopbackPort,
        savedRelayUrl = relayUrl,
      )
      assertNotNull(resolved)
      assertEquals(BridgeTransportKind.RELAY, resolved!!.transport)
      assertEquals(relayUrl, resolved.baseUrl)
      assertTrue(sawForceRefresh.get() >= 1)
      assertTrue(resolved.allowRemoteWake)

      // PC Offline returns 200 OK with pcOnline=false (never 401 failure)
      mockPcOnline.set(false)
      val offlineSnap = client.fetchTelemetry(
        baseUrl = relayUrl,
        token = "tok-relay-secret",
        scope = TokenScope.SESSION,
        includeSubagents = true,
        legacyLanMode = false,
      ).getOrThrow()
      assertTrue(offlineSnap.viaRelay)
      assertFalse(offlineSnap.pcOnline)
      assertFalse(offlineSnap.isLiveFromPc)

      // Async 202 wake-app poll retries from pending -> launched
      val wakeRes = client.wakeAntigravity(
        activeBaseUrl = relayUrl,
        relayUrl = relayUrl,
        token = "tok-relay-secret",
        legacyLanMode = false,
      )
      assertTrue(wakeRes.ok)
      assertEquals("launched", wakeRes.status)
      assertEquals("cmd-wake-1", wakeRes.cmdId)
      assertTrue("Expected pending -> launched polling retries", wakePollCount.get() >= 2)
      assertEquals(0, methodFailures.get())
      assertEquals(0, authFailures.get())
    } finally {
      relayServer.stop(0)
    }
  }

  @Test
  fun legacyBridgePrefsRepositoryPersistsIndependentlyOfAccounts() {
    val tmpDir = Files.createTempDirectory("ag_legacy_global_test").toFile()
    try {
      val accRepo = AccountRepository(tmpDir, NoOpTokenCipher)
      accRepo.loadOrSeed()
      accRepo.upsertAccount(
        RemoteAccount(id = "acc_second", profileKey = "ag_profile_second", displayName = "Second"),
        makeActive = false,
      )
      val legacyRepo = LegacyBridgePrefsRepository(tmpDir, NoOpTokenCipher)
      assertFalse(legacyRepo.existsOnDisk())
      assertFalse(legacyRepo.load().legacyModeEnabled)

      val saved = legacyRepo.save(
        LegacyBridgePrefs(
          legacyModeEnabled = true,
          legacyEnabled = true,
          legacyLanBaseUrl = "10.74.1.5:18765",
          legacyToken = "legacy-secret-tok",
          legacyChannelIdHash = "0123456789abcdef",
          legacyLanUrls = listOf("http://10.74.1.5:18765", "http://192.168.1.50:18765"),
        ),
      )
      assertEquals("http://10.74.1.5:18765", saved.legacyLanBaseUrl)

      // Switching accounts in AccountRepository must NOT mutate global LegacyBridgePrefsRepository
      accRepo.selectAccount("acc_second")
      accRepo.selectAccount("acc_primary")

      val reloaded = LegacyBridgePrefsRepository(tmpDir, NoOpTokenCipher).load()
      assertTrue(reloaded.legacyModeEnabled)
      assertTrue(reloaded.legacyEnabled)
      assertEquals("http://10.74.1.5:18765", reloaded.legacyLanBaseUrl)
      assertEquals("legacy-secret-tok", reloaded.legacyToken)
      assertEquals("0123456789abcdef", reloaded.legacyChannelIdHash)
      assertEquals(listOf("http://10.74.1.5:18765", "http://192.168.1.50:18765"), reloaded.legacyLanUrls)

      // Manual edit in Legacy Pairing Management (remove cached LAN URL & clear channel pin)
      val edited = legacyRepo.save(
        reloaded.copy(
          legacyLanBaseUrl = "192.168.1.50:18765",
          legacyChannelIdHash = "",
          legacyLanUrls = listOf("http://192.168.1.50:18765"),
        ),
      )
      assertEquals("http://192.168.1.50:18765", edited.legacyLanBaseUrl)
      assertEquals("", edited.legacyChannelIdHash)
      assertEquals(listOf("http://192.168.1.50:18765"), edited.legacyLanUrls)
      assertEquals("acc_primary", accRepo.loadOrSeed().selectedAccountId)

      // Clearing legacy pairing empties endpoints & token while preserving global legacy mode toggle
      val cleared = legacyRepo.save(
        LegacyBridgePrefs(
          legacyModeEnabled = true,
          legacyEnabled = true,
        ),
      )
      assertFalse(cleared.hasAnyEndpoint())
      assertEquals("", cleared.legacyToken)
      assertEquals("", cleared.legacyChannelIdHash)
      assertTrue(LegacyBridgePrefsRepository(tmpDir, NoOpTokenCipher).load().legacyModeEnabled)
    } finally {
      tmpDir.deleteRecursively()
    }
  }

  @Test
  fun pairingUriParserParsesIntegratedAndRelayUris() {
    val integrated = PairingUriParser.parse(
      "agbridge://10.74.1.2:18765?token=tok_abc_123456&relay=https%3A%2F%2Fantigravity-bridge-relay.demo.workers.dev%2Fc%2F0011223344556677",
    )
    assertNotNull(integrated)
    assertEquals("http://10.74.1.2:18765", integrated!!.bridgeBaseUrl)
    assertEquals("tok_abc_123456", integrated.bridgeToken)
    assertEquals("https://antigravity-bridge-relay.demo.workers.dev/c/0011223344556677", integrated.bridgeRelayUrl)

    val directRelay = PairingUriParser.parse(
      "https://antigravity-bridge-relay.demo.workers.dev/c/0011223344556677?token=tok_abc_123456",
    )
    assertNotNull(directRelay)
    assertEquals("https://antigravity-bridge-relay.demo.workers.dev/c/0011223344556677", directRelay!!.bridgeRelayUrl)
    assertEquals("tok_abc_123456", directRelay.bridgeToken)

    // Negative & adversarial pairing inputs
    assertNull(PairingUriParser.parse(""))
    assertNull(PairingUriParser.parse("javascript:alert(1)"))
    assertNull(PairingUriParser.parse("file:///etc/passwd?token=abc"))
    assertNull(PairingUriParser.parse("data:text/plain,abc"))
    assertNull(PairingUriParser.parse("http://[invalid-ipv6?token=abc"))
    assertNull(PairingUriParser.parse("{bad-json"))
    assertNull(PairingUriParser.parse("agbridge://127.0.0.1@evil.com:18765?token=abc"))
    assertNull(PairingUriParser.parse("https://user:pass@relay.example.com/c/123?token=abc"))

    val missingToken = PairingUriParser.parse("agbridge://192.168.1.10:18765")
    assertNotNull(missingToken)
    assertEquals("", missingToken!!.bridgeToken)

    val plaintextRelay = PairingUriParser.parse(
      "agbridge://192.168.1.10:18765?token=tok_123&relay=http%3A%2F%2F192.168.1.10%3A8080%2Fc%2F1",
    )
    assertNotNull(plaintextRelay)
    assertEquals("Stripped non-HTTPS relay URL", "", plaintextRelay!!.bridgeRelayUrl)
  }

  @Test
  fun bridgeValidationAndAuthErrorsFollowEnglishFallbackWithoutHardcodedChinese() = runBlocking {
    val cjkRegex = Regex("""[\u4e00-\u9fff]""")
    val legacyBlockedMsg = BridgeUrlNormalizer.validateAllowedForMode("http://192.168.1.55:18765", legacyLanMode = false)
    assertNotNull(legacyBlockedMsg)
    assertFalse(cjkRegex.containsMatchIn(legacyBlockedMsg!!))

    val server = HttpServer.create(InetSocketAddress("127.0.0.1", 0), 0)
    val port = server.address.port
    server.createContext("/api/v1/health") { ex ->
      val body = """{"ok":false,"error":"unauthorized"}""".toByteArray(StandardCharsets.UTF_8)
      ex.sendResponseHeaders(401, body.size.toLong())
      ex.responseBody.use { it.write(body) }
    }
    server.start()
    try {
      val client = CompanionBridgeClient()
      val res = client.checkHealth("http://127.0.0.1:$port", "bad-tok", legacyLanMode = true)
      assertFalse(res.ok)
      val errMsg = res.errorMessage.orEmpty()
      assertTrue("Expected HTTP 401 in $errMsg", errMsg.contains("HTTP 401"))
      assertFalse("Expected non-Chinese English fallback in $errMsg", cjkRegex.containsMatchIn(errMsg))
    } finally {
      server.stop(0)
    }
  }

  @Test
  fun clientHandlesHttpErrorCodesMalformedJsonAllowRemoteWakeFalseAndConcurrency() = runBlocking {
    val mode = AtomicInteger(403)
    val server = HttpServer.create(InetSocketAddress("127.0.0.1", 0), 0)
    val port = server.address.port
    val baseUrl = "http://127.0.0.1:$port"

    server.createContext("/api/v1/wake-app") { ex ->
      val code = mode.get()
      val body = """{"ok":false,"error":"status_$code"}""".toByteArray(StandardCharsets.UTF_8)
      ex.sendResponseHeaders(code, body.size.toLong())
      ex.responseBody.use { it.write(body) }
    }
    server.createContext("/api/v1/health") { ex ->
      val body = when (mode.get()) {
        999 -> "{malformed-json".toByteArray(StandardCharsets.UTF_8)
        500 -> """{"ok":false,"error":"internal_error"}""".toByteArray(StandardCharsets.UTF_8)
        else -> """{"ok":true,"hostName":"PC","allowRemoteWake":false,"channelIdHash":"ch1"}""".toByteArray(StandardCharsets.UTF_8)
      }
      val status = if (mode.get() == 500) 500 else 200
      ex.sendResponseHeaders(status, body.size.toLong())
      ex.responseBody.use { it.write(body) }
    }
    server.createContext("/api/v1/telemetry") { ex ->
      val body = when (mode.get()) {
        999 -> "{malformed-json".toByteArray(StandardCharsets.UTF_8)
        500 -> """{"ok":false,"error":"boom"}""".toByteArray(StandardCharsets.UTF_8)
        else -> """{"ok":true,"hostName":"PC","allowRemoteWake":false,"tokens":{"totalTokens":42}}""".toByteArray(StandardCharsets.UTF_8)
      }
      val status = if (mode.get() == 500) 500 else 200
      ex.sendResponseHeaders(status, body.size.toLong())
      ex.responseBody.use { it.write(body) }
    }

    server.start()
    try {
      val client = CompanionBridgeClient()

      mode.set(403)
      val r403 = client.wakeAntigravity(baseUrl, "", "tok", legacyLanMode = true)
      assertFalse(r403.ok)
      assertEquals("rejected", r403.status)

      mode.set(429)
      val r429 = client.wakeAntigravity(baseUrl, "", "tok", legacyLanMode = true)
      assertFalse(r429.ok)
      assertEquals("cooldown", r429.status)

      mode.set(500)
      val r500 = client.wakeAntigravity(baseUrl, "", "tok", legacyLanMode = true)
      assertFalse(r500.ok)
      assertEquals("failed", r500.status)

      val h500 = client.checkHealth(baseUrl, "tok", legacyLanMode = true)
      assertFalse(h500.ok)
      val t500 = client.fetchTelemetry(baseUrl, "tok", TokenScope.SESSION, true, legacyLanMode = true)
      assertTrue(t500.isFailure)

      mode.set(999)
      val hBadJson = client.checkHealth(baseUrl, "tok", legacyLanMode = true)
      assertFalse(hBadJson.ok)
      val tBadJson = client.fetchTelemetry(baseUrl, "tok", TokenScope.SESSION, true, legacyLanMode = true)
      assertTrue(tBadJson.isFailure)

      mode.set(200)
      val hNoWake = client.checkHealth(baseUrl, "tok", legacyLanMode = true)
      assertTrue(hNoWake.ok)
      assertFalse(hNoWake.allowRemoteWake)

      val concurrent = (1..8).map {
        async {
          client.fetchTelemetry(baseUrl, "tok", TokenScope.SESSION, true, legacyLanMode = true, bypassEtagCache = true)
        }
      }.awaitAll()
      assertTrue(concurrent.all { it.isSuccess && it.getOrThrow().tokens.totalTokens == 42L })
    } finally {
      server.stop(0)
    }
  }

  @Test
  fun repositoriesRecoverFromCorruptJsonCipherFailureAndConcurrentAccess() {
    val failingDecryptCipher = object : TokenCipher {
      override fun encrypt(plaintext: String): String = "enc:$plaintext"
      override fun decrypt(stored: String): String {
        throw TokenCipherException("Keystore unavailable")
      }
    }

    // 1. AccountRepository preserves encrypted token on decrypt failure and handles concurrent reads/writes
    val accDir = Files.createTempDirectory("ag_acc_sec_test").toFile()
    try {
      val accFile = File(accDir, "accounts.json")
      val seedRepo = AccountRepository(accDir, NoOpTokenCipher)
      val seeded = seedRepo.loadOrSeed()
      seedRepo.upsertAccount(seeded.accounts.first().copy(bridgeToken = "secret-123"), makeActive = true)
      // Simulate encrypted value on disk with a cipher that fails decryption
      val rawObj = JSONObject(accFile.readText(StandardCharsets.UTF_8))
      rawObj.getJSONArray("accounts").getJSONObject(0).put("bridgeTokenEnc", "enc:preserved-ciphertext")
      accFile.writeText(rawObj.toString(2), StandardCharsets.UTF_8)

      val failingRepo = AccountRepository(accDir, failingDecryptCipher)
      val loaded = failingRepo.loadOrSeed()
      assertEquals("", loaded.accounts.first().bridgeToken)
      // Unrelated mutation must NOT wipe preserved ciphertext
      failingRepo.selectAccount("acc_primary")
      val afterSelect = JSONObject(accFile.readText(StandardCharsets.UTF_8))
      assertEquals("enc:preserved-ciphertext", afterSelect.getJSONArray("accounts").getJSONObject(0).getString("bridgeTokenEnc"))

      val pool = Executors.newFixedThreadPool(4)
      try {
        val concRepo = AccountRepository(accDir, NoOpTokenCipher)
        val futures = pool.invokeAll(
          (1..8).map { i ->
            Callable {
              concRepo.upsertAccount(
                RemoteAccount(id = "acc_$i", profileKey = "p_$i", displayName = "A$i", bridgeToken = "tok_$i"),
                makeActive = false,
              )
              concRepo.loadOrSeed()
            }
          },
          10,
          TimeUnit.SECONDS,
        )
        futures.forEach { it.get() }
      } finally {
        pool.shutdownNow()
      }
      assertTrue(AccountRepository(accDir, NoOpTokenCipher).loadOrSeed().accounts.size >= 9)
    } finally {
      accDir.deleteRecursively()
    }

    // 2. LegacyBridgePrefsRepository recovers from corrupt JSON, preserves token on cipher failure, and supports concurrency
    val legDir = Files.createTempDirectory("ag_leg_sec_test").toFile()
    try {
      val legFile = File(legDir, "legacy_bridge_prefs.json")
      val corrupt = "{corrupt-legacy"
      legFile.writeText(corrupt, StandardCharsets.UTF_8)
      val repo = LegacyBridgePrefsRepository(legDir, NoOpTokenCipher)
      val fallback = repo.load()
      assertFalse(fallback.legacyModeEnabled)
      assertEquals(corrupt, legFile.readText(StandardCharsets.UTF_8))
      val baks = legDir.listFiles { _, n -> n.startsWith("legacy_bridge_prefs.json.corrupt.") && n.endsWith(".bak") }
      assertTrue(!baks.isNullOrEmpty())

      // Cipher failure preserves legacyTokenEnc
      legFile.writeText("""{"legacyModeEnabled":true,"legacyTokenEnc":"enc:legacy-keep"}""", StandardCharsets.UTF_8)
      val failRepo = LegacyBridgePrefsRepository(legDir, failingDecryptCipher)
      val loadedFail = failRepo.load()
      assertTrue(loadedFail.legacyModeEnabled)
      assertEquals("", loadedFail.legacyToken)
      failRepo.save(loadedFail.copy(legacyEnabled = false))
      assertEquals("enc:legacy-keep", JSONObject(legFile.readText(StandardCharsets.UTF_8)).getString("legacyTokenEnc"))

      val pool = Executors.newFixedThreadPool(4)
      try {
        val okRepo = LegacyBridgePrefsRepository(legDir, NoOpTokenCipher)
        val futures = pool.invokeAll(
          (1..8).map { i ->
            Callable {
              okRepo.save(LegacyBridgePrefs(legacyModeEnabled = i % 2 == 0, legacyLanBaseUrl = "192.168.1.$i:18765"))
              okRepo.load()
            }
          },
          10,
          TimeUnit.SECONDS,
        )
        futures.forEach { it.get() }
      } finally {
        pool.shutdownNow()
      }
      assertTrue(LegacyBridgePrefsRepository(legDir, NoOpTokenCipher).load().legacyLanBaseUrl.startsWith("http://192.168.1."))
    } finally {
      legDir.deleteRecursively()
    }
  }
}
