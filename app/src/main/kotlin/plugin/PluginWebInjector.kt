package io.github.evan1230.antilink.plugin

import android.webkit.JavascriptInterface
import io.github.evan1230.antilink.data.AgentPermissionPreset
import io.github.evan1230.antilink.data.InstalledPlugin
import io.github.evan1230.antilink.data.PermissionControlPrefs
import io.github.evan1230.antilink.data.PluginCategory
import io.github.evan1230.antilink.data.PluginLogLevel
import io.github.evan1230.antilink.data.PluginOverlayType
import io.github.evan1230.antilink.data.PluginPermission
import io.github.evan1230.antilink.data.RemoteSurfaceKind
import io.github.evan1230.antilink.data.TelemetrySnapshot
import io.github.evan1230.antilink.data.UrlPatternMatcher
import org.json.JSONObject
import java.net.URI
import java.util.Locale

object PluginWebInjector {
  private val EXCLUDED_AUTH_HOSTS = setOf(
    "accounts.google.com",
    "myaccount.google.com",
    "accounts.youtube.com",
    "gds.google.com",
  )

  private val EXCLUDED_AUTH_HOST_REGEX_JS: String = EXCLUDED_AUTH_HOSTS
    .joinToString("|") { host -> "(?:[a-z0-9-]+\\.)*" + host.replace(".", "\\.") }
    .let { body -> "/^(?:$body)\\.?$/" }

  private val SAFE_CSS_VAR_NAME_RE = Regex("^--[a-zA-Z0-9_-]{1,64}$")
  private val UNSAFE_CSS_VAR_VALUE_RE = Regex("(?i)(?:[;{}\\\\]|/\\*|\\*/|[\\r\\n]|url\\s*\\(|@import|expression\\s*\\(|javascript:)")

  fun isExcludedAuthOrInternalUrl(url: String): Boolean {
    val clean = url.trim()
    if (clean.isEmpty()) return true
    val uri = try {
      URI(clean)
    } catch (_: Exception) {
      // Fail closed on malformed URLs
      return true
    }
    val scheme = uri.scheme?.lowercase(Locale.ROOT).orEmpty()
    if (scheme != "http" && scheme != "https") return true
    val host = uri.host?.lowercase(Locale.ROOT)?.trimEnd('.').orEmpty()
    if (host.isEmpty()) return true
    return EXCLUDED_AUTH_HOSTS.any { ex -> host == ex || host.endsWith(".$ex") }
  }

  fun isAuthHostUrl(url: String): Boolean {
    val clean = url.trim()
    if (clean.isEmpty()) return false
    val uri = try {
      URI(clean)
    } catch (_: Exception) {
      return true
    }
    val host = uri.host?.lowercase(Locale.ROOT)?.trimEnd('.').orEmpty()
    return host.isNotEmpty() && EXCLUDED_AUTH_HOSTS.any { ex -> host == ex || host.endsWith(".$ex") }
  }

  private fun isAntigravityGoogleHost(host: String): Boolean =
    host == "antigravity.google" ||
      host.endsWith(".antigravity.google") ||
      host == "antigravity.google.com" ||
      host.endsWith(".antigravity.google.com")

  fun buildAllowedOriginRules(accountUrl: String): Set<String> {
    val clean = accountUrl.trim()
    if (clean.isEmpty()) return emptySet()
    val uri = try {
      URI(clean)
    } catch (_: Exception) {
      return emptySet()
    }
    val scheme = uri.scheme?.lowercase(Locale.ROOT).orEmpty()
    if (scheme != "http" && scheme != "https") return emptySet()
    val host = uri.host?.lowercase(Locale.ROOT)?.trimEnd('.').orEmpty()
    if (host.isEmpty()) return emptySet()
    if (EXCLUDED_AUTH_HOSTS.any { ex -> host == ex || host.endsWith(".$ex") }) return emptySet()
    val portSuffix = if (uri.port > 0) ":${uri.port}" else ""
    val exactOrigin = "$scheme://$host$portSuffix"
    return if (isAntigravityGoogleHost(host)) {
      setOf(
        exactOrigin,
        "https://antigravity.google",
        "https://*.antigravity.google",
        "https://antigravity.google.com",
        "https://*.antigravity.google.com",
      )
    } else {
      setOf(exactOrigin)
    }
  }

  private fun compactJsLines(raw: String): String =
    raw.lineSequence()
      .map { it.trimStart(' ', '\t') }
      .filter { line -> line.isNotEmpty() && !line.startsWith("//") }
      .joinToString("\n")

  fun resolveQuotaProbeUrl(currentUrl: String, fallbackRemoteUrl: String): String {
    val candidate = currentUrl.trim().takeIf { it.isNotEmpty() && !isExcludedAuthOrInternalUrl(it) }
      ?: fallbackRemoteUrl.trim().takeIf { it.isNotEmpty() && !isExcludedAuthOrInternalUrl(it) }
      ?: return ""
    val uri = try {
      URI(candidate)
    } catch (_: Exception) {
      return ""
    }
    val scheme = uri.scheme?.lowercase(Locale.ROOT).orEmpty()
    val host = uri.host?.lowercase(Locale.ROOT)?.trimEnd('.').orEmpty()
    if ((scheme != "http" && scheme != "https") || host.isEmpty()) return ""
    return if (isAntigravityGoogleHost(host)) {
      val portSuffix = if (uri.port > 0) ":${uri.port}" else ""
      "https://$host$portSuffix/"
    } else {
      candidate
    }
  }

  private fun buildAllowedTopOriginCheckJs(allowedOriginRules: Set<String>): String {
    val exactOrigins = linkedSetOf<String>()
    val wildcardRegexes = mutableListOf<String>()
    for (rawRule in allowedOriginRules) {
      val clean = rawRule.trim().lowercase(Locale.ROOT)
      if (clean.isEmpty() || clean == "*") continue
      val schemeEnd = clean.indexOf("://")
      if (schemeEnd <= 0) continue
      val scheme = clean.substring(0, schemeEnd)
      if (scheme != "http" && scheme != "https") continue
      val rest = clean.substring(schemeEnd + 3).substringBefore('/').substringBefore('?').substringBefore('#')
      if (rest.startsWith("*.")) {
        val baseHostAndPort = rest.removePrefix("*.")
        val baseHost = baseHostAndPort.substringBefore(':').trimEnd('.')
        val portPart = if (baseHostAndPort.contains(':')) ":${baseHostAndPort.substringAfter(':')}" else ""
        if (baseHost.isNotEmpty() && Regex("^[a-z0-9.-]+$").matches(baseHost)) {
          val escapedHost = baseHost.replace(".", "\\.")
          val portPattern = if (portPart.isNotEmpty() && Regex("^:\\d+$").matches(portPart)) portPart else "(?::\\d+)?"
          wildcardRegexes += "/^$scheme:\\/\\/(?:[a-z0-9-]+\\.)*$escapedHost$portPattern$/i"
        }
      } else {
        val uri = try {
          URI(clean)
        } catch (_: Exception) {
          null
        }
        val host = uri?.host?.lowercase(Locale.ROOT)?.trimEnd('.').orEmpty()
        if (host.isNotEmpty()) {
          val portSuffix = if (uri != null && uri.port > 0) ":${uri.port}" else ""
          exactOrigins += "$scheme://$host$portSuffix"
        }
      }
    }
    val hasExplicitRules = exactOrigins.isNotEmpty() || wildcardRegexes.isNotEmpty()
    val exactArrayJs = exactOrigins.joinToString(",") { JSONObject.quote(it) }
    val wildcardChecksJs = if (wildcardRegexes.isNotEmpty()) {
      wildcardRegexes.joinToString(" || ") { "$it.test(o)" }
    } else {
      "false"
    }
    val matchExprJs = if (hasExplicitRules) {
      "(__agExactOrigins.indexOf(o) >= 0 || $wildcardChecksJs)"
    } else {
      "(/^https:\\/\\/(?:[a-z0-9-]+\\.)*antigravity\\.google(?:\\.com)?(?::\\d+)?$/i.test(o) || /^http:\\/\\/(?:localhost|127\\.0\\.0\\.1|10\\.0\\.2\\.2|10\\.\\d{1,3}\\.\\d{1,3}\\.\\d{1,3}|192\\.168\\.\\d{1,3}\\.\\d{1,3}|172\\.(?:1[6-9]|2\\d|3[01])\\.\\d{1,3}\\.\\d{1,3})(?::\\d+)?$/i.test(o))"
    }
    return """
      var __agExactOrigins = [$exactArrayJs];
      function isAllowedTopOrigin(originStr) {
        try {
          var o = String(originStr || '').trim().toLowerCase().replace(/\/+$/, '');
          if (!o || o === 'null') return false;
          var u = new URL(o);
          var h = String(u.hostname || '').toLowerCase().replace(/\.+$/, '');
          if (!h || $EXCLUDED_AUTH_HOST_REGEX_JS.test(h)) return false;
          return $matchExprJs;
        } catch (_) {
          return false;
        }
      }
      function isAllowedFrameContext() {
        try {
          var curHost = String((typeof location !== 'undefined' && location.hostname) ? location.hostname : '').toLowerCase().replace(/\.+$/, '');
          if (!curHost || $EXCLUDED_AUTH_HOST_REGEX_JS.test(curHost)) return false;
          var curProto = String((typeof location !== 'undefined' && location.protocol) ? location.protocol : '').toLowerCase();
          if (curProto !== 'https:' && curProto !== 'http:') return false;
          if (window === window.top) {
            return isAllowedTopOrigin(window.location && window.location.origin);
          }
          var topOrigin = '';
          try {
            var ao = location.ancestorOrigins;
            if (ao && ao.length > 0) {
              topOrigin = String(ao[ao.length - 1] || '');
            }
          } catch (_) {}
          if (!topOrigin) {
            try {
              var ref = String((typeof document !== 'undefined' && document.referrer) || '');
              if (ref) topOrigin = new URL(ref).origin;
            } catch (_) {}
          }
          if (!isAllowedTopOrigin(topOrigin)) return false;
          return (curProto === 'https:') || (curProto === 'http:' && topOrigin.toLowerCase().indexOf('http://') === 0);
        } catch (_) {
          return false;
        }
      }
    """.trimIndent()
  }

  /**
   * Trusted-Types-safe runtime script registered via `addDocumentStartJavaScript`
   * so both top-level Antigravity pages and cross-origin/dynamic subframes (e.g., Remote control
   * instances) share `window.__agCreateUpstreamTranslator` without `eval` or `new Function`.
   */
  fun buildDocumentStartTranslatorRuntime(
    translatorEngineJs: String,
    hostToken: String = "",
    allowedOriginRules: Set<String> = emptySet(),
  ): String {
    if (translatorEngineJs.isBlank()) return ""
    val qHostTok = JSONObject.quote(hostToken)
    return """
      (function() {
        var __agHostTok = $qHostTok;
        try {
          var host = String((typeof location !== 'undefined' && location.hostname) ? location.hostname : '').toLowerCase();
          if ($EXCLUDED_AUTH_HOST_REGEX_JS.test(host)) return;
          ${buildAllowedTopOriginCheckJs(allowedOriginRules)}
          if (!isAllowedFrameContext()) return;
          if (typeof window.__agCreateUpstreamTranslator === 'function') return;
          $translatorEngineJs
        } catch (rtErr) {
          try {
            if (window.AntigravityHost && window.AntigravityHost.log) {
              window.AntigravityHost.log('builtin.web-translator', 'ERROR', 'DocStart runtime failed: ' + String(rtErr), __agHostTok);
            }
          } catch (_) {}
        }
      })();
    """.trimIndent()
  }

  /**
   * Trusted-Types-safe bootstrap intended for `WebViewCompat.addDocumentStartJavaScript`.
   * Hooks `attachShadow` in EVERY frame before page scripts run, coordinates translation across
   * top-level SPA transitions and subframes (including cross-origin `Remote control instances`),
   * and passively reads rendered `Settings -> Models` quota/reset text from DOM when visible.
   */
  fun buildDocumentStartBootstrap(
    hostToken: String = "",
    allowedOriginRules: Set<String> = emptySet(),
  ): String = compactJsLines("""
    (function() {
      var __agHostTok = ${JSONObject.quote(hostToken)};
      try {
        function isExcludedAuthHost() {
          try {
            var h = String((typeof location !== 'undefined' && location.hostname) ? location.hostname : '').toLowerCase().replace(/\.+$/, '');
            if (!h) return true;
            return $EXCLUDED_AUTH_HOST_REGEX_JS.test(h);
          } catch (_) {
            return true;
          }
        }
        window.__agIsExcludedAuthHost = isExcludedAuthHost;
        if (isExcludedAuthHost()) return;
        ${buildAllowedTopOriginCheckJs(allowedOriginRules)}
        window.__agIsAllowedTopOrigin = isAllowedTopOrigin;
        if (!isAllowedFrameContext()) return;

        if (
          window.__agDocStartHooked &&
          typeof window.__agSyncPermissionUi === 'function' &&
          typeof window.__agSyncPowertoolsRuntime === 'function' &&
          typeof window.__agSyncLiquidGlassRuntime === 'function'
        ) {
          return;
        }
        window.__agEarlyShadowRoots = window.__agEarlyShadowRoots || [];

        function pruneShadowRoots() {
          try {
            var arr = window.__agEarlyShadowRoots;
            if (!Array.isArray(arr)) {
              window.__agEarlyShadowRoots = [];
              return window.__agEarlyShadowRoots;
            }
            var writeIdx = 0;
            for (var si = 0; si < arr.length; si++) {
              var s = arr[si];
              if (s && s.host && s.host.isConnected !== false) {
                arr[writeIdx++] = s;
              }
            }
            arr.length = writeIdx;
            return arr;
          } catch (_) {
            return [];
          }
        }
        window.__agPruneShadowRoots = pruneShadowRoots;

        function applyStyleNonce(styleEl) {
          try {
            if (!styleEl || !document || !document.querySelector) return;
            var nonce = '';
            var host = document.querySelector('style[nonce], script[nonce], link[nonce]');
            if (host) {
              nonce = host.nonce || (host.getAttribute ? host.getAttribute('nonce') : '') || '';
            }
            if (nonce) {
              styleEl.setAttribute('nonce', nonce);
              try { styleEl.nonce = nonce; } catch (_) {}
            }
          } catch (_) {}
        }
        window.__agApplyStyleNonce = applyStyleNonce;

        function isDarkThemePageShared() {
          try {
            var cur = document.body || document.documentElement;
            var steps = 0;
            while (cur && steps < 12) {
              var bg = String((getComputedStyle(cur).backgroundColor) || '');
              var m = bg.match(/rgba?\(\s*(\d+)\s*,\s*(\d+)\s*,\s*(\d+)(?:\s*,\s*([\d.]+))?\s*\)/i);
              if (m) {
                var alpha = (m[4] === undefined) ? 1 : parseFloat(m[4]);
                if (!isNaN(alpha) && alpha > 0.05) {
                  var lum = (0.299 * parseInt(m[1], 10) + 0.587 * parseInt(m[2], 10) + 0.114 * parseInt(m[3], 10)) / 255;
                  return lum < 0.48;
                }
              }
              cur = cur.parentElement;
              steps++;
            }
          } catch (_) {}
          return !!(window.matchMedia && window.matchMedia('(prefers-color-scheme: dark)').matches);
        }
        window.__agIsDarkPage = isDarkThemePageShared;

        function isTrustedOriginStr(originStr) {
          try {
            var o = String(originStr || '').trim();
            if (!o || o === 'null') return false;
            var curOrigin = (window.location && window.location.origin) ? String(window.location.origin) : '';
            if (curOrigin && curOrigin !== 'null' && o === curOrigin) return true;
            return isAllowedTopOrigin(o);
          } catch (_) {
            return false;
          }
        }
        window.__agIsTrustedOrigin = isTrustedOriginStr;

        function resolveTrustedFrameTargetOrigin(frameEl) {
          try {
            var curOrigin = (window.location && window.location.origin) ? String(window.location.origin) : '';
            if (!frameEl) return (curOrigin && curOrigin !== 'null') ? curOrigin : '';
            var rawSrc = '';
            try { rawSrc = frameEl.getAttribute ? (frameEl.getAttribute('src') || '') : ''; } catch (_) {}
            if (!rawSrc || rawSrc === 'about:blank') {
              return (curOrigin && curOrigin !== 'null') ? curOrigin : '';
            }
            var parsed = new URL(rawSrc, window.location.href);
            var parsedHost = String(parsed.hostname || '').toLowerCase().replace(/\.+$/, '');
            if (!parsedHost || !parsed.origin || parsed.origin === 'null') return '';
            if ($EXCLUDED_AUTH_HOST_REGEX_JS.test(parsedHost)) return '';
            if (isTrustedOriginStr(parsed.origin)) return parsed.origin;
            if (
              window === window.top &&
              isAllowedTopOrigin(curOrigin) &&
              (parsed.protocol === 'https:' || (parsed.protocol === 'http:' && curOrigin.toLowerCase().indexOf('http://') === 0))
            ) {
              return parsed.origin;
            }
            return '';
          } catch (_) {
            return '';
          }
        }
        window.__agResolveTrustedFrameOrigin = resolveTrustedFrameTargetOrigin;

        function isKnownChildFrame(win) {
          if (!win) return false;
          try {
            var ifs = document.querySelectorAll ? document.querySelectorAll('iframe') : [];
            for (var i = 0; i < ifs.length; i++) {
              if (ifs[i] && ifs[i].contentWindow === win) return true;
            }
            if (window.frames && window.frames.length) {
              for (var wi = 0; wi < window.frames.length; wi++) {
                if (window.frames[wi] === win) return true;
              }
            }
          } catch (_) {}
          return false;
        }

        if (typeof Element !== 'undefined' && Element.prototype && Element.prototype.attachShadow && !Element.prototype.__agShadowHooked) {
          Element.prototype.__agShadowHooked = true;
          var origAttachShadow = Element.prototype.attachShadow;
          Element.prototype.attachShadow = function(init) {
            var sr = origAttachShadow.call(this, init);
            try {
              if (sr) {
                var earlyList = pruneShadowRoots();
                if (earlyList.length < 250) {
                  earlyList.push(sr);
                }
                if (window.__agWebTranslator && typeof window.__agWebTranslator.onShadowRoot === 'function') {
                  window.__agWebTranslator.onShadowRoot(sr);
                }
                if (window.__agPowertoolsMobile && typeof window.__agPowertoolsMobile.onShadowRoot === 'function') {
                  window.__agPowertoolsMobile.onShadowRoot(sr);
                }
                if (window.__agLiquidGlass && typeof window.__agLiquidGlass.onShadowRoot === 'function') {
                  window.__agLiquidGlass.onShadowRoot(sr);
                }
                if (window.__agScheduleModelsScan) {
                  window.__agScheduleModelsScan();
                }
              }
            } catch (_) {}
            return sr;
          };
        }

        var isSubframe = (window !== window.top);
        var packCache = {};
        var packCacheKeys = [];
        var MAX_PACK_CACHE = 6;
        var subCtrl = {
          active: false,
          sig: '',
          instance: null,
          loggedKey: ''
        };

        var rtErrLogged = false;
        function readHostRuntimeState() {
          try {
            if (!window.AntigravityHost || typeof window.AntigravityHost.getTranslatorRuntimeStateJson !== 'function') {
              return null;
            }
            var raw = window.AntigravityHost.getTranslatorRuntimeStateJson(__agHostTok);
            return raw ? JSON.parse(raw) : null;
          } catch (rtErr) {
            try {
              if (!rtErrLogged && window.AntigravityHost && window.AntigravityHost.log) {
                rtErrLogged = true;
                window.AntigravityHost.log(
                  'host',
                  'ERROR',
                  'readHostRuntimeState failed: ' + (rtErr && rtErr.message ? rtErr.message : String(rtErr)),
                  __agHostTok
                );
              }
            } catch (_) {}
            return null;
          }
        }
        window.__agReadHostRuntimeState = readHostRuntimeState;

        // Web Notification API polyfill + passive DOM agent status/permission observer
        if (!window.__agNotifPatched) {
          window.__agNotifPatched = true;
          try {
            var needsPolyfill = (typeof window.Notification !== 'function') || (window.Notification.permission !== 'granted');
            if (needsPolyfill) {
              var AgNotification = function(title, opts) {
                var titleStr = String(title || '');
                var bodyStr = (opts && typeof opts === 'object' && opts.body) ? String(opts.body) : '';
                this.title = titleStr;
                this.body = bodyStr;
                this.tag = (opts && opts.tag) ? String(opts.tag) : '';
                try {
                  var rt = readHostRuntimeState();
                  if (rt && rt.safeMode !== true && rt.notificationsActive === true &&
                      window.AntigravityHost &&
                      typeof window.AntigravityHost.reportAgentEvent === 'function') {
                    window.AntigravityHost.reportAgentEvent(
                      'web_notification',
                      titleStr.slice(0, 140),
                      bodyStr.slice(0, 240),
                      ('wn_' + (this.tag || titleStr) + '_' + bodyStr).slice(0, 180),
                      __agHostTok
                    );
                  }
                } catch (_) {}
                var self = this;
                setTimeout(function() {
                  try { if (typeof self.onshow === 'function') self.onshow(); } catch (_) {}
                }, 0);
              };
              AgNotification.prototype.close = function() {};
              Object.defineProperty(AgNotification, 'permission', {
                get: function() {
                  var rt = readHostRuntimeState();
                  return (rt && rt.safeMode !== true && rt.notificationsActive === true) ? 'granted' : 'denied';
                },
                configurable: true
              });
              AgNotification.requestPermission = function(cb) {
                var rt = readHostRuntimeState();
                var perm = (rt && rt.safeMode !== true && rt.notificationsActive === true) ? 'granted' : 'denied';
                if (typeof cb === 'function') {
                  try { cb(perm); } catch (_) {}
                }
                return Promise.resolve(perm);
              };
              try {
                window.Notification = AgNotification;
              } catch (_) {}
            }
          } catch (_) {}
        }

        function stopSubframeTranslator() {
          subCtrl.active = false;
          subCtrl.sig = '';
          if (subCtrl.instance) {
            try { subCtrl.instance.stop(); } catch (_) {}
            subCtrl.instance = null;
          }
        }

        function syncSubframeTranslator() {
          if (!isSubframe || isExcludedAuthHost()) return;
          var rt = readHostRuntimeState();
          if (!rt || !rt.active) {
            stopSubframeTranslator();
            return;
          }
          var cfg = rt.config || {};
          var packId = String(cfg.packId || 'off').trim();
          if (!packId || packId === 'off') {
            stopSubframeTranslator();
            return;
          }
          var rev = rt.revision || 0;
          var trAttrs = String(cfg.translateAttributes).toLowerCase() !== 'false' && String(cfg.translateAttributes) !== '0';
          var obsDom = String(cfg.observeDynamicDom).toLowerCase() !== 'false' && String(cfg.observeDynamicDom) !== '0';
          var exCode = String(cfg.excludeCodeBlocks).toLowerCase() !== 'false' && String(cfg.excludeCodeBlocks) !== '0';
          var sig = [packId, rev, trAttrs, obsDom, exCode].join('|');

          if (subCtrl.active && subCtrl.sig === sig && subCtrl.instance) {
            try { subCtrl.instance.rescan(); } catch (_) {}
            return;
          }
          if (typeof window.__agCreateUpstreamTranslator !== 'function') return;

          var cacheKey = packId + '@' + String(rev);
          var pack = packCache[cacheKey];
          if (!pack) {
            try {
              if (window.AntigravityHost && typeof window.AntigravityHost.getTranslationPackJson === 'function') {
                var rawPack = window.AntigravityHost.getTranslationPackJson(rt.pluginId || 'builtin.web-translator', packId, __agHostTok);
                if (rawPack) {
                  pack = JSON.parse(rawPack);
                  if (pack && pack.entries) {
                    packCache[cacheKey] = pack;
                    packCacheKeys.push(cacheKey);
                    while (packCacheKeys.length > MAX_PACK_CACHE) {
                      var evictKey = packCacheKeys.shift();
                      if (evictKey) delete packCache[evictKey];
                    }
                  }
                }
              }
            } catch (_) {}
          }
          if (!pack || !pack.entries) return;

          if (subCtrl.instance) {
            try { subCtrl.instance.stop(); } catch (_) {}
            subCtrl.instance = null;
          }
          var lowLoc = String(pack.locale || pack.id || '').toLowerCase();
          var isZh = lowLoc.indexOf('zh') === 0;
          var useTw = !(lowLoc.indexOf('zh-cn') === 0 || lowLoc.indexOf('zh-sg') === 0 || lowLoc.indexOf('zh-hans') === 0);

          subCtrl.instance = window.__agCreateUpstreamTranslator({
            useTw: useTw,
            isZh: isZh,
            translateAttributes: trAttrs,
            observeDynamicDom: obsDom,
            excludeCodeBlocks: exCode,
            rules: pack.rules || {},
            entries: pack.entries || {}
          });
          subCtrl.active = true;
          subCtrl.sig = sig;
          window.__agWebTranslator = window.__agWebTranslator || {};
          window.__agWebTranslator.active = true;
          window.__agWebTranslator.onShadowRoot = function(sr) {
            if (subCtrl.active && subCtrl.instance && typeof subCtrl.instance.onShadowRoot === 'function') {
              try { subCtrl.instance.onShadowRoot(sr); } catch (_) {}
            }
          };
          window.__agWebTranslator.scheduleRescan = function() {
            if (subCtrl.active && subCtrl.instance && typeof subCtrl.instance.rescan === 'function') {
              try { subCtrl.instance.rescan(); } catch (_) {}
            }
          };
          subCtrl.instance.start();

          var logKey = packId + '@' + rev + '@' + String(location.href || '');
          if (subCtrl.loggedKey !== logKey && window.AntigravityHost && window.AntigravityHost.log) {
            subCtrl.loggedKey = logKey;
            window.AntigravityHost.log(
              'builtin.web-translator',
              'INFO',
              'Subframe translation active (' + (pack.name || packId) + ', replaced ' + subCtrl.instance.getReplacedCount() + ' nodes)',
              __agHostTok
            );
          }
        }

        function forwardSyncToChildren() {
          try {
            var framesList = document.querySelectorAll ? document.querySelectorAll('iframe') : [];
            var msgObj = { type: '__ag_plugin_sync__' };
            for (var i = 0; i < framesList.length; i++) {
              try {
                var fEl = framesList[i];
                var tOrigin = resolveTrustedFrameTargetOrigin(fEl);
                if (tOrigin && fEl && fEl.contentWindow) {
                  fEl.contentWindow.postMessage(msgObj, tOrigin);
                }
              } catch (_) {}
            }
          } catch (_) {}
        }

        // Powertools Mobile (#3B Typography/Layout/Safe-Collapse + #3C Cross-Frame/ShadowDOM Prompt Insert)
        ${buildPowertoolsBootstrapRuntimeJs()}
${buildPermissionBootstrapRuntimeJs()}
${buildLiquidGlassBootstrapRuntimeJs()}

        // Passive Settings -> Models DOM quota observer (never probes internal RPCs or secrets)
        var lastQuotaSig = '';
        var quotaScanTimer = null;
        ${buildSharedModelsQuotaScannerJs()}

        function reportObservedQuotaIfAny() {
          try {
            var rt = readHostRuntimeState();
            if (!rt || !rt.quotaObserverActive) return null;
            var res = scanModelsQuotaResult();
            if (!res) return null;
            if (res.payloadStr !== lastQuotaSig) {
              lastQuotaSig = res.payloadStr;
              if (window.AntigravityHost && typeof window.AntigravityHost.reportObservedQuotaJson === 'function') {
                window.AntigravityHost.reportObservedQuotaJson(res.payloadStr, __agHostTok);
              }
            }
            return res;
          } catch (_) {
            return null;
          }
        }

        function scheduleModelsScan() {
          if (quotaScanTimer) return;
          quotaScanTimer = setTimeout(function() {
            quotaScanTimer = null;
            reportObservedQuotaIfAny();
          }, 550);
        }
        window.__agScheduleModelsScan = scheduleModelsScan;

        // Passive Antigravity Agent Status Observer (Completed / Question / Non-Turbo Permission)
        var PERM_PHRASE_RE = /(?:allow\s+(?:running\s+this\s+command(?:\s+outside\s+the\s+sandbox)?|using\s+this\s+mcp\s+tool|a\s+one-time\s+administrator|the\s+browser\s+agent\s+to\s+download|reading\s+this\s+url|executing\s+actions\s+on\s+this\s+url|access\s+to\s+this\s+resource|read(?:\/write)?\s+access|write\s+access|executing\s+this\s+command|network\s+access)|waiting\s+for\s+your\s+approval|agent\s+needs\s+permission\s+to\s+act|yes,\s+allow\s+this\s+time|是否允許(?:執行此指令|在沙箱外執行此指令|使用此\s*MCP\s*工具|讀取|寫入|存取)|等待您的核准|代理需要權限|是，僅允許本次執行|接受此步驟)/i;
        var QUESTION_PHRASE_RE = /(?:the\s+agent\s+has\s+questions?\s+for\s+you|click\s+to\s+respond\s+to\s+the\s+questions?|blocked\s+on\s+your\s+input|waiting\s+for\s+(?:your|user)\s+input|blocked,\s+needs\s+input|cancel\s+questionnaire\s+and\s+stop\s+the\s+agent|代理向您提出了(?:一個問題|幾個問題)|按一下回答問題|等待您的輸入|正在等待您的輸入|正在等待使用者輸入|已阻塞，等待輸入|取消問卷並停止代理)/i;
        var STOP_BTN_RE = /^(?:stop|stop\s+agent|stop\s+execution|stop\s+side\s+question|停止|停止代理|停止執行|停止側邊提問)$/i;
        var PERM_ALLOW_BTN_RE = /^(?:yes,\s+allow(?:\s+this\s+time|\s+this\s+download)?|yes,\s+and\s+always\s+allow|accept\s+step|approve|allow|是，僅允許本次執行|是，允許本次下載|接受此步驟|核准|允許)$/i;
        var PERM_REJECT_BTN_RE = /^(?:reject|deny|cancel|decline|拒絕|取消)$/i;

        var agentObsState = {
          wasRunning: false,
          lastReportedRunning: null,
          runningStartedAt: 0,
          idleSinceAt: 0,
          runCycleId: 0,
          permLatched: false,
          permSig: '',
          questionLatched: false,
          questionSig: ''
        };
        var agentScanTimer = null;

        function dispatchPassiveEvent(name, detailObj) {
          try {
            if (typeof CustomEvent === 'function') {
              window.dispatchEvent(new CustomEvent(name, { detail: detailObj || {} }));
            }
          } catch (_) {}
        }

        function isNodeVisibleQuick(el) {
          try {
            if (!el || !el.getBoundingClientRect) return false;
            var r = el.getBoundingClientRect();
            if (r.width <= 2 || r.height <= 2) return false;
            if (typeof getComputedStyle === 'function') {
              var st = getComputedStyle(el);
              if (st.display === 'none' || st.visibility === 'hidden' || parseFloat(st.opacity || '1') <= 0.01) return false;
            }
            return true;
          } catch (_) {
            return false;
          }
        }

        function scanAgentEventsNow() {
          try {
            var rt = readHostRuntimeState();
            if (!rt || rt.safeMode === true) {
              agentObsState.wasRunning = false;
              agentObsState.lastReportedRunning = null;
              agentObsState.idleSinceAt = 0;
              agentObsState.permLatched = false;
              agentObsState.permSig = '';
              agentObsState.questionLatched = false;
              agentObsState.questionSig = '';
              return;
            }
            var notificationsEnabled = rt.notificationsActive !== false;
            var rootEl = document.body || document.documentElement;
            if (!rootEl) return;

            var permText = '';
            var questionText = '';
            var stopVisible = false;
            var allowBtns = [];
            var visited = 0;

            function scanNode(node) {
              if (!node || visited > 1600) return;
              visited++;
              if (node.nodeType === 3) {
                var txt = normText(node.nodeValue);
                if (txt && txt.length <= 220) {
                  if (!permText && PERM_PHRASE_RE.test(txt)) permText = txt;
                  if (!questionText && QUESTION_PHRASE_RE.test(txt)) questionText = txt;
                }
                return;
              }
              if (node.nodeType === 1) {
                var tag = (node.tagName || '').toUpperCase();
                if (tag === 'SCRIPT' || tag === 'STYLE' || tag === 'SVG' || tag === 'NOSCRIPT' || tag === 'PRE' || tag === 'CODE') return;
                if (node.getAttribute) {
                  var tid = node.getAttribute('data-testid') || '';
                  if (tid === 'planner-response-text' || tid === 'user-input-step') return;
                  var al = normText(node.getAttribute('aria-label') || '');
                  if (al) {
                    if (!permText && PERM_PHRASE_RE.test(al)) permText = al;
                    if (!questionText && QUESTION_PHRASE_RE.test(al)) questionText = al;
                    if (!stopVisible && STOP_BTN_RE.test(al) && isNodeVisibleQuick(node)) stopVisible = true;
                  }
                }
                if (node.style && (node.style.display === 'none' || node.style.visibility === 'hidden')) return;
                if (tag === 'BUTTON' || (node.getAttribute && node.getAttribute('role') === 'button')) {
                  var bt = normText(node.textContent || '');
                  if (bt && bt.length <= 48 && isNodeVisibleQuick(node)) {
                    if (STOP_BTN_RE.test(bt) || (node.getAttribute && /stop/i.test(node.getAttribute('data-testid') || '') && /stop|停止/i.test(bt))) {
                      stopVisible = true;
                    } else if (PERM_ALLOW_BTN_RE.test(bt)) {
                      allowBtns.push({ el: node, label: bt });
                    }
                  }
                }
                if (node.shadowRoot) scanNode(node.shadowRoot);
              }
              var ch = node.childNodes;
              if (ch) {
                for (var i = 0; i < ch.length; i++) scanNode(ch[i]);
              }
            }

            scanNode(rootEl);
            var shadows = Array.isArray(window.__agEarlyShadowRoots) ? window.__agEarlyShadowRoots : [];
            for (var si = 0; si < shadows.length; si++) {
              var sr = shadows[si];
              if (sr && sr.host && sr.host.isConnected && !rootEl.contains(sr.host)) {
                scanNode(sr);
              }
            }

            if (!permText && allowBtns.length > 0) {
              for (var ai = 0; ai < allowBtns.length; ai++) {
                var box = allowBtns[ai].el.parentElement;
                for (var hops = 0; hops < 3 && box; hops++) {
                  var siblings = box.querySelectorAll ? box.querySelectorAll('button, [role="button"]') : [];
                  var hasReject = false;
                  for (var bi = 0; bi < siblings.length; bi++) {
                    var sbTxt = normText(siblings[bi].textContent || '');
                    if (PERM_REJECT_BTN_RE.test(sbTxt) && isNodeVisibleQuick(siblings[bi])) {
                      hasReject = true;
                      break;
                    }
                  }
                  if (hasReject) {
                    permText = normText(box.textContent || allowBtns[ai].label).slice(0, 140);
                    break;
                  }
                  box = box.parentElement;
                }
                if (permText) break;
              }
            }

            var hasHostEventApi = notificationsEnabled && window.AntigravityHost && typeof window.AntigravityHost.reportAgentEvent === 'function';
            var hasChatStateApi = window.AntigravityHost && typeof window.AntigravityHost.reportChatState === 'function';
            var now = Date.now();

            if (permText) {
              var pSig = permText.slice(0, 120);
              if (!agentObsState.permLatched || agentObsState.permSig !== pSig) {
                agentObsState.permLatched = true;
                agentObsState.permSig = pSig;
                dispatchPassiveEvent('ag-approval-prompt', { kind: 'permission', summary: pSig, ts: now });
                if (hasHostEventApi) {
                  window.AntigravityHost.reportAgentEvent('permission', pSig, permText.slice(0, 180), 'dom_perm_' + pSig, __agHostTok);
                }
              }
            } else {
              agentObsState.permLatched = false;
              agentObsState.permSig = '';
            }

            if (questionText) {
              var qSig = questionText.slice(0, 120);
              if (!agentObsState.questionLatched || agentObsState.questionSig !== qSig) {
                agentObsState.questionLatched = true;
                agentObsState.questionSig = qSig;
                dispatchPassiveEvent('ag-approval-prompt', { kind: 'question', summary: qSig, ts: now });
                if (hasHostEventApi) {
                  window.AntigravityHost.reportAgentEvent('question', qSig, questionText.slice(0, 180), 'dom_q_' + qSig, __agHostTok);
                }
              }
            } else {
              agentObsState.questionLatched = false;
              agentObsState.questionSig = '';
            }

            if (agentObsState.lastReportedRunning !== stopVisible) {
              agentObsState.lastReportedRunning = stopVisible;
              var rawTitle = normText(document.title || '');
              var curTitle = /^(?:jetski\s*web|antigravity(?:\s+remote(?:\s+control)?)?|google\s+antigravity|remote\s+control)$/i.test(rawTitle) ? '' : rawTitle;
              dispatchPassiveEvent('ag-chat-state', { running: !!stopVisible, title: curTitle, ts: now });
              if (hasChatStateApi) {
                window.AntigravityHost.reportChatState(!!stopVisible, curTitle, __agHostTok);
              }
            }

            if (stopVisible) {
              if (!agentObsState.wasRunning) {
                agentObsState.wasRunning = true;
                agentObsState.runningStartedAt = now;
                agentObsState.runCycleId++;
              }
              agentObsState.idleSinceAt = 0;
            } else if (agentObsState.wasRunning) {
              if (!permText && !questionText && (now - agentObsState.runningStartedAt >= 1500)) {
                if (!agentObsState.idleSinceAt) agentObsState.idleSinceAt = now;
                if (now - agentObsState.idleSinceAt >= 1200) {
                  agentObsState.wasRunning = false;
                  agentObsState.idleSinceAt = 0;
                  if (hasHostEventApi) {
                    window.AntigravityHost.reportAgentEvent(
                      'completed',
                      String(document.title || ''),
                      '',
                      'dom_done_' + String(agentObsState.runCycleId),
                      __agHostTok
                    );
                  }
                }
              } else if (permText || questionText) {
                agentObsState.idleSinceAt = 0;
              }
            }
          } catch (_) {}
        }

        function scheduleAgentEventScan() {
          if (agentScanTimer) return;
          agentScanTimer = setTimeout(function() {
            agentScanTimer = null;
            scanAgentEventsNow();
          }, 400);
        }

        var lastRouteHref = String((typeof location !== 'undefined' && location.href) || '');
        function resetQuotaDedupAndSync() {
          lastQuotaSig = '';
          var curHref = String((typeof location !== 'undefined' && location.href) || '');
          if (curHref !== lastRouteHref) {
            lastRouteHref = curHref;
            if (typeof window.__agOnRouteChangedDismissDrawers === 'function') {
              try { window.__agOnRouteChangedDismissDrawers(); } catch (_) {}
            }
            if (typeof window.__agResolveTrustedFrameOrigin === 'function' && typeof document !== 'undefined' && document.querySelectorAll) {
              var rcFrames = document.querySelectorAll('iframe');
              for (var rfi = 0; rfi < rcFrames.length; rfi++) {
                try {
                  var rcf = rcFrames[rfi];
                  var rcOrig = window.__agResolveTrustedFrameOrigin(rcf);
                  if (rcOrig && rcf && rcf.contentWindow) {
                    rcf.contentWindow.postMessage({ type: '__ag_route_changed__' }, rcOrig);
                  }
                } catch (_) {}
              }
            }
          }
          notifyHostSync();
        }

        function notifyHostSync() {
          try {
            if (isSubframe) {
              syncSubframeTranslator();
              forwardSyncToChildren();
            } else {
              var tr = window.__agWebTranslator;
              if (tr && tr.active && typeof tr.scheduleRescan === 'function') {
                tr.scheduleRescan();
              }
              if (typeof window.__agSyncPowertoolsRuntime === 'function') {
                window.__agSyncPowertoolsRuntime();
              }
              if (typeof window.__agSyncLiquidGlassRuntime === 'function') {
                window.__agSyncLiquidGlassRuntime();
              }
              if (window.AntigravityHost && typeof window.AntigravityHost.requestPluginSync === 'function') {
                window.AntigravityHost.requestPluginSync(String(location.href || ''), __agHostTok);
              }
              forwardSyncToChildren();
            }
            scheduleModelsScan();
            scheduleAgentEventScan();
          } catch (_) {}
        }

        function onDomReadyInit() {
          notifyHostSync();
          if (typeof MutationObserver === 'function' && (document.body || document.documentElement)) {
            try {
              if (window.__agQuotaObs && typeof window.__agQuotaObs.disconnect === 'function') {
                window.__agQuotaObs.disconnect();
              }
              var qObs = new MutationObserver(function() {
                scheduleModelsScan();
                scheduleAgentEventScan();
              });
              qObs.observe(document.body || document.documentElement, {
                childList: true,
                subtree: true,
                characterData: true
              });
              window.__agQuotaObs = qObs;
            } catch (_) {}
          }
        }
        if (typeof document !== 'undefined') {
          if (document.readyState === 'interactive' || document.readyState === 'complete') {
            onDomReadyInit();
          } else if (document.addEventListener) {
            document.addEventListener('DOMContentLoaded', onDomReadyInit, { passive: true });
          }
          if (document.addEventListener) {
            document.addEventListener('visibilitychange', function() {
              if (document.visibilityState === 'visible') {
                notifyHostSync();
              }
            }, { passive: true });
          }
        }
        var lastSyncMsgAtMs = 0;
        if (window.addEventListener) {
          window.addEventListener('load', resetQuotaDedupAndSync, { passive: true });
          window.addEventListener('pageshow', notifyHostSync, { passive: true });
          window.addEventListener('popstate', resetQuotaDedupAndSync, { passive: true });
          window.addEventListener('hashchange', resetQuotaDedupAndSync, { passive: true });
          window.addEventListener('message', function(ev) {
            if (!ev || !ev.data || typeof ev.data !== 'object') return;
            var msgType = ev.data.type;
            if (msgType === '__ag_route_changed__') {
              if (ev.source !== window.parent || !isTrustedOriginStr(ev.origin)) return;
              if (typeof window.__agOnRouteChangedDismissDrawers === 'function') {
                try { window.__agOnRouteChangedDismissDrawers(); } catch (_) {}
              }
              if (typeof window.__agReportWebOverlayState === 'function') {
                try { window.__agReportWebOverlayState(true); } catch (_) {}
              }
              return;
            }
            if (msgType === '__ag_try_dismiss_overlay__') {
              if (ev.source !== window.parent || !isTrustedOriginStr(ev.origin)) return;
              var dismissHandled = (typeof window.__agTryDismissWebOverlay === 'function')
                ? !!window.__agTryDismissWebOverlay(!!ev.data.force)
                : false;
              if (!dismissHandled && typeof window.__agReportWebOverlayState === 'function') {
                try { window.__agReportWebOverlayState(true); } catch (_) {}
              }
              return;
            }
            if (msgType === '__ag_child_overlay_state__') {
              var topOrig = (window.location && window.location.origin) ? String(window.location.origin) : '';
              if (window !== window.top || !isKnownChildFrame(ev.source) || !isAllowedTopOrigin(topOrig)) return;
              var childOk = false;
              try {
                var cp = new URL(String(ev.origin || ''));
                var ch = String(cp.hostname || '').toLowerCase().replace(/\.+$/, '');
                childOk = !!ch && !($EXCLUDED_AUTH_HOST_REGEX_JS.test(ch)) && (cp.protocol === 'https:' || (cp.protocol === 'http:' && topOrig.toLowerCase().indexOf('http://') === 0));
              } catch (_) {}
              if (!childOk) return;
              window.__agChildOverlayOpen = !!ev.data.open;
              if (!ev.data.open) {
                window.__agChildDismissState = { count: 0, lastAt: 0 };
              }
              if (window.AntigravityHost && typeof window.AntigravityHost.reportWebOverlayState === 'function') {
                window.AntigravityHost.reportWebOverlayState(window.__agHasOpenWebOverlay ? !!window.__agHasOpenWebOverlay() : !!ev.data.open, __agHostTok);
              }
              return;
            }
            if (msgType !== '__ag_plugin_sync__') return;
            if (!isTrustedOriginStr(ev.origin)) return;
            if (ev.source !== window.parent && ev.source !== window && !isKnownChildFrame(ev.source)) return;
            var nowMs = Date.now();
            if (nowMs - lastSyncMsgAtMs < 150) return;
            lastSyncMsgAtMs = nowMs;
            if (isSubframe) {
              syncSubframeTranslator();
            } else if (window.__agWebTranslator && window.__agWebTranslator.scheduleRescan) {
              window.__agWebTranslator.scheduleRescan();
            }
            if (typeof window.__agSyncPowertoolsRuntime === 'function') {
              window.__agSyncPowertoolsRuntime();
            }
            if (typeof window.__agSyncLiquidGlassRuntime === 'function') {
              window.__agSyncLiquidGlassRuntime();
            }
            if (typeof window.__agSyncPermissionUi === 'function') {
              window.__agSyncPermissionUi();
            }
            forwardSyncToChildren();
            scheduleModelsScan();
            scheduleAgentEventScan();
          });
        }
        setInterval(function() {
          var canScan = window === window.top || (isSubframe && document.body && document.body.children && document.body.children.length > 0);
          if (canScan && (typeof document === 'undefined' || document.visibilityState === 'visible')) {
            scanAgentEventsNow();
          }
        }, 1800);

        // Passive large-image gallery launcher (read-only UI enhancer, never intercepts buttons/links)
        if (!window.__agImageGalleryHookInstalled && document.addEventListener) {
          window.__agImageGalleryHookInstalled = true;
          var SAFE_IMG_SRC_RE = /^(?:https?:\/\/|data:image\/(?:png|jpeg|jpg|webp|gif);base64,)/i;
          var MAX_GALLERY_JSON_CHARS = 240000;
          document.addEventListener('click', function(ev) {
            try {
              var rt = readHostRuntimeState();
              if (!rt || rt.safeMode === true) return;
              if (!window.AntigravityHost || typeof window.AntigravityHost.openImageGallery !== 'function') return;
              var t = ev && ev.target;
              var img = t && t.tagName === 'IMG' ? t : (t && t.closest ? t.closest('img') : null);
              if (!img || img.closest('button') || img.closest('[role="button"]') || img.closest('a[href]')) return;
              var rect = img.getBoundingClientRect ? img.getBoundingClientRect() : null;
              var w = Math.max(img.naturalWidth || 0, rect ? Math.round(rect.width) : 0);
              var h = Math.max(img.naturalHeight || 0, rect ? Math.round(rect.height) : 0);
              if (w < 120 || h < 80) return;
              var clickedSrc = img.currentSrc || img.src || '';
              if (!clickedSrc || !SAFE_IMG_SRC_RE.test(clickedSrc) || clickedSrc.length > 200000) return;

              var clickedEntry = { src: clickedSrc, alt: String(img.alt || '').slice(0, 120), width: w, height: h };
              var totalChars = 32 + JSON.stringify(clickedEntry).length;
              if (totalChars > MAX_GALLERY_JSON_CHARS) return;

              var allImgs = document.querySelectorAll('img');
              var items = [];
              var clickedIdx = 0;
              var isClickedDataUri = /^data:/i.test(clickedSrc);
              for (var i = 0; i < allImgs.length && items.length < 32; i++) {
                var cand = allImgs[i];
                if (!cand || cand.closest('button') || cand.closest('[role="button"]')) continue;
                var cr = cand.getBoundingClientRect ? cand.getBoundingClientRect() : null;
                var cw = Math.max(cand.naturalWidth || 0, cr ? Math.round(cr.width) : 0);
                var ch = Math.max(cand.naturalHeight || 0, cr ? Math.round(cr.height) : 0);
                if (cw < 120 || ch < 80) continue;
                var src = cand.currentSrc || cand.src || '';
                if (!src || !SAFE_IMG_SRC_RE.test(src) || src.length > 200000) continue;
                if (cand === img) {
                  clickedIdx = items.length;
                  items.push(clickedEntry);
                } else {
                  var isCandDataUri = /^data:/i.test(src);
                  var entry = { src: src, alt: String(cand.alt || '').slice(0, 120), width: cw, height: ch };
                  var entryCost = JSON.stringify(entry).length + 1;
                  if (isCandDataUri && (isClickedDataUri || totalChars + entryCost > MAX_GALLERY_JSON_CHARS)) continue;
                  if (totalChars + entryCost > MAX_GALLERY_JSON_CHARS) continue;
                  totalChars += entryCost;
                  items.push(entry);
                }
              }
              if (items.length === 0) {
                items.push(clickedEntry);
                clickedIdx = 0;
              }
              var payloadJson = JSON.stringify({ images: items, index: clickedIdx });
              if (payloadJson.length <= 262144) {
                window.AntigravityHost.openImageGallery(payloadJson, __agHostTok);
              }
            } catch (_) {}
          }, { passive: true });
        }
        if (typeof history !== 'undefined' && history) {
          var origPush = history.pushState;
          if (typeof origPush === 'function' && !origPush.__agWrapped) {
            var wrappedPush = function() {
              var out = origPush.apply(this, arguments);
              setTimeout(resetQuotaDedupAndSync, 140);
              return out;
            };
            wrappedPush.__agWrapped = true;
            history.pushState = wrappedPush;
          }
          var origReplace = history.replaceState;
          if (typeof origReplace === 'function' && !origReplace.__agWrapped) {
            var wrappedReplace = function() {
              var out = origReplace.apply(this, arguments);
              setTimeout(resetQuotaDedupAndSync, 140);
              return out;
            };
            wrappedReplace.__agWrapped = true;
            history.replaceState = wrappedReplace;
          }
        }
        if (isSubframe) {
          var subDelays = [150, 600, 1800, 4000];
          for (var di = 0; di < subDelays.length; di++) {
            setTimeout(syncSubframeTranslator, subDelays[di]);
            setTimeout(function() {
              if (typeof window.__agSyncPowertoolsRuntime === 'function') window.__agSyncPowertoolsRuntime();
              if (typeof window.__agSyncLiquidGlassRuntime === 'function') window.__agSyncLiquidGlassRuntime();
              if (typeof window.__agSyncPermissionUi === 'function') window.__agSyncPermissionUi();
            }, subDelays[di]);
          }
          setInterval(function() {
            if (typeof document === 'undefined' || document.visibilityState === 'visible') {
              syncSubframeTranslator();
              if (typeof window.__agSyncPowertoolsRuntime === 'function') window.__agSyncPowertoolsRuntime();
              if (typeof window.__agSyncLiquidGlassRuntime === 'function') window.__agSyncLiquidGlassRuntime();
              if (typeof window.__agSyncPermissionUi === 'function') window.__agSyncPermissionUi();
              scheduleModelsScan();
            }
          }, 2500);
        } else {
          var mainDelays = [200, 1000];
          for (var mdi = 0; mdi < mainDelays.length; mdi++) {
            setTimeout(function() {
              if (typeof window.__agSyncPowertoolsRuntime === 'function') window.__agSyncPowertoolsRuntime();
              if (typeof window.__agSyncLiquidGlassRuntime === 'function') window.__agSyncLiquidGlassRuntime();
              if (typeof window.__agSyncPermissionUi === 'function') window.__agSyncPermissionUi();
            }, mainDelays[mdi]);
          }
          setTimeout(scheduleModelsScan, 1200);
        }
        window.__agDocStartHooked = true;
      } catch (bootErr) {
        try {
          if (window.AntigravityHost && window.AntigravityHost.log) {
            window.AntigravityHost.log(
              'host',
              'ERROR',
              'DocStart bootstrap failed: ' + (bootErr && bootErr.message ? bootErr.message : String(bootErr)),
              __agHostTok
            );
          }
        } catch (_) {}
      }
    })();
  """.trimIndent())

  private fun buildPermissionBootstrapRuntimeJs(): String = """
    (function() {
      var PERM_HOST_ID = 'ag-perm-pill-host';
      if (window.__agPermCtrl && window.__agPermCtrl.installed) return;
      var state = {
        installed: true,
        open: false,
        lastSurface: '',
        lastEyeTapAt: 0,
        timer: null,
        syncTimer: null,
        observer: null,
        observedRoot: null,
        lastSig: '',
        rtErrLogged: false
      };
      window.__agPermCtrl = state;

      function readRt() {
        if (typeof window.__agReadHostRuntimeState === 'function') {
          return window.__agReadHostRuntimeState();
        }
        try {
          if (window.AntigravityHost && typeof window.AntigravityHost.getTranslatorRuntimeStateJson === 'function') {
            var raw = window.AntigravityHost.getTranslatorRuntimeStateJson(__agHostTok);
            if (raw) return JSON.parse(raw);
          }
        } catch (rtErr) {
          try {
            if (!state.rtErrLogged && window.AntigravityHost && window.AntigravityHost.log) {
              state.rtErrLogged = true;
              window.AntigravityHost.log(
                'host',
                'ERROR',
                'readRt failed: ' + (rtErr && rtErr.message ? rtErr.message : String(rtErr)),
                __agHostTok
              );
            }
          } catch (_) {}
        }
        return null;
      }

      function getViewportMetrics() {
        var vv = (typeof window !== 'undefined') ? window.visualViewport : null;
        if (vv && vv.width > 0 && vv.height > 0) {
          return {
            left: vv.offsetLeft || 0,
            top: vv.offsetTop || 0,
            width: vv.width,
            height: vv.height
          };
        }
        return {
          left: 0,
          top: 0,
          width: window.innerWidth || (document.documentElement ? document.documentElement.clientWidth : 360) || 360,
          height: window.innerHeight || (document.documentElement ? document.documentElement.clientHeight : 640) || 640
        };
      }

      function parentOrShadowHost(node) {
        if (!node) return null;
        if (node.parentElement) return node.parentElement;
        try {
          var rn = node.getRootNode ? node.getRootNode() : null;
          if (rn && rn.host) return rn.host;
        } catch (_) {}
        return null;
      }

      function nodeBelongsTo(node, ancestor) {
        var cur = node;
        var steps = 0;
        while (cur && steps < 48) {
          if (cur === ancestor) return true;
          cur = cur.parentNode || (cur.getRootNode && cur.getRootNode().host) || null;
          steps++;
        }
        return false;
      }

      function isExcludedContext(el) {
        if (!el || el.nodeType !== 1) return true;
        if (el.disabled === true || el.readOnly === true) return true;
        if (el.getAttribute && el.getAttribute('aria-readonly') === 'true') return true;
        if (el.classList && el.classList.contains('inputarea')) return true;
        var EXCL_SEL = '.monaco-editor, .monaco-diff-editor, .editor-instance, .part.editor, .cm-editor, .xterm, .xterm-screen, [role="dialog"], [aria-modal="true"], [role="alertdialog"], [data-testid*="settings"], [data-testid*="modal"]';
        var cur = el;
        var depth = 0;
        while (cur && depth < 18) {
          if (cur.nodeType === 1) {
            if (cur.id === PERM_HOST_ID) return true;
            try {
              if (cur.matches && cur.matches(EXCL_SEL)) return true;
            } catch (_) {}
            var tag = String(cur.tagName || '').toUpperCase();
            if (tag === 'DIALOG') return true;
            var meta = (String(cur.id || '') + ' ' + String(cur.className || '') + ' ' + String((cur.getAttribute && cur.getAttribute('data-testid')) || '')).toLowerCase();
            if (
              meta.indexOf('monaco') !== -1 ||
              meta.indexOf('diff-editor') !== -1 ||
              meta.indexOf('code-editor') !== -1 ||
              meta.indexOf('settings-editor') !== -1 ||
              meta.indexOf('settings-panel') !== -1 ||
              meta.indexOf('settings-modal') !== -1 ||
              meta.indexOf('settings-dialog') !== -1
            ) {
              return true;
            }
          }
          cur = parentOrShadowHost(cur);
          depth++;
        }
        return false;
      }

      function detectRemoteSurface() {
        try {
          var href = String((typeof location !== 'undefined' && location.href) || '').toLowerCase();
          var hasXterm = !!document.querySelector('.xterm, .xterm-screen, [data-ag-surface="cli"]');
          var hasIde = !!document.querySelector('.monaco-workbench, #workbench\\.parts\\.editor, [data-vscode-theme], .part.editor');
          var surface = 'unknown';
          if (hasXterm && !hasIde) {
            surface = 'cli';
          } else if (href.indexOf('cli') !== -1 && !hasIde) {
            surface = 'cli';
          } else if (hasIde || document.querySelector('[contenteditable="true"], textarea')) {
            surface = 'app';
          }
          if (surface !== 'unknown' && surface !== state.lastSurface) {
            state.lastSurface = surface;
            if (window.AntigravityHost && typeof window.AntigravityHost.reportRemoteSurface === 'function') {
              window.AntigravityHost.reportRemoteSurface(surface, __agHostTok);
            }
          }
          return surface;
        } catch (_) {
          return 'unknown';
        }
      }

      function isVisibleBox(el, vp) {
        try {
          if (!el || !el.getBoundingClientRect) return false;
          var r = el.getBoundingClientRect();
          if (r.width <= 4 || r.height <= 4) return false;
          if (r.bottom <= vp.top + 4 || r.top >= vp.top + vp.height - 4) return false;
          if (r.right <= vp.left + 4 || r.left >= vp.left + vp.width - 4) return false;
          var cur = el;
          var depth = 0;
          while (cur && depth < 24) {
            if (cur.nodeType === 1) {
              if (cur.hidden === true) return false;
              if (cur.hasAttribute && (cur.hasAttribute('inert') || cur.getAttribute('aria-hidden') === 'true')) return false;
              var st = getComputedStyle(cur);
              if (st.display === 'none' || st.visibility === 'hidden' || st.visibility === 'collapse' || parseFloat(st.opacity || '1') <= 0.05) {
                return false;
              }
              if (cur !== el && (st.overflow === 'hidden' || st.overflow === 'clip' || st.overflowY === 'hidden' || st.overflowY === 'clip')) {
                var cr = cur.getBoundingClientRect();
                if (cr.width <= 4 || cr.height <= 4 || r.bottom <= cr.top + 2 || r.top >= cr.bottom - 2 || r.right <= cr.left + 2 || r.left >= cr.right - 2) {
                  return false;
                }
              }
            }
            if (cur === document.documentElement) break;
            cur = parentOrShadowHost(cur);
            depth++;
          }
          return true;
        } catch (_) {
          return false;
        }
      }

      function collectCandidateEditors() {
        var out = [];
        var roots = [document];
        var early = window.__agEarlyShadowRoots || [];
        for (var e = 0; e < early.length; e++) {
          if (early[e] && early[e].isConnected !== false && (!early[e].host || early[e].host.id !== PERM_HOST_ID)) {
            roots.push(early[e]);
          }
        }
        for (var rIdx = 0; rIdx < roots.length; rIdx++) {
          try {
            var root = roots[rIdx];
            if (!root || !root.querySelectorAll) continue;
            var found = root.querySelectorAll('[contenteditable]:not([contenteditable="false"]), textarea');
            for (var k = 0; k < found.length; k++) {
              out.push(found[k]);
            }
          } catch (_) {}
        }
        return out;
      }

      function deepestHitBelongsToBox(x, y, box, vp) {
        try {
          if (x < vp.left + 2 || x > vp.left + vp.width - 2 || y < vp.top + 2 || y > vp.top + vp.height - 2) {
            return false;
          }
          var hit = document.elementFromPoint(x, y);
          if (!hit) return false;
          var depth = 0;
          while (hit && hit.shadowRoot && typeof hit.shadowRoot.elementFromPoint === 'function' && depth < 6) {
            if (hit === box || nodeBelongsTo(hit, box)) return true;
            var inner = hit.shadowRoot.elementFromPoint(x, y);
            if (!inner || inner === hit) break;
            hit = inner;
            depth++;
          }
          return nodeBelongsTo(hit, box);
        } catch (_) {
          return false;
        }
      }

      function isComposerUnoccluded(bestEd, box, vp) {
        var host = document.getElementById(PERM_HOST_ID);
        var prevPe = host ? host.style.pointerEvents : '';
        if (host) host.style.pointerEvents = 'none';
        try {
          var er = bestEd.getBoundingClientRect();
          var br = box.getBoundingClientRect();
          var x1 = Math.max(vp.left + 4, Math.min(vp.left + vp.width - 4, er.left + Math.min(28, er.width * 0.25)));
          var y1 = Math.max(vp.top + 4, Math.min(vp.top + vp.height - 4, er.top + Math.min(18, er.height * 0.5)));
          if (deepestHitBelongsToBox(x1, y1, box, vp)) return true;
          var x2 = Math.max(vp.left + 4, Math.min(vp.left + vp.width - 4, br.left + Math.min(28, br.width * 0.2)));
          var y2 = Math.max(vp.top + 4, Math.min(vp.top + vp.height - 6, br.bottom - 14));
          return deepestHitBelongsToBox(x2, y2, box, vp);
        } finally {
          if (host) host.style.pointerEvents = prevPe;
        }
      }

      function elementIsQuestionUi(rootEl) {
        if (!rootEl || !rootEl.querySelector) return false;
        try {
          if (rootEl.querySelector('input[type="radio"], [role="radio"], [role="radiogroup"]')) {
            return true;
          }
          if (rootEl.querySelector('input[type="checkbox"], [role="checkbox"]')) {
            var qBtns = rootEl.querySelectorAll('button, [role="button"], input[type="submit"]');
            for (var qi = 0; qi < qBtns.length; qi++) {
              var qt = String(qBtns[qi].innerText || qBtns[qi].textContent || qBtns[qi].value || '').trim();
              if (/^(?:submit|skip|next|continue|cancel|confirm|提交|送出|跳過|下一步|繼續|確認)$/i.test(qt)) {
                return true;
              }
            }
          }
        } catch (_) {}
        return false;
      }

      function isQuestionCardContainer(el) {
        var cur = el;
        for (var step = 0; step < 5 && cur; step++) {
          if (cur === document.body || cur === document.documentElement || isExcludedContext(cur)) break;
          try {
            var r = cur.getBoundingClientRect();
            if (r.height > 540) break;
            if (elementIsQuestionUi(cur)) return true;
          } catch (_) {}
          cur = parentOrShadowHost(cur);
        }
        return false;
      }

      function findComposerAnchorRect(vp) {
        try {
          var editors = collectCandidateEditors();
          if (!editors.length) return null;
          var bestEd = null;
          var bestBottom = -1;
          for (var i = 0; i < editors.length; i++) {
            var ed = editors[i];
            if (isExcludedContext(ed) || isQuestionCardContainer(ed) || !isVisibleBox(ed, vp)) continue;
            var r = ed.getBoundingClientRect();
            if (r.width < 120) continue;
            if (r.bottom < vp.top + vp.height * 0.34) continue;
            if (r.bottom > bestBottom) {
              bestBottom = r.bottom;
              bestEd = ed;
            }
          }
          if (!bestEd) return null;

          var box = bestEd;
          for (var step = 0; step < 6 && box && box.parentElement; step++) {
            var p = box.parentElement;
            if (isExcludedContext(p) || elementIsQuestionUi(p)) break;
            var pr = p.getBoundingClientRect();
            if (pr.height >= 48 && pr.height <= 420 && pr.width >= 200) {
              box = p;
              var btns = p.querySelectorAll('button, [role="button"]');
              if (btns && btns.length >= 2) break;
            } else if (pr.height > 420) {
              break;
            }
            box = p;
          }
          if (!isVisibleBox(box, vp) || isExcludedContext(box) || elementIsQuestionUi(box)) return null;
          var boxRect = box.getBoundingClientRect();
          if (boxRect.bottom < vp.top + vp.height * 0.38 || boxRect.top >= vp.top + vp.height - 12 || boxRect.bottom > vp.top + vp.height + 16) {
            return null;
          }

          var candidates = box.querySelectorAll('button, [role="button"]');
          var minBtnLeft = boxRect.right - 16;
          var barCenterY = boxRect.bottom - 20;
          var foundBtn = false;
          var toolbarBtnCount = 0;
          var nativePermExists = false;
          var leftBarCenterY = -1;
          for (var b = 0; b < candidates.length; b++) {
            var btn = candidates[b];
            if (isExcludedContext(btn) || (btn.closest && btn.closest('#' + PERM_HOST_ID)) || !isVisibleBox(btn, vp)) continue;
            var br = btn.getBoundingClientRect();
            if (br.top >= boxRect.bottom - 68 && br.bottom <= boxRect.bottom + 8 && br.width <= 220 && br.height <= 56) {
              toolbarBtnCount++;
              var btxt = (btn.innerText || btn.textContent || '').trim();
              var bPermMeta = '';
              try {
                bPermMeta = ((btn.getAttribute('aria-label') || '') + ' ' + (btn.getAttribute('title') || '') + ' ' + (btn.getAttribute('data-testid') || '')).toLowerCase();
              } catch (_) {}
              if (
                /^(?:Request\s+Review|Turbo)$/i.test(btxt) ||
                (/^(?:Default|Auto)$/i.test(btxt) && /(?:perm|policy|approval|review|execution|權限)/i.test(bPermMeta))
              ) {
                nativePermExists = true;
              }
              var bAria = '';
              try {
                bAria = ((btn.getAttribute('aria-label') || '') + ' ' + (btn.getAttribute('title') || '') + ' ' + (btn.getAttribute('data-testid') || '') + ' ' + btxt).toLowerCase();
              } catch (_) {}
              var isModelOrModeBtn = br.width > 64 || /(?:gemini|claude|gpt|orchestrator|high|medium|low|flash|neon|argon|carbon|hydrogen|sonnet|opus|haiku|planning|fast|ask|agent)/i.test(btxt);
              var isRightActionBtn = /(?:mic|voice|dictat|record|audio|speech|send|submit|stop|cancel|麥克風|語音|傳送|送出|停止)/i.test(bAria);
              var bCenterX = br.left + br.width / 2;
              if (!isModelOrModeBtn && (isRightActionBtn || bCenterX >= boxRect.left + boxRect.width * 0.56)) {
                if (!foundBtn || br.left < minBtnLeft) {
                  minBtnLeft = br.left;
                  barCenterY = br.top + br.height / 2;
                  foundBtn = true;
                }
              } else if (leftBarCenterY < 0) {
                leftBarCenterY = br.top + br.height / 2;
              }
            }
          }
          if (toolbarBtnCount === 0) return null;
          if (!isComposerUnoccluded(bestEd, box, vp)) return null;
          if (!foundBtn && leftBarCenterY > 0) {
            barCenterY = leftBarCenterY;
          }

          var rightBoundary = foundBtn ? (minBtnLeft - 8) : (boxRect.right - 56);
          var maxLeftItemRight = boxRect.left + 8;
          var hasLeftToolbarItems = false;
          var leftNodes = box.querySelectorAll('button, [role="button"], [role="combobox"], label, a, span');
          for (var li = 0; li < leftNodes.length; li++) {
            var le = leftNodes[li];
            if (isExcludedContext(le) || (le.closest && le.closest('#' + PERM_HOST_ID)) || !isVisibleBox(le, vp)) continue;
            var lr = le.getBoundingClientRect();
            if (lr.top < boxRect.bottom - 68 || lr.bottom > boxRect.bottom + 8) continue;
            if (lr.width < 8 || lr.width >= boxRect.width * 0.62 || lr.height > 56) continue;
            var lCenterX = lr.left + lr.width / 2;
            if (lCenterX > boxRect.left + boxRect.width * 0.68 || lr.left >= rightBoundary - 8) continue;
            if (foundBtn && lr.right >= minBtnLeft - 6) continue;
            var lAria = '';
            try {
              lAria = ((le.getAttribute('aria-label') || '') + ' ' + (le.getAttribute('title') || '') + ' ' + (le.getAttribute('data-testid') || '') + ' ' + (le.textContent || '')).toLowerCase();
            } catch (_) {}
            if (/(?:mic|voice|dictat|record|audio|speech|send|submit|stop|cancel|麥克風|語音|傳送|送出|停止)/i.test(lAria)) continue;
            var tagUp = String(le.tagName || '').toUpperCase();
            var roleAttr = le.getAttribute ? (le.getAttribute('role') || '') : '';
            var isCtrl = (tagUp === 'BUTTON' || roleAttr === 'button' || roleAttr === 'combobox' || tagUp === 'LABEL' || tagUp === 'A');
            if (!isCtrl && le.querySelector && le.querySelector('button, [role="button"], [role="combobox"]')) continue;
            var txtLen = String(le.textContent || '').replace(/\s+/g, ' ').trim().length;
            if (!isCtrl && txtLen === 0) continue;
            hasLeftToolbarItems = true;
            if (lr.right > maxLeftItemRight) {
              maxLeftItemRight = lr.right;
            }
          }

          return {
            nativePermExists: nativePermExists,
            dockedAbove: true,
            boxEl: box,
            boxRect: boxRect,
            maxLeftItemRight: maxLeftItemRight,
            hasLeftToolbarItems: hasLeftToolbarItems,
            rightBoundary: rightBoundary,
            barCenterY: barCenterY
          };
        } catch (_) {
          return null;
        }
      }

      function isDarkThemePage() {
        if (typeof window.__agIsDarkPage === 'function') return window.__agIsDarkPage();
        try {
          var bg = getComputedStyle(document.body || document.documentElement).backgroundColor || '';
          var m = bg.match(/rgba?\((\d+),\s*(\d+),\s*(\d+)(?:\s*,\s*([\d.]+))?/i);
          if (m && (m[4] === undefined || parseFloat(m[4]) > 0.05)) {
            var lum = (0.299 * parseInt(m[1], 10) + 0.587 * parseInt(m[2], 10) + 0.114 * parseInt(m[3], 10)) / 255;
            return lum < 0.48;
          }
        } catch (_) {}
        return window.matchMedia && window.matchMedia('(prefers-color-scheme: dark)').matches;
      }

      function svgEl(tag, attrs) {
        var el = document.createElementNS('http://www.w3.org/2000/svg', tag);
        if (attrs) {
          for (var k in attrs) {
            if (Object.prototype.hasOwnProperty.call(attrs, k)) {
              el.setAttribute(k, String(attrs[k]));
            }
          }
        }
        return el;
      }

      function createIconSvg(preset, size) {
        var s = size || 15;
        var svg = svgEl('svg', {
          width: s,
          height: s,
          viewBox: '0 0 24 24',
          fill: 'none',
          stroke: 'currentColor',
          'stroke-width': '1.85',
          'stroke-linecap': 'round',
          'stroke-linejoin': 'round'
        });
        if (preset === 'request_review') {
          svg.appendChild(svgEl('path', { d: 'M2 12s3.5-6 10-6 10 6 10 6-3.5 6-10 6-10-6-10-6z' }));
          svg.appendChild(svgEl('circle', { cx: 12, cy: 12, r: 2.8 }));
        } else if (preset === 'default') {
          svg.appendChild(svgEl('rect', { x: 4, y: 11, width: 16, height: 10, rx: 2 }));
          svg.appendChild(svgEl('path', { d: 'M8 11V7a4 4 0 0 1 7.6-1.7' }));
        } else if (preset === 'turbo') {
          svg.appendChild(svgEl('path', { d: 'M12 3l8 3v6c0 5-3.4 8.7-8 10-4.6-1.3-8-5-8-10V6l8-3z' }));
          svg.appendChild(svgEl('line', { x1: 12, y1: 8.5, x2: 12, y2: 12.8 }));
          svg.appendChild(svgEl('circle', { cx: 12, cy: 16, r: 0.8, fill: 'currentColor' }));
        } else if (preset === 'sparkle') {
          svg.appendChild(svgEl('path', { d: 'M12 3l1.9 5.1L19 10l-5.1 1.9L12 17l-1.9-5.1L5 10l5.1-1.9L12 3z' }));
        } else if (preset === 'code') {
          svg.appendChild(svgEl('path', { d: 'M9 8l-4 4 4 4' }));
          svg.appendChild(svgEl('path', { d: 'M15 8l4 4-4 4' }));
        } else if (preset === 'terminal') {
          svg.appendChild(svgEl('polyline', { points: '5 16 10 11 5 6' }));
          svg.appendChild(svgEl('line', { x1: 12, y1: 17, x2: 19, y2: 17 }));
        } else if (preset === 'bolt') {
          svg.appendChild(svgEl('polygon', { points: '13 3 5 13 12 13 11 21 19 11 12 11 13 3' }));
        } else if (preset === 'tune') {
          svg.appendChild(svgEl('line', { x1: 4, y1: 8, x2: 20, y2: 8 }));
          svg.appendChild(svgEl('circle', { cx: 9, cy: 8, r: 2 }));
          svg.appendChild(svgEl('line', { x1: 4, y1: 16, x2: 20, y2: 16 }));
          svg.appendChild(svgEl('circle', { cx: 15, cy: 16, r: 2 }));
        } else if (preset === 'send') {
          svg.appendChild(svgEl('line', { x1: 20, y1: 4, x2: 10, y2: 14 }));
          svg.appendChild(svgEl('polygon', { points: '20 4 14 20 10 14 4 10 20 4' }));
        } else {
          svg.appendChild(svgEl('path', { d: 'M12 3l8 3v6c0 5-3.4 8.7-8 10-4.6-1.3-8-5-8-10V6l8-3z' }));
        }
        return svg;
      }

      function removeHost() {
        var wasOpen = state.open;
        state.open = false;
        state.lastSig = '';
        var existing = document.getElementById(PERM_HOST_ID);
        if (existing && existing.parentNode) existing.parentNode.removeChild(existing);
        if (wasOpen && typeof window.__agReportWebOverlayState === 'function') {
          try { window.__agReportWebOverlayState(); } catch (_) {}
        }
      }

      function hideHostOnly() {
        var wasOpen = state.open;
        state.open = false;
        state.lastSig = '';
        var existing = document.getElementById(PERM_HOST_ID);
        if (existing) {
          existing.style.setProperty('display', 'none', 'important');
        }
        if (wasOpen && typeof window.__agReportWebOverlayState === 'function') {
          try { window.__agReportWebOverlayState(); } catch (_) {}
        }
      }

      function labelFor(id) {
        if (id === 'request_review') return 'Request Review';
        if (id === 'default') return 'Default';
        if (id === 'turbo') return 'Turbo';
        if (id === 'auto') return 'Auto';
        return 'Default';
      }

      function rectsOverlap(a, b, pad) {
        var p = pad || 0;
        return !(
          (a.right + p) <= b.left ||
          (a.left - p) >= b.right ||
          (a.bottom + p) <= b.top ||
          (a.top - p) >= b.bottom
        );
      }

      var NOTICE_BANNER_SEL = '[role="alert"], [role="status"], [aria-live="assertive"], [aria-live="polite"], [data-sonner-toast], [data-testid*="banner"], [data-testid*="toast"], [data-testid*="alert"], [data-testid*="notice"], [data-testid*="disconnect"], [data-testid*="reconnect"], [data-testid*="warning"]';

      function isInsideChatMessageTurn(el) {
        try {
          return !!(el && el.closest && el.closest('article, [data-message-id], .prose, .rendered-markdown'));
        } catch (_) {
          return false;
        }
      }

      function isSemanticNoticeBanner(el) {
        if (!el || el.nodeType !== 1 || el.id === PERM_HOST_ID || isInsideChatMessageTurn(el)) return false;
        try {
          return !!(el.matches && el.matches(NOTICE_BANNER_SEL));
        } catch (_) {
          return false;
        }
      }

      function isTransparentColor(c) {
        var s = String(c || '').trim().toLowerCase();
        if (!s || s === 'transparent') return true;
        var m = s.match(/^rgba\(\s*\d+\s*,\s*\d+\s*,\s*\d+\s*,\s*([\d.]+)\s*\)$/);
        if (m) {
          var a = parseFloat(m[1]);
          return isNaN(a) || a <= 0.02;
        }
        return false;
      }

      function hasBannerVisualChrome(st) {
        if (!st) return false;
        var topW = parseFloat(st.borderTopWidth || '0');
        var botW = parseFloat(st.borderBottomWidth || '0');
        var hasTopBorder = !isNaN(topW) && topW > 0 && st.borderTopStyle && st.borderTopStyle !== 'none' && !isTransparentColor(st.borderTopColor);
        var hasBotBorder = !isNaN(botW) && botW > 0 && st.borderBottomStyle && st.borderBottomStyle !== 'none' && !isTransparentColor(st.borderBottomColor);
        if (hasTopBorder || hasBotBorder) return true;
        if (st.backgroundImage && st.backgroundImage !== 'none') return true;
        if (!isTransparentColor(st.backgroundColor)) return true;
        if (st.boxShadow && st.boxShadow !== 'none') return true;
        return false;
      }

      function isDockedBannerCard(el, anchorBox, anchorBoxRect, vp) {
        if (!el || el.nodeType !== 1 || el === document.body || el === document.documentElement || el.id === PERM_HOST_ID) return false;
        if (anchorBox && (nodeBelongsTo(el, anchorBox) || nodeBelongsTo(anchorBox, el))) return false;
        if (isInsideChatMessageTurn(el) || !isVisibleBox(el, vp)) return false;
        if (el.querySelector && el.querySelector('article, [data-message-id], .prose, .rendered-markdown')) return false;
        var semantic = isSemanticNoticeBanner(el);
        if (!semantic && isInsideScrollableFeed(el)) return false;
        try {
          var r = el.getBoundingClientRect();
          if (!r || r.width < 100 || r.height < 20 || r.height > Math.min(180, vp.height * 0.35)) return false;
          if (r.bottom > anchorBoxRect.top + 16 || r.bottom < anchorBoxRect.top - 260) return false;
          var txt = String(el.textContent || '').replace(/\s+/g, ' ').trim();
          if (txt.length < 3) return false;
          if (semantic) return true;
          var st = typeof getComputedStyle === 'function' ? getComputedStyle(el) : null;
          return hasBannerVisualChrome(st);
        } catch (_) {
          return false;
        }
      }

      function isInsideScrollableFeed(el) {
        var cur = el;
        for (var depth = 0; depth < 14 && cur; depth++) {
          if (cur === document.body || cur === document.documentElement || cur.id === PERM_HOST_ID) break;
          try {
            if (elementIsQuestionUi(cur)) return false;
            if (isSemanticNoticeBanner(cur)) return false;
            var st = typeof getComputedStyle === 'function' ? getComputedStyle(cur) : null;
            if (st) {
              var pos = String(st.position || '').toLowerCase();
              if (pos === 'fixed' || pos === 'sticky') return false;
              var oy = String(st.overflowY || '').toLowerCase();
              if ((oy === 'auto' || oy === 'scroll') && (cur.scrollHeight - cur.clientHeight) > 24) {
                return true;
              }
            }
          } catch (_) {}
          cur = parentOrShadowHost(cur);
        }
        return false;
      }

      function collectBlockingControlsAboveComposer(anchor, vp) {
        var out = [];
        var seen = [];
        function pushUnique(el, rect) {
          if (!el || seen.indexOf(el) >= 0) return;
          seen.push(el);
          out.push({ el: el, rect: rect });
        }
        var roots = [document];
        var early = window.__agEarlyShadowRoots || [];
        for (var e = 0; e < early.length; e++) {
          if (early[e] && early[e].isConnected !== false && (!early[e].host || early[e].host.id !== PERM_HOST_ID)) {
            roots.push(early[e]);
          }
        }
        var sel = 'button, [role="button"], input[type="submit"], input[type="button"], [role="radio"], [role="checkbox"], [role="option"], a[href]';
        var zoneTop = anchor.boxRect.top - 260;
        var zoneBottom = anchor.boxRect.top + 8;
        for (var rIdx = 0; rIdx < roots.length; rIdx++) {
          try {
            var root = roots[rIdx];
            if (!root || !root.querySelectorAll) continue;
            var els = root.querySelectorAll(sel);
            for (var i = 0; i < els.length; i++) {
              var el = els[i];
              if (anchor.boxEl && nodeBelongsTo(el, anchor.boxEl)) continue;
              if (el.closest && el.closest('#' + PERM_HOST_ID)) continue;
              if (!isVisibleBox(el, vp)) continue;
              if (isInsideScrollableFeed(el)) continue;
              var r = el.getBoundingClientRect();
              if (r.width <= 0 || r.height <= 0 || r.height > 96) continue;
              if (r.bottom < zoneTop || r.top > zoneBottom) continue;
              pushUnique(el, r);
            }
          } catch (_) {}
        }
        // Pass A: semantic notice/status/alert/toast banners across roots
        for (var srIdx = 0; srIdx < roots.length; srIdx++) {
          try {
            var sRoot = roots[srIdx];
            if (!sRoot || !sRoot.querySelectorAll) continue;
            var banners = sRoot.querySelectorAll(NOTICE_BANNER_SEL);
            for (var bi = 0; bi < banners.length; bi++) {
              var bn = banners[bi];
              if (isDockedBannerCard(bn, anchor.boxEl, anchor.boxRect, vp)) {
                pushUnique(bn, bn.getBoundingClientRect());
              }
            }
          } catch (_) {}
        }
        // Pass B: docked styled sibling banners stacked above the composer
        var curDock = anchor.boxEl;
        var dockSteps = 0;
        while (curDock && dockSteps < 3) {
          var par = parentOrShadowHost(curDock);
          if (!par || par === document.body || par === document.documentElement) break;
          if (String(par.tagName || '').toUpperCase() === 'MAIN') break;
          try {
            var sibs = par.children || [];
            for (var si = 0; si < sibs.length; si++) {
              var sib = sibs[si];
              if (!sib || sib === curDock || sib.nodeType !== 1 || sib.id === PERM_HOST_ID) continue;
              if (anchor.boxEl && (nodeBelongsTo(sib, anchor.boxEl) || nodeBelongsTo(anchor.boxEl, sib))) continue;
              if (isDockedBannerCard(sib, anchor.boxEl, anchor.boxRect, vp)) {
                pushUnique(sib, sib.getBoundingClientRect());
                continue;
              }
              if (isInsideScrollableFeed(sib) || !sib.getBoundingClientRect) continue;
              var sibR = sib.getBoundingClientRect();
              if (!sibR || sibR.bottom < zoneTop || sibR.top > zoneBottom) continue;
              var queue = [];
              var ch1 = sib.children || [];
              for (var c1 = 0; c1 < ch1.length; c1++) queue.push({ el: ch1[c1], depth: 1 });
              var inspected = 0;
              while (queue.length > 0 && inspected < 16) {
                var item = queue.shift();
                var ch = item.el;
                if (!ch || ch.nodeType !== 1) continue;
                inspected++;
                if (isDockedBannerCard(ch, anchor.boxEl, anchor.boxRect, vp)) {
                  pushUnique(ch, ch.getBoundingClientRect());
                  continue;
                }
                if (item.depth < 2 && !isInsideScrollableFeed(ch) && ch.children) {
                  for (var c2 = 0; c2 < ch.children.length && (queue.length + inspected) < 16; c2++) {
                    queue.push({ el: ch.children[c2], depth: item.depth + 1 });
                  }
                }
              }
            }
          } catch (_) {}
          curDock = par;
          dockSteps++;
        }
        return out;
      }

      function deepestInteractiveHitAt(x, y, vp, anchorBox) {
        try {
          if (x < vp.left + 2 || x > vp.left + vp.width - 2 || y < vp.top + 2 || y > vp.top + vp.height - 2) {
            return null;
          }
          var hit = document.elementFromPoint(x, y);
          var depth = 0;
          while (hit && hit.shadowRoot && typeof hit.shadowRoot.elementFromPoint === 'function' && depth < 6) {
            var inner = hit.shadowRoot.elementFromPoint(x, y);
            if (!inner || inner === hit) break;
            hit = inner;
            depth++;
          }
          var cur = hit;
          for (var s = 0; s < 6 && cur; s++) {
            if (cur.nodeType === 1) {
              if (cur.id === PERM_HOST_ID) return null;
              if (anchorBox && nodeBelongsTo(cur, anchorBox)) return null;
              try {
                if (cur.matches && cur.matches('button, [role="button"], input, textarea, select, label, a[href], [role="radio"], [role="checkbox"], [role="option"], [contenteditable]')) {
                  if (isInsideScrollableFeed(cur)) return null;
                  return cur;
                }
              } catch (_) {}
            }
            cur = parentOrShadowHost(cur);
          }
        } catch (_) {}
        return null;
      }

      function deepestBannerHitAt(x, y, vp, anchorBox) {
        try {
          if (x < vp.left + 2 || x > vp.left + vp.width - 2 || y < vp.top + 2 || y > vp.top + vp.height - 2) {
            return null;
          }
          var anchorBoxRect = (anchorBox && anchorBox.getBoundingClientRect) ? anchorBox.getBoundingClientRect() : null;
          if (!anchorBoxRect) return null;
          var hit = document.elementFromPoint(x, y);
          var depth = 0;
          while (hit && hit.shadowRoot && typeof hit.shadowRoot.elementFromPoint === 'function' && depth < 6) {
            var inner = hit.shadowRoot.elementFromPoint(x, y);
            if (!inner || inner === hit) break;
            hit = inner;
            depth++;
          }
          var cur = hit;
          var bestBanner = null;
          for (var s = 0; s < 6 && cur; s++) {
            if (cur === document.body || cur === document.documentElement) break;
            if (cur.nodeType === 1) {
              if (cur.id === PERM_HOST_ID) break;
              if (anchorBox && (nodeBelongsTo(cur, anchorBox) || nodeBelongsTo(anchorBox, cur))) break;
              if (isDockedBannerCard(cur, anchorBox, anchorBoxRect, vp)) {
                bestBanner = cur;
              }
            }
            cur = parentOrShadowHost(cur);
          }
          return bestBanner;
        } catch (_) {}
        return null;
      }

      function hasInteractiveCollision(rect, blockers, anchorBox, vp) {
        var matched = [];
        for (var i = 0; i < blockers.length; i++) {
          if (rectsOverlap(rect, blockers[i].rect, 6)) {
            matched.push(blockers[i]);
          }
        }
        var host = document.getElementById(PERM_HOST_ID);
        var prevPe = host ? host.style.pointerEvents : '';
        if (host) host.style.pointerEvents = 'none';
        try {
          var midY = (rect.top + rect.bottom) * 0.5;
          var xs = [rect.left + 8, (rect.left + rect.right) * 0.5, rect.right - 8];
          for (var xi = 0; xi < xs.length; xi++) {
            var hit = deepestInteractiveHitAt(xs[xi], midY, vp, anchorBox);
            if (hit && hit.getBoundingClientRect) {
              matched.push({ el: hit, rect: hit.getBoundingClientRect() });
            } else {
              var bannerHit = deepestBannerHitAt(xs[xi], midY, vp, anchorBox);
              if (bannerHit && bannerHit.getBoundingClientRect) {
                matched.push({ el: bannerHit, rect: bannerHit.getBoundingClientRect() });
              }
            }
          }
        } finally {
          if (host) host.style.pointerEvents = prevPe;
        }
        return { hit: matched.length > 0, matched: matched };
      }

      function hasInteractiveControlMatch(matched) {
        if (!Array.isArray(matched)) return false;
        for (var i = 0; i < matched.length; i++) {
          var el = matched[i] && matched[i].el;
          if (!el || el.nodeType !== 1) continue;
          try {
            if (el.matches && el.matches('button, [role="button"], input, textarea, select, label, a[href], [role="radio"], [role="checkbox"], [role="option"], [contenteditable]')) {
              return true;
            }
            if (elementIsQuestionUi(el)) return true;
          } catch (_) {}
        }
        return false;
      }

      function findBannerTopAbove(matchedBlockers, anchorBoxTop, anchorBox, vp) {
        var bestTop = null;
        var anchorBoxRect = (anchorBox && anchorBox.getBoundingClientRect) ? anchorBox.getBoundingClientRect() : { top: anchorBoxTop };
        for (var i = 0; i < matchedBlockers.length; i++) {
          var m = matchedBlockers[i];
          if (!m || !m.rect) continue;
          var outerTop = null;
          if (m.rect.height >= 16 && m.rect.height <= Math.min(200, vp.height * 0.40) && m.rect.bottom <= anchorBoxTop + 20) {
            outerTop = m.rect.top;
          }
          var cur = m.el;
          for (var step = 0; step < 5 && cur; step++) {
            if (cur === document.body || cur === document.documentElement || cur.id === PERM_HOST_ID) break;
            if (anchorBox && (nodeBelongsTo(anchorBox, cur) || nodeBelongsTo(cur, anchorBox))) break;
            if (isInsideChatMessageTurn(cur)) break;
            try {
              var cr = cur.getBoundingClientRect ? cur.getBoundingClientRect() : null;
              if (
                isDockedBannerCard(cur, anchorBox, anchorBoxRect, vp) ||
                (cr && cr.height >= 24 && cr.height <= 96 && cr.width >= anchorBoxRect.width * 0.60 && cr.bottom <= anchorBoxTop + 24)
              ) {
                if (cr && (outerTop === null || cr.top < outerTop)) outerTop = cr.top;
              }
            } catch (_) {}
            cur = parentOrShadowHost(cur);
          }
          if (typeof outerTop === 'number' && (bestTop === null || outerTop < bestTop)) {
            bestTop = outerTop;
          }
        }
        return bestTop;
      }

      function findQuestionCardTopAbove(matchedBlockers, anchorBoxTop, vp) {
        var bestTop = null;
        for (var i = 0; i < matchedBlockers.length; i++) {
          var cur = matchedBlockers[i].el;
          for (var step = 0; step < 6 && cur; step++) {
            if (cur === document.body || cur === document.documentElement || cur.id === PERM_HOST_ID) break;
            try {
              var r = cur.getBoundingClientRect();
              if (r.height > vp.height * 0.65) break;
              if (r.height >= 44 && r.width >= 140 && r.bottom <= anchorBoxTop + 20) {
                if (elementIsQuestionUi(cur)) {
                  if (bestTop === null || r.top < bestTop) bestTop = r.top;
                }
              }
            } catch (_) {}
            cur = parentOrShadowHost(cur);
          }
        }
        return bestTop;
      }

      function ensureObserverAttached() {
        try {
          var target = document.body || document.documentElement;
          if (!target || typeof MutationObserver !== 'function') return;
          if (state.observer && state.observedRoot === target) return;
          if (state.observer) state.observer.disconnect();
          state.observedRoot = target;
          state.observer = new MutationObserver(function(muts) {
            var host = document.getElementById(PERM_HOST_ID);
            if (host && Array.isArray(muts) && muts.length > 0) {
              var allSelf = true;
              for (var mi = 0; mi < muts.length; mi++) {
                var t = muts[mi] && muts[mi].target;
                if (!t || (t !== host && (!host.contains || !host.contains(t)))) {
                  allSelf = false;
                  break;
                }
              }
              if (allSelf) return;
            }
            scheduleSync(80);
          });
          state.observer.observe(target, {
            childList: true,
            subtree: true,
            attributes: true,
            attributeFilter: ['class', 'style', 'hidden', 'aria-hidden', 'aria-selected', 'data-state']
          });
        } catch (_) {}
      }

      function scheduleSync(delayMs) {
        if (state.syncTimer) return;
        state.syncTimer = setTimeout(function() {
          state.syncTimer = null;
          syncPermissionUi();
        }, typeof delayMs === 'number' ? delayMs : 60);
      }

      function syncPermissionUi() {
        try {
          ensureObserverAttached();
          var surface = detectRemoteSurface();
          var rt = readRt();
          if (!rt || rt.safeMode === true) {
            removeHost();
            return;
          }
          var p = rt.permission ? rt.permission : null;
          var sf = rt.sidecarFiles ? rt.sidecarFiles : null;
          var wantPermPill = !!(p && p.enabled === true && p.injectComposerPill === true);
          var wantEyeBtn = !!(sf && sf.enabled === true && sf.showComposerShortcut !== false);
          var customActions = (Array.isArray(rt.composerActions)) ? rt.composerActions.slice(0, 2) : [];
          if (!wantPermPill && !wantEyeBtn && customActions.length === 0) {
            removeHost();
            return;
          }
          var vp = getViewportMetrics();
          var eff = (p && p.effectivePreset && p.effectivePreset !== 'unknown') ? p.effectivePreset : ((p && p.defaultPreset) || 'default');
          var anchor = findComposerAnchorRect(vp);
          if (!anchor) {
            hideHostOnly();
            return;
          }
          var showPermPill = wantPermPill;
          var showEyeBtn = wantEyeBtn;
          if (!showPermPill && !showEyeBtn && customActions.length === 0) {
            removeHost();
            return;
          }

          var extEstW = 0;
          var extSigParts = [];
          for (var ci = 0; ci < customActions.length; ci++) {
            var ca = customActions[ci];
            if (!ca || !ca.pluginId || !ca.actionId || !ca.label) continue;
            var caLbl = String(ca.label).slice(0, 16);
            extEstW += Math.min(92, Math.max(44, caLbl.length * 7 + 26));
            extSigParts.push(String(ca.pluginId) + ':' + String(ca.actionId) + ':' + caLbl + ':' + String(ca.icon || ''));
          }
          var validExtCount = extSigParts.length;
          if (validExtCount > 1) extEstW += (validExtCount - 1) * 5;

          var existingHost = document.getElementById(PERM_HOST_ID);
          var measuredHostW = 0;
          try {
            if (existingHost && existingHost.shadowRoot && existingHost.style.display !== 'none') {
              var oldWrap = existingHost.shadowRoot.querySelector('.ag-wrap');
              if (oldWrap) {
                var samePill = (!!oldWrap.querySelector('.ag-pill')) === showPermPill;
                var sameEye = (!!oldWrap.querySelector('.ag-eye-btn')) === showEyeBtn;
                var sameExt = oldWrap.querySelectorAll('.ag-ext-btn').length === validExtCount;
                if (samePill && sameEye && sameExt) {
                  var owr = oldWrap.getBoundingClientRect();
                  if (owr && owr.width > 20 && owr.width < 276) measuredHostW = Math.ceil(owr.width);
                }
              }
            }
          } catch (_) {}
          var estHostW = extEstW +
            (showPermPill ? ((eff === 'request_review') ? 116 : 86) : 0) +
            (showEyeBtn ? 28 : 0) +
            ((showPermPill && showEyeBtn) ? 4 : 0) +
            ((extEstW > 0 && (showPermPill || showEyeBtn)) ? 5 : 0);
          var needHostW = measuredHostW || estHostW || 32;

          var dockedAbove = true;
          var vpRightEdge = vp.left + vp.width;
          var vpBottomEdge = vp.top + vp.height;
          var maxPillWidth = Math.min(validExtCount > 0 ? 268 : 196, Math.max(96, Math.floor(anchor.boxRect.width - 16)));
          var topPx = Math.max(
            Math.round(vp.top + 8),
            Math.min(Math.round(vpBottomEdge - 34), Math.round(anchor.boxRect.top - 30))
          );

          var hostW = Math.min(needHostW, maxPillWidth);
          var hostH = 26;
          var leftPx = Math.max(
            Math.round(vp.left + 8),
            Math.min(Math.round(vpRightEdge - hostW - 8), Math.round(anchor.boxRect.right - hostW - 8))
          );
          var rightPx = Math.max(8, Math.round(vpRightEdge - (leftPx + hostW)));
          var blockers = collectBlockingControlsAboveComposer(anchor, vp);
          var rightRect = { left: leftPx, top: topPx, right: leftPx + hostW, bottom: topPx + hostH };
          var colRight = hasInteractiveCollision(rightRect, blockers, anchor.boxEl, vp);
          var placedMode = 'right';

          if (colRight.hit) {
            var cardTop = findQuestionCardTopAbove(colRight.matched, anchor.boxRect.top, vp);
            var placedLifted = false;
            var activeMatched = colRight.matched;
            var bestNonInteractiveTop = null;
            for (var attempt = 0; attempt < 3; attempt++) {
              var targetTop;
              if (attempt === 0) {
                targetTop = (typeof cardTop === 'number')
                  ? cardTop
                  : findBannerTopAbove(activeMatched, anchor.boxRect.top, anchor.boxEl, vp);
              } else {
                targetTop = findQuestionCardTopAbove(activeMatched, anchor.boxRect.top, vp);
                if (typeof targetTop !== 'number') {
                  targetTop = findBannerTopAbove(activeMatched, anchor.boxRect.top, anchor.boxEl, vp);
                }
              }
              if (typeof targetTop !== 'number') break;
              var liftedTop = Math.round(targetTop - 34);
              if (liftedTop < Math.round(vp.top + 56) || liftedTop >= topPx) break;
              var liftRect = { left: leftPx, top: liftedTop, right: leftPx + hostW, bottom: liftedTop + hostH };
              var colLift = hasInteractiveCollision(liftRect, blockers, anchor.boxEl, vp);
              if (!colLift.hit) {
                placedMode = 'lifted';
                topPx = liftedTop;
                placedLifted = true;
                break;
              }
              if (!hasInteractiveControlMatch(colLift.matched)) {
                bestNonInteractiveTop = (bestNonInteractiveTop === null)
                  ? liftedTop
                  : Math.min(bestNonInteractiveTop, liftedTop);
              }
              activeMatched = colLift.matched;
            }
            if (!placedLifted) {
              var hasInteractiveHit = (typeof cardTop === 'number') ||
                hasInteractiveControlMatch(colRight.matched) ||
                hasInteractiveControlMatch(activeMatched);
              if (hasInteractiveHit) {
                hideHostOnly();
                return;
              }
              placedMode = 'lifted_banner_fallback';
              if (typeof bestNonInteractiveTop === 'number') {
                topPx = bestNonInteractiveTop;
              }
            }
          }

          var host = existingHost;
          if (!host) {
            host = document.createElement('div');
            host.id = PERM_HOST_ID;
            (document.documentElement || document.body).appendChild(host);
          }
          host.style.setProperty('position', 'fixed', 'important');
          host.style.setProperty('z-index', '2147482000', 'important');
          host.style.setProperty('margin', '0', 'important');
          host.style.setProperty('padding', '0', 'important');
          host.style.setProperty('display', 'block', 'important');
          host.style.setProperty('width', 'auto', 'important');
          host.style.setProperty('max-width', 'none', 'important');
          host.style.setProperty('transform', 'none', 'important');
          host.style.setProperty('left', 'auto', 'important');
          host.style.setProperty('right', rightPx + 'px', 'important');
          host.style.setProperty('top', topPx + 'px', 'important');

          var margin = 10;
          var menuW = Math.round(Math.min(248, Math.max(196, vp.width - margin * 2)));
          var menuLeft = Math.round(Math.max(vp.left + margin, Math.min(vpRightEdge - menuW - margin, leftPx + hostW - menuW)));
          var pillTop = topPx;
          var pillBottom = topPx + 25;
          var spaceAbove = (pillTop - vp.top) - margin - 6;
          var spaceBelow = (vpBottomEdge - pillBottom) - margin - 6;
          var openUp = (spaceAbove >= 165 || spaceAbove >= spaceBelow);
          var maxMenuH = Math.max(110, Math.floor(openUp ? spaceAbove : spaceBelow));
          var vCss = openUp
            ? ('bottom:' + Math.max(8, Math.round(vpBottomEdge - pillTop + 6)) + 'px;')
            : ('top:' + Math.round(pillBottom + 6) + 'px;');

          var sr = host.shadowRoot || host.attachShadow({ mode: 'open' });
          var dark = isDarkThemePage();
          var def = (p && p.defaultPreset) || 'default';
          var pLabels = (p && p.labels) || {};
          var sfTitle = (sf && sf.title) ? String(sf.title) : 'Sidecar File Viewer';
          var isTurbo = (eff === 'turbo');
          var allowFs = !!(sf && sf.allowRemoteFileView);
          var lg = rt && rt.liquidGlass ? rt.liquidGlass : null;
          var lgOn = !!(lg && lg.active === true);
          var lgVar = (lg && lg.variant === 'clear') ? 'clear' : 'regular';
          var lgOsRed = !!(window.matchMedia && window.matchMedia('(prefers-reduced-transparency: reduce)').matches);
          var lgRed = !!(lg && lg.reducedTransparency === true) || lgOsRed;
          var pillMaxW = Math.max(68, maxPillWidth - (showEyeBtn ? 34 : 0));

          var sig = [
            eff,
            def,
            surface,
            dockedAbove ? 1 : 0,
            placedMode,
            pillMaxW,
            sfTitle,
            String(pLabels.thisConversation || ''),
            dark ? 1 : 0,
            state.open ? 1 : 0,
            state.open ? menuW : 0,
            state.open ? menuLeft : 0,
            state.open ? (openUp ? 1 : 0) : 0,
            state.open ? maxMenuH : 0,
            state.open ? Math.round(topPx) : 0,
            showPermPill ? 1 : 0,
            showEyeBtn ? 1 : 0,
            allowFs ? 1 : 0,
            lgOn ? 1 : 0,
            lgVar,
            lgRed ? 1 : 0,
            extSigParts.join(',')
          ].join('|');
          if (sig === state.lastSig && sr.firstChild) {
            return;
          }
          state.lastSig = sig;

          var allItems = [
            {
              id: 'request_review',
              title: 'Request Review',
              desc: pLabels.reviewDesc || 'Every command requires approval.'
            },
            {
              id: 'default',
              title: 'Default',
              desc: pLabels.defaultDesc || 'Ask before sensitive operations.'
            },
            {
              id: 'auto',
              title: 'Auto',
              desc: pLabels.autoDesc || 'Automatically decide if commands run.'
            },
            {
              id: 'turbo',
              title: 'Turbo',
              desc: pLabels.turboDesc || 'Run all commands without restrictions.'
            }
          ];
          var items = (surface === 'cli')
            ? allItems.filter(function(it) { return it.id !== 'auto'; })
            : allItems;

          var menuBg = lgOn
            ? (lgRed
                ? (dark ? 'rgba(28,30,36,0.96)' : 'rgba(252,252,254,0.96)')
                : (lgVar === 'clear'
                    ? (dark ? 'rgba(24,27,36,0.88)' : 'rgba(250,252,255,0.92)')
                    : (dark ? 'rgba(28,31,40,0.92)' : 'rgba(250,252,255,0.95)')))
            : (dark ? '#1f2023' : '#ffffff');
          var bgCard = lgOn
            ? (lgRed
                ? (dark ? 'rgba(32,32,36,0.94)' : 'rgba(252,252,254,0.92)')
                : (lgVar === 'clear'
                    ? (dark ? 'rgba(30,30,34,0.50)' : 'rgba(252,252,254,0.44)')
                    : (dark ? 'rgba(38,38,43,0.74)' : 'rgba(252,252,254,0.72)')))
            : (dark ? '#1f2023' : '#ffffff');
          var borderCard = lgOn
            ? (lgRed
                ? (dark ? 'rgba(255,255,255,0.22)' : 'rgba(0,0,0,0.16)')
                : (dark ? 'rgba(140,184,255,0.38)' : 'rgba(255,255,255,0.78)'))
            : (dark ? 'rgba(255,255,255,0.12)' : 'rgba(0,0,0,0.1)');
          var txtMain = dark ? '#e5e7eb' : '#1f1f1f';
          var txtMuted = dark ? '#9ca3af' : '#5f6368';
          var chipBg = dark ? 'rgba(255,255,255,0.08)' : '#f1f3f4';
          var hoverBg = dark ? 'rgba(255,255,255,0.06)' : 'rgba(0,0,0,0.04)';
          var pillTint = isTurbo ? (dark ? '#fbbf24' : '#d97706') : txtMain;
          var pillBg = lgOn
            ? (isTurbo
                ? (dark ? 'rgba(92,52,16,' + (lgRed ? '0.94' : '0.68') + ')' : 'rgba(254,243,199,' + (lgRed ? '0.96' : '0.74') + ')')
                : bgCard)
            : (isTurbo
                ? (dark ? 'rgba(92,52,16,0.92)' : 'rgba(254,243,199,0.96)')
                : (dark ? 'rgba(42,44,50,0.95)' : 'rgba(241,243,246,0.96)'));
          var pillBorder = (lgOn && !isTurbo)
            ? borderCard
            : (isTurbo
                ? (dark ? 'rgba(251,191,36,0.48)' : 'rgba(217,119,6,0.44)')
                : (dark ? 'rgba(255,255,255,0.16)' : 'rgba(0,0,0,0.13)'));
          var pillShadow = lgOn
            ? (dark
                ? '0 4px 14px rgba(0,0,0,0.42), inset 0 1px 0 rgba(140,184,255,0.28)'
                : '0 4px 12px rgba(15,23,42,0.14), inset 0 1px 0 rgba(255,255,255,0.86)')
            : (dark ? '0 2px 6px rgba(0,0,0,0.34)' : '0 1px 4px rgba(0,0,0,0.10)');
          var menuShadow = lgOn
            ? (dark
                ? '0 14px 36px rgba(0,0,0,0.52), inset 0 1px 0 rgba(140,184,255,0.26)'
                : '0 12px 32px rgba(15,23,42,0.18), inset 0 1px 0 rgba(255,255,255,0.88)')
            : '0 8px 24px rgba(0,0,0,0.18)';
          var lgSheenCss = lgOn
            ? ('background-image:linear-gradient(180deg,' + (dark ? 'rgba(255,255,255,' + (lgRed ? '0.07' : '0.16') + ')' : 'rgba(255,255,255,' + (lgRed ? '0.18' : '0.42') + ')') + ' 0%,rgba(255,255,255,0) 58%);')
            : '';
          var lgBackdropCss = (lgOn && !lgRed)
            ? 'backdrop-filter:blur(10px) saturate(155%);-webkit-backdrop-filter:blur(10px) saturate(155%);isolation:isolate;'
            : (lgOn ? 'isolation:isolate;' : '');

          var eyeBg = allowFs
            ? (lgOn
                ? (dark ? 'rgba(37,99,235,' + (lgRed ? '0.42' : '0.28') + ')' : 'rgba(219,234,254,' + (lgRed ? '0.92' : '0.72') + ')')
                : (dark ? 'rgba(37,99,235,0.24)' : 'rgba(219,234,254,0.96)'))
            : pillBg;
          var eyeBorder = allowFs
            ? (dark ? 'rgba(140,184,255,0.56)' : 'rgba(37,99,235,0.42)')
            : pillBorder;
          var eyeInk = allowFs
            ? (dark ? '#93C5FD' : '#1D4ED8')
            : txtMuted;

          var css =
            ':host{all:initial;font-family:-apple-system,BlinkMacSystemFont,"Segoe UI",Roboto,"Noto Sans TC",sans-serif !important;font-size:12px !important;line-height:1 !important;direction:ltr !important;text-align:left !important;letter-spacing:normal !important;}' +
            '.ag-wrap{position:relative;display:inline-flex;align-items:center;gap:5px;}' +
            '.ag-ext-btn{display:inline-flex;align-items:center;gap:4px;height:25px;padding:0 8px;border:1px solid ' + pillBorder + ';border-radius:999px;background-color:' + pillBg + ';' + lgSheenCss + lgBackdropCss + 'box-shadow:' + pillShadow + ';color:' + txtMain + ';font-size:11px;font-weight:500;line-height:1;cursor:pointer;white-space:nowrap;max-width:92px;box-sizing:border-box;overflow:hidden;}' +
            '.ag-ext-btn:hover{filter:brightness(0.95);}' +
            '.ag-ext-lbl{overflow:hidden;text-overflow:ellipsis;}' +
            '.ag-eye-btn{display:inline-flex;align-items:center;justify-content:center;width:28px;height:25px;padding:0;border:1px solid ' + eyeBorder + ';border-radius:999px;background-color:' + eyeBg + ';' + lgSheenCss + lgBackdropCss + 'box-shadow:' + pillShadow + ';color:' + eyeInk + ';cursor:pointer;box-sizing:border-box;flex:0 0 auto;}' +
            '.ag-eye-btn:hover{filter:brightness(0.95);}' +
            '.ag-pill{display:inline-flex;align-items:center;gap:4px;height:25px;padding:0 9px;border:1px solid ' + pillBorder + ';border-radius:999px;background-color:' + pillBg + ';' + lgSheenCss + lgBackdropCss + 'box-shadow:' + pillShadow + ';color:' + pillTint + ';font-size:11px;font-weight:500;line-height:1;cursor:pointer;white-space:nowrap;max-width:' + pillMaxW + 'px;box-sizing:border-box;}' +
            '.ag-pill:hover{filter:brightness(0.96);}' +
            '.ag-lbl{overflow:hidden;text-overflow:ellipsis;}' +
            '.ag-chev{font-size:9px;opacity:0.75;line-height:1;}' +
            '.ag-backdrop{position:fixed;top:0;right:0;bottom:0;left:0;inset:0;background:transparent;z-index:2147482001;}' +
            '.ag-menu{position:fixed;left:' + menuLeft + 'px;' + vCss + 'width:' + menuW + 'px;max-height:' + maxMenuH + 'px;overflow-y:auto;overscroll-behavior:contain;box-sizing:border-box;background-color:' + menuBg + ';' + lgSheenCss + lgBackdropCss + 'border:1px solid ' + borderCard + ';border-radius:14px;box-shadow:' + menuShadow + ';padding:4px 0;z-index:2147482002;color:' + txtMain + ';}' +
            '.ag-hdr{display:flex;align-items:center;gap:5px;padding:6px 11px;font-size:11px;font-weight:500;color:' + txtMuted + ';border-bottom:1px solid ' + borderCard + ';}' +
            '.ag-item{display:flex;align-items:flex-start;gap:9px;width:100%;box-sizing:border-box;padding:7px 11px;border:none;background:transparent;color:inherit;text-align:left;cursor:pointer;}' +
            '.ag-item:hover,.ag-item.is-sel{background:' + hoverBg + ';}' +
            '.ag-ic{flex:0 0 auto;margin-top:2px;color:' + txtMuted + ';display:flex;}' +
            '.ag-col{flex:1 1 auto;min-width:0;display:flex;flex-direction:column;gap:1px;}' +
            '.ag-rowtop{display:flex;align-items:center;gap:5px;flex-wrap:wrap;}' +
            '.ag-title{font-size:12px;font-weight:500;color:' + txtMain + ';line-height:1.25;}' +
            '.ag-def{font-size:9.5px;padding:1px 5px;border-radius:999px;background:' + chipBg + ';color:' + txtMuted + ';border:1px solid ' + borderCard + ';line-height:1.2;}' +
            '.ag-desc{font-size:10.5px;line-height:1.3;color:' + txtMuted + ';}' +
            '.ag-chk{flex:0 0 auto;width:14px;font-size:13px;color:' + txtMain + ';text-align:right;margin-top:2px;}';

          while (sr.firstChild) sr.removeChild(sr.firstChild);
          var styleEl = document.createElement('style');
          if (typeof window.__agApplyStyleNonce === 'function') window.__agApplyStyleNonce(styleEl);
          styleEl.textContent = css;
          sr.appendChild(styleEl);

          var wrapEl = document.createElement('div');
          wrapEl.className = 'ag-wrap';

          for (var cai = 0; cai < customActions.length; cai++) {
            (function(act) {
              if (!act || !act.pluginId || !act.actionId || !act.label) return;
              var extBtn = document.createElement('button');
              extBtn.type = 'button';
              extBtn.className = 'ag-ext-btn';
              extBtn.setAttribute('aria-label', String(act.label));
              extBtn.appendChild(createIconSvg(String(act.icon || 'extension'), 12));
              var extLbl = document.createElement('span');
              extLbl.className = 'ag-ext-lbl';
              extLbl.textContent = String(act.label);
              extBtn.appendChild(extLbl);
              extBtn.onpointerdown = function(ev) {
                if (ev && ev.preventDefault) ev.preventDefault();
                if (ev && ev.stopPropagation) ev.stopPropagation();
              };
              extBtn.onclick = function(ev) {
                if (ev && ev.preventDefault) ev.preventDefault();
                if (ev && ev.stopPropagation) ev.stopPropagation();
                if (window.AntigravityHost && typeof window.AntigravityHost.dispatchComposerAction === 'function') {
                  window.AntigravityHost.dispatchComposerAction(
                    String(act.pluginId),
                    String(act.actionId),
                    String(act.payload || ''),
                    __agHostTok
                  );
                }
              };
              wrapEl.appendChild(extBtn);
            })(customActions[cai]);
          }

          if (showEyeBtn) {
            var eyeBtn = document.createElement('button');
            eyeBtn.type = 'button';
            eyeBtn.className = 'ag-eye-btn';
            eyeBtn.setAttribute('aria-label', sfTitle);
            eyeBtn.setAttribute('title', sfTitle);
            eyeBtn.appendChild(createIconSvg('request_review', 13));
            eyeBtn.onpointerdown = function(ev) {
              if (ev && ev.preventDefault) ev.preventDefault();
              if (ev && ev.stopPropagation) ev.stopPropagation();
            };
            var fireOpenSidecar = function(ev) {
              if (ev && ev.preventDefault) ev.preventDefault();
              if (ev && ev.stopPropagation) ev.stopPropagation();
              var nowTap = Date.now();
              if (state.lastEyeTapAt && (nowTap - state.lastEyeTapAt) < 400) return;
              state.lastEyeTapAt = nowTap;
              if (state.open) {
                state.open = false;
                syncPermissionUi();
                if (typeof window.__agReportWebOverlayState === 'function') {
                  try { window.__agReportWebOverlayState(); } catch (_) {}
                }
              }
              if (window.AntigravityHost && typeof window.AntigravityHost.requestOpenSidecarFiles === 'function') {
                window.AntigravityHost.requestOpenSidecarFiles(__agHostTok);
              }
            };
            eyeBtn.onclick = fireOpenSidecar;
            wrapEl.appendChild(eyeBtn);
          }

          if (showPermPill) {
            var pillBtn = document.createElement('button');
            pillBtn.type = 'button';
            pillBtn.className = 'ag-pill';
            pillBtn.setAttribute('aria-label', 'Permission Preset');
            pillBtn.appendChild(createIconSvg(eff, 12));

            var pillLbl = document.createElement('span');
            pillLbl.className = 'ag-lbl';
            pillLbl.textContent = labelFor(eff);
            pillBtn.appendChild(pillLbl);

            var pillChev = document.createElement('span');
            pillChev.className = 'ag-chev';
            pillChev.textContent = '\u2304';
            pillBtn.appendChild(pillChev);

            pillBtn.onpointerdown = function(ev) {
              if (ev && ev.preventDefault) ev.preventDefault();
              if (ev && ev.stopPropagation) ev.stopPropagation();
            };
            pillBtn.onclick = function(ev) {
              if (ev && ev.stopPropagation) ev.stopPropagation();
              state.open = !state.open;
              syncPermissionUi();
              if (typeof window.__agReportWebOverlayState === 'function') {
                try { window.__agReportWebOverlayState(); } catch (_) {}
              }
            };
            wrapEl.appendChild(pillBtn);
          }

          if (showPermPill && state.open) {
            var backdrop = document.createElement('div');
            backdrop.className = 'ag-backdrop';
            backdrop.onclick = function(ev) {
              if (ev && ev.stopPropagation) ev.stopPropagation();
              state.open = false;
              syncPermissionUi();
              if (typeof window.__agReportWebOverlayState === 'function') {
                try { window.__agReportWebOverlayState(); } catch (_) {}
              }
            };
            wrapEl.appendChild(backdrop);

            var menuEl = document.createElement('div');
            menuEl.className = 'ag-menu notranslate';
            menuEl.setAttribute('translate', 'no');
            menuEl.setAttribute('role', 'menu');

            var hdrEl = document.createElement('div');
            hdrEl.className = 'ag-hdr';
            var hdrTxt = document.createElement('span');
            hdrTxt.textContent = pLabels.thisConversation || 'This Conversation';
            var hdrInfo = document.createElement('span');
            hdrInfo.textContent = '\u24D8';
            hdrEl.appendChild(hdrTxt);
            hdrEl.appendChild(hdrInfo);
            menuEl.appendChild(hdrEl);

            for (var i = 0; i < items.length; i++) {
              (function(it) {
                var isSel = (eff === it.id);
                var isDef = (def === it.id);
                var rowBtn = document.createElement('button');
                rowBtn.type = 'button';
                rowBtn.className = 'ag-item' + (isSel ? ' is-sel' : '');
                rowBtn.setAttribute('data-preset', it.id);

                var icSpan = document.createElement('span');
                icSpan.className = 'ag-ic';
                icSpan.appendChild(createIconSvg(it.id, 15));
                rowBtn.appendChild(icSpan);

                var colSpan = document.createElement('span');
                colSpan.className = 'ag-col';
                var topRow = document.createElement('span');
                topRow.className = 'ag-rowtop';
                var titleSpan = document.createElement('span');
                titleSpan.className = 'ag-title';
                titleSpan.textContent = it.title;
                topRow.appendChild(titleSpan);
                if (isDef) {
                  var defSpan = document.createElement('span');
                  defSpan.className = 'ag-def';
                  defSpan.textContent = (pLabels.defaultBadge || 'Default') + ' \u24D8';
                  topRow.appendChild(defSpan);
                }
                colSpan.appendChild(topRow);

                var descSpan = document.createElement('span');
                descSpan.className = 'ag-desc';
                descSpan.textContent = it.desc;
                colSpan.appendChild(descSpan);
                rowBtn.appendChild(colSpan);

                var chkSpan = document.createElement('span');
                chkSpan.className = 'ag-chk';
                chkSpan.textContent = isSel ? '\u2713' : '';
                rowBtn.appendChild(chkSpan);

                rowBtn.onclick = function(ev) {
                  if (ev && ev.stopPropagation) ev.stopPropagation();
                  state.open = false;
                  syncPermissionUi();
                  if (typeof window.__agReportWebOverlayState === 'function') {
                    try { window.__agReportWebOverlayState(); } catch (_) {}
                  }
                  if (window.AntigravityHost && typeof window.AntigravityHost.requestPermissionSwitch === 'function') {
                    var targetScope = (surface === 'cli') ? 'cli' : 'conversation';
                    window.AntigravityHost.requestPermissionSwitch(it.id, targetScope, __agHostTok);
                  }
                };
                menuEl.appendChild(rowBtn);
              })(items[i]);
            }
            wrapEl.appendChild(menuEl);
          }

          sr.appendChild(wrapEl);
          if (window.__agWebTranslator && typeof window.__agWebTranslator.onShadowRoot === 'function') {
            try { window.__agWebTranslator.onShadowRoot(sr); } catch (_) {}
          }
        } catch (permErr) {
          try {
            if (!state.loggedErr && window.AntigravityHost && window.AntigravityHost.log) {
              state.loggedErr = true;
              window.AntigravityHost.log(
                'host',
                'ERROR',
                'Permission UI sync failed: ' + (permErr && permErr.message ? permErr.message : String(permErr)),
                __agHostTok
              );
            }
          } catch (_) {}
        }
      }

      window.__agSyncPermissionUi = syncPermissionUi;
      window.addEventListener('ag-plugin-settings', function() { scheduleSync(15); });
      window.addEventListener('resize', function() { scheduleSync(30); });
      window.addEventListener('scroll', function() { scheduleSync(40); }, { capture: true, passive: true });
      window.addEventListener('click', function() {
        scheduleSync(60);
        setTimeout(syncPermissionUi, 220);
      }, { capture: true, passive: true });
      window.addEventListener('pointerup', function() { scheduleSync(80); }, { capture: true, passive: true });
      window.addEventListener('focusin', function() { scheduleSync(40); }, { capture: true, passive: true });
      window.addEventListener('focusout', function() { scheduleSync(60); }, { capture: true, passive: true });
      if (window.visualViewport) {
        window.visualViewport.addEventListener('resize', function() { scheduleSync(20); });
        window.visualViewport.addEventListener('scroll', function() { scheduleSync(20); });
      }
      if (!state.timer) {
        state.timer = setInterval(function() {
          if (typeof document === 'undefined' || document.visibilityState === 'visible') {
            syncPermissionUi();
          }
        }, 1200);
      }
    })();
  """.trimIndent()

  private fun buildLiquidGlassBootstrapRuntimeJs(): String = """
    (function() {
      var LG_STYLE_ID = 'ag-liquid-glass-style';
      var LG_DEFS_ID = 'ag-liquid-glass-defs';
      var LG_FILTER_ID = 'ag-lg-refract-filter';
      if (window.__agLiquidGlass && window.__agLiquidGlass.installed) return;

      var lgState = {
        installed: true,
        active: false,
        lastSig: '',
        lastCss: '',
        cachedMapUrl: '',
        lastCfg: {},
        observer: null,
        obsTimer: 0
      };

      function lgIsDark() {
        if (typeof window.__agIsDarkPage === 'function') return window.__agIsDarkPage();
        try {
          var bg = getComputedStyle(document.body || document.documentElement).backgroundColor || '';
          var m = bg.match(/rgba?\((\d+),\s*(\d+),\s*(\d+)(?:\s*,\s*([\d.]+))?/i);
          if (m && (m[4] === undefined || parseFloat(m[4]) > 0.05)) {
            var lum = (0.299 * parseInt(m[1], 10) + 0.587 * parseInt(m[2], 10) + 0.114 * parseInt(m[3], 10)) / 255;
            return lum < 0.48;
          }
        } catch (_) {}
        return !!(window.matchMedia && window.matchMedia('(prefers-color-scheme: dark)').matches);
      }

      function lgReducedTransparency(cfg) {
        if (cfg && (cfg.reducedTransparency === true || cfg.reducedTransparency === 'true')) return true;
        try {
          return !!(window.matchMedia && window.matchMedia('(prefers-reduced-transparency: reduce)').matches);
        } catch (_) {
          return false;
        }
      }

      function lgSupportsBackdrop() {
        try {
          if (typeof CSS === 'undefined' || typeof CSS.supports !== 'function') return false;
          return CSS.supports('backdrop-filter', 'blur(4px)') || CSS.supports('-webkit-backdrop-filter', 'blur(4px)');
        } catch (_) {
          return false;
        }
      }

      function lgBuildSdfDisplacementUrl() {
        if (lgState.cachedMapUrl) return lgState.cachedMapUrl;
        try {
          var w = 128;
          var h = 64;
          var r = 22;
          var bezel = 14;
          var canvas = document.createElement('canvas');
          canvas.width = w;
          canvas.height = h;
          var ctx = canvas.getContext('2d');
          if (!ctx) return '';
          var img = ctx.createImageData(w, h);
          var data = img.data;
          var cx = w * 0.5;
          var cy = h * 0.5;
          var hw = cx - 2;
          var hh = cy - 2;
          function sdf(px, py) {
            var qx = Math.abs(px - cx) - (hw - r);
            var qy = Math.abs(py - cy) - (hh - r);
            var ox = qx > 0 ? qx : 0;
            var oy = qy > 0 ? qy : 0;
            var inside = qx > qy ? qx : qy;
            if (inside > 0) inside = 0;
            return inside + Math.sqrt(ox * ox + oy * oy) - r;
          }
          for (var y = 0; y < h; y++) {
            for (var x = 0; x < w; x++) {
              var idx = (y * w + x) * 4;
              var d = sdf(x + 0.5, y + 0.5);
              var rr = 128;
              var gg = 128;
              if (d < 0 && d > -bezel) {
                var t = 1 - ((-d) / bezel);
                if (t < 0) t = 0;
                if (t > 1) t = 1;
                var mag = Math.pow(t, 1.6);
                var gx = sdf(x + 1.5, y + 0.5) - sdf(x - 0.5, y + 0.5);
                var gy = sdf(x + 0.5, y + 1.5) - sdf(x + 0.5, y - 0.5);
                var gl = Math.sqrt(gx * gx + gy * gy) || 1;
                var nx = -gx / gl;
                var ny = -gy / gl;
                rr = Math.max(0, Math.min(255, Math.round(128 + nx * mag * 127)));
                gg = Math.max(0, Math.min(255, Math.round(128 + ny * mag * 127)));
              }
              data[idx] = rr;
              data[idx + 1] = gg;
              data[idx + 2] = 128;
              data[idx + 3] = 255;
            }
          }
          ctx.putImageData(img, 0, 0);
          lgState.cachedMapUrl = canvas.toDataURL('image/png');
          return lgState.cachedMapUrl;
        } catch (_) {
          return '';
        }
      }

      function lgSvgEl(tag, attrs) {
        var el = document.createElementNS('http://www.w3.org/2000/svg', tag);
        if (attrs) {
          for (var k in attrs) {
            if (Object.prototype.hasOwnProperty.call(attrs, k)) {
              el.setAttribute(k, String(attrs[k]));
            }
          }
        }
        return el;
      }

      function lgEnsureSvgFilter(scalePx, chromatic) {
        try {
          if (!document || !document.documentElement) return false;
          var mapUrl = lgBuildSdfDisplacementUrl();
          if (!mapUrl) return false;
          var defsSvg = document.getElementById(LG_DEFS_ID);
          if (!defsSvg) {
            defsSvg = lgSvgEl('svg', {
              id: LG_DEFS_ID,
              'aria-hidden': 'true',
              translate: 'no'
            });
            defsSvg.setAttribute('class', 'notranslate');
            defsSvg.style.cssText = 'position:fixed;left:-9999px;top:-9999px;width:0;height:0;pointer-events:none;opacity:0;';
            document.documentElement.appendChild(defsSvg);
          }
          while (defsSvg.firstChild) defsSvg.removeChild(defsSvg.firstChild);
          var defs = lgSvgEl('defs', null);
          var flt = lgSvgEl('filter', {
            id: LG_FILTER_ID,
            x: '0%',
            y: '0%',
            width: '100%',
            height: '100%',
            'color-interpolation-filters': 'sRGB'
          });
          var feImg = lgSvgEl('feImage', {
            href: mapUrl,
            preserveAspectRatio: 'none',
            result: 'map'
          });
          flt.appendChild(feImg);
          flt.appendChild(lgSvgEl('feGaussianBlur', {
            'in': 'map',
            stdDeviation: '0.6',
            result: 'smap'
          }));
          if (chromatic) {
            var sR = (scalePx * 1.12).toFixed(2);
            var sG = scalePx.toFixed(2);
            var sB = (scalePx * 0.88).toFixed(2);
            flt.appendChild(lgSvgEl('feDisplacementMap', { 'in': 'SourceGraphic', in2: 'smap', scale: sR, xChannelSelector: 'R', yChannelSelector: 'G', result: 'dR' }));
            flt.appendChild(lgSvgEl('feColorMatrix', { 'in': 'dR', type: 'matrix', values: '1 0 0 0 0  0 0 0 0 0  0 0 0 0 0  0 0 0 1 0', result: 'cR' }));
            flt.appendChild(lgSvgEl('feDisplacementMap', { 'in': 'SourceGraphic', in2: 'smap', scale: sG, xChannelSelector: 'R', yChannelSelector: 'G', result: 'dG' }));
            flt.appendChild(lgSvgEl('feColorMatrix', { 'in': 'dG', type: 'matrix', values: '0 0 0 0 0  0 1 0 0 0  0 0 0 0 0  0 0 0 1 0', result: 'cG' }));
            flt.appendChild(lgSvgEl('feDisplacementMap', { 'in': 'SourceGraphic', in2: 'smap', scale: sB, xChannelSelector: 'R', yChannelSelector: 'G', result: 'dB' }));
            flt.appendChild(lgSvgEl('feColorMatrix', { 'in': 'dB', type: 'matrix', values: '0 0 0 0 0  0 0 0 0 0  0 0 1 0 0  0 0 0 1 0', result: 'cB' }));
            flt.appendChild(lgSvgEl('feBlend', { 'in': 'cR', in2: 'cG', mode: 'screen', result: 'cRG' }));
            flt.appendChild(lgSvgEl('feBlend', { 'in': 'cRG', in2: 'cB', mode: 'screen' }));
          } else {
            flt.appendChild(lgSvgEl('feDisplacementMap', {
              'in': 'SourceGraphic',
              in2: 'smap',
              scale: scalePx.toFixed(2),
              xChannelSelector: 'R',
              yChannelSelector: 'G'
            }));
          }
          defs.appendChild(flt);
          defsSvg.appendChild(defs);
          return true;
        } catch (_) {
          return false;
        }
      }

      function lgCollectRoots() {
        var roots = [];
        var seenSet = (typeof Set === 'function') ? new Set() : null;
        var seenArr = seenSet ? null : [];
        function addRoot(r) {
          if (!r || (r.host && (r.host.id === 'ag-perm-pill-host' || r.host.id === LG_DEFS_ID))) return;
          if (seenSet) {
            if (seenSet.has(r)) return;
            seenSet.add(r);
          } else {
            if (seenArr.indexOf(r) >= 0) return;
            seenArr.push(r);
          }
          roots.push(r);
          try {
            var count = seenSet ? seenSet.size : seenArr.length;
            var all = r.querySelectorAll ? r.querySelectorAll('*') : [];
            for (var i = 0; i < all.length && count < 320; i++) {
              if (all[i] && all[i].shadowRoot) {
                addRoot(all[i].shadowRoot);
                count = seenSet ? seenSet.size : seenArr.length;
              }
            }
          } catch (_) {}
        }
        if (typeof document !== 'undefined') addRoot(document);
        var early = (typeof window.__agPruneShadowRoots === 'function') ? window.__agPruneShadowRoots() : (window.__agEarlyShadowRoots || []);
        for (var e = 0; e < early.length; e++) {
          if (early[e] && early[e].host && early[e].host.isConnected !== false) addRoot(early[e]);
        }
        return roots;
      }

      function lgTagComposerDocks(roots) {
        lgClearComposerTags(roots);
        for (var ri = 0; ri < roots.length; ri++) {
          try {
            var r = roots[ri];
            if (!r || !r.querySelectorAll) continue;
            var editors = r.querySelectorAll('[contenteditable]:not([contenteditable="false"]), textarea');
            for (var i = 0; i < editors.length; i++) {
              var ed = editors[i];
              if (!ed || (ed.closest && ed.closest('.monaco-editor, .monaco-diff-editor, .xterm, #ag-perm-pill-host'))) continue;
              var cur = ed.parentElement;
              var steps = 0;
              var chosen = null;
              while (cur && steps < 7 && cur !== document.body && cur !== document.documentElement) {
                var rect = cur.getBoundingClientRect ? cur.getBoundingClientRect() : null;
                if (rect && rect.height >= 40 && rect.height <= 320 && rect.width >= 160) {
                  var tag = String(cur.tagName || '').toUpperCase();
                  if (tag === 'FORM') {
                    chosen = cur;
                    break;
                  }
                  var st = typeof getComputedStyle === 'function' ? getComputedStyle(cur) : null;
                  if (st) {
                    var br = parseFloat(st.borderRadius || '0');
                    var btw = parseFloat(st.borderTopWidth || '0');
                    var bg = String(st.backgroundColor || '').trim().toLowerCase();
                    var bgAlpha = 1;
                    if (!bg || bg === 'transparent') {
                      bgAlpha = 0;
                    } else {
                      var mBg = bg.match(/^rgba\(\s*\d+\s*,\s*\d+\s*,\s*\d+\s*,\s*([\d.]+)\s*\)$/);
                      if (mBg) bgAlpha = parseFloat(mBg[1]);
                    }
                    var hasBtns = !isNaN(bgAlpha) && bgAlpha > 0.05 && cur.querySelectorAll && cur.querySelectorAll('button, [role="button"]').length >= 2;
                    if (br >= 8 || btw > 0 || hasBtns) {
                      chosen = cur;
                    }
                  }
                }
                cur = cur.parentElement;
                steps++;
              }
              if (chosen && chosen.setAttribute) {
                chosen.setAttribute('data-ag-lg-composer', '1');
              }
            }
          } catch (_) {}
        }
      }

      function lgClearComposerTags(roots) {
        for (var ri = 0; ri < roots.length; ri++) {
          try {
            var r = roots[ri];
            if (!r || !r.querySelectorAll) continue;
            var tagged = r.querySelectorAll('[data-ag-lg-composer]');
            for (var i = 0; i < tagged.length; i++) {
              tagged[i].removeAttribute('data-ag-lg-composer');
            }
          } catch (_) {}
        }
      }

      function lgClearTopBarTags(roots) {
        for (var ri = 0; ri < roots.length; ri++) {
          try {
            var r = roots[ri];
            if (!r || !r.querySelectorAll) continue;
            var tagged = r.querySelectorAll('[data-ag-lg-topbar]');
            for (var i = 0; i < tagged.length; i++) {
              tagged[i].removeAttribute('data-ag-lg-topbar');
            }
          } catch (_) {}
        }
      }

      function lgTagTopBars(roots) {
        lgClearTopBarTags(roots);
        var vw = window.innerWidth || (document.documentElement ? document.documentElement.clientWidth : 360) || 360;
        for (var ri = 0; ri < roots.length; ri++) {
          try {
            var r = roots[ri];
            if (!r || !r.querySelectorAll) continue;
            var nativeBars = r.querySelectorAll('header, [role="banner"]');
            var hasVisibleNativeBar = false;
            for (var ni = 0; ni < nativeBars.length; ni++) {
              var nb = nativeBars[ni];
              if (!nb || (nb.closest && nb.closest('[role="dialog"], [aria-modal="true"], .monaco-editor, #ag-perm-pill-host'))) continue;
              var nr = nb.getBoundingClientRect ? nb.getBoundingClientRect() : null;
              if (nr && nr.top <= 12 && nr.height >= 32 && nr.height <= 90 && nr.width >= vw * 0.5) {
                hasVisibleNativeBar = true;
                break;
              }
            }
            if (hasVisibleNativeBar) continue;
            var cands = r.querySelectorAll('div, nav, section');
            var chosen = null;
            var bestScore = -1;
            var limit = Math.min(cands.length, 400);
            for (var ci = 0; ci < limit; ci++) {
              var el = cands[ci];
              if (!el || !el.getBoundingClientRect || !el.querySelectorAll) continue;
              if (el.closest && el.closest('[role="dialog"], [aria-modal="true"], .monaco-editor, #ag-perm-pill-host')) continue;
              var cr = el.getBoundingClientRect();
              if (cr.top < -2 || cr.top > 12 || cr.height < 36 || cr.height > 76 || cr.width < vw * 0.85) continue;
              var btnCount = el.querySelectorAll('button, [role="button"], a').length;
              if (btnCount < 2) continue;
              var score = btnCount * 10 - cr.top;
              if (el.parentElement && el.parentElement.getBoundingClientRect) {
                var pr = el.parentElement.getBoundingClientRect();
                if (pr.height >= 36 && pr.height <= 76 && pr.width >= vw * 0.85) {
                  continue;
                }
              }
              if (score > bestScore) {
                bestScore = score;
                chosen = el;
              }
            }
            if (chosen && chosen.setAttribute) {
              chosen.setAttribute('data-ag-lg-topbar', '1');
            }
          } catch (_) {}
        }
      }

      function lgApplyStyleToRoot(root, cssText) {
        try {
          var parent = (root === document) ? (document.head || document.documentElement) : root;
          if (!parent || !root.querySelector) return;
          var el = root.querySelector('#' + LG_STYLE_ID);
          if (!el) {
            el = document.createElement('style');
            el.id = LG_STYLE_ID;
            el.className = 'notranslate';
            el.setAttribute('translate', 'no');
            if (typeof window.__agApplyStyleNonce === 'function') window.__agApplyStyleNonce(el);
            parent.appendChild(el);
          }
          if (el.textContent !== cssText) {
            el.textContent = cssText;
          }
        } catch (_) {}
      }

      function lgBuildCss(cfg) {
        var dark = lgIsDark();
        var clearMode = (cfg && cfg.variant === 'clear');
        var reduced = lgReducedTransparency(cfg);
        var supportsBf = lgSupportsBackdrop();
        var refrOn = !reduced && !(cfg && (cfg.refractionEnabled === false || cfg.refractionEnabled === 'false'));
        var strength = parseFloat((cfg && cfg.refractionStrength !== undefined) ? cfg.refractionStrength : '0.9');
        if (isNaN(strength)) strength = 0.9;
        strength = Math.max(0, Math.min(1.5, strength));
        var chromatic = !reduced && !!(cfg && (cfg.chromaticDispersion === true || cfg.chromaticDispersion === 'true'));
        var scalePx = strength * 14.0;
        var oldDefs = document.getElementById(LG_DEFS_ID);
        if (oldDefs && oldDefs.parentNode) oldDefs.parentNode.removeChild(oldDefs);
        // Keep lgEnsureSvgFilter available without allocating unused canvas PNGs during CSS-only blur rendering.
        void lgEnsureSvgFilter;
        void scalePx;
        void chromatic;
        void refrOn;

        var fillBg = reduced
          ? (dark ? 'rgba(32,32,36,0.94)' : 'rgba(252,252,254,0.92)')
          : (clearMode
              ? (dark ? 'rgba(26,28,36,0.44)' : 'rgba(248,251,255,0.44)')
              : (dark ? 'rgba(32,36,46,0.66)' : 'rgba(248,251,255,0.68)'));
        var fillMenu = reduced
          ? (dark ? 'rgba(32,32,36,0.96)' : 'rgba(252,252,254,0.96)')
          : (clearMode
              ? (dark ? 'rgba(24,27,36,0.88)' : 'rgba(248,251,255,0.90)')
              : (dark ? 'rgba(28,32,42,0.92)' : 'rgba(248,251,255,0.94)'));
        var fillDialog = reduced
          ? (dark ? 'rgba(26,28,34,0.98)' : 'rgba(252,252,254,0.98)')
          : (clearMode
              ? (dark ? 'rgba(22,25,34,0.94)' : 'rgba(250,252,255,0.95)')
              : (dark ? 'rgba(24,28,38,0.96)' : 'rgba(248,251,255,0.97)'));
        var rimColor = reduced
          ? (dark ? 'rgba(255,255,255,0.20)' : 'rgba(0,0,0,0.14)')
          : (dark ? 'rgba(168,204,255,0.42)' : 'rgba(255,255,255,0.86)');
        var sheenTop = dark
          ? ('rgba(255,255,255,' + (reduced ? '0.07' : '0.18') + ')')
          : ('rgba(255,255,255,' + (reduced ? '0.18' : '0.38') + ')');
        var dialogSheenTop = dark
          ? ('rgba(255,255,255,' + (reduced ? '0.05' : '0.08') + ')')
          : ('rgba(255,255,255,' + (reduced ? '0.12' : '0.22') + ')');
        var chromaShadow = chromatic
          ? ', inset 1.5px 0 0 rgba(255,140,140,0.24), inset -1.5px 0 0 rgba(120,190,255,0.26)'
          : '';
        var dropShadow = dark
          ? ('0 10px 28px rgba(0,0,0,0.42), inset 0 1px 0 rgba(168,204,255,0.34), inset 0 -1px 0 rgba(0,0,0,0.22)' + chromaShadow)
          : ('0 10px 26px rgba(15,23,42,0.12), inset 0 1px 0 rgba(255,255,255,0.92), inset 0 -1px 0 rgba(15,23,42,0.06)' + chromaShadow);
        var bfRule = (!reduced && supportsBf)
          ? 'backdrop-filter:blur(12px) saturate(160%) !important;-webkit-backdrop-filter:blur(12px) saturate(160%) !important;'
          : 'backdrop-filter:none !important;-webkit-backdrop-filter:none !important;';

        return [
          ':root{--ag-lg-bg:' + fillBg + ';--ag-lg-rim:' + rimColor + ';--ag-lg-sheen:' + sheenTop + ';}',
          'header:not(.monaco-editor *):not([data-ag-lg-skip="1"]):not([role="dialog"] *):not([role="alertdialog"] *):not([aria-modal="true"] *),[role="banner"]:not(.monaco-editor *):not(header *):not([role="dialog"] *):not([aria-modal="true"] *),[data-ag-lg-topbar="1"],[data-ag-lg-composer="1"]{' +
            'background-color:' + fillBg + ' !important;' +
            'background-image:linear-gradient(180deg,' + sheenTop + ' 0%,rgba(255,255,255,0) 56%) !important;' +
            bfRule +
            'border-color:' + rimColor + ' !important;' +
            'box-shadow:' + dropShadow + ' !important;' +
            'isolation:isolate !important;' +
          '}',
          '[role="menu"]:not(.monaco-editor *),[role="listbox"]:not(.monaco-editor *),[role="tooltip"]:not(.monaco-editor *){' +
            'background-color:' + fillMenu + ' !important;' +
            'background-image:linear-gradient(180deg,' + sheenTop + ' 0%,rgba(255,255,255,0) 48%) !important;' +
            bfRule +
            'border-color:' + rimColor + ' !important;' +
            'box-shadow:' + dropShadow + ' !important;' +
            'isolation:isolate !important;' +
          '}',
          '[role="dialog"]:not(.monaco-editor *):not(.monaco-diff-editor *):not([data-testid*="settings"]):not([data-ag-pt-code-scrim="1"]):not([data-ag-pt-code-sheet="1"]),[role="alertdialog"]:not(.monaco-editor *):not([data-ag-pt-code-scrim="1"]),[aria-modal="true"]:not(.monaco-editor *):not(.monaco-diff-editor *):not([data-testid*="settings"]):not([data-ag-pt-code-scrim="1"]):not([data-ag-pt-code-sheet="1"]){' +
            'background-color:' + fillDialog + ' !important;' +
            'background-image:linear-gradient(180deg,' + dialogSheenTop + ' 0%,rgba(255,255,255,0) 32%) !important;' +
            bfRule +
            'border-color:' + rimColor + ' !important;' +
            'box-shadow:' + dropShadow + ' !important;' +
            'isolation:isolate !important;' +
          '}',
          '.monaco-editor,.monaco-diff-editor,.xterm,pre,code,.prose,.rendered-markdown{' +
            'backdrop-filter:none !important;-webkit-backdrop-filter:none !important;' +
          '}'
        ].join('\n');
      }

      var controller = {
        installed: true,
        disable: function() {
          lgState.active = false;
          lgState.lastSig = '';
          lgState.lastCss = '';
          lgState.cachedMapUrl = '';
          if (lgState.obsTimer) {
            clearTimeout(lgState.obsTimer);
            lgState.obsTimer = 0;
          }
          if (lgState.observer) {
            try { lgState.observer.disconnect(); } catch (_) {}
            lgState.observer = null;
          }
          var roots = lgCollectRoots();
          lgClearComposerTags(roots);
          lgClearTopBarTags(roots);
          for (var i = 0; i < roots.length; i++) {
            try {
              var st = roots[i] && roots[i].querySelector ? roots[i].querySelector('#' + LG_STYLE_ID) : null;
              if (st && st.parentNode) st.parentNode.removeChild(st);
            } catch (_) {}
          }
          try {
            var defs = document.getElementById(LG_DEFS_ID);
            if (defs && defs.parentNode) defs.parentNode.removeChild(defs);
          } catch (_) {}
        },
        apply: function(cfg) {
          if (isExcludedAuthHost()) {
            controller.disable();
            return;
          }
          lgState.active = true;
          lgState.lastCfg = cfg || {};
          var dark = lgIsDark();
          var sig = [
            dark ? 'd' : 'l',
            String(lgState.lastCfg.variant || 'regular'),
            String(lgState.lastCfg.refractionEnabled !== false),
            String(lgState.lastCfg.refractionStrength || '0.9'),
            String(lgState.lastCfg.chromaticDispersion === true),
            String(lgReducedTransparency(lgState.lastCfg))
          ].join('|');
          var roots = lgCollectRoots();
          lgTagComposerDocks(roots);
          lgTagTopBars(roots);
          var cssText = (sig === lgState.lastSig && lgState.lastCss) ? lgState.lastCss : lgBuildCss(lgState.lastCfg);
          lgState.lastSig = sig;
          lgState.lastCss = cssText;
          for (var i = 0; i < roots.length; i++) {
            lgApplyStyleToRoot(roots[i], cssText);
          }
          if (!lgState.observer && typeof MutationObserver === 'function' && typeof document !== 'undefined' && document.documentElement) {
            try {
              lgState.observer = new MutationObserver(function(muts) {
                if (!lgState.active) return;
                var relevant = false;
                for (var mi = 0; mi < muts.length; mi++) {
                  var m = muts[mi];
                  var tgt = m && m.target;
                  if (tgt && (tgt.id === LG_STYLE_ID || tgt.id === 'ag-perm-pill-host')) continue;
                  if (tgt && tgt.closest && tgt.closest('#ag-perm-pill-host')) continue;
                  if (m.type === 'attributes' && (m.attributeName === 'data-ag-lg-composer' || m.attributeName === 'data-ag-lg-topbar')) continue;
                  relevant = true;
                  break;
                }
                if (!relevant || lgState.obsTimer) return;
                lgState.obsTimer = setTimeout(function() {
                  lgState.obsTimer = 0;
                  if (!lgState.active || isExcludedAuthHost()) return;
                  var curRoots = lgCollectRoots();
                  if (!document.getElementById(LG_STYLE_ID) && lgState.lastCss) {
                    lgApplyStyleToRoot(document, lgState.lastCss);
                  }
                  var needsTag = false;
                  for (var ri = 0; ri < curRoots.length; ri++) {
                    var cr = curRoots[ri];
                    if (!cr || !cr.querySelectorAll) continue;
                    var eds = cr.querySelectorAll('[contenteditable]:not([contenteditable="false"]), textarea');
                    for (var ei = 0; ei < eds.length; ei++) {
                      var ed = eds[ei];
                      if (!ed || (ed.closest && ed.closest('.monaco-editor, .monaco-diff-editor, .xterm, #ag-perm-pill-host, [data-ag-lg-composer="1"]'))) continue;
                      needsTag = true;
                      break;
                    }
                    if (needsTag) break;
                  }
                  if (needsTag || !document.querySelector('header, [role="banner"], [data-ag-lg-topbar="1"]')) {
                    lgTagComposerDocks(curRoots);
                    lgTagTopBars(curRoots);
                  }
                  for (var si = 0; si < curRoots.length; si++) {
                    if (lgState.lastCss) lgApplyStyleToRoot(curRoots[si], lgState.lastCss);
                  }
                }, 280);
              });
              lgState.observer.observe(document.documentElement, { childList: true, subtree: true });
            } catch (_) {}
          }
        },
        onShadowRoot: function(sr) {
          if (!lgState.active || !sr || isExcludedAuthHost()) return;
          lgTagComposerDocks([sr]);
          lgTagTopBars([sr]);
          if (lgState.lastCss) lgApplyStyleToRoot(sr, lgState.lastCss);
        }
      };

      window.__agLiquidGlass = controller;
      var lgSyncErrLogged = false;
      function syncLiquidGlassRuntime() {
        try {
          if (isExcludedAuthHost()) {
            controller.disable();
            return;
          }
          var rt = readHostRuntimeState();
          if (!rt || !rt.liquidGlass) return;
          if (!rt.liquidGlass.active) {
            controller.disable();
          } else {
            controller.apply(rt.liquidGlass);
          }
        } catch (lgErr) {
          try {
            if (!lgSyncErrLogged && window.AntigravityHost && window.AntigravityHost.log) {
              lgSyncErrLogged = true;
              window.AntigravityHost.log(
                'host',
                'ERROR',
                'Liquid Glass sync failed: ' + (lgErr && lgErr.message ? lgErr.message : String(lgErr)),
                __agHostTok
              );
            }
          } catch (_) {}
        }
      }
      window.__agSyncLiquidGlassRuntime = syncLiquidGlassRuntime;

      window.addEventListener('ag-plugin-settings', function(ev) {
        var detail = ev && ev.detail ? ev.detail : null;
        var pid = 'builtin.liquid-glass';
        var myCfg = detail && detail[pid] ? detail[pid] : null;
        if (!myCfg) {
          syncLiquidGlassRuntime();
        } else {
          controller.apply(myCfg);
        }
      });
      try {
        if (window.matchMedia) {
          var mq1 = window.matchMedia('(prefers-color-scheme: dark)');
          var mq2 = window.matchMedia('(prefers-reduced-transparency: reduce)');
          if (mq1 && mq1.addEventListener) mq1.addEventListener('change', syncLiquidGlassRuntime);
          if (mq2 && mq2.addEventListener) mq2.addEventListener('change', syncLiquidGlassRuntime);
        }
      } catch (_) {}
    })();
  """.trimIndent()

  private fun buildPowertoolsBootstrapRuntimeJs(): String = """
    (function() {
    var PT_STYLE_ID = 'ag-powertools-mobile-style';
    var PT_GUARD_RE = /(approve|allow|accept|reject|deny|cancel|confirm|run\b|execute|proceed|submit|always\s+allow|grant|trust|核准|允許|接受|拒絕|取消|確認|執行|授權|繼續)/i;
    var PT_STAGE_RE = /\b(?:thought|thinking|reasoning|tool\s+call|command\s+output|step\s+\d+)\b|思考|推理|工具呼叫|指令輸出/i;
    var ptCtrl = window.__agPowertoolsMobile;
    if (!ptCtrl) {
      ptCtrl = {
        __isDocStart: true,
        active: false,
        running: false,
        programmatic: false,
        syncingSplit: false,
        allowingProgrammaticClose: false,
        pushedForSheet: null,
        pushedScrollEl: null,
        pushedScrollDelta: 0,
        pushedReverse: false,
        closingSheetMs: 0,
        timer: 0,
        splitTimer: 0,
        domScanTimer: 0,
        splitPollTimer: 0,
        orphanSweepTimer: 0,
        closeAttemptSeq: 0,
        closeTimers: [],
        lastSplitAppliedMs: 0,
        lastOverlayOpen: null,
        overlayTimer: 0,
        overlayObs: null,
        overlayObsRoot: null,
        observer: null,
        observedRoot: null,
        lastCfg: {},
        lastCssPair: null,
        cfgSig: '',
        loggedKey: '',
        seenInsertReqs: [],
        insertSeq: 0
      };
      window.__agPowertoolsMobile = ptCtrl;
    } else {
      ptCtrl.__isDocStart = true;
      if (typeof ptCtrl.syncingSplit !== 'boolean') ptCtrl.syncingSplit = false;
      if (typeof ptCtrl.allowingProgrammaticClose !== 'boolean') ptCtrl.allowingProgrammaticClose = false;
      if (ptCtrl.pushedForSheet === undefined) ptCtrl.pushedForSheet = null;
      if (ptCtrl.pushedScrollEl === undefined) ptCtrl.pushedScrollEl = null;
      if (typeof ptCtrl.pushedScrollDelta !== 'number') ptCtrl.pushedScrollDelta = 0;
      if (typeof ptCtrl.pushedReverse !== 'boolean') ptCtrl.pushedReverse = false;
      if (typeof ptCtrl.closingSheetMs !== 'number') ptCtrl.closingSheetMs = 0;
      if (typeof ptCtrl.splitTimer !== 'number') ptCtrl.splitTimer = 0;
      if (typeof ptCtrl.splitPollTimer !== 'number') ptCtrl.splitPollTimer = 0;
      if (typeof ptCtrl.orphanSweepTimer !== 'number') ptCtrl.orphanSweepTimer = 0;
      if (typeof ptCtrl.closeAttemptSeq !== 'number') ptCtrl.closeAttemptSeq = 0;
      if (!Array.isArray(ptCtrl.closeTimers)) ptCtrl.closeTimers = [];
      if (typeof ptCtrl.lastSplitAppliedMs !== 'number') ptCtrl.lastSplitAppliedMs = 0;
      if (ptCtrl.lastOverlayOpen === undefined) ptCtrl.lastOverlayOpen = null;
      if (typeof ptCtrl.overlayTimer !== 'number') ptCtrl.overlayTimer = 0;
      if (!ptCtrl.seenInsertReqs) ptCtrl.seenInsertReqs = [];
      if (typeof ptCtrl.insertSeq !== 'number') ptCtrl.insertSeq = 0;
    }

    function ptBool(v, defVal) {
      if (v === undefined || v === null || v === '') return defVal;
      var s = String(v).trim().toLowerCase();
      return s !== 'false' && s !== '0' && s !== 'off';
    }

    function ptNum(v, defVal, minV, maxV) {
      var n = Number(v);
      if (!isFinite(n)) return defVal;
      if (n < minV) n = minV;
      if (n > maxV) n = maxV;
      return Math.round(n);
    }

    function ptTextSample(el) {
      if (!el) return '';
      var aria = el.getAttribute ? String(el.getAttribute('aria-label') || '') : '';
      var title = el.getAttribute ? String(el.getAttribute('title') || '') : '';
      var cls = String(el.className || '');
      var txt = String(el.textContent || '').slice(0, 220);
      return (aria + ' ' + title + ' ' + cls + ' ' + txt).trim();
    }

    function ptIsApprovalOrAction(el) {
      if (!el || el.nodeType !== 1) return true;
      if (el.closest && el.closest('form, [role="dialog"], [role="alertdialog"]')) return true;
      var cur = el;
      var depth = 0;
      while (cur && depth < 4) {
        if (PT_GUARD_RE.test(ptTextSample(cur))) return true;
        cur = cur.parentElement;
        depth++;
      }
      if (el.querySelectorAll) {
        var btns = el.querySelectorAll('button, [role="button"], a[href], input[type="submit"]');
        for (var i = 0; i < btns.length; i++) {
          if (PT_GUARD_RE.test(ptTextSample(btns[i]))) return true;
        }
      }
      return false;
    }

    function ptIsPermHostRoot(r) {
      try {
        return !!(r && r.host && r.host.id === 'ag-perm-pill-host');
      } catch (_) {
        return false;
      }
    }

    function ptIsComposerOrChrome(el) {
      if (!el || !el.closest) return false;
      if (el.closest('#ag-perm-pill-host') || el.closest('#ag-liquid-glass-defs')) return true;
      return !!el.closest('textarea, [contenteditable], header, nav, footer');
    }

    function ptRecordToggleClick(ev) {
      if (ptCtrl.programmatic || !ev || !ev.target || !ev.target.closest) return;
      var sum = ev.target.closest('summary');
      if (sum) {
        var det = sum.closest('details');
        if (det) {
          var willBeOpen = !det.open;
          det.setAttribute('data-ag-pt-user-opened', willBeOpen ? '1' : '0');
        }
        return;
      }
      var btn = ev.target.closest('button[aria-expanded], [role="button"][aria-expanded]');
      if (btn) {
        var wasExpanded = btn.getAttribute('aria-expanded') === 'true';
        btn.setAttribute('data-ag-pt-user-opened', wasExpanded ? '0' : '1');
      }
    }

    function ptIsComposerCandidate(el) {
      if (!el || el.nodeType !== 1) return false;
      var tag = String(el.tagName || '').toUpperCase();
      if (tag === 'TEXTAREA') return !el.disabled && !el.readOnly;
      if (tag === 'INPUT') {
        var t = String(el.type || 'text').toLowerCase();
        if (t !== 'text' && t !== 'search' && t !== 'url' && t !== '') return false;
        return !el.disabled && !el.readOnly;
      }
      if (el.isContentEditable) return true;
      var ce = el.getAttribute ? el.getAttribute('contenteditable') : null;
      if (ce !== null && String(ce).toLowerCase() !== 'false') return true;
      return false;
    }

    function ptRecordFocusTarget(ev) {
      try {
        function isOverlayInput(cand) {
          return !!(cand && cand.closest && cand.closest('.monaco-editor, .monaco-diff-editor, .cm-editor, [vaul-drawer], [data-vaul-drawer], [role="dialog"], [aria-modal="true"], [data-ag-pt-code-sheet="1"]'));
        }
        var path = (ev && typeof ev.composedPath === 'function') ? ev.composedPath() : null;
        if (path && path.length) {
          for (var i = 0; i < path.length; i++) {
            if (ptIsComposerCandidate(path[i])) {
              if (!isOverlayInput(path[i])) window.__agLastComposer = path[i];
              return;
            }
          }
        }
        if (ev && ev.target && ptIsComposerCandidate(ev.target) && !isOverlayInput(ev.target)) {
          window.__agLastComposer = ev.target;
        }
      } catch (_) {}
    }

    function ptCollectRoots() {
      var roots = [];
      var seenSet = (typeof Set === 'function') ? new Set() : null;
      var seenArr = seenSet ? null : [];
      function addRoot(r) {
        if (!r || ptIsPermHostRoot(r)) return;
        if (seenSet) {
          if (seenSet.has(r)) return;
          seenSet.add(r);
        } else {
          if (seenArr.indexOf(r) >= 0) return;
          seenArr.push(r);
        }
        roots.push(r);
        try {
          var count = seenSet ? seenSet.size : seenArr.length;
          var list = r.querySelectorAll ? r.querySelectorAll('*') : [];
          for (var i = 0; i < list.length && count < 320; i++) {
            if (list[i] && list[i].shadowRoot) {
              addRoot(list[i].shadowRoot);
              count = seenSet ? seenSet.size : seenArr.length;
            }
          }
        } catch (_) {}
      }
      if (typeof document !== 'undefined') addRoot(document);
      var early = (typeof window.__agPruneShadowRoots === 'function') ? window.__agPruneShadowRoots() : (window.__agEarlyShadowRoots || []);
      for (var ei = 0; ei < early.length; ei++) {
        if (early[ei] && early[ei].host && early[ei].host.isConnected !== false) addRoot(early[ei]);
      }
      return roots;
    }

    function ptBuildCssPair(cfg) {
      var compact = ptBool(cfg.compactLayout, true);
      var fontScale = ptNum(cfg.fontScale, 100, 80, 130);
      var codeScale = ptNum(cfg.codeFontScale, 92, 75, 120);
      var collapseCode = ptBool(cfg.collapseCodeBlocks, false);
      var ratio = (fontScale / 100).toFixed(3);
      var codeRatio = (codeScale / 100).toFixed(3);

      var docCss = [];
      var srCss = [];
      docCss.push(
        ':root { --ag-pt-font-scale: ' + ratio + '; --ag-pt-code-scale: ' + codeRatio + '; }'
      );
      if (fontScale !== 100) {
        docCss.push(
          ':root { --vscode-font-size: calc(13px * ' + ratio + ') !important; --vscode-markdown-font-size: calc(14px * ' + ratio + ') !important; --font-size-base: calc(14px * ' + ratio + ') !important; }'
        );
      }
      if (codeScale !== 100) {
        docCss.push(
          ':root { --vscode-editor-font-size: calc(13px * ' + codeRatio + ') !important; }'
        );
      }

      if (compact) {
        var compactRules = [
          'article, section, [role="article"], [role="listitem"], [data-message-id], [data-testid*="message"], [data-testid*="turn"], [class*="message"], [class*="turn"], [class*="response"], [class*="assistant"], [class*="user"] { padding-top: 1px !important; padding-bottom: 1px !important; margin-top: 1px !important; margin-bottom: 1px !important; min-height: 0 !important; }',
          'main p, article p, .prose p, .rendered-markdown p, [class*="markdown"] p { margin-top: 0.08em !important; margin-bottom: 0.08em !important; line-height: 1.20 !important; }',
          'article > :first-child, [data-message-id] > :first-child, .prose > :first-child, .rendered-markdown > :first-child, [class*="markdown"] > :first-child, main p:first-child, article p:first-child, .prose p:first-child { margin-top: 0 !important; padding-top: 0 !important; }',
          'article > :last-child, [data-message-id] > :last-child, .prose > :last-child, .rendered-markdown > :last-child, [class*="markdown"] > :last-child, main p:last-child, article p:last-child, .prose p:last-child { margin-bottom: 0 !important; padding-bottom: 0 !important; }',
          'main h1, main h2, main h3, main h4, .prose h1, .prose h2, .prose h3, .rendered-markdown h1, .rendered-markdown h2, .rendered-markdown h3, [class*="markdown"] h1, [class*="markdown"] h2, [class*="markdown"] h3 { margin-top: 0.20em !important; margin-bottom: 0.08em !important; line-height: 1.16 !important; }',
          'main ul, main ol, .prose ul, .prose ol, .rendered-markdown ul, .rendered-markdown ol, [class*="markdown"] ul, [class*="markdown"] ol { margin-top: 0.06em !important; margin-bottom: 0.08em !important; padding-left: 1.0em !important; }',
          'main li, .prose li, .rendered-markdown li, [class*="markdown"] li { margin-top: 0.02em !important; margin-bottom: 0.02em !important; line-height: 1.20 !important; }',
          'main hr, article hr, .prose hr, .rendered-markdown hr, [class*="markdown"] hr { margin-top: 4px !important; margin-bottom: 4px !important; }',
          'main blockquote, .prose blockquote, .rendered-markdown blockquote, [class*="markdown"] blockquote { margin-top: 0.12em !important; margin-bottom: 0.12em !important; padding: 2px 7px !important; }',
          'main pre, .prose pre, .rendered-markdown pre, [class*="markdown"] pre { margin-top: 2px !important; margin-bottom: 2px !important; padding: 4px 6px !important; max-width: 100% !important; overflow-x: auto !important; }',
          'main [class*="gap-3"]:not(textarea):not([contenteditable="true"]), main [class*="gap-4"]:not(textarea):not([contenteditable="true"]), main [class*="gap-5"]:not(textarea):not([contenteditable="true"]), main [class*="gap-6"]:not(textarea):not([contenteditable="true"]), main [class*="gap-8"]:not(textarea):not([contenteditable="true"]), main [class*="gap-10"]:not(textarea):not([contenteditable="true"]), main [class*="gap-12"]:not(textarea):not([contenteditable="true"]) { gap: 2px !important; row-gap: 2px !important; }',
          'main [class*="space-y-2"] > * + *, main [class*="space-y-3"] > * + *, main [class*="space-y-4"] > * + *, main [class*="space-y-5"] > * + *, main [class*="space-y-6"] > * + *, main [class*="space-y-8"] > * + *, main [class*="space-y-10"] > * + *, main [class*="space-y-12"] > * + * { margin-top: 2px !important; }',
          'main [class*="py-3"]:not(textarea):not([contenteditable="true"]), main [class*="py-4"]:not(textarea):not([contenteditable="true"]), main [class*="py-5"]:not(textarea):not([contenteditable="true"]), main [class*="py-6"]:not(textarea):not([contenteditable="true"]), main [class*="py-8"]:not(textarea):not([contenteditable="true"]), main [class*="py-10"]:not(textarea):not([contenteditable="true"]), main [class*="py-12"]:not(textarea):not([contenteditable="true"]) { padding-top: 2px !important; padding-bottom: 2px !important; }',
          'main [class*="pt-3"]:not(textarea):not([contenteditable="true"]), main [class*="pt-4"]:not(textarea):not([contenteditable="true"]), main [class*="pt-5"]:not(textarea):not([contenteditable="true"]), main [class*="pt-6"]:not(textarea):not([contenteditable="true"]), main [class*="pt-8"]:not(textarea):not([contenteditable="true"]) { padding-top: 1px !important; }',
          'main [class*="pb-3"]:not(textarea):not([contenteditable="true"]), main [class*="pb-4"]:not(textarea):not([contenteditable="true"]), main [class*="pb-5"]:not(textarea):not([contenteditable="true"]), main [class*="pb-6"]:not(textarea):not([contenteditable="true"]), main [class*="pb-8"]:not(textarea):not([contenteditable="true"]) { padding-bottom: 1px !important; }',
          'main [class*="px-5"]:not(textarea):not([contenteditable="true"]), main [class*="px-6"]:not(textarea):not([contenteditable="true"]), main [class*="px-8"]:not(textarea):not([contenteditable="true"]) { padding-left: 6px !important; padding-right: 6px !important; }',
          'main [class*="my-3"]:not(textarea):not([contenteditable="true"]), main [class*="my-4"]:not(textarea):not([contenteditable="true"]), main [class*="my-5"]:not(textarea):not([contenteditable="true"]), main [class*="my-6"]:not(textarea):not([contenteditable="true"]), main [class*="my-8"]:not(textarea):not([contenteditable="true"]), main [class*="my-10"]:not(textarea):not([contenteditable="true"]), main [class*="my-12"]:not(textarea):not([contenteditable="true"]) { margin-top: 1px !important; margin-bottom: 1px !important; }',
          'main [class*="mt-3"]:not(textarea):not([contenteditable="true"]), main [class*="mt-4"]:not(textarea):not([contenteditable="true"]), main [class*="mt-5"]:not(textarea):not([contenteditable="true"]), main [class*="mt-6"]:not(textarea):not([contenteditable="true"]), main [class*="mt-8"]:not(textarea):not([contenteditable="true"]), main [class*="mt-10"]:not(textarea):not([contenteditable="true"]), main [class*="mt-12"]:not(textarea):not([contenteditable="true"]) { margin-top: 1px !important; }',
          'main [class*="mb-3"]:not(textarea):not([contenteditable="true"]), main [class*="mb-4"]:not(textarea):not([contenteditable="true"]), main [class*="mb-5"]:not(textarea):not([contenteditable="true"]), main [class*="mb-6"]:not(textarea):not([contenteditable="true"]), main [class*="mb-8"]:not(textarea):not([contenteditable="true"]), main [class*="mb-10"]:not(textarea):not([contenteditable="true"]), main [class*="mb-12"]:not(textarea):not([contenteditable="true"]) { margin-bottom: 1px !important; }',
          'main, .prose, .rendered-markdown, [class*="markdown"] { word-break: break-word !important; overflow-wrap: anywhere !important; max-width: 100% !important; }'
        ];
        docCss.push.apply(docCss, compactRules);
        srCss.push(
          'article, section, [role="article"], [role="listitem"], [data-message-id], [data-testid*="message"], [data-testid*="turn"], [class*="message"], [class*="turn"], [class*="response"] { padding-top: 1px !important; padding-bottom: 1px !important; margin-top: 1px !important; margin-bottom: 1px !important; min-height: 0 !important; }',
          'p { margin-top: 0.08em !important; margin-bottom: 0.08em !important; line-height: 1.20 !important; }',
          'article > :first-child, [data-message-id] > :first-child, .prose > :first-child, .rendered-markdown > :first-child, [class*="markdown"] > :first-child, p:first-child { margin-top: 0 !important; padding-top: 0 !important; }',
          'article > :last-child, [data-message-id] > :last-child, .prose > :last-child, .rendered-markdown > :last-child, [class*="markdown"] > :last-child, p:last-child { margin-bottom: 0 !important; padding-bottom: 0 !important; }',
          '[class*="gap-3"]:not(textarea), [class*="gap-4"]:not(textarea), [class*="gap-5"]:not(textarea), [class*="gap-6"]:not(textarea), [class*="gap-8"]:not(textarea) { gap: 2px !important; row-gap: 2px !important; }',
          '[class*="space-y-3"] > * + *, [class*="space-y-4"] > * + *, [class*="space-y-5"] > * + *, [class*="space-y-6"] > * + *, [class*="space-y-8"] > * + * { margin-top: 2px !important; }',
          '[class*="py-3"]:not(textarea), [class*="py-4"]:not(textarea), [class*="py-5"]:not(textarea), [class*="py-6"]:not(textarea), [class*="py-8"]:not(textarea) { padding-top: 2px !important; padding-bottom: 2px !important; }',
          '[class*="my-3"]:not(textarea), [class*="my-4"]:not(textarea), [class*="my-5"]:not(textarea), [class*="my-6"]:not(textarea), [class*="mt-4"]:not(textarea), [class*="mb-4"]:not(textarea), [class*="mt-6"]:not(textarea), [class*="mb-6"]:not(textarea) { margin-top: 1px !important; margin-bottom: 1px !important; }',
          ':host, .prose, .rendered-markdown, [class*="markdown"] { word-break: break-word !important; overflow-wrap: anywhere !important; max-width: 100% !important; }'
        );
      }

      if (fontScale !== 100) {
        docCss.push(
          'html { font-size: calc(16px * ' + ratio + ') !important; }',
          'body, main { font-size: calc(14px * ' + ratio + ') !important; }'
        );
        srCss.push(':host { font-size: calc(14px * ' + ratio + ') !important; --vscode-font-size: calc(13px * ' + ratio + ') !important; --vscode-markdown-font-size: calc(14px * ' + ratio + ') !important; }');
        var fontRules = [
          '.prose, .prose p, .prose li, .rendered-markdown, .rendered-markdown p, .rendered-markdown li, .interactive-session, .chat-markdown-part, [class*="markdown"], [class*="markdown"] p, [class*="markdown"] li, [data-message-id], [data-message-id] p, [data-message-id] li, article p, article li, [class*="message"] p, [class*="message"] li, blockquote { font-size: calc(14px * ' + ratio + ') !important; line-height: 1.48 !important; }',
          'textarea, [contenteditable="true"], [role="textbox"] { font-size: max(16px, calc(14px * ' + ratio + ')) !important; line-height: 1.42 !important; }',
          '.prose h1, .rendered-markdown h1, [class*="markdown"] h1 { font-size: calc(22px * ' + ratio + ') !important; }',
          '.prose h2, .rendered-markdown h2, [class*="markdown"] h2 { font-size: calc(18px * ' + ratio + ') !important; }',
          '.prose h3, .rendered-markdown h3, [class*="markdown"] h3 { font-size: calc(16px * ' + ratio + ') !important; }'
        ];
        docCss.push.apply(docCss, fontRules);
        srCss.push.apply(srCss, fontRules);
      }

      if (codeScale !== 100) {
        var codeRules = [
          'pre, pre code, code, [class*="code-block"] code, .monaco-editor .view-lines, .monaco-editor .view-line { font-size: calc(13px * ' + codeRatio + ') !important; line-height: 1.42 !important; }'
        ];
        docCss.push.apply(docCss, codeRules);
        srCss.push.apply(srCss, codeRules);
      }

      if (collapseCode) {
        var collapseRules = [
          'pre, pre > code, [class*="code-block"] pre, [class*="codeBlock"] pre, [class*="code-block"] > div:last-child, [class*="codeBlock"] > div:last-child, [class*="syntax-highlighter"], [class*="SyntaxHighlighter"], [class*="shiki"], [data-testid*="code-block"], [class*="language-"] pre, .cm-editor .cm-scroller, article .monaco-editor, [data-message-id] .monaco-editor, .prose .monaco-editor, [class*="markdown"] .monaco-editor { display: block !important; max-height: 200px !important; overflow-y: auto !important; overflow-x: auto !important; overscroll-behavior: contain !important; -webkit-overflow-scrolling: touch !important; }',
          '[data-ag-pt-code-sheet="1"] { position: fixed !important; top: auto !important; bottom: 0 !important; left: 0 !important; right: 0 !important; height: 50vh !important; height: 50dvh !important; max-height: 50vh !important; max-height: 50dvh !important; min-height: 0 !important; width: 100% !important; max-width: 100% !important; padding-bottom: env(safe-area-inset-bottom, 0px) !important; pointer-events: auto !important; overflow-x: hidden !important; overflow-y: auto !important; overscroll-behavior: contain !important; -webkit-overflow-scrolling: touch !important; box-shadow: 0 -8px 28px rgba(0, 0, 0, 0.32) !important; border-top-left-radius: 16px !important; border-top-right-radius: 16px !important; }',
          '[data-ag-pt-code-sheet="1"]:not([data-ag-pt-dragging="1"]) { transform: none !important; }',
          '[data-ag-pt-code-sheet="1"] [vaul-handle], [data-ag-pt-code-sheet="1"] [data-vaul-handle] { touch-action: none !important; }',
          '[data-ag-pt-code-sheet="1"] pre, [data-ag-pt-code-sheet="1"] pre > code, [data-ag-pt-code-sheet="1"] [class*="code-block"] pre, [data-ag-pt-code-sheet="1"] [class*="codeBlock"] pre, [data-ag-pt-code-sheet="1"] [class*="code-block"] > div:last-child, [data-ag-pt-code-sheet="1"] [class*="codeBlock"] > div:last-child, [data-ag-pt-code-sheet="1"] [class*="syntax-highlighter"], [data-ag-pt-code-sheet="1"] [class*="SyntaxHighlighter"], [data-ag-pt-code-sheet="1"] [class*="shiki"], [data-ag-pt-code-sheet="1"] [data-testid*="code-block"], [data-ag-pt-code-sheet="1"] [class*="language-"] pre, [data-ag-pt-code-sheet="1"] .cm-editor .cm-scroller, [data-ag-pt-code-sheet="1"] .monaco-editor { max-height: none !important; }',
          '[data-ag-pt-code-scrim="1"] { pointer-events: none !important; background: transparent !important; background-color: transparent !important; backdrop-filter: none !important; -webkit-backdrop-filter: none !important; transform: none !important; }'
        ];
        docCss.push.apply(docCss, collapseRules);
        docCss.push(
          'html[data-ag-pt-code-split-open="1"], body[data-ag-pt-code-split-open="1"], [data-ag-pt-code-split-open="1"] [data-scroll-locked], [data-ag-pt-code-scroll-unlocked="1"] { overflow-y: auto !important; pointer-events: auto !important; touch-action: pan-y !important; }',
          '[data-ag-pt-code-unblocked="1"] { pointer-events: auto !important; }'
        );
        srCss.push.apply(srCss, collapseRules);
      }

      return { docText: docCss.join('\n'), srText: srCss.join('\n') };
    }

    function ptApplyCompactDom(root, enabled) {
      if (!root || ptIsPermHostRoot(root) || !root.querySelectorAll) return;
      try {
        if (!enabled) {
          var prev = root.querySelectorAll('[data-ag-pt-compact]');
          for (var ri = 0; ri < prev.length; ri++) {
            var pEl = prev[ri];
            var rawKeys = String(pEl.getAttribute('data-ag-pt-compact') || '').split(',');
            for (var ki = 0; ki < rawKeys.length; ki++) {
              if (rawKeys[ki]) pEl.style.removeProperty(rawKeys[ki]);
            }
            pEl.removeAttribute('data-ag-pt-compact');
          }
          return;
        }
        var scope = (root === document) ? (document.querySelector('main') || document.body || document.documentElement) : root;
        if (!scope || !scope.querySelectorAll || typeof getComputedStyle !== 'function') return;
        var els = scope.querySelectorAll('div, section, article, p, ul, ol, li, blockquote, h1, h2, h3, h4, hr');
        var minIdx = Math.max(0, els.length - 480);
        for (var i = els.length - 1; i >= minIdx; i--) {
          var el = els[i];
          if (!el || ptIsComposerOrChrome(el) || (el.getAttribute && el.getAttribute('data-ag-pt-chat-pushed') === '1')) continue;
          var tag = String(el.tagName || '').toUpperCase();
          if (tag === 'BUTTON' || tag === 'INPUT' || tag === 'TEXTAREA' || tag === 'SELECT' || tag === 'SVG' || tag === 'IMG' || tag === 'A') continue;
          var st = getComputedStyle(el);
          if (!st) continue;
          var pos = String(st.position || '').toLowerCase();
          if (pos === 'fixed' || pos === 'sticky') continue;
          var changed = [];
          var ptVal = parseFloat(st.paddingTop);
          var pbVal = parseFloat(st.paddingBottom);
          var mtVal = parseFloat(st.marginTop);
          var mbVal = parseFloat(st.marginBottom);
          var rgVal = parseFloat(st.rowGap);
          var isTurnEdge = (tag === 'P' || tag === 'SECTION' || tag === 'DIV') && el.parentElement;
          var isFirst = isTurnEdge && el.parentElement.firstElementChild === el;
          var isLast = isTurnEdge && el.parentElement.lastElementChild === el;
          if (!isNaN(ptVal) && ptVal >= 8 && ptVal <= 160) {
            el.style.setProperty('padding-top', isFirst ? '0px' : '2px', 'important');
            changed.push('padding-top');
          }
          if (!isNaN(pbVal) && pbVal >= 8 && pbVal <= 160) {
            el.style.setProperty('padding-bottom', isLast ? '0px' : '2px', 'important');
            changed.push('padding-bottom');
          }
          if (!isNaN(mtVal) && mtVal >= 8 && mtVal <= 160) {
            el.style.setProperty('margin-top', isFirst ? '0px' : '2px', 'important');
            changed.push('margin-top');
          }
          if (!isNaN(mbVal) && mbVal >= 8 && mbVal <= 160) {
            el.style.setProperty('margin-bottom', isLast ? '0px' : '2px', 'important');
            changed.push('margin-bottom');
          }
          if (!isNaN(rgVal) && rgVal >= 8 && rgVal <= 160) {
            el.style.setProperty('row-gap', '3px', 'important');
            changed.push('row-gap');
          }
          if (changed.length > 0) {
            var existing = String(el.getAttribute('data-ag-pt-compact') || '');
            var merged = existing ? existing.split(',').concat(changed) : changed;
            var uniq = [];
            for (var ui = 0; ui < merged.length; ui++) {
              if (merged[ui] && uniq.indexOf(merged[ui]) < 0) uniq.push(merged[ui]);
            }
            el.setAttribute('data-ag-pt-compact', uniq.join(','));
          }
        }
      } catch (_) {}
    }

    function ptCapCodeBlocks(root, enabled) {
      if (!root || ptIsPermHostRoot(root) || !root.querySelectorAll) return;
      try {
        var nodes = root.querySelectorAll('pre, [class*="code-block"], [class*="codeBlock"], [class*="shiki"], [class*="SyntaxHighlighter"], [class*="syntax-highlighter"], [data-testid*="code-block"]');
        for (var i = 0; i < nodes.length; i++) {
          var el = nodes[i];
          if (!el || ptIsComposerOrChrome(el)) continue;
          var inSplitSheet = !!(el.closest && el.closest('[data-ag-pt-code-sheet="1"]'));
          var isPromptContainer = ptIsInteractivePromptOrApprovalContainer(el);
          if (enabled && !inSplitSheet && !isPromptContainer) {
            el.setAttribute('data-ag-pt-code-capped', '1');
            el.style.setProperty('max-height', '200px', 'important');
            el.style.setProperty('overflow-y', 'auto', 'important');
            el.style.setProperty('overflow-x', 'auto', 'important');
          } else if (el.getAttribute('data-ag-pt-code-capped') === '1') {
            el.removeAttribute('data-ag-pt-code-capped');
            el.style.removeProperty('max-height');
            el.style.removeProperty('overflow-y');
            el.style.removeProperty('overflow-x');
          }
        }
      } catch (_) {}
    }

    function ptRestoreSheetStyle(sh) {
      if (!sh || !sh.style) return;
      if (sh.hasAttribute('data-ag-pt-sheet-orig-style')) {
        var curDisplay = sh.style.getPropertyValue('display');
        var curDisplayPrio = sh.style.getPropertyPriority('display');
        var origStyle = sh.getAttribute('data-ag-pt-sheet-orig-style') || '';
        if (origStyle) sh.setAttribute('style', origStyle);
        else sh.removeAttribute('style');
        if (curDisplay === 'none') {
          sh.style.setProperty('display', 'none', curDisplayPrio);
        }
        sh.removeAttribute('data-ag-pt-sheet-orig-style');
      }
    }

    function ptRestoreScrimStyle(sc) {
      if (!sc || !sc.style) return;
      if (sc.hasAttribute('data-ag-pt-scrim-orig-style')) {
        var origStyle = sc.getAttribute('data-ag-pt-scrim-orig-style') || '';
        if (origStyle) sc.setAttribute('style', origStyle);
        else sc.removeAttribute('style');
        sc.removeAttribute('data-ag-pt-scrim-orig-style');
      }
    }

    function ptApplyScrimInlineBackup(sc) {
      if (!sc || !sc.style) return;
      if (!sc.hasAttribute('data-ag-pt-scrim-orig-style')) {
        sc.setAttribute('data-ag-pt-scrim-orig-style', sc.getAttribute('style') || '');
      }
      sc.style.setProperty('pointer-events', 'none', 'important');
      sc.style.setProperty('background', 'transparent', 'important');
      sc.style.setProperty('background-color', 'transparent', 'important');
      sc.style.setProperty('background-image', 'none', 'important');
      sc.style.setProperty('backdrop-filter', 'none', 'important');
      sc.style.setProperty('-webkit-backdrop-filter', 'none', 'important');
      sc.style.setProperty('box-shadow', 'none', 'important');
      sc.style.setProperty('border-color', 'transparent', 'important');
      sc.style.setProperty('transform', 'none', 'important');
    }

    function ptGetVisibleComposerTop(vh) {
      var minTop = 0;
      try {
        var roots = ptCollectRoots();
        var checked = [];
        function inspectEd(ed) {
          if (!ed || checked.indexOf(ed) >= 0) return;
          checked.push(ed);
          if (ed.closest && (ed.closest('.monaco-editor') || ed.closest('.cm-editor') || ed.closest('[data-ag-pt-code-sheet="1"]'))) return;
          var r = ed.getBoundingClientRect ? ed.getBoundingClientRect() : null;
          if (!r || r.width < 80 || r.height < 16 || r.bottom < vh * 0.65 || r.top < vh * 0.45) return;
          var topCandidate = r.top;
          var p = ed.parentElement;
          var hops = 0;
          while (p && !ptIsShellContainer(p) && hops < 4) {
            var pr = p.getBoundingClientRect ? p.getBoundingClientRect() : null;
            if (!pr || pr.height > vh * 0.36 || pr.top < vh * 0.45) break;
            if (pr.bottom >= vh * 0.78) topCandidate = Math.min(topCandidate, pr.top);
            p = p.parentElement;
            hops++;
          }
          if (!minTop || topCandidate < minTop) minTop = topCandidate;
        }
        if (window.__agLastComposer) inspectEd(window.__agLastComposer);
        for (var ri = 0; ri < roots.length; ri++) {
          var r = roots[ri];
          if (!r || ptIsPermHostRoot(r) || !r.querySelectorAll) continue;
          var list = r.querySelectorAll('textarea, [contenteditable="true"], [role="textbox"]');
          for (var i = 0; i < list.length; i++) inspectEd(list[i]);
        }
      } catch (_) {}
      return minTop;
    }

    function ptContainsVisibleBottomComposer(el, vh) {
      if (!el || !el.querySelectorAll) return false;
      try {
        var inputs = el.querySelectorAll('textarea, [contenteditable="true"], [role="textbox"]');
        for (var i = 0; i < inputs.length; i++) {
          var ed = inputs[i];
          if (!ed || (ed.closest && (ed.closest('.monaco-editor') || ed.closest('.cm-editor') || ed.closest('[data-ag-pt-code-sheet="1"]')))) continue;
          var r = ed.getBoundingClientRect ? ed.getBoundingClientRect() : null;
          if (r && r.width >= 80 && r.height >= 16 && r.height <= vh * 0.36 && r.top >= vh * 0.55 && r.bottom >= vh * 0.75) {
            return true;
          }
        }
      } catch (_) {}
      return false;
    }

    function ptElementDepth(el) {
      var d = 0;
      var cur = el;
      while (cur && d < 32) {
        cur = cur.parentElement;
        d++;
      }
      return d;
    }

    function ptFindChatScrollContainer(sheet) {
      if (typeof document === 'undefined' || typeof getComputedStyle !== 'function') return null;
      var vw = window.innerWidth || 360;
      var vh = window.innerHeight || 720;
      var roots = ptCollectRoots();
      var best = null;
      var bestScore = -1;
      var bestDepth = -1;
      for (var ri = 0; ri < roots.length; ri++) {
        var r = roots[ri];
        if (!r || ptIsPermHostRoot(r) || !r.querySelectorAll) continue;
        var list = r.querySelectorAll('div, main, section, ul, ol');
        var lim = Math.min(list.length, 360);
        for (var i = 0; i < lim; i++) {
          var el = list[i];
          if (!el || ptIsShellContainer(el) || el === sheet) continue;
          if (sheet && ((sheet.contains && sheet.contains(el)) || (el.contains && el.contains(sheet)))) continue;
          if (el.getAttribute && el.getAttribute('data-ag-pt-code-scrim') === '1') continue;
          if (ptIsComposerOrChrome(el)) continue;
          var st = getComputedStyle(el);
          if (!st || st.display === 'none' || st.visibility === 'hidden') continue;
          var ovY = String(st.overflowY || '').toLowerCase();
          var hasOverflow = el.scrollHeight > (el.clientHeight + 20);
          var isScrollableStyle = (ovY === 'auto' || ovY === 'scroll' || ovY === 'overlay');
          if (!isScrollableStyle && (!hasOverflow || ovY === 'hidden')) continue;
          var rect = el.getBoundingClientRect ? el.getBoundingClientRect() : null;
          if (!rect || rect.width < vw * 0.65 || rect.height < vh * 0.28 || rect.top >= vh * 0.48) continue;
          if (ptContainsMainChatComposer(el, false) || ptContainsVisibleBottomComposer(el, vh)) continue;
          var score = 0;
          if (el.scrollHeight > (el.clientHeight + 16)) score += 1200;
          if (el.querySelector && el.querySelector('article, [data-message-id], .prose, .rendered-markdown, [class*="markdown"], p')) score += 600;
          if (isScrollableStyle) score += 300;
          var depth = ptElementDepth(el);
          if (score > bestScore || (score === bestScore && depth > bestDepth)) {
            best = el;
            bestScore = score;
            bestDepth = depth;
          }
        }
      }
      return best;
    }

    function ptSaveAndAddBottomPad(el, extraPx) {
      if (!el || !el.style || typeof getComputedStyle !== 'function') return;
      if (!el.hasAttribute('data-ag-pt-chat-pad-orig')) {
        var origVal = el.style.getPropertyValue('padding-bottom') || '';
        var origPrio = el.style.getPropertyPriority('padding-bottom') || '';
        el.setAttribute('data-ag-pt-chat-pad-orig', origVal + '|' + origPrio);
      }
      var curPad = parseFloat(getComputedStyle(el).paddingBottom || '0');
      if (isNaN(curPad) || curPad < 0) curPad = 0;
      el.style.setProperty('padding-bottom', Math.round(curPad + extraPx) + 'px', 'important');
      el.setAttribute('data-ag-pt-chat-pushed', '1');
    }

    function ptRestoreChatPush() {
      try {
        var sc = ptCtrl.pushedScrollEl;
        var delta = ptCtrl.pushedScrollDelta || 0;
        var rev = !!ptCtrl.pushedReverse;
        if (sc && sc.isConnected !== false && delta) {
          sc.scrollTop = rev ? (sc.scrollTop + delta) : Math.max(0, sc.scrollTop - delta);
        }
        var roots = ptCollectRoots();
        for (var ri = 0; ri < roots.length; ri++) {
          var r = roots[ri];
          if (!r || !r.querySelectorAll) continue;
          var pushedEls = r.querySelectorAll('[data-ag-pt-chat-pushed="1"], [data-ag-pt-chat-pad-orig]');
          for (var i = 0; i < pushedEls.length; i++) {
            var el = pushedEls[i];
            if (!el || !el.style) continue;
            if (el.hasAttribute('data-ag-pt-chat-pad-orig')) {
              var raw = String(el.getAttribute('data-ag-pt-chat-pad-orig') || '');
              var sep = raw.lastIndexOf('|');
              var origVal = sep >= 0 ? raw.slice(0, sep) : raw;
              var origPrio = sep >= 0 ? raw.slice(sep + 1) : '';
              if (origVal) el.style.setProperty('padding-bottom', origVal, origPrio);
              else el.style.removeProperty('padding-bottom');
              el.removeAttribute('data-ag-pt-chat-pad-orig');
            } else {
              el.style.removeProperty('padding-bottom');
            }
            el.removeAttribute('data-ag-pt-chat-pushed');
          }
        }
      } catch (_) {}
      ptCtrl.pushedForSheet = null;
      ptCtrl.pushedScrollEl = null;
      ptCtrl.pushedScrollDelta = 0;
      ptCtrl.pushedReverse = false;
    }

    function ptPushChatAboveSheet(sheet) {
      if (!sheet || ptCtrl.pushedForSheet === sheet) return;
      if (ptCtrl.pushedForSheet && ptCtrl.pushedForSheet !== sheet) {
        ptRestoreChatPush();
      }
      var scroller = ptFindChatScrollContainer(sheet);
      if (!scroller) return;
      var vh = window.innerHeight || 720;
      var sheetRect = sheet.getBoundingClientRect ? sheet.getBoundingClientRect() : null;
      var effectiveSheetTop = (sheetRect && sheetRect.top >= vh * 0.35 && sheetRect.top <= vh * 0.62) ? sheetRect.top : Math.round(vh * 0.50);
      var scrollerRect = scroller.getBoundingClientRect ? scroller.getBoundingClientRect() : null;
      var composerTop = ptGetVisibleComposerTop(vh);
      var scrollerBottom = scrollerRect ? scrollerRect.bottom : Math.round(vh * 0.90);
      var visibleChatBottom = (composerTop > vh * 0.45 && composerTop < scrollerBottom) ? composerTop : scrollerBottom;
      var pushPx = Math.round(visibleChatBottom - effectiveSheetTop) + 14;
      if (pushPx < 24) pushPx = Math.round(vh * 0.30);
      var maxPush = Math.round(vh * 0.58);
      if (pushPx > maxPush) pushPx = maxPush;

      var scSt = typeof getComputedStyle === 'function' ? getComputedStyle(scroller) : null;
      var isColRev = scSt && String(scSt.flexDirection || '').toLowerCase() === 'column-reverse';
      var beforeMax = Math.max(0, scroller.scrollHeight - scroller.clientHeight);
      ptSaveAndAddBottomPad(scroller, pushPx);
      var afterMax = Math.max(0, scroller.scrollHeight - scroller.clientHeight);
      var firstChild = scroller.firstElementChild;
      if (afterMax < beforeMax + Math.min(pushPx, 40) && firstChild && !ptContainsMainChatComposer(firstChild, false) && !ptIsComposerOrChrome(firstChild)) {
        ptSaveAndAddBottomPad(firstChild, pushPx);
      }
      var prevTop = scroller.scrollTop;
      scroller.scrollTop = isColRev ? (prevTop - pushPx) : (prevTop + pushPx);
      var actualDelta = isColRev ? (prevTop - scroller.scrollTop) : (scroller.scrollTop - prevTop);
      ptCtrl.pushedForSheet = sheet;
      ptCtrl.pushedScrollEl = scroller;
      ptCtrl.pushedScrollDelta = actualDelta;
      ptCtrl.pushedReverse = !!isColRev;

      var scheduleRaf = typeof requestAnimationFrame === 'function' ? requestAnimationFrame : function(cb) { return setTimeout(cb, 20); };
      scheduleRaf(function() {
        try {
          if (ptCtrl.pushedForSheet !== sheet || scroller.isConnected === false) return;
          if ((ptCtrl.pushedScrollDelta || 0) < (pushPx - 16)) {
            var rem = pushPx - (ptCtrl.pushedScrollDelta || 0);
            var p2 = scroller.scrollTop;
            scroller.scrollTop = isColRev ? (p2 - rem) : (p2 + rem);
            var d2 = isColRev ? (p2 - scroller.scrollTop) : (scroller.scrollTop - p2);
            if (d2 > 0) ptCtrl.pushedScrollDelta = (ptCtrl.pushedScrollDelta || 0) + d2;
          }
        } catch (_) {}
      });
    }

    function ptClearCodeViewerSplit(restoreInert) {
      if (typeof document === 'undefined') return;
      try {
        ptRestoreChatPush();
        var hasOpenDialog = false;
        var roots = ptCollectRoots();
        if (restoreInert) {
          for (var dri = 0; dri < roots.length && !hasOpenDialog; dri++) {
            var dr = roots[dri];
            if (!dr || ptIsPermHostRoot(dr) || !dr.querySelectorAll) continue;
            var remList = dr.querySelectorAll('[role="dialog"], [aria-modal="true"], [data-state="open"][role="dialog"]');
            for (var rdi = 0; rdi < remList.length; rdi++) {
              var rd = remList[rdi];
              if (!rd || (rd.getAttribute && rd.getAttribute('data-ag-pt-code-sheet') === '1')) continue;
              if (ptIsGenericOverlayVisible(rd) && !ptIsOrphanedBlankDrawer(rd)) {
                hasOpenDialog = true;
                break;
              }
            }
          }
        }
        for (var ri = 0; ri < roots.length; ri++) {
          var r = roots[ri];
          if (!r || !r.querySelectorAll) continue;
          var sheets = r.querySelectorAll('[data-ag-pt-code-sheet], [data-ag-pt-sheet-orig-style], [data-ag-pt-dragging]');
          for (var si = 0; si < sheets.length; si++) {
            var sh = sheets[si];
            ptRestoreSheetStyle(sh);
            sh.removeAttribute('data-ag-pt-code-sheet');
            sh.removeAttribute('data-ag-pt-dragging');
          }
          var scrims = r.querySelectorAll('[data-ag-pt-code-scrim], [data-ag-pt-scrim-orig-style]');
          for (var ci = 0; ci < scrims.length; ci++) {
            ptRestoreScrimStyle(scrims[ci]);
            scrims[ci].removeAttribute('data-ag-pt-code-scrim');
          }
          var unblocked = r.querySelectorAll('[data-ag-pt-code-unblocked]');
          for (var ui = 0; ui < unblocked.length; ui++) unblocked[ui].removeAttribute('data-ag-pt-code-unblocked');
          var scrollUnlocked = r.querySelectorAll('[data-ag-pt-code-scroll-unlocked]');
          for (var sui = 0; sui < scrollUnlocked.length; sui++) scrollUnlocked[sui].removeAttribute('data-ag-pt-code-scroll-unlocked');
          var hadInert = r.querySelectorAll('[data-ag-pt-had-inert="1"]');
          for (var ii = 0; ii < hadInert.length; ii++) {
            if (restoreInert && hasOpenDialog) hadInert[ii].setAttribute('inert', '');
            hadInert[ii].removeAttribute('data-ag-pt-had-inert');
          }
        }
        if (document.documentElement) document.documentElement.removeAttribute('data-ag-pt-code-split-open');
        if (document.body) document.body.removeAttribute('data-ag-pt-code-split-open');
        if (typeof ptReportOverlayState === 'function') ptReportOverlayState();
      } catch (_) {}
    }

    function ptIsElementVisible(el) {
      if (!el || el.isConnected === false) return false;
      try {
        if (typeof getComputedStyle === 'function') {
          var st = getComputedStyle(el);
          if (!st || st.display === 'none' || st.visibility === 'hidden' || parseFloat(st.opacity || '1') <= 0.01) return false;
        }
        var r = el.getBoundingClientRect ? el.getBoundingClientRect() : null;
        return !!(r && r.width >= 120 && r.height >= 120);
      } catch (_) {
        return false;
      }
    }

    function ptIsSmallCodeNodeVisible(el) {
      if (!el || el.isConnected === false) return false;
      try {
        if (typeof getComputedStyle === 'function') {
          var st = getComputedStyle(el);
          if (!st || st.display === 'none' || st.visibility === 'hidden' || parseFloat(st.opacity || '1') <= 0.01) return false;
        }
        var r = el.getBoundingClientRect ? el.getBoundingClientRect() : null;
        return !!(r && r.width >= 60 && r.height >= 32);
      } catch (_) {
        return false;
      }
    }

    function ptIsShellContainer(el) {
      if (!el || el.nodeType !== 1) return true;
      var tag = String(el.tagName || '').toUpperCase();
      if (tag === 'HTML' || tag === 'BODY' || tag === 'MAIN') return true;
      var id = String(el.id || '');
      return id === 'root' || id === 'app' || id === '__next' || id === 'ag-perm-pill-host' || id === 'ag-liquid-glass-defs';
    }

    var PT_CODE_FILE_EXT_RE = /\.(xml|kt|kts|java|ts|tsx|js|jsx|mjs|cjs|py|cs|csproj|sln|json|md|css|scss|less|html|htm|go|rs|cpp|cc|c|h|hpp|yaml|yml|toml|sh|bash|zsh|ps1|bat|cmd|gradle|sql|txt|dart|swift|rb|php|vue|svelte|proto|ini|cfg|conf|env|lock|log|diff|patch)\b|\b(?:Dockerfile|Makefile|CMakeLists\.txt|Procfile|Gemfile|Podfile)\b/i;
    var PT_CHAT_INPUT_HINT_RE = /(ask\s+anything|message|prompt|傳送任何問題|提問任何問題|輸入訊息)/i;

    function ptContainsMainChatComposer(el, hasStrongCodeNodes) {
      if (!el || !el.querySelectorAll) return false;
      var activeComposer = window.__agLastComposer || null;
      var inputs = el.querySelectorAll('textarea, [contenteditable="true"], [role="textbox"]');
      for (var i = 0; i < inputs.length; i++) {
        var ed = inputs[i];
        if (!ed) continue;
        if (ed.closest && (ed.closest('.monaco-editor') || ed.closest('.cm-editor'))) continue;
        if (activeComposer && (ed === activeComposer || (ed.contains && ed.contains(activeComposer)))) return true;
        if (!hasStrongCodeNodes) {
          var hint = (ed.getAttribute ? (String(ed.getAttribute('placeholder') || '') + ' ' + String(ed.getAttribute('aria-label') || '')) : '').trim();
          if (hint && PT_CHAT_INPUT_HINT_RE.test(hint)) return true;
        }
      }
      return false;
    }

    var PT_PROMPT_PHRASE_RE = /(?:allow\s+(?:running\s+this\s+command(?:\s+outside\s+the\s+sandbox)?|using\s+this\s+mcp\s+tool|a\s+one-time\s+administrator|the\s+browser\s+agent\s+to\s+download|reading\s+this\s+url|executing\s+actions\s+on\s+this\s+url|access\s+to\s+this\s+resource|read(?:\/write)?\s+access|write\s+access|executing\s+this\s+command|network\s+access)|waiting\s+for\s+your\s+approval|agent\s+needs\s+permission|the\s+agent\s+has\s+questions?\s+for\s+you|click\s+to\s+respond\s+to\s+the\s+questions?|blocked\s+on\s+your\s+input|waiting\s+for\s+(?:your|user)\s+input|cancel\s+questionnaire|是否允許|是否允许|等待您的核准|代理需要權限|代理需要权限|代理向您提出了|按一下回答問題|等待您的輸入|正在等待.*輸入|取消問卷|權限請求|請求權限|詢問權限)/i;
    var PT_PROMPT_OPTION_RE = /(?:yes[,\s]+(?:and\s+)?(?:always\s+)?allow|allow\s+(?:this\s+time|once|in\s+this\s+conversation|always|for\s+this\s+session)|always\s+allow|accept\s+(?:this\s+)?step|是[，,\s]*(?:這次|本次|僅|只)?允許|是[，,\s]*(?:这次|本次|仅|只)?允许|是[，,\s]*並(?:在此對話中)?一律允許|是[，,\s]*并(?:在此对话中)?一律允许|一律允許|一律允许|僅允許本次|仅允许本次|接受此步驟|接受此步骤|はい[、,\s]*.*許可|常に許可|今回のみ許可|예[,\s]*.*허용|항상\s*허용|이번만\s*허용)/i;
    var PT_PROMPT_SHORT_BTN_RE = /^(?:\d+\s+)?(?:submit|approve|allow|accept|reject|deny|decline|confirm|grant|don't\s+allow|do\s+not\s+allow|cancel\s+questionnaire|提交|送出|核准|批准|允許|允许|接受|拒絕|拒绝|確認|确认|授權|授权|不允許|不允许|承認|許可|拒否|送信|승인|허용|거부|제출|확인)$|^\d+\s+(?:no|yes|否|是|いいえ|はい|아니요|예)$/i;
    var PT_PROMPT_TESTID_RE = /(?:permission|approval|approve|consent|questionnaire|confirm-action|command-approval|tool-approval)/i;
    var PT_CODE_NODE_CLS_RE = /\b(?:monaco-editor|monaco-diff-editor|view-lines|lines-content|cm-editor|cm-scroller|cm-content|cm-gutters|shiki|SyntaxHighlighter|syntax-highlighter)\b|code-block|codeBlock|code-view|codeView|diff-view|diffView/i;
    var PT_CODE_NODE_TID_RE = /(?:editor|code|file-view|diff)/i;

    function ptIsCodeContentNode(el) {
      if (!el || el.nodeType !== 1) return false;
      var tag = String(el.tagName || '').toUpperCase();
      if (tag === 'PRE' || tag === 'CODE' || tag === 'SCRIPT' || tag === 'STYLE' || tag === 'SVG' || tag === 'NOSCRIPT' || tag === 'TEXTAREA') {
        return true;
      }
      if (el.getAttribute) {
        var role = String(el.getAttribute('role') || '').toLowerCase();
        if (role === 'code' || role === 'tablist') return true;
        var tid = String(el.getAttribute('data-testid') || '');
        if (tid && PT_CODE_NODE_TID_RE.test(tid) && !PT_PROMPT_TESTID_RE.test(tid)) return true;
      }
      var cls = (typeof el.className === 'string') ? el.className : String((el.getAttribute && el.getAttribute('class')) || '');
      return !!(cls && PT_CODE_NODE_CLS_RE.test(cls));
    }

    function ptIsInsideCodeContentNode(el, boundary) {
      var cur = el ? el.parentElement : null;
      var hops = 0;
      while (cur && cur !== boundary && hops < 24) {
        if (ptIsCodeContentNode(cur)) return true;
        cur = cur.parentElement;
        hops++;
      }
      return false;
    }

    function ptHasStrongEditorOrFileTabShell(el) {
      if (!el || el.nodeType !== 1 || !el.querySelector) return false;
      try {
        if (el.querySelector('.monaco-editor, .monaco-diff-editor, .view-lines, .lines-content, .cm-editor, .cm-scroller, .cm-gutters, [data-testid*="editor"], [data-testid*="file-view"], [data-testid*="diff"]')) {
          return true;
        }
        var tabs = el.querySelectorAll ? el.querySelectorAll('[role="tab"], [role="tablist"] button') : [];
        if (tabs && tabs.length > 0) {
          var tLim = Math.min(tabs.length, 24);
          for (var ti = 0; ti < tLim; ti++) {
            var tabTxt = String(tabs[ti].textContent || '').replace(/\s+/g, ' ').trim();
            if (tabTxt && tabTxt.length <= 120 && PT_CODE_FILE_EXT_RE.test(tabTxt)) return true;
          }
          if (el.querySelector('[role="tablist"] [role="tab"]')) {
            var codeNodes = el.querySelectorAll('pre, code');
            for (var ci = 0; ci < Math.min(codeNodes.length, 16); ci++) {
              if (ptIsSmallCodeNodeVisible(codeNodes[ci])) return true;
            }
          }
        }
      } catch (_) {}
      return false;
    }

    function ptIsChatFeedContainer(el) {
      if (!el || el.nodeType !== 1) return false;
      if (el.getAttribute && (
        el.getAttribute('role') === 'dialog' ||
        el.getAttribute('role') === 'alertdialog' ||
        el.getAttribute('aria-modal') === 'true' ||
        el.hasAttribute('vaul-drawer') ||
        el.hasAttribute('data-vaul-drawer')
      )) return false;
      if ((el.getAttribute && el.getAttribute('data-ag-pt-chat-pushed') === '1') || el === ptCtrl.pushedScrollEl) return true;
      try {
        if (typeof getComputedStyle === 'function') {
          var st = getComputedStyle(el);
          var ovY = st ? String(st.overflowY || '').toLowerCase() : '';
          var isScrollable = (ovY === 'auto' || ovY === 'scroll' || ovY === 'overlay') && (el.scrollHeight > el.clientHeight + 24);
          if (isScrollable) {
            var vh = window.innerHeight || 720;
            var rect = el.getBoundingClientRect ? el.getBoundingClientRect() : null;
            if (rect && rect.height >= vh * 0.45 && el.querySelectorAll && el.querySelectorAll('article, [data-message-id], .prose, .rendered-markdown, p').length >= 3) {
              if (!el.querySelector('[role="radiogroup"], [role="radio"], input[type="radio"]')) return true;
            }
          }
        }
      } catch (_) {}
      return false;
    }

    function ptIsInteractivePromptOrApprovalContainer(el) {
      if (!el || el.nodeType !== 1 || ptIsShellContainer(el)) return false;
      if (ptIsChatFeedContainer(el)) return false;
      try {
        if (el.getAttribute) {
          if (el.getAttribute('role') === 'alertdialog') return true;
          var selfTid = String(el.getAttribute('data-testid') || '');
          if (selfTid && PT_PROMPT_TESTID_RE.test(selfTid)) return true;
        }
        if (el.querySelectorAll) {
          var formCtls = el.querySelectorAll('[role="radiogroup"], [role="radio"], input[type="radio"], form button[type="submit"], form input[type="submit"]');
          var formLim = Math.min(formCtls.length, 24);
          for (var fi = 0; fi < formLim; fi++) {
            var fc = formCtls[fi];
            if (fc && !ptIsCodeContentNode(fc) && !ptIsInsideCodeContentNode(fc, el)) return true;
          }
          var isEditorShell = ptHasStrongEditorOrFileTabShell(el);
          var btns = el.querySelectorAll('button, [role="button"], [role="option"], [role="menuitemradio"], [role="checkbox"], input[type="submit"], input[type="button"], [tabindex="0"]');
          var btnLim = Math.min(btns.length, 64);
          for (var bi = 0; bi < btnLim; bi++) {
            var b = btns[bi];
            if (!b || ptIsCodeContentNode(b) || ptIsInsideCodeContentNode(b, el)) continue;
            if (b.closest && b.closest('[role="tab"], [role="tablist"]')) continue;
            var bTag = String(b.tagName || '').toUpperCase();
            var bRole = b.getAttribute ? String(b.getAttribute('role') || '').toLowerCase() : '';
            var isNativeCtl = (bTag === 'BUTTON' || bTag === 'INPUT' || bRole === 'button' || bRole === 'option' || bRole === 'menuitemradio' || bRole === 'checkbox');
            if (!isNativeCtl) {
              if (bRole === 'dialog' || bRole === 'tabpanel' || (b.hasAttribute && (b.hasAttribute('vaul-drawer') || b.hasAttribute('data-vaul-drawer')))) continue;
              if (b.querySelector && b.querySelector('pre, .monaco-editor, .monaco-diff-editor, .cm-editor, [role="tablist"], [role="tabpanel"]')) continue;
            }
            var bTid = b.getAttribute ? String(b.getAttribute('data-testid') || '') : '';
            var bAriaRaw = b.getAttribute ? String(b.getAttribute('aria-label') || '') : '';
            if (bTid && PT_PROMPT_TESTID_RE.test(bTid)) return true;
            if (bAriaRaw && !isEditorShell && !PT_CODE_FILE_EXT_RE.test(bAriaRaw) && PT_PROMPT_TESTID_RE.test(bAriaRaw)) return true;
            var norm = String(b.textContent || '').replace(/\s+/g, ' ').trim();
            if (norm) {
              var head = norm.slice(0, 180);
              if (PT_PROMPT_OPTION_RE.test(head) || PT_PROMPT_PHRASE_RE.test(head)) return true;
              if (!isEditorShell && norm.length <= 42 && PT_PROMPT_SHORT_BTN_RE.test(norm)) return true;
            }
            if (bAriaRaw) {
              var aria = bAriaRaw.replace(/\s+/g, ' ').trim().slice(0, 180);
              if (aria) {
                if (PT_PROMPT_OPTION_RE.test(aria) || PT_PROMPT_PHRASE_RE.test(aria)) return true;
                if (!isEditorShell && aria.length <= 42 && PT_PROMPT_SHORT_BTN_RE.test(aria)) return true;
              }
            }
          }
          if (isEditorShell) return false;
        }
        var stack = [];
        var rootKids = el.childNodes;
        if (rootKids) {
          for (var ri = rootKids.length - 1; ri >= 0; ri--) stack.push(rootKids[ri]);
        }
        var visited = 0;
        while (stack.length > 0 && visited < 200) {
          var node = stack.pop();
          if (!node) continue;
          visited++;
          if (node.nodeType === 1) {
            if (ptIsCodeContentNode(node)) continue;
            var kids = node.childNodes;
            if (kids) {
              for (var ki = kids.length - 1; ki >= 0; ki--) stack.push(kids[ki]);
            }
          } else if (node.nodeType === 3) {
            var txt = String(node.nodeValue || '').replace(/\s+/g, ' ').trim();
            if (txt.length >= 4) {
              var sample = txt.slice(0, 260);
              if (PT_PROMPT_PHRASE_RE.test(sample) || PT_PROMPT_OPTION_RE.test(sample)) return true;
            }
          }
        }
      } catch (_) {}
      return false;
    }

    function ptIsExplicitOverlayShell(el) {
      if (!el || el.nodeType !== 1) return false;
      if (el.hasAttribute && (
        el.hasAttribute('vaul-drawer') ||
        el.hasAttribute('data-vaul-drawer') ||
        el.getAttribute('role') === 'dialog' ||
        el.getAttribute('aria-modal') === 'true'
      )) return true;
      try {
        if (typeof getComputedStyle === 'function') {
          var st = getComputedStyle(el);
          if (st && String(st.position || '').toLowerCase() === 'fixed') return true;
        }
      } catch (_) {}
      return false;
    }

    function ptIsInsideInteractivePromptOrApproval(el) {
      if (!el || el.nodeType !== 1) return false;
      if (el.closest && el.closest('[role="alertdialog"]')) return true;
      if (ptIsInteractivePromptOrApprovalContainer(el)) return true;
      if (ptIsExplicitOverlayShell(el)) return false;
      var cur = el.parentElement;
      var hops = 0;
      while (cur && hops < 4) {
        if (cur.nodeType !== 1 || ptIsShellContainer(cur)) break;
        if ((cur.querySelector && cur.querySelector('main')) || ptContainsMainChatComposer(cur, false)) break;
        if (ptIsChatFeedContainer(cur)) break;
        var isDlgBoundary = cur.hasAttribute && (
          cur.hasAttribute('vaul-drawer') ||
          cur.hasAttribute('data-vaul-drawer') ||
          cur.getAttribute('role') === 'dialog' ||
          cur.getAttribute('aria-modal') === 'true'
        );
        if (ptIsInteractivePromptOrApprovalContainer(cur)) return true;
        if (isDlgBoundary) break;
        cur = cur.parentElement;
        hops++;
      }
      return false;
    }

    function ptHasCodeViewerContent(el) {
      if (!el || el.nodeType !== 1 || ptIsShellContainer(el) || ptIsComposerOrChrome(el)) return false;
      var isDlg = el.hasAttribute && (
        el.hasAttribute('vaul-drawer') ||
        el.hasAttribute('data-vaul-drawer') ||
        el.getAttribute('role') === 'dialog' ||
        el.getAttribute('aria-modal') === 'true'
      );
      if (!isDlg && el.querySelector && el.querySelector('main')) return false;
      if (ptIsInsideInteractivePromptOrApproval(el)) return false;
      try {
        var strongList = el.querySelectorAll ? el.querySelectorAll('pre, .monaco-editor, .monaco-diff-editor, .view-lines, .lines-content, .cm-editor, .cm-scroller, .cm-content, .cm-gutters, [role="code"], [class*="shiki"], [class*="SyntaxHighlighter"], [class*="syntax-highlighter"], [class*="code-block"], [class*="codeBlock"], [class*="code-view"], [class*="codeView"], [class*="diff-view"], [class*="diffView"], [class*="line-number"], [class*="gutter"], [data-testid*="code"], [data-testid*="editor"], [data-testid*="file-view"], [data-testid*="diff"]') : [];
        var hasVisibleStrong = false;
        var scanMax = Math.min(strongList.length, 64);
        for (var si = 0; si < scanMax; si++) {
          if (ptIsSmallCodeNodeVisible(strongList[si])) {
            hasVisibleStrong = true;
            break;
          }
        }
        if (ptContainsMainChatComposer(el, hasVisibleStrong)) return false;
        if (hasVisibleStrong) return true;

        var codes = el.querySelectorAll ? el.querySelectorAll('code') : [];
        var totalCodeLen = 0;
        var visibleCodeCnt = 0;
        for (var ci = 0; ci < codes.length; ci++) {
          var c = codes[ci];
          var cr = c.getBoundingClientRect ? c.getBoundingClientRect() : null;
          var txtLen = c.textContent ? c.textContent.length : 0;
          if (txtLen >= 40 || (cr && cr.height >= 60)) return true;
          if (cr && cr.width >= 20 && cr.height >= 10) {
            totalCodeLen += txtLen;
            visibleCodeCnt++;
            if (totalCodeLen >= 40 || visibleCodeCnt >= 3) return true;
          }
        }

        var elRect = el.getBoundingClientRect ? el.getBoundingClientRect() : null;
        if (elRect && el.querySelector) {
          var hasTabOrClose = !!el.querySelector('[role="tab"], [aria-label*="close" i], button svg');
          if (hasTabOrClose) {
            var headerNodes = el.querySelectorAll('[role="tab"], [class*="tab"], [class*="breadcrumb"], [class*="header"], h1, h2, h3, span, button, div, p');
            var hLim = Math.min(headerNodes.length, 64);
            for (var hi = 0; hi < hLim; hi++) {
              var hn = headerNodes[hi];
              if (hn.children && hn.children.length > 3) continue;
              var hRect = hn.getBoundingClientRect ? hn.getBoundingClientRect() : null;
              if (hRect && (hRect.top - elRect.top) <= 160) {
                var txt = String(hn.textContent || '').trim();
                if (txt && txt.length <= 160 && PT_CODE_FILE_EXT_RE.test(txt)) return true;
              }
            }
          }
        }
      } catch (_) {}
      return false;
    }

    function ptIsVisualSheetShell(el) {
      if (!el || el.nodeType !== 1) return false;
      var isExplicitDlg = el.hasAttribute && (
        el.hasAttribute('vaul-drawer') ||
        el.hasAttribute('data-vaul-drawer') ||
        el.getAttribute('role') === 'dialog' ||
        el.getAttribute('aria-modal') === 'true'
      );
      var vw = window.innerWidth || 360;
      var vh = window.innerHeight || 720;
      var r = el.getBoundingClientRect ? el.getBoundingClientRect() : null;
      if (isExplicitDlg) {
        if (!r || r.width < vw * 0.96 || r.height < vh * 0.96) return true;
      }
      var hasStyledChrome = false;
      if (typeof getComputedStyle === 'function') {
        try {
          var st = getComputedStyle(el);
          if (st) {
            var bg = String(st.backgroundColor || '').trim().toLowerCase();
            var brTl = parseFloat(st.borderTopLeftRadius || '0');
            var btW = parseFloat(st.borderTopWidth || '0');
            var hasRadius = !isNaN(brTl) && brTl >= 6;
            var hasBorder = !isNaN(btW) && btW > 0;
            var bgAlpha = 0;
            if (bg && bg !== 'transparent' && bg !== 'rgba(0, 0, 0, 0)') {
              var mAlpha = bg.match(/^rgba\(\s*\d+\s*,\s*\d+\s*,\s*\d+\s*,\s*([\d.]+)\s*\)$/);
              bgAlpha = mAlpha ? parseFloat(mAlpha[1]) : 1;
              if (isNaN(bgAlpha)) bgAlpha = 1;
            }
            if (!isExplicitDlg && r && r.width >= vw * 0.98 && r.height >= vh * 0.98 && !hasRadius && !hasBorder && bgAlpha < 0.85) {
              return false;
            }
            if (bgAlpha > 0.01 || hasRadius || hasBorder) hasStyledChrome = true;
          }
        } catch (_) {}
      }
      return hasStyledChrome;
    }

    function ptFindInnerCodeSheet(outer) {
      var cur = outer;
      var vw = window.innerWidth || 360;
      var vh = window.innerHeight || 720;
      for (var depth = 0; depth < 3 && cur && cur.children; depth++) {
        if (ptIsVisualSheetShell(cur)) break;
        var r = cur.getBoundingClientRect ? cur.getBoundingClientRect() : null;
        if (!r || r.width < vw * 0.96 || r.height < vh * 0.96) break;
        var nextCandidate = null;
        for (var i = 0; i < cur.children.length; i++) {
          var ch = cur.children[i];
          if (!ch || ch.nodeType !== 1 || !ptIsElementVisible(ch)) continue;
          var chTag = String(ch.tagName || '').toUpperCase();
          if (chTag === 'PRE' || chTag === 'CODE') continue;
          var chCls = String(ch.className || '');
          if (/monaco-editor|cm-editor|shiki/i.test(chCls)) continue;
          var cr = ch.getBoundingClientRect ? ch.getBoundingClientRect() : null;
          var isChAlreadySheet = ch.getAttribute && ch.getAttribute('data-ag-pt-code-sheet') === '1';
          if (!cr || cr.width < vw * 0.70 || (!isChAlreadySheet && cr.height < vh * 0.45)) continue;
          if (!ptHasCodeViewerContent(ch)) continue;
          if (ptIsVisualSheetShell(ch) || cr.height < r.height - 8) {
            nextCandidate = ch;
            break;
          }
        }
        if (!nextCandidate) break;
        cur = nextCandidate;
      }
      return cur;
    }

    function ptIsOverlayBox(el, vw, vh) {
      if (!el || typeof getComputedStyle !== 'function') return false;
      var st = getComputedStyle(el);
      if (!st) return false;
      var pos = String(st.position || '').toLowerCase();
      if (pos === 'fixed' || pos === 'absolute') return true;
      var zi = parseInt(String(st.zIndex || ''), 10);
      if (!isNaN(zi) && zi >= 5) return true;
      if (el.hasAttribute && (el.hasAttribute('vaul-drawer') || el.hasAttribute('data-vaul-drawer') || el.getAttribute('role') === 'dialog' || el.getAttribute('aria-modal') === 'true')) return true;
      var p = el.parentElement;
      var hops = 0;
      while (p && !ptIsShellContainer(p) && hops < 4) {
        var pst = getComputedStyle(p);
        var ppos = pst ? String(pst.position || '').toLowerCase() : '';
        var pzi = pst ? parseInt(String(pst.zIndex || ''), 10) : NaN;
        if (ppos === 'fixed' || ppos === 'absolute' || (!isNaN(pzi) && pzi >= 5)) {
          var pr = p.getBoundingClientRect ? p.getBoundingClientRect() : null;
          if (pr && pr.height >= vh * 0.55 && pr.width >= vw * 0.65) return true;
        }
        p = p.parentElement;
        hops++;
      }
      return false;
    }

    function ptApplySheetInlineBackup(sheet) {
      if (!sheet || !sheet.style || (sheet.getAttribute && sheet.getAttribute('data-ag-pt-dragging') === '1')) return false;
      if (!sheet.hasAttribute('data-ag-pt-sheet-orig-style')) {
        sheet.setAttribute('data-ag-pt-sheet-orig-style', sheet.getAttribute('style') || '');
      }
      var vh = window.innerHeight || 720;
      var targetH = (typeof CSS !== 'undefined' && typeof CSS.supports === 'function' && CSS.supports('height', '50dvh')) ? '50dvh' : '50vh';
      var pxTarget = Math.round(vh * 0.50) + 'px';
      var curH = sheet.style.getPropertyValue('height');
      var curMaxH = sheet.style.getPropertyValue('max-height');
      var curTop = sheet.style.getPropertyValue('top');
      var curBottom = sheet.style.getPropertyValue('bottom');
      var curPos = sheet.style.getPropertyValue('position');
      var curTf = sheet.style.getPropertyValue('transform');
      var curHPrio = sheet.style.getPropertyPriority('height');
      var curMaxHPrio = sheet.style.getPropertyPriority('max-height');
      var curTfPrio = sheet.style.getPropertyPriority('transform');
      var curRect = sheet.getBoundingClientRect ? sheet.getBoundingClientRect() : null;
      var heightOk = !curRect || vh < 360 || curRect.height <= vh * 0.56;
      if (
        (curH === targetH || curH === pxTarget) &&
        curMaxH === curH &&
        curHPrio === 'important' &&
        curMaxHPrio === 'important' &&
        curTop === 'auto' &&
        curBottom === '0px' &&
        curPos === 'fixed' &&
        curTf === 'none' &&
        curTfPrio === 'important' &&
        heightOk
      ) {
        return false;
      }
      sheet.style.setProperty('position', 'fixed', 'important');
      sheet.style.setProperty('top', 'auto', 'important');
      sheet.style.setProperty('bottom', '0', 'important');
      sheet.style.setProperty('left', '0', 'important');
      sheet.style.setProperty('right', '0', 'important');
      sheet.style.setProperty('height', targetH, 'important');
      sheet.style.setProperty('max-height', targetH, 'important');
      sheet.style.setProperty('min-height', '0', 'important');
      sheet.style.setProperty('width', '100%', 'important');
      sheet.style.setProperty('max-width', '100%', 'important');
      sheet.style.setProperty('box-sizing', 'border-box', 'important');
      sheet.style.setProperty('transform', 'none', 'important');
      sheet.style.setProperty('pointer-events', 'auto', 'important');
      var postRect = sheet.getBoundingClientRect ? sheet.getBoundingClientRect() : null;
      if (vh >= 360 && postRect && postRect.height > vh * 0.56) {
        sheet.style.setProperty('height', pxTarget, 'important');
        sheet.style.setProperty('max-height', pxTarget, 'important');
      }
      return true;
    }

    function ptSyncCodeViewerSplit(enabled) {
      if (ptCtrl.syncingSplit) return;
      ptCtrl.syncingSplit = true;
      try {
        if (!enabled || !ptCtrl.active || typeof document === 'undefined' || typeof window === 'undefined') {
          ptClearCodeViewerSplit(!enabled);
          return;
        }
        ptReviveReusedHiddenDrawers();
        var vw = window.innerWidth || 360;
        var vh = window.innerHeight || 720;
        var roots = ptCollectRoots();
        var candidates = [];
        var candSeen = [];
        function addCandidate(node) {
          if (!node || node.nodeType !== 1 || candSeen.indexOf(node) >= 0) return;
          candSeen.push(node);
          candidates.push(node);
        }
        var selector = '[data-ag-pt-code-sheet="1"], [role="dialog"], [aria-modal="true"], [data-state="open"], [vaul-drawer], [data-vaul-drawer], [data-slot*="dialog"], [data-slot*="sheet"], [data-slot*="drawer"], [class*="drawer"], [class*="sheet"], [class*="modal"], [class*="dialog"], [class*="viewer"], [class*="preview"], [class*="bottom-0"], [class*="inset-0"], [class*="rounded-t"]';
        var editorSeedSel = 'pre, code, [role="code"], .monaco-editor, .monaco-diff-editor, .view-lines, .cm-editor, .cm-scroller, .cm-gutters, [role="tab"], [class*="line-number"], [class*="code-view"], [class*="codeView"], [data-testid*="editor"], [data-testid*="code"], [data-testid*="file-view"], [data-testid*="diff"]';
        for (var ri = 0; ri < roots.length; ri++) {
          var r = roots[ri];
          if (!r || ptIsPermHostRoot(r) || !r.querySelectorAll) continue;
          var list = r.querySelectorAll(selector);
          for (var li = 0; li < list.length; li++) addCandidate(list[li]);
          var seeds = r.querySelectorAll(editorSeedSel);
          var seedLim = Math.min(seeds.length, 40);
          for (var sIdx = 0; sIdx < seedLim; sIdx++) {
            var curAnc = seeds[sIdx];
            var hops = 0;
            while (curAnc && curAnc.nodeType === 1 && !ptIsShellContainer(curAnc) && hops < 18) {
              var aRect = curAnc.getBoundingClientRect ? curAnc.getBoundingClientRect() : null;
              if (aRect && aRect.width >= vw * 0.70 && (aRect.height >= vh * 0.55 || curAnc.getAttribute('data-ag-pt-code-sheet') === '1')) {
                if ((!curAnc.querySelector || !curAnc.querySelector('main')) && ptIsOverlayBox(curAnc, vw, vh)) {
                  addCandidate(curAnc);
                }
              }
              curAnc = curAnc.parentElement || (curAnc.getRootNode && curAnc.getRootNode().host ? curAnc.getRootNode().host : null);
              hops++;
            }
          }
        }
        if (document.body && document.body.children && typeof getComputedStyle === 'function') {
          for (var bi = 0; bi < document.body.children.length; bi++) {
            var topEl = document.body.children[bi];
            if (!topEl || ptIsShellContainer(topEl)) continue;
            var tst = getComputedStyle(topEl);
            if (tst && String(tst.position || '').toLowerCase() === 'fixed') addCandidate(topEl);
            if (topEl.children && topEl.children.length <= 6) {
              for (var tci = 0; tci < topEl.children.length; tci++) {
                var subEl = topEl.children[tci];
                if (!subEl || ptIsShellContainer(subEl)) continue;
                var sst = getComputedStyle(subEl);
                if (sst && String(sst.position || '').toLowerCase() === 'fixed') addCandidate(subEl);
              }
            }
          }
        }

        var chosen = null;
        for (var ci = 0; ci < candidates.length; ci++) {
          var el = candidates[ci];
          if (!ptIsElementVisible(el) || !ptHasCodeViewerContent(el)) continue;
          var isAlreadySheet = el.getAttribute('data-ag-pt-code-sheet') === '1';
          var rect = el.getBoundingClientRect ? el.getBoundingClientRect() : null;
          if (!rect || rect.width < vw * 0.65) continue;
          if (!isAlreadySheet && (rect.height <= vh * 0.55 || !ptIsOverlayBox(el, vw, vh))) continue;
          var refined = ptFindInnerCodeSheet(el);
          if (!refined || !ptIsElementVisible(refined) || !ptHasCodeViewerContent(refined)) continue;
          if (!chosen) {
            chosen = refined;
          } else if (chosen.contains && chosen.contains(refined)) {
            if (!ptIsVisualSheetShell(chosen) && ptIsVisualSheetShell(refined)) {
              chosen = refined;
            }
            continue;
          } else if (
            refined.contains &&
            refined.contains(chosen) &&
            !ptIsShellContainer(refined) &&
            !ptContainsMainChatComposer(refined, true) &&
            ptIsVisualSheetShell(refined)
          ) {
            chosen = refined;
          } else if (!ptIsVisualSheetShell(chosen) && ptIsVisualSheetShell(refined)) {
            chosen = refined;
          }
        }

        if (chosen) {
          var up = chosen.parentElement;
          var upHops = 0;
          while (up && up.nodeType === 1 && !ptIsShellContainer(up) && upHops < 4) {
            if (up.querySelector && up.querySelector('main')) break;
            if (ptContainsMainChatComposer(up, true)) break;
            if (ptIsInteractivePromptOrApprovalContainer(up)) break;
            var upRect = up.getBoundingClientRect ? up.getBoundingClientRect() : null;
            if (!upRect || upRect.width < vw * 0.70 || upRect.height < vh * 0.55) break;
            if (ptIsVisualSheetShell(up)) {
              chosen = up;
            }
            up = up.parentElement;
            upHops++;
          }
        }

        if (chosen && ptIsInsideInteractivePromptOrApproval(chosen)) chosen = null;

        if (!chosen) {
          ptClearCodeViewerSplit(true);
          ptScheduleOrphanDrawerSweep(320);
          return;
        }
        if (chosen.getAttribute && chosen.getAttribute('data-ag-pt-dragging') === '1') {
          return;
        }

        var wasChosenAlreadySheet = chosen.getAttribute('data-ag-pt-code-sheet') === '1';
        for (var rj = 0; rj < roots.length; rj++) {
          var rNode = roots[rj];
          if (!rNode || !rNode.querySelectorAll) continue;
          var prevSheets = rNode.querySelectorAll('[data-ag-pt-code-sheet="1"], [data-ag-pt-sheet-orig-style]');
          for (var ps = 0; ps < prevSheets.length; ps++) {
            if (prevSheets[ps] !== chosen) {
              ptRestoreSheetStyle(prevSheets[ps]);
              prevSheets[ps].removeAttribute('data-ag-pt-code-sheet');
            }
          }
        }
        chosen.setAttribute('data-ag-pt-code-sheet', '1');
        var styleChanged = ptApplySheetInlineBackup(chosen);
        if (!wasChosenAlreadySheet || styleChanged) {
          ptCtrl.lastSplitAppliedMs = Date.now();
        }
        var sheetRoot = chosen.getRootNode ? chosen.getRootNode() : document;
        ptCapCodeBlocks(sheetRoot, true);

        var matchedScrims = [];
        var scrimCands = [];
        function addScrimCand(node) {
          if (!node || node.nodeType !== 1 || scrimCands.indexOf(node) >= 0) return;
          scrimCands.push(node);
        }
        for (var rk = 0; rk < roots.length; rk++) {
          var rkNode = roots[rk];
          if (!rkNode || ptIsPermHostRoot(rkNode) || !rkNode.querySelectorAll) continue;
          var explicitEls = rkNode.querySelectorAll('[vaul-overlay], [data-vaul-overlay], [data-slot*="overlay"], [class*="overlay"], [class*="backdrop"], [class*="scrim"]');
          for (var ei = 0; ei < explicitEls.length; ei++) addScrimCand(explicitEls[ei]);
        }
        if (document.body && document.body.children) {
          for (var bci = 0; bci < document.body.children.length; bci++) addScrimCand(document.body.children[bci]);
        }
        var cPar = chosen.parentElement;
        if (cPar && cPar !== document.body && cPar.children) {
          for (var cpi = 0; cpi < cPar.children.length; cpi++) addScrimCand(cPar.children[cpi]);
          var cGrand = cPar.parentElement;
          if (cGrand && cGrand !== document.body && cGrand.children) {
            for (var cgi = 0; cgi < cGrand.children.length; cgi++) addScrimCand(cGrand.children[cgi]);
          }
        }
        var scAnc = chosen.parentElement;
        var scAncHops = 0;
        while (scAnc && scAnc.nodeType === 1 && !ptIsShellContainer(scAnc) && scAncHops < 6) {
          addScrimCand(scAnc);
          scAnc = scAnc.parentElement;
          scAncHops++;
        }

        for (var ai = 0; ai < scrimCands.length; ai++) {
          var sc = scrimCands[ai];
          if (!sc || sc === chosen || chosen.contains(sc) || ptIsShellContainer(sc)) continue;
          if (sc.querySelector && sc.querySelector('main')) continue;
          if (ptIsInteractivePromptOrApprovalContainer(sc)) continue;
          if (ptIsChatFeedContainer(sc)) continue;
          var scSt = typeof getComputedStyle === 'function' ? getComputedStyle(sc) : null;
          if (!scSt || scSt.display === 'none' || scSt.visibility === 'hidden') continue;
          var isExplicitOverlay = sc.hasAttribute && (
            sc.hasAttribute('vaul-overlay') ||
            sc.hasAttribute('data-vaul-overlay') ||
            String(sc.getAttribute('data-slot') || '').indexOf('overlay') >= 0
          );
          var isAnc = sc.contains && sc.contains(chosen);
          if (!isExplicitOverlay && !isAnc && (ptContainsMainChatComposer(sc, false) || (sc.querySelector && sc.querySelector('article, [data-message-id], .prose, .rendered-markdown, p')))) continue;
          var scPos = String(scSt.position || '').toLowerCase();
          if (!isExplicitOverlay && !isAnc && scPos !== 'fixed' && scPos !== 'absolute') continue;
          var scRect = sc.getBoundingClientRect ? sc.getBoundingClientRect() : null;
          if (!scRect || scRect.width < vw * 0.80 || scRect.height < vh * 0.80) continue;
          if (isAnc && (scRect.width < vw * 0.85 || scRect.height < vh * 0.85)) continue;
          if (!isExplicitOverlay && scPos === 'absolute' && (scRect.width < vw * 0.90 || scRect.height < vh * 0.90)) continue;
          if (isExplicitOverlay || isAnc || !ptHasCodeViewerContent(sc)) {
            matchedScrims.push(sc);
          }
        }

        for (var rl = 0; rl < roots.length; rl++) {
          var rlNode = roots[rl];
          if (!rlNode || !rlNode.querySelectorAll) continue;
          var oldScrims = rlNode.querySelectorAll('[data-ag-pt-code-scrim="1"], [data-ag-pt-scrim-orig-style]');
          for (var os = 0; os < oldScrims.length; os++) {
            if (matchedScrims.indexOf(oldScrims[os]) < 0) {
              ptRestoreScrimStyle(oldScrims[os]);
              oldScrims[os].removeAttribute('data-ag-pt-code-scrim');
            }
          }
        }
        for (var ms = 0; ms < matchedScrims.length; ms++) {
          matchedScrims[ms].setAttribute('data-ag-pt-code-scrim', '1');
          ptApplyScrimInlineBackup(matchedScrims[ms]);
        }

        if (document.documentElement) document.documentElement.setAttribute('data-ag-pt-code-split-open', '1');
        if (document.body) document.body.setAttribute('data-ag-pt-code-split-open', '1');

        var unblockTargets = [];
        var holders = [document.body, document.getElementById('root'), document.getElementById('app'), document.getElementById('__next'), document.querySelector('main')];
        for (var hi = 0; hi < holders.length; hi++) {
          var h = holders[hi];
          if (!h) continue;
          if (h !== document.body && h !== chosen && !chosen.contains(h) && !h.contains(chosen) && matchedScrims.indexOf(h) < 0) {
            unblockTargets.push(h);
          }
          if (h.children) {
            for (var hci = 0; hci < h.children.length; hci++) {
              var chNode = h.children[hci];
              if (!chNode || chNode.nodeType !== 1 || chNode === chosen || chosen.contains(chNode) || chNode.contains(chosen)) continue;
              if (matchedScrims.indexOf(chNode) >= 0) continue;
              unblockTargets.push(chNode);
            }
          }
        }
        var oldUnblocked = document.querySelectorAll ? document.querySelectorAll('[data-ag-pt-code-unblocked="1"]') : [];
        for (var ou = 0; ou < oldUnblocked.length; ou++) {
          if (unblockTargets.indexOf(oldUnblocked[ou]) < 0) oldUnblocked[ou].removeAttribute('data-ag-pt-code-unblocked');
        }
        for (var ut = 0; ut < unblockTargets.length; ut++) {
          var bg = unblockTargets[ut];
          if (bg.hasAttribute && bg.hasAttribute('inert')) {
            bg.setAttribute('data-ag-pt-had-inert', '1');
            bg.removeAttribute('inert');
          }
          if ((bg.hasAttribute && bg.hasAttribute('data-scroll-locked')) || (bg.style && String(bg.style.overflow || '').toLowerCase() === 'hidden')) {
            bg.setAttribute('data-ag-pt-code-scroll-unlocked', '1');
          }
          bg.setAttribute('data-ag-pt-code-unblocked', '1');
        }
        ptPushChatAboveSheet(chosen);
        if (!wasChosenAlreadySheet) {
          setTimeout(function() { try { window.dispatchEvent(new Event('resize')); } catch (_) {} }, 50);
        }
      } catch (_) {
      } finally {
        ptCtrl.syncingSplit = false;
        if (typeof ptReportOverlayState === 'function') ptReportOverlayState();
      }
    }

    function ptScheduleCodeSplitSync(delayMs) {
      if (ptCtrl.splitTimer) clearTimeout(ptCtrl.splitTimer);
      ptCtrl.splitTimer = setTimeout(function() {
        ptCtrl.splitTimer = 0;
        ptSyncCodeViewerSplit(ptCtrl.active && ptBool((ptCtrl.lastCfg || {}).collapseCodeBlocks, false));
      }, delayMs || 35);
    }

    function ptFindActiveCodeSheet() {
      var roots = ptCollectRoots();
      for (var i = roots.length - 1; i >= 0; i--) {
        var r = roots[i];
        if (!r || !r.querySelector) continue;
        var s = r.querySelector('[data-ag-pt-code-sheet="1"]');
        if (s && ptIsGenericOverlayVisible(s)) return s;
      }
      return null;
    }

    function ptHandleOutsideCodeGuard(ev) {
      if (ptCtrl.allowingProgrammaticClose) return;
      if (!ptCtrl.active || !ptBool((ptCtrl.lastCfg || {}).collapseCodeBlocks, false)) return;
      var sheet = ptFindActiveCodeSheet();
      if (!sheet) return;
      var path = (ev && typeof ev.composedPath === 'function') ? ev.composedPath() : [];
      var target = ev ? ev.target : null;
      if ((target && sheet.contains && sheet.contains(target)) || (path && path.indexOf(sheet) >= 0)) return;
      if (target && target.closest && target.closest('[role="dialog"], [role="alertdialog"], [role="menu"], [role="listbox"]')) return;
      if (target && ptIsInsideInteractivePromptOrApproval(target)) return;
      try {
        if (ev && typeof ev.stopPropagation === 'function') ev.stopPropagation();
      } catch (_) {}
    }

    function ptReadTranslateY(el) {
      if (!el || typeof getComputedStyle !== 'function') return 0;
      try {
        var tf = String(getComputedStyle(el).transform || '');
        if (!tf || tf === 'none') return 0;
        var m2 = tf.match(/^matrix\(([^)]+)\)$/);
        if (m2) {
          var p2 = m2[1].split(',');
          if (p2.length >= 6) {
            var y2 = parseFloat(p2[5]);
            return isFinite(y2) ? y2 : 0;
          }
        }
        var m3 = tf.match(/^matrix3d\(([^)]+)\)$/);
        if (m3) {
          var p3 = m3[1].split(',');
          if (p3.length >= 16) {
            var y3 = parseFloat(p3[13]);
            return isFinite(y3) ? y3 : 0;
          }
        }
      } catch (_) {}
      return 0;
    }

    function ptIsInSheetHandleZone(sheet, target, clientX, clientY) {
      if (!sheet || !sheet.getBoundingClientRect) return false;
      if (target && target.closest && target.closest('[vaul-handle], [data-vaul-handle]')) return true;
      var rect = sheet.getBoundingClientRect();
      if (!rect || rect.width <= 0) return false;
      var relY = clientY - rect.top;
      if (relY < -10 || relY > 58 || clientX < rect.left || clientX > rect.right) return false;
      if (target && target.closest && target.closest('button, a, [role="tab"], input, select, textarea')) {
        return relY <= 24;
      }
      return true;
    }

    function ptIsVisuallyHiddenNode(node, boundaryEl) {
      if (!node || node.isConnected === false) return true;
      try {
        var cur = (node.nodeType === 1) ? node : node.parentElement;
        var hops = 0;
        while (cur && cur.nodeType === 1 && hops < 8) {
          if (typeof getComputedStyle === 'function') {
            var st = getComputedStyle(cur);
            if (!st || st.display === 'none' || st.visibility === 'hidden' || parseFloat(st.opacity || '1') <= 0.02) return true;
            var clipStr = String(st.clip || '').replace(/\s+/g, '');
            var clipPath = String(st.clipPath || '').replace(/\s+/g, '');
            if (clipStr === 'rect(0px,0px,0px,0px)' || clipPath.indexOf('inset(50%)') >= 0) return true;
            var r = cur.getBoundingClientRect ? cur.getBoundingClientRect() : null;
            if (r) {
              var ov = String(st.overflow || st.overflowX || '').toLowerCase();
              if ((cur === node && (r.width <= 2 || r.height <= 2)) || (ov && ov !== 'visible' && (r.width <= 2 || r.height <= 2))) {
                return true;
              }
            }
          }
          if (cur === boundaryEl) break;
          cur = cur.parentElement;
          hops++;
        }
      } catch (_) {}
      return false;
    }

    function ptOrphanContentSig(el) {
      if (!el) return '';
      var childCnt = el.childElementCount || (el.children ? el.children.length : 0);
      var txtLen = String(el.textContent || '').replace(/\s+/g, '').length;
      var ds = (el.getAttribute && el.getAttribute('data-state')) || '';
      return childCnt + ':' + txtLen + ':' + ds;
    }

    function ptIsGenericOverlayVisible(el) {
      if (!el || el.isConnected === false) return false;
      try {
        if (el.getAttribute && el.getAttribute('data-state') === 'closed') return false;
        if (el.getAttribute && el.getAttribute('data-ag-pt-orphan-hidden') === '1') return false;
        if (typeof getComputedStyle === 'function') {
          var st = getComputedStyle(el);
          if (!st || st.display === 'none' || st.visibility === 'hidden' || parseFloat(st.opacity || '1') <= 0.01) return false;
        }
        var r = el.getBoundingClientRect ? el.getBoundingClientRect() : null;
        return !!(r && r.width >= 120 && r.height >= 100);
      } catch (_) {
        return false;
      }
    }

    function ptFindDismissableWebOverlay() {
      var activeSheet = ptFindActiveCodeSheet();
      if (activeSheet) return activeSheet;
      var roots = ptCollectRoots();
      var sel = '[vaul-drawer], [data-vaul-drawer], [role="dialog"], [aria-modal="true"], [data-slot*="drawer"][data-state="open"], [data-slot*="sheet"][data-state="open"], [data-slot*="dialog"][data-state="open"]';
      var bestDrawer = null;
      var bestDialog = null;
      for (var ri = 0; ri < roots.length; ri++) {
        var r = roots[ri];
        if (!r || ptIsPermHostRoot(r) || !r.querySelectorAll) continue;
        var list = r.querySelectorAll(sel);
        for (var i = 0; i < list.length; i++) {
          var el = list[i];
          if (!el || el.nodeType !== 1 || ptIsShellContainer(el)) continue;
          if (!ptIsGenericOverlayVisible(el)) continue;
          if (el.querySelector && el.querySelector('main')) continue;
          if (ptContainsMainChatComposer(el, false)) continue;
          var isDrawer = el.hasAttribute && (
            el.hasAttribute('vaul-drawer') ||
            el.hasAttribute('data-vaul-drawer') ||
            String(el.getAttribute('data-slot') || '').indexOf('drawer') >= 0
          );
          if (isDrawer) {
            bestDrawer = el;
          } else {
            bestDialog = el;
          }
        }
      }
      return bestDrawer || bestDialog;
    }

    function ptIsOrphanedBlankDrawer(el, ignoreOrphanAttr) {
      if (!el || el.isConnected === false) return false;
      if (ignoreOrphanAttr) {
        if (el.getAttribute && el.getAttribute('data-state') === 'closed') return false;
      } else if (!ptIsGenericOverlayVisible(el)) {
        return false;
      }
      var vw = (typeof window !== 'undefined' && window.innerWidth) || 360;
      var vh = (typeof window !== 'undefined' && window.innerHeight) || 720;
      var elRect = el.getBoundingClientRect ? el.getBoundingClientRect() : null;
      var slotStr = el.getAttribute ? String(el.getAttribute('data-slot') || '') : '';
      var isDrawerLike = el.hasAttribute && (
        el.hasAttribute('vaul-drawer') ||
        el.hasAttribute('data-vaul-drawer') ||
        el.getAttribute('data-ag-pt-code-sheet') === '1' ||
        (slotStr.indexOf('drawer') >= 0 && el.getAttribute('data-state') === 'open') ||
        ((el.getAttribute('role') === 'dialog' || el.getAttribute('aria-modal') === 'true') && elRect && elRect.width >= vw * 0.75 && elRect.height >= vh * 0.40 && elRect.bottom >= vh - 40)
      );
      if (!isDrawerLike) return false;
      var visibleTextLen = 0;
      if (typeof document !== 'undefined' && typeof document.createTreeWalker === 'function') {
        try {
          var walker = document.createTreeWalker(el, 4);
          var tNode;
          var tSteps = 0;
          while ((tNode = walker.nextNode()) && tSteps < 80) {
            tSteps++;
            var raw = String(tNode.nodeValue || '').replace(/\s+/g, '');
            if (!raw) continue;
            var par = tNode.parentElement;
            if (!par || ptIsVisuallyHiddenNode(par, el)) continue;
            visibleTextLen += raw.length;
            if (visibleTextLen > 3) return false;
          }
        } catch (_) {}
      } else {
        var fallbackTxt = String(el.textContent || '').replace(/\s+/g, '').trim();
        if (fallbackTxt.length > 3) return false;
      }
      var nodes = el.querySelectorAll ? el.querySelectorAll('pre, code, .monaco-editor, .monaco-diff-editor, .cm-editor, textarea, input, img, canvas, table, iframe, [role="tab"], button, a[href], label, [role="menuitem"], [role="option"], [role="switch"], [role="listitem"], [role="progressbar"], [aria-busy="true"]') : [];
      for (var i = 0; i < nodes.length; i++) {
        var n = nodes[i];
        if (!n || ptIsVisuallyHiddenNode(n, el)) continue;
        if (n.matches && n.matches('[vaul-handle], [data-vaul-handle]')) continue;
        var nr = n.getBoundingClientRect ? n.getBoundingClientRect() : null;
        if (elRect && nr && (nr.top - elRect.top) <= 56 && nr.height <= 18 && nr.width <= 120 && !String(n.textContent || '').replace(/\s+/g, '')) {
          continue;
        }
        return false;
      }
      return true;
    }

    function ptForceHideOrphanDrawer(sheet) {
      try {
        ptClearCodeViewerSplit(false);
        var nowStr = String(Date.now());
        if (sheet && sheet.style) {
          if (!sheet.hasAttribute('data-ag-pt-orphan-orig-display')) {
            sheet.setAttribute('data-ag-pt-orphan-orig-display', sheet.style.getPropertyValue('display') || '');
          }
          if (!sheet.hasAttribute('data-ag-pt-orphan-orig-pe')) {
            sheet.setAttribute('data-ag-pt-orphan-orig-pe', sheet.style.getPropertyValue('pointer-events') || '');
          }
          sheet.setAttribute('data-ag-pt-orphan-sig', ptOrphanContentSig(sheet));
          sheet.setAttribute('data-ag-pt-orphan-hidden-at', nowStr);
          sheet.setAttribute('data-ag-pt-orphan-hidden', '1');
          sheet.style.setProperty('display', 'none', 'important');
          sheet.style.setProperty('pointer-events', 'none', 'important');
        }
        var remaining = ptFindDismissableWebOverlay();
        if (!remaining) {
          var roots = ptCollectRoots();
          for (var ri = 0; ri < roots.length; ri++) {
            var r = roots[ri];
            if (!r || ptIsPermHostRoot(r) || !r.querySelectorAll) continue;
            var overlays = r.querySelectorAll('[vaul-overlay], [data-vaul-overlay], [data-slot*="overlay"][data-state="open"]');
            for (var oi = 0; oi < overlays.length; oi++) {
              var ov = overlays[oi];
              if (!ov || !ov.style || ov.id === 'ag-perm-pill-host') continue;
              if (!ov.hasAttribute('data-ag-pt-orphan-orig-display')) {
                ov.setAttribute('data-ag-pt-orphan-orig-display', ov.style.getPropertyValue('display') || '');
              }
              if (!ov.hasAttribute('data-ag-pt-orphan-orig-pe')) {
                ov.setAttribute('data-ag-pt-orphan-orig-pe', ov.style.getPropertyValue('pointer-events') || '');
              }
              ov.setAttribute('data-ag-pt-orphan-hidden-at', nowStr);
              ov.setAttribute('data-ag-pt-orphan-hidden', '1');
              ov.style.setProperty('display', 'none', 'important');
              ov.style.setProperty('pointer-events', 'none', 'important');
            }
          }
          var unlockHolders = [document.body, document.getElementById('root'), document.getElementById('app'), document.getElementById('__next'), document.querySelector && document.querySelector('main')];
          for (var hi = 0; hi < unlockHolders.length; hi++) {
            var h = unlockHolders[hi];
            if (!h) continue;
            if (h.hasAttribute && h.hasAttribute('inert')) h.removeAttribute('inert');
            if (h.getAttribute && h.getAttribute('aria-hidden') === 'true') h.removeAttribute('aria-hidden');
            if (h.hasAttribute && h.hasAttribute('data-scroll-locked')) h.removeAttribute('data-scroll-locked');
            if (h.style && String(h.style.overflow || '').toLowerCase() === 'hidden') {
              h.style.removeProperty('overflow');
            }
          }
        }
        ptReportOverlayState(true);
      } catch (_) {}
    }

    function ptRestoreOrphanHiddenProps(el) {
      if (!el || !el.style) return;
      var origDisp = el.getAttribute ? el.getAttribute('data-ag-pt-orphan-orig-display') : null;
      var origPe = el.getAttribute ? el.getAttribute('data-ag-pt-orphan-orig-pe') : null;
      if (origDisp) el.style.setProperty('display', origDisp);
      else el.style.removeProperty('display');
      if (origPe) el.style.setProperty('pointer-events', origPe);
      else el.style.removeProperty('pointer-events');
      el.removeAttribute('data-ag-pt-orphan-hidden');
    }

    function ptReviveReusedHiddenDrawers() {
      if (typeof document === 'undefined' || ptCtrl.revivingOrphan) return;
      ptCtrl.revivingOrphan = true;
      try {
        var now = Date.now();
        var roots = ptCollectRoots();
        var revivedAny = false;
        for (var ri = 0; ri < roots.length; ri++) {
          var r = roots[ri];
          if (!r || ptIsPermHostRoot(r) || !r.querySelectorAll) continue;
          var hiddenEls = r.querySelectorAll('[data-ag-pt-orphan-hidden="1"]');
          for (var i = 0; i < hiddenEls.length; i++) {
            var el = hiddenEls[i];
            if (!el || !el.hasAttribute) continue;
            var isOv = el.hasAttribute('vaul-overlay') || el.hasAttribute('data-vaul-overlay') || String(el.getAttribute('data-slot') || '').indexOf('overlay') >= 0;
            if (isOv) continue;
            var hiddenAt = Number(el.getAttribute('data-ag-pt-orphan-hidden-at') || 0);
            if (now - hiddenAt < 200) continue;
            if (el.getAttribute('data-state') === 'closed') continue;
            var curSig = ptOrphanContentSig(el);
            var oldSig = el.getAttribute('data-ag-pt-orphan-sig') || '';
            if (curSig === oldSig) continue;
            ptRestoreOrphanHiddenProps(el);
            if (!ptIsOrphanedBlankDrawer(el)) {
              el.removeAttribute('data-ag-pt-orphan-orig-display');
              el.removeAttribute('data-ag-pt-orphan-orig-pe');
              el.removeAttribute('data-ag-pt-orphan-sig');
              el.removeAttribute('data-ag-pt-orphan-hidden-at');
              revivedAny = true;
            } else {
              el.setAttribute('data-ag-pt-orphan-sig', curSig);
              el.setAttribute('data-ag-pt-orphan-hidden', '1');
              el.style.setProperty('display', 'none', 'important');
              el.style.setProperty('pointer-events', 'none', 'important');
            }
          }
        }
        if (revivedAny) {
          for (var rj = 0; rj < roots.length; rj++) {
            var r2 = roots[rj];
            if (!r2 || ptIsPermHostRoot(r2) || !r2.querySelectorAll) continue;
            var hiddenOvs = r2.querySelectorAll('[data-ag-pt-orphan-hidden="1"]');
            for (var oi = 0; oi < hiddenOvs.length; oi++) {
              var ov = hiddenOvs[oi];
              if (!ov || !ov.hasAttribute) continue;
              if (ov.hasAttribute('vaul-overlay') || ov.hasAttribute('data-vaul-overlay') || String(ov.getAttribute('data-slot') || '').indexOf('overlay') >= 0) {
                ptRestoreOrphanHiddenProps(ov);
                ov.removeAttribute('data-ag-pt-orphan-orig-display');
                ov.removeAttribute('data-ag-pt-orphan-orig-pe');
                ov.removeAttribute('data-ag-pt-orphan-hidden-at');
              }
            }
          }
          ptScheduleCodeSplitSync(30);
          ptReportOverlayState(true);
        }
      } catch (_) {
      } finally {
        ptCtrl.revivingOrphan = false;
      }
    }

    function ptScheduleOrphanDrawerSweep(delayMs) {
      if (ptCtrl.orphanSweepTimer) return;
      ptCtrl.orphanSweepTimer = setTimeout(function() {
        ptCtrl.orphanSweepTimer = 0;
        if (ptCtrl.allowingProgrammaticClose || typeof document === 'undefined') return;
        try {
          ptReviveReusedHiddenDrawers();
          var roots = ptCollectRoots();
          var sweepSel = '[vaul-drawer], [data-vaul-drawer], [data-slot*="drawer"][data-state="open"], [role="dialog"][data-state="open"], [aria-modal="true"]';
          for (var ri = 0; ri < roots.length; ri++) {
            var r = roots[ri];
            if (!r || ptIsPermHostRoot(r) || !r.querySelectorAll) continue;
            var list = r.querySelectorAll(sweepSel);
            for (var li = 0; li < list.length; li++) {
              var cand = list[li];
              if (ptIsOrphanedBlankDrawer(cand)) {
                ptTriggerDrawerClose(cand, { forceFallback: true });
                return;
              }
            }
          }
        } catch (_) {}
      }, typeof delayMs === 'number' ? delayMs : 320);
    }

    function ptReportOverlayState(forceSend) {
      try {
        var isOpen = !!((window.__agPermCtrl && window.__agPermCtrl.open === true) || ptFindDismissableWebOverlay() || (window === window.top && window.__agChildOverlayOpen === true));
        if (forceSend || isOpen !== ptCtrl.lastOverlayOpen) {
          ptCtrl.lastOverlayOpen = isOpen;
          if (window.AntigravityHost && typeof window.AntigravityHost.reportWebOverlayState === 'function') {
            window.AntigravityHost.reportWebOverlayState(isOpen, __agHostTok);
          }
          if (window !== window.top && window.parent && typeof window.parent.postMessage === 'function') {
            try {
              var parentOrig = '';
              var ao = location.ancestorOrigins;
              if (ao && ao.length > 0) {
                var c0 = String(ao[0] || '');
                var cLast = String(ao[ao.length - 1] || '');
                if (typeof window.__agIsAllowedTopOrigin === 'function') {
                  if (c0 && window.__agIsAllowedTopOrigin(c0)) parentOrig = c0;
                  else if (cLast && window.__agIsAllowedTopOrigin(cLast)) parentOrig = cLast;
                }
              }
              if (parentOrig) {
                window.parent.postMessage({ type: '__ag_child_overlay_state__', open: isOpen }, parentOrig);
              }
            } catch (_) {}
          }
        }
      } catch (_) {}
    }

    function ptScheduleOverlayReport(delayMs) {
      if (ptCtrl.overlayTimer) return;
      ptCtrl.overlayTimer = setTimeout(function() {
        ptCtrl.overlayTimer = 0;
        ptReportOverlayState();
      }, typeof delayMs === 'number' ? delayMs : 80);
    }

    function ptEnsureOverlayObserver() {
      try {
        var target = document.body || document.documentElement;
        if (!target || typeof MutationObserver !== 'function') return;
        if (ptCtrl.overlayObs && ptCtrl.overlayObsRoot === target) return;
        if (ptCtrl.overlayObs) ptCtrl.overlayObs.disconnect();
        ptCtrl.overlayObsRoot = target;
        ptCtrl.overlayObs = new MutationObserver(function(muts) {
          if (Array.isArray(muts) && muts.length > 0) {
            var onlySelf = true;
            for (var mi = 0; mi < muts.length; mi++) {
              var m = muts[mi];
              var t = m && m.target;
              if (m && m.type === 'attributes' && m.attributeName && String(m.attributeName).indexOf('data-ag-pt-') === 0) continue;
              if (t && t.id === 'ag-perm-pill-host') continue;
              if (t && t.closest && t.closest('#ag-perm-pill-host')) continue;
              onlySelf = false;
              break;
            }
            if (onlySelf) return;
          }
          ptScheduleOverlayReport(80);
          ptReviveReusedHiddenDrawers();
          ptScheduleOrphanDrawerSweep(320);
        });
        ptCtrl.overlayObs.observe(target, {
          childList: true,
          subtree: true,
          attributes: true,
          attributeFilter: ['data-state', 'style', 'class', 'hidden', 'aria-hidden', 'open']
        });
      } catch (_) {}
    }

    function ptFindScrimForSheet(sheet) {
      var roots = ptCollectRoots();
      var preferredScrim = null;
      var firstScrim = null;
      for (var ri = 0; ri < roots.length; ri++) {
        var r = roots[ri];
        if (!r || ptIsPermHostRoot(r) || !r.querySelectorAll) continue;
        var scrims = r.querySelectorAll('[data-ag-pt-code-scrim="1"], [vaul-overlay], [data-vaul-overlay], [data-slot*="overlay"][data-state="open"]');
        for (var si = 0; si < scrims.length; si++) {
          var sEl = scrims[si];
          if (!sEl || sEl === sheet || (sheet && sheet.contains && sheet.contains(sEl))) continue;
          if (!firstScrim) firstScrim = sEl;
          if (sEl.hasAttribute && (sEl.hasAttribute('vaul-overlay') || sEl.hasAttribute('data-vaul-overlay') || String(sEl.getAttribute('data-slot') || '').indexOf('overlay') >= 0)) {
            preferredScrim = sEl;
            break;
          }
        }
        if (preferredScrim) break;
      }
      if (preferredScrim || firstScrim) return preferredScrim || firstScrim;
      try {
        var par = sheet && sheet.parentElement;
        var sibs = par ? (par.children || []) : [];
        var vw = window.innerWidth || 360;
        var vh = window.innerHeight || 720;
        for (var i = 0; i < sibs.length; i++) {
          var sb = sibs[i];
          if (!sb || sb === sheet || sb.nodeType !== 1 || sb.id === 'ag-perm-pill-host') continue;
          if (sheet && sheet.contains && sheet.contains(sb)) continue;
          if (sb.contains && sb.contains(sheet)) continue;
          if (sb.querySelector && sb.querySelector('main')) continue;
          var st = typeof getComputedStyle === 'function' ? getComputedStyle(sb) : null;
          if (!st || String(st.position || '').toLowerCase() !== 'fixed') continue;
          if (st.display === 'none' || st.visibility === 'hidden' || parseFloat(st.opacity || '1') <= 0.01) continue;
          var sr = sb.getBoundingClientRect ? sb.getBoundingClientRect() : null;
          if (sr && sr.width >= vw * 0.70 && sr.height >= vh * 0.70) return sb;
        }
      } catch (_) {}
      return null;
    }

    function ptTrackCloseTimer(id) {
      if (!Array.isArray(ptCtrl.closeTimers)) ptCtrl.closeTimers = [];
      ptCtrl.closeTimers.push(id);
      if (ptCtrl.closeTimers.length > 24) ptCtrl.closeTimers.shift();
      return id;
    }

    function ptClearCloseTimers() {
      if (!Array.isArray(ptCtrl.closeTimers)) {
        ptCtrl.closeTimers = [];
        return;
      }
      for (var i = 0; i < ptCtrl.closeTimers.length; i++) {
        try { clearTimeout(ptCtrl.closeTimers[i]); } catch (_) {}
      }
      ptCtrl.closeTimers = [];
    }

    function ptSimulateVaulDragDismiss(sheet, seq) {
      try {
        if (!sheet || !sheet.getBoundingClientRect) return;
        sheet.setAttribute('data-ag-pt-dragging', '1');
        if (sheet.style) {
          sheet.style.removeProperty('transition');
          sheet.style.removeProperty('transform');
        }
        var handle = (sheet.querySelector && sheet.querySelector('[vaul-handle], [data-vaul-handle]')) || sheet;
        var rect = sheet.getBoundingClientRect();
        var x = Math.round(rect.left + rect.width * 0.5);
        var y0 = Math.round(rect.top + 16);
        var steps = [
          { delay: 0, pType: 'pointerdown', mType: 'mousedown', dy: 0, buttons: 1 },
          { delay: 24, pType: 'pointermove', mType: 'mousemove', dy: 110, buttons: 1 },
          { delay: 52, pType: 'pointermove', mType: 'mousemove', dy: 240, buttons: 1 },
          { delay: 80, pType: 'pointermove', mType: 'mousemove', dy: 380, buttons: 1 },
          { delay: 108, pType: 'pointerup', mType: 'mouseup', dy: 380, buttons: 0 }
        ];
        function emitStep(st) {
          if (typeof seq === 'number' && ptCtrl.closeAttemptSeq !== seq) return;
          if (!ptSheetStillOpen(sheet)) return;
          var y = y0 + st.dy;
          try {
            if (typeof PointerEvent === 'function') {
              handle.dispatchEvent(new PointerEvent(st.pType, {
                bubbles: true, cancelable: true, composed: true,
                pointerId: 1, button: 0, buttons: st.buttons, isPrimary: true, pointerType: 'mouse',
                clientX: x, clientY: y
              }));
            }
          } catch (_) {}
          handle.dispatchEvent(new MouseEvent(st.mType, {
            bubbles: true, cancelable: true, composed: true,
            button: 0, buttons: st.buttons, clientX: x, clientY: y
          }));
        }
        emitStep(steps[0]);
        for (var si = 1; si < steps.length; si++) {
          (function(st) {
            ptTrackCloseTimer(setTimeout(function() { emitStep(st); }, st.delay));
          })(steps[si]);
        }
      } catch (_) {}
    }

    function ptFindExplicitDrawerCloseButton(sheet) {
      if (!sheet || !sheet.querySelectorAll) return null;
      var sel = '[aria-label*="close drawer" i], [aria-label*="close panel" i], [aria-label*="close sheet" i], [aria-label*="close dialog" i], [aria-label*="dismiss" i], [data-testid*="close-drawer"], [data-testid*="close-sheet"], [data-testid*="close-dialog"]';
      var candidates = sheet.querySelectorAll(sel);
      for (var i = 0; i < candidates.length; i++) {
        var btn = candidates[i];
        if (!btn || typeof btn.click !== 'function') continue;
        if (btn.closest && (btn.closest('[role="tab"]') || btn.closest('[role="tablist"]') || btn.closest('.monaco-editor') || btn.closest('.cm-editor'))) {
          continue;
        }
        var aria = btn.getAttribute ? String(btn.getAttribute('aria-label') || '') : '';
        var ownTxt = String(btn.textContent || '');
        var parTxt = (btn.parentElement && btn.parentElement !== sheet) ? String(btn.parentElement.textContent || '').slice(0, 80) : '';
        if (PT_CODE_FILE_EXT_RE.test(aria) || PT_CODE_FILE_EXT_RE.test(ownTxt) || PT_CODE_FILE_EXT_RE.test(parTxt)) {
          continue;
        }
        return btn;
      }
      return null;
    }

    function ptFindActiveHeaderPanelToggle(sheet) {
      if (typeof document === 'undefined' || !document.querySelectorAll) return null;
      var allowRe = /(?:editor|code|panel|drawer|files|artifact|preview|pane|sidebar|workspace|面板|編輯器|檔案)/i;
      var blockRe = /(?:back|settings|menu|more|account|profile|avatar|feedback|search|reload|返回|設定|選單|搜尋)/i;
      var btns = document.querySelectorAll('button, [role="button"]');
      for (var i = 0; i < btns.length; i++) {
        var btn = btns[i];
        if (!btn || typeof btn.click !== 'function') continue;
        if (sheet && (btn === sheet || (sheet.contains && sheet.contains(btn)))) continue;
        if (btn.closest && btn.closest('#ag-perm-pill-host')) continue;
        var pressed = btn.getAttribute ? btn.getAttribute('aria-pressed') : '';
        var expanded = btn.getAttribute ? btn.getAttribute('aria-expanded') : '';
        var dState = btn.getAttribute ? btn.getAttribute('data-state') : '';
        if (pressed !== 'true' && expanded !== 'true' && dState !== 'open') continue;
        var r = btn.getBoundingClientRect ? btn.getBoundingClientRect() : null;
        if (!r || r.width <= 8 || r.height <= 8 || r.top < 0 || r.bottom > 76) continue;
        var meta = (
          String((btn.getAttribute && btn.getAttribute('aria-label')) || '') + ' ' +
          String((btn.getAttribute && btn.getAttribute('title')) || '') + ' ' +
          String((btn.getAttribute && btn.getAttribute('data-testid')) || '')
        ).trim();
        if (!meta || !allowRe.test(meta) || blockRe.test(meta)) continue;
        return btn;
      }
      return null;
    }

    function ptSheetStillOpen(sheet) {
      return !!(sheet && sheet.isConnected !== false && ptIsGenericOverlayVisible(sheet) && (!sheet.getAttribute || sheet.getAttribute('data-state') !== 'closed'));
    }

    function ptIsDrawerOrCodeSheetNode(el) {
      if (!el || !el.hasAttribute) return false;
      return (
        el.getAttribute('data-ag-pt-code-sheet') === '1' ||
        el.hasAttribute('vaul-drawer') ||
        el.hasAttribute('data-vaul-drawer') ||
        String(el.getAttribute('data-slot') || '').indexOf('drawer') >= 0
      );
    }

    function ptTriggerDrawerClose(sheet, opts) {
      opts = opts || {};
      var seq = (ptCtrl.closeAttemptSeq || 0) + 1;
      ptCtrl.closeAttemptSeq = seq;
      ptClearCloseTimers();
      ptCtrl.closingSheetMs = Date.now();
      ptCtrl.allowingProgrammaticClose = true;
      var touchedScrim = null;

      function canForceHide(el) {
        if (!el || ptIsInteractivePromptOrApprovalContainer(el)) return false;
        if (ptIsOrphanedBlankDrawer(el)) return true;
        return opts.forceFallback === true && ptIsDrawerOrCodeSheetNode(el);
      }

      function finishCloseAttempt() {
        if (ptCtrl.closeAttemptSeq !== seq) return;
        ptCtrl.allowingProgrammaticClose = false;
        try {
          if (touchedScrim && touchedScrim.isConnected !== false && touchedScrim.getAttribute('data-ag-pt-code-scrim') === '1') {
            touchedScrim.style.setProperty('pointer-events', 'none', 'important');
          }
        } catch (_) {}
        try {
          if (ptSheetStillOpen(sheet)) {
            if (canForceHide(sheet)) {
              ptForceHideOrphanDrawer(sheet);
            } else {
              sheet.removeAttribute('data-ag-pt-dragging');
              if (sheet.style) sheet.style.removeProperty('transition');
              if (sheet.getAttribute && sheet.getAttribute('data-ag-pt-code-sheet') === '1') {
                ptApplySheetInlineBackup(sheet);
              }
            }
          } else if (!ptFindActiveCodeSheet()) {
            ptClearCodeViewerSplit(false);
          }
        } catch (_) {}
        ptReportOverlayState(true);
      }

      try {
        var escInit = { key: 'Escape', code: 'Escape', keyCode: 27, which: 27, bubbles: true, cancelable: true, composed: true };
        var ae = document.activeElement;
        if (ae && sheet && sheet.contains && sheet.contains(ae) && ae.dispatchEvent) {
          var inCodeEd = !!(ae.closest && ae.closest('.monaco-editor, .monaco-diff-editor, .cm-editor'));
          if (!inCodeEd) {
            ae.dispatchEvent(new KeyboardEvent('keydown', escInit));
            ae.dispatchEvent(new KeyboardEvent('keyup', escInit));
          }
        }
        if (sheet && sheet.dispatchEvent) {
          sheet.dispatchEvent(new KeyboardEvent('keydown', escInit));
          sheet.dispatchEvent(new KeyboardEvent('keyup', escInit));
        }
        if (typeof document !== 'undefined' && document.dispatchEvent) {
          document.dispatchEvent(new KeyboardEvent('keydown', escInit));
          document.dispatchEvent(new KeyboardEvent('keyup', escInit));
        }
        if (typeof window !== 'undefined' && window.dispatchEvent) {
          window.dispatchEvent(new KeyboardEvent('keydown', escInit));
          window.dispatchEvent(new KeyboardEvent('keyup', escInit));
        }
      } catch (_) {}

      ptTrackCloseTimer(setTimeout(function() {
        if (ptCtrl.closeAttemptSeq !== seq) return;
        try {
          if (!ptSheetStillOpen(sheet)) {
            finishCloseAttempt();
            return;
          }
          var clickTarget = ptFindScrimForSheet(sheet);
          if (clickTarget && clickTarget.dispatchEvent) {
            touchedScrim = (clickTarget.hasAttribute && clickTarget.hasAttribute('data-ag-pt-code-scrim') && clickTarget.style) ? clickTarget : null;
            if (touchedScrim) touchedScrim.style.setProperty('pointer-events', 'auto', 'important');
            var pOpts = { bubbles: true, cancelable: true, composed: true, pointerId: 1, button: 0, buttons: 1, isPrimary: true, pointerType: 'mouse', clientX: 24, clientY: 80 };
            var mOpts = { bubbles: true, cancelable: true, composed: true, button: 0, buttons: 1, clientX: 24, clientY: 80 };
            try {
              if (typeof PointerEvent === 'function') clickTarget.dispatchEvent(new PointerEvent('pointerdown', pOpts));
            } catch (_) {}
            clickTarget.dispatchEvent(new MouseEvent('mousedown', mOpts));
            try {
              if (typeof PointerEvent === 'function') {
                clickTarget.dispatchEvent(new PointerEvent('pointerup', { bubbles: true, cancelable: true, composed: true, pointerId: 1, button: 0, buttons: 0, isPrimary: true, pointerType: 'mouse', clientX: 24, clientY: 80 }));
              }
            } catch (_) {}
            clickTarget.dispatchEvent(new MouseEvent('mouseup', { bubbles: true, cancelable: true, composed: true, button: 0, buttons: 0, clientX: 24, clientY: 80 }));
            clickTarget.dispatchEvent(new MouseEvent('click', { bubbles: true, cancelable: true, composed: true, button: 0, buttons: 0, clientX: 24, clientY: 80 }));
          } else if (document.body && document.body.dispatchEvent) {
            var bpOpts = { bubbles: true, cancelable: true, composed: true, pointerId: 1, button: 0, buttons: 1, isPrimary: true, pointerType: 'mouse', clientX: 12, clientY: 12 };
            var bmOpts = { bubbles: true, cancelable: true, composed: true, button: 0, buttons: 1, clientX: 12, clientY: 12 };
            try {
              if (typeof PointerEvent === 'function') document.body.dispatchEvent(new PointerEvent('pointerdown', bpOpts));
            } catch (_) {}
            document.body.dispatchEvent(new MouseEvent('mousedown', bmOpts));
            try {
              if (typeof PointerEvent === 'function') {
                document.body.dispatchEvent(new PointerEvent('pointerup', { bubbles: true, cancelable: true, composed: true, pointerId: 1, button: 0, buttons: 0, isPrimary: true, pointerType: 'mouse', clientX: 12, clientY: 12 }));
              }
            } catch (_) {}
            document.body.dispatchEvent(new MouseEvent('mouseup', { bubbles: true, cancelable: true, composed: true, button: 0, buttons: 0, clientX: 12, clientY: 12 }));
          }
        } catch (_) {}
      }, 55));

      ptTrackCloseTimer(setTimeout(function() {
        if (ptCtrl.closeAttemptSeq !== seq) return;
        try {
          if (!ptSheetStillOpen(sheet)) {
            finishCloseAttempt();
            return;
          }
          ptSimulateVaulDragDismiss(sheet, seq);
        } catch (_) {}
      }, 140));

      ptTrackCloseTimer(setTimeout(function() {
        if (ptCtrl.closeAttemptSeq !== seq) return;
        try {
          if (!ptSheetStillOpen(sheet)) {
            finishCloseAttempt();
            return;
          }
          var closeBtn = ptFindExplicitDrawerCloseButton(sheet) || ptFindActiveHeaderPanelToggle(sheet);
          if (closeBtn && typeof closeBtn.click === 'function') closeBtn.click();
        } catch (_) {}
      }, 310));

      ptTrackCloseTimer(setTimeout(finishCloseAttempt, 460));
    }

    window.__agReportWebOverlayState = ptReportOverlayState;
    window.__agHasOpenWebOverlay = function() {
      return !!((window.__agPermCtrl && window.__agPermCtrl.open === true) || ptFindDismissableWebOverlay() || (window === window.top && window.__agChildOverlayOpen === true));
    };
    window.__agTryDismissWebOverlay = function(forceArg) {
      if (window.__agPermCtrl && window.__agPermCtrl.open === true) {
        window.__agPermCtrl.open = false;
        if (typeof window.__agSyncPermissionUi === 'function') {
          try { window.__agSyncPermissionUi(); } catch (_) {}
        }
        ptReportOverlayState(true);
        return true;
      }
      var ov = ptFindDismissableWebOverlay();
      if (ov) {
        if (ptIsOrphanedBlankDrawer(ov)) {
          ptTriggerDrawerClose(ov, { forceFallback: true });
          setTimeout(function() {
            if (ptIsOrphanedBlankDrawer(ov)) {
              ptForceHideOrphanDrawer(ov);
            }
          }, 280);
          return true;
        }
        var now = Date.now();
        var prevAt = ov.__agDismissAttemptAt || 0;
        var count = (prevAt > 0 && (now - prevAt) <= 2500) ? (ov.__agDismissCount || 0) : 0;
        count++;
        ov.__agDismissCount = count;
        ov.__agDismissAttemptAt = now;
        var isDrawerOrCodeSheet = ptIsDrawerOrCodeSheetNode(ov);
        var isPrompt = ptIsInteractivePromptOrApprovalContainer(ov);
        if (count >= 3) {
          if (isDrawerOrCodeSheet && !isPrompt) {
            ptForceHideOrphanDrawer(ov);
            return true;
          }
          ov.__agDismissCount = 0;
          ov.__agDismissAttemptAt = 0;
          ptReportOverlayState(true);
          return false;
        }
        if (count === 2 || !!forceArg) {
          if (isDrawerOrCodeSheet && !isPrompt) {
            ptTriggerDrawerClose(ov, { forceFallback: true });
            setTimeout(function() { ptReportOverlayState(true); }, 180);
            setTimeout(function() { ptReportOverlayState(true); }, 500);
            return true;
          }
          ov.__agDismissCount = 0;
          ov.__agDismissAttemptAt = 0;
          ptReportOverlayState(true);
          return false;
        }
        ptTriggerDrawerClose(ov, { forceFallback: false });
        setTimeout(function() { ptReportOverlayState(true); }, 180);
        setTimeout(function() { ptReportOverlayState(true); }, 500);
        return true;
      }
      if (window === window.top && window.__agChildOverlayOpen === true && typeof window.__agResolveTrustedFrameOrigin === 'function') {
        var st = window.__agChildDismissState || (window.__agChildDismissState = { count: 0, lastAt: 0 });
        var now2 = Date.now();
        if (now2 - st.lastAt > 2500) st.count = 0;
        st.count++;
        st.lastAt = now2;
        if (st.count >= 3) {
          window.__agChildOverlayOpen = false;
          st.count = 0;
          ptReportOverlayState(true);
          return false;
        }
        var forwardedDismiss = false;
        var dFrames = document.querySelectorAll ? document.querySelectorAll('iframe') : [];
        for (var dfi = 0; dfi < dFrames.length; dfi++) {
          try {
            var df = dFrames[dfi];
            var dOrig = window.__agResolveTrustedFrameOrigin(df);
            if (dOrig && df && df.contentWindow) {
              df.contentWindow.postMessage({ type: '__ag_try_dismiss_overlay__', force: (st.count >= 2 || !!forceArg) }, dOrig);
              forwardedDismiss = true;
            }
          } catch (_) {}
        }
        if (forwardedDismiss) return true;
        window.__agChildOverlayOpen = false;
        ptReportOverlayState(true);
        return false;
      }
      ptReportOverlayState(true);
      return false;
    };
    window.__agOnRouteChangedDismissDrawers = function() {
      if (window.__agPermCtrl && window.__agPermCtrl.open === true) {
        window.__agPermCtrl.open = false;
        if (typeof window.__agSyncPermissionUi === 'function') {
          try { window.__agSyncPermissionUi(); } catch (_) {}
        }
      }
      setTimeout(function() {
        try {
          var roots = ptCollectRoots();
          var orphanSel = '[vaul-drawer], [data-vaul-drawer], [data-slot*="drawer"][data-state="open"], [data-ag-pt-code-sheet="1"]';
          for (var ri = 0; ri < roots.length; ri++) {
            var r = roots[ri];
            if (!r || ptIsPermHostRoot(r) || !r.querySelectorAll) continue;
            var list = r.querySelectorAll(orphanSel);
            for (var li = 0; li < list.length; li++) {
              var cand = list[li];
              if (!ptIsOrphanedBlankDrawer(cand)) continue;
              (function(orphanEl) {
                ptTriggerDrawerClose(orphanEl);
                setTimeout(function() {
                  if (ptIsOrphanedBlankDrawer(orphanEl)) {
                    ptForceHideOrphanDrawer(orphanEl);
                  }
                }, 260);
              })(cand);
            }
          }
          ptReportOverlayState();
        } catch (_) {}
      }, 360);
    };

    if (typeof document !== 'undefined') {
      if (document.body) {
        ptEnsureOverlayObserver();
        ptScheduleOverlayReport(120);
      } else if (document.addEventListener) {
        document.addEventListener('DOMContentLoaded', function() {
          ptEnsureOverlayObserver();
          ptScheduleOverlayReport(120);
        }, { passive: true });
      }
    }

    function ptInstallHandleDismiss() {
      if (typeof document === 'undefined' || typeof window === 'undefined') return;
      if (window.__agPtHandleDismissInstalled) return;
      window.__agPtHandleDismissInstalled = true;
      var drag = null;

      function cleanupStaleDrag() {
        if (!drag) return;
        var s = drag.sheet;
        drag = null;
        try {
          if (s && ptSheetStillOpen(s)) {
            s.removeAttribute('data-ag-pt-dragging');
            if (s.style) s.style.removeProperty('transition');
            if (s.getAttribute && s.getAttribute('data-ag-pt-code-sheet') === '1') {
              ptApplySheetInlineBackup(s);
            }
          }
        } catch (_) {}
      }

      function findHandleDragSheet() {
        var sheet = ptFindActiveCodeSheet();
        if (sheet) return sheet;
        var roots = ptCollectRoots();
        for (var i = roots.length - 1; i >= 0; i--) {
          var r = roots[i];
          if (!r || ptIsPermHostRoot(r) || !r.querySelector) continue;
          var d = r.querySelector('[vaul-drawer], [data-vaul-drawer]');
          if (d && ptIsGenericOverlayVisible(d)) return d;
        }
        return null;
      }

      function startDrag(target, x, y, mode, pointerId) {
        if (ptCtrl.allowingProgrammaticClose) return;
        if (!ptCtrl.active || !ptBool((ptCtrl.lastCfg || {}).collapseCodeBlocks, false)) return;
        if (drag && mode === 'touch' && drag.mode === 'pointer') return;
        var sheet = findHandleDragSheet();
        if (!sheet || !ptIsInSheetHandleZone(sheet, target, x, y)) return;
        sheet.setAttribute('data-ag-pt-dragging', '1');
        if (sheet.style) {
          sheet.style.removeProperty('transition');
          sheet.style.removeProperty('transform');
        }
        if (drag && drag.safetyTimer) clearTimeout(drag.safetyTimer);
        drag = {
          sheet: sheet,
          mode: mode,
          pointerId: pointerId,
          startX: x,
          startY: y,
          lastY: y,
          maxDy: 0,
          startMs: Date.now(),
          engaged: false,
          nativeMoved: false,
          customVisual: false,
          safetyTimer: setTimeout(cleanupStaleDrag, 8000)
        };
      }

      function moveDrag(x, y, ev) {
        if (!drag) return;
        var dx = x - drag.startX;
        var dy = y - drag.startY;
        drag.lastY = y;
        if (dy > drag.maxDy) drag.maxDy = dy;
        if (!drag.customVisual && ptReadTranslateY(drag.sheet) >= 3) {
          drag.nativeMoved = true;
        }
        if (!drag.engaged) {
          if (dy >= 8 && dy > Math.abs(dx) * 1.1) {
            drag.engaged = true;
          } else if (Math.abs(dx) > 16 || dy < -14) {
            var aborted = drag;
            drag = null;
            if (aborted.safetyTimer) clearTimeout(aborted.safetyTimer);
            setTimeout(function() {
              try {
                if (aborted.sheet && ptSheetStillOpen(aborted.sheet) && !aborted.nativeMoved) {
                  aborted.sheet.removeAttribute('data-ag-pt-dragging');
                  if (aborted.sheet.getAttribute && aborted.sheet.getAttribute('data-ag-pt-code-sheet') === '1') {
                    ptApplySheetInlineBackup(aborted.sheet);
                  }
                }
              } catch (_) {}
            }, 0);
            return;
          }
        }
        if (drag && drag.engaged) {
          if (!drag.nativeMoved && ptReadTranslateY(drag.sheet) < 3) {
            drag.customVisual = true;
            if (drag.sheet.style) {
              drag.sheet.style.setProperty('transition', 'none', 'important');
              drag.sheet.style.setProperty('transform', 'translate3d(0,' + Math.round(Math.max(0, dy)) + 'px,0)', 'important');
            }
            try { if (ev && ev.cancelable) ev.preventDefault(); } catch (_) {}
          } else if (!drag.customVisual) {
            drag.nativeMoved = true;
          }
        }
      }

      function endDrag(isCancel) {
        if (!drag) return;
        var d = drag;
        drag = null;
        if (d.safetyTimer) clearTimeout(d.safetyTimer);
        var dy = d.lastY - d.startY;
        var dt = Math.max(1, Date.now() - d.startMs);
        var vy = dy / dt;
        var shouldDismiss = (!isCancel && (dy >= 28 || (dy >= 14 && vy >= 0.25))) || (isCancel && d.engaged && d.maxDy >= 44 && dy >= 28);
        if (!d.engaged || !shouldDismiss) {
          if (d.customVisual && d.sheet.style) {
            d.sheet.style.setProperty('transition', 'transform 140ms ease-out', 'important');
            d.sheet.style.setProperty('transform', 'none', 'important');
            setTimeout(function() {
              try {
                if (d.sheet) {
                  d.sheet.removeAttribute('data-ag-pt-dragging');
                  if (d.sheet.style) d.sheet.style.removeProperty('transition');
                  if (ptSheetStillOpen(d.sheet) && d.sheet.getAttribute && d.sheet.getAttribute('data-ag-pt-code-sheet') === '1') {
                    ptApplySheetInlineBackup(d.sheet);
                  }
                }
              } catch (_) {}
            }, 160);
          } else {
            setTimeout(function() {
              try {
                if (d.sheet && ptSheetStillOpen(d.sheet)) {
                  d.sheet.removeAttribute('data-ag-pt-dragging');
                  if (d.sheet.getAttribute && d.sheet.getAttribute('data-ag-pt-code-sheet') === '1') {
                    ptApplySheetInlineBackup(d.sheet);
                  }
                }
              } catch (_) {}
            }, d.nativeMoved ? 180 : 40);
          }
          return;
        }
        if (d.nativeMoved) {
          setTimeout(function() {
            try {
              if (ptSheetStillOpen(d.sheet)) {
                ptTriggerDrawerClose(d.sheet, { fromHandleDrag: true, forceFallback: true });
              }
            } catch (_) {}
          }, 140);
        } else {
          if (d.customVisual && d.sheet.style) {
            d.sheet.style.setProperty('transition', 'transform 140ms ease-out', 'important');
            d.sheet.style.setProperty('transform', 'translate3d(0,100%,0)', 'important');
          }
          ptTriggerDrawerClose(d.sheet, { fromHandleDrag: true, forceFallback: true });
        }
      }

      document.addEventListener('pointerdown', function(ev) {
        if (!ev) return;
        if (ev.pointerType === 'mouse' && ev.button !== 0) return;
        startDrag(ev.target, ev.clientX, ev.clientY, 'pointer', ev.pointerId);
      }, true);
      document.addEventListener('pointermove', function(ev) {
        if (!drag || drag.mode !== 'pointer' || !ev) return;
        if (typeof drag.pointerId === 'number' && typeof ev.pointerId === 'number' && ev.pointerId !== drag.pointerId) return;
        moveDrag(ev.clientX, ev.clientY, ev);
      }, true);
      document.addEventListener('pointerup', function(ev) {
        if (!drag || drag.mode !== 'pointer') return;
        if (ev && typeof drag.pointerId === 'number' && typeof ev.pointerId === 'number' && ev.pointerId !== drag.pointerId) return;
        endDrag(false);
      }, true);
      document.addEventListener('pointercancel', function(ev) {
        if (!drag || drag.mode !== 'pointer') return;
        if (ev && typeof drag.pointerId === 'number' && typeof ev.pointerId === 'number' && ev.pointerId !== drag.pointerId) return;
        endDrag(true);
      }, true);

      document.addEventListener('touchstart', function(ev) {
        if (!ev || !ev.touches || ev.touches.length !== 1) return;
        if (drag && drag.mode === 'pointer') return;
        var t = ev.touches[0];
        startDrag(ev.target, t.clientX, t.clientY, 'touch', t.identifier);
      }, { capture: true, passive: true });
      document.addEventListener('touchmove', function(ev) {
        if (!drag || !ev || !ev.touches || !ev.touches.length) return;
        if (drag.mode === 'pointer') {
          if (drag.customVisual && ev.cancelable) {
            try { ev.preventDefault(); } catch (_) {}
          }
          return;
        }
        var t = ev.touches[0];
        moveDrag(t.clientX, t.clientY, ev);
      }, { capture: true, passive: false });
      document.addEventListener('touchend', function() {
        if (drag && drag.mode === 'touch') endDrag(false);
      }, true);
      document.addEventListener('touchcancel', function() {
        if (drag && drag.mode === 'touch') endDrag(true);
      }, true);
    }

    function ptInstallCodeSplitGuards() {
      if (typeof document === 'undefined' || typeof window === 'undefined') return;
      ptInstallHandleDismiss();
      var guardEvs = ['pointerdown', 'pointerup', 'mousedown', 'mouseup', 'click', 'touchstart', 'touchend'];
      var targetHost = document.body || document.documentElement;
      if (targetHost && !targetHost.__agPtCodeSplitGuard) {
        targetHost.__agPtCodeSplitGuard = true;
        for (var i = 0; i < guardEvs.length; i++) {
          targetHost.addEventListener(guardEvs[i], ptHandleOutsideCodeGuard, false);
        }
      }
      if (!window.__agPtCodeSplitResizeGuard) {
        window.__agPtCodeSplitResizeGuard = true;
        window.addEventListener('resize', function() {
          if (ptCtrl.active && ptBool((ptCtrl.lastCfg || {}).collapseCodeBlocks, false)) {
            ptScheduleCodeSplitSync(60);
          }
        });
      }
    }

    function ptApplyStyleToRoot(root, cssText) {
      if (!root || ptIsPermHostRoot(root)) return;
      var isDoc = (root === document);
      var container = isDoc ? (document.head || document.documentElement) : root;
      if (!container || !container.appendChild) return;
      var styleEl = isDoc ? document.getElementById(PT_STYLE_ID) : (root.getElementById ? root.getElementById(PT_STYLE_ID) : root.querySelector('#' + PT_STYLE_ID));
      if (!styleEl) {
        styleEl = document.createElement('style');
        styleEl.id = PT_STYLE_ID;
        if (typeof window.__agApplyStyleNonce === 'function') window.__agApplyStyleNonce(styleEl);
        container.appendChild(styleEl);
      }
      if (styleEl.textContent !== cssText) {
        styleEl.textContent = cssText;
      }
    }

    function ptRemoveAllStyles() {
      var roots = ptCollectRoots();
      for (var i = 0; i < roots.length; i++) {
        try {
          var r = roots[i];
          var el = (r === document) ? document.getElementById(PT_STYLE_ID) : (r.getElementById ? r.getElementById(PT_STYLE_ID) : r.querySelector('#' + PT_STYLE_ID));
          if (el && el.parentNode) el.parentNode.removeChild(el);
        } catch (_) {}
      }
    }

    function ptCollapseRoot(root) {
      if (!root || ptIsPermHostRoot(root) || !root.querySelectorAll) return;
      var detailsList = root.querySelectorAll('details[open]');
      for (var i = 0; i < detailsList.length; i++) {
        var d = detailsList[i];
        if (!d || ptIsComposerOrChrome(d)) continue;
        if (d.getAttribute('data-ag-pt-user-opened') === '1') continue;
        var sum = d.querySelector('summary');
        var sumSample = sum ? ptTextSample(sum) : ptTextSample(d);
        if (!PT_STAGE_RE.test(sumSample) && ptCtrl.running && i === detailsList.length - 1) continue;
        if (ptIsApprovalOrAction(d)) continue;
        d.open = false;
        d.setAttribute('data-ag-pt-auto-collapsed', '1');
      }

      var ariaToggles = root.querySelectorAll('button[aria-expanded="true"], [role="button"][aria-expanded="true"]');
      for (var j = 0; j < ariaToggles.length; j++) {
        var btn = ariaToggles[j];
        if (!btn || ptIsComposerOrChrome(btn)) continue;
        if (btn.getAttribute('data-ag-pt-user-opened') === '1') continue;
        if (ptCtrl.running && j === ariaToggles.length - 1) continue;
        var btnSample = ptTextSample(btn);
        if (!PT_STAGE_RE.test(btnSample)) continue;
        if (ptIsApprovalOrAction(btn)) continue;
        var controlsId = btn.getAttribute('aria-controls');
        if (controlsId && root.getElementById) {
          var panel = root.getElementById(controlsId);
          if (panel && ptIsApprovalOrAction(panel)) continue;
        }
        try {
          ptCtrl.programmatic = true;
          btn.setAttribute('data-ag-pt-auto-collapsed', '1');
          btn.click();
        } catch (_) {
        } finally {
          ptCtrl.programmatic = false;
        }
      }
    }

    function ptCollapseCompletedStages() {
      if (!ptCtrl.active || !ptBool(ptCtrl.lastCfg.autoCollapseStages, true)) return;
      var roots = ptCollectRoots();
      for (var i = 0; i < roots.length; i++) {
        try { ptCollapseRoot(roots[i]); } catch (_) {}
      }
    }

    function ptScheduleCollapse(delayMs) {
      if (!ptCtrl.active || !ptBool(ptCtrl.lastCfg.autoCollapseStages, true)) return;
      if (ptCtrl.timer) clearTimeout(ptCtrl.timer);
      ptCtrl.timer = setTimeout(function() {
        ptCtrl.timer = 0;
        ptCollapseCompletedStages();
      }, delayMs || 350);
    }

    function ptEnsureHooksOnRoot(root) {
      if (!root || !root.addEventListener) return;
      if (!root.__agPtFocusHooked) {
        root.__agPtFocusHooked = true;
        root.addEventListener('focusin', ptRecordFocusTarget, true);
      }
      if (!root.__agPtClickHooked) {
        root.__agPtClickHooked = true;
        root.addEventListener('click', ptRecordToggleClick, true);
      }
    }

    ptCtrl.onShadowRoot = function(sr) {
      if (ptIsPermHostRoot(sr)) return;
      ptEnsureHooksOnRoot(sr);
      if (!ptCtrl.active || isExcludedAuthHost()) return;
      var cssPair = ptBuildCssPair(ptCtrl.lastCfg || {});
      ptApplyStyleToRoot(sr, cssPair.srText);
      ptApplyCompactDom(sr, ptBool((ptCtrl.lastCfg || {}).compactLayout, true));
      var capCode = ptBool((ptCtrl.lastCfg || {}).collapseCodeBlocks, false);
      ptCapCodeBlocks(sr, capCode);
      if (capCode) ptScheduleCodeSplitSync(40);
      if (ptBool(ptCtrl.lastCfg.autoCollapseStages, true)) {
        ptScheduleCollapse(250);
      }
    };

    ptCtrl.disable = function() {
      ptCtrl.active = false;
      ptCtrl.cfgSig = '';
      if (ptCtrl.timer) {
        clearTimeout(ptCtrl.timer);
        ptCtrl.timer = 0;
      }
      if (ptCtrl.splitTimer) {
        clearTimeout(ptCtrl.splitTimer);
        ptCtrl.splitTimer = 0;
      }
      if (ptCtrl.domScanTimer) {
        try {
          if (typeof cancelAnimationFrame === 'function') cancelAnimationFrame(ptCtrl.domScanTimer);
          clearTimeout(ptCtrl.domScanTimer);
        } catch (_) {}
        ptCtrl.domScanTimer = 0;
      }
      if (ptCtrl.splitPollTimer) {
        clearInterval(ptCtrl.splitPollTimer);
        ptCtrl.splitPollTimer = 0;
      }
      if (ptCtrl.observer) {
        try { ptCtrl.observer.disconnect(); } catch (_) {}
        ptCtrl.observer = null;
      }
      ptCtrl.observedRoot = null;
      ptCtrl.lastCssPair = null;
      ptClearCodeViewerSplit(true);
      var rootsOff = ptCollectRoots();
      for (var ri = 0; ri < rootsOff.length; ri++) {
        ptApplyCompactDom(rootsOff[ri], false);
        ptCapCodeBlocks(rootsOff[ri], false);
      }
      ptRemoveAllStyles();
      if (typeof window.__agSyncPermissionUi === 'function') {
        setTimeout(function() { try { window.__agSyncPermissionUi(); } catch (_) {} }, 40);
      }
    };

    ptCtrl.apply = function(cfg) {
      cfg = cfg || {};
      ptCtrl.lastCfg = cfg;
      if (isExcludedAuthHost()) {
        ptCtrl.disable();
        return;
      }
      var wantCompact = ptBool(cfg.compactLayout, true);
      var capCode = ptBool(cfg.collapseCodeBlocks, false);
      var wantAutoCollapse = ptBool(cfg.autoCollapseStages, true);
      var nextSig = [
        wantCompact ? 1 : 0,
        ptNum(cfg.fontScale, 100, 80, 130),
        ptNum(cfg.codeFontScale, 92, 75, 120),
        wantAutoCollapse ? 1 : 0,
        capCode ? 1 : 0
      ].join('|');
      var cfgChanged = (!ptCtrl.active || ptCtrl.cfgSig !== nextSig);
      ptCtrl.active = true;
      ptCtrl.cfgSig = nextSig;
      ptInstallCodeSplitGuards();
      var cssPair = (!cfgChanged && ptCtrl.lastCssPair) ? ptCtrl.lastCssPair : ptBuildCssPair(cfg);
      ptCtrl.lastCssPair = cssPair;
      var roots = ptCollectRoots();
      for (var i = 0; i < roots.length; i++) {
        ptEnsureHooksOnRoot(roots[i]);
        ptApplyStyleToRoot(roots[i], roots[i] === document ? cssPair.docText : cssPair.srText);
        ptApplyCompactDom(roots[i], wantCompact);
      }
      ptSyncCodeViewerSplit(capCode);
      roots = ptCollectRoots();
      for (var ci = 0; ci < roots.length; ci++) {
        ptCapCodeBlocks(roots[ci], capCode);
      }
      if (capCode) {
        if (!ptCtrl.splitPollTimer) {
          ptCtrl.splitPollTimer = setInterval(function() {
            if (!ptCtrl.active || !ptBool((ptCtrl.lastCfg || {}).collapseCodeBlocks, false)) return;
            if (typeof document !== 'undefined' && document.visibilityState !== 'visible') return;
            ptSyncCodeViewerSplit(true);
          }, 500);
        }
      } else if (ptCtrl.splitPollTimer) {
        clearInterval(ptCtrl.splitPollTimer);
        ptCtrl.splitPollTimer = 0;
      }
      if (wantAutoCollapse || capCode || wantCompact) {
        var obsTarget = document.body || document.documentElement;
        if (typeof MutationObserver === 'function' && obsTarget && (!ptCtrl.observer || ptCtrl.observedRoot !== obsTarget)) {
          if (ptCtrl.observer) {
            try { ptCtrl.observer.disconnect(); } catch (_) {}
            ptCtrl.observer = null;
          }
          ptCtrl.observedRoot = obsTarget;
          ptCtrl.observer = new MutationObserver(function(muts) {
            if (!ptCtrl.active || ptCtrl.syncingSplit) return;
            if (!document.getElementById(PT_STYLE_ID) && ptCtrl.lastCssPair) {
              ptApplyStyleToRoot(document, ptCtrl.lastCssPair.docText);
            }
            var needCollapse = ptBool(ptCtrl.lastCfg.autoCollapseStages, true);
            var needCap = ptBool(ptCtrl.lastCfg.collapseCodeBlocks, false);
            var needCompact = ptBool(ptCtrl.lastCfg.compactLayout, true);
            if (!needCollapse && !needCap && !needCompact) return;
            var hasAdded = false;
            var hasSplitChange = false;
            var recentApply = ptCtrl.lastSplitAppliedMs && (Date.now() - ptCtrl.lastSplitAppliedMs < 80);
            for (var mi = 0; mi < muts.length; mi++) {
              var m = muts[mi];
              if (m.type === 'attributes') {
                if (m.attributeName && String(m.attributeName).indexOf('data-ag-pt-') === 0) continue;
                var tgt = m.target;
                if (m.attributeName === 'style' && tgt && tgt.hasAttribute && (
                  tgt.hasAttribute('data-ag-pt-compact') ||
                  tgt.hasAttribute('data-ag-pt-code-capped') ||
                  tgt.hasAttribute('data-ag-pt-chat-pushed') ||
                  (recentApply && (
                    tgt.getAttribute('data-ag-pt-code-sheet') === '1' ||
                    tgt.getAttribute('data-ag-pt-code-scrim') === '1'
                  ))
                )) continue;
                if (needCap) hasSplitChange = true;
                continue;
              }
              if (m.addedNodes && m.addedNodes.length > 0) {
                hasAdded = true;
                if (needCap) hasSplitChange = true;
              } else if (m.removedNodes && m.removedNodes.length > 0 && needCap) {
                hasSplitChange = true;
              }
            }
            if (hasAdded && (needCap || needCompact) && !ptCtrl.domScanTimer) {
              var sched = typeof requestAnimationFrame === 'function' ? requestAnimationFrame : function(fn) { return setTimeout(fn, 60); };
              ptCtrl.domScanTimer = sched(function() {
                ptCtrl.domScanTimer = 0;
                if (!ptCtrl.active || ptCtrl.syncingSplit) return;
                var rNow = ptCollectRoots();
                for (var rk = 0; rk < rNow.length; rk++) {
                  if (ptBool(ptCtrl.lastCfg.compactLayout, true)) ptApplyCompactDom(rNow[rk], true);
                  if (ptBool(ptCtrl.lastCfg.collapseCodeBlocks, false)) ptCapCodeBlocks(rNow[rk], true);
                }
              });
            }
            if (hasSplitChange && needCap) ptScheduleCodeSplitSync(60);
            if (hasAdded && needCollapse) ptScheduleCollapse(450);
          });
          ptCtrl.observer.observe(obsTarget, {
            childList: true,
            subtree: true,
            attributes: true,
            attributeFilter: ['class', 'style', 'data-state', 'aria-hidden', 'inert', 'data-scroll-locked']
          });
        }
        if (cfgChanged && wantAutoCollapse) ptScheduleCollapse(300);
      } else if (ptCtrl.observer) {
        try { ptCtrl.observer.disconnect(); } catch (_) {}
        ptCtrl.observer = null;
        ptCtrl.observedRoot = null;
      }
      if (cfgChanged && typeof window.__agSyncPermissionUi === 'function') {
        setTimeout(function() { try { window.__agSyncPermissionUi(); } catch (_) {} }, 40);
      }
    };

    var ptSyncErrLogged = false;
    function syncPowertoolsRuntime() {
      try {
        if (isExcludedAuthHost()) {
          ptCtrl.disable();
          return;
        }
        var rt = readHostRuntimeState();
        if (!rt || !rt.powertools) return;
        if (!rt.powertools.active) {
          ptCtrl.disable();
        } else {
          ptCtrl.apply(rt.powertools.config || {});
        }
      } catch (ptErr) {
        try {
          if (!ptSyncErrLogged && window.AntigravityHost && window.AntigravityHost.log) {
            ptSyncErrLogged = true;
            window.AntigravityHost.log(
              'host',
              'ERROR',
              'Powertools sync failed: ' + (ptErr && ptErr.message ? ptErr.message : String(ptErr)),
              __agHostTok
            );
          }
        } catch (_) {}
      }
    }
    window.__agSyncPowertoolsRuntime = syncPowertoolsRuntime;

    if (typeof document !== 'undefined') ptEnsureHooksOnRoot(document);
    window.addEventListener('ag-plugin-settings', function(ev) {
      var detail = ev && ev.detail ? ev.detail : null;
      var pid = 'builtin.agy-powertools-mobile';
      var myCfg = detail && detail[pid] ? detail[pid] : null;
      if (!myCfg) {
        syncPowertoolsRuntime();
      } else {
        ptCtrl.apply(myCfg);
      }
    });
    window.addEventListener('ag-chat-state', function(ev) {
      var running = !!(ev && ev.detail && ev.detail.running);
      var wasRunning = ptCtrl.running;
      ptCtrl.running = running;
      if (wasRunning && !running) ptScheduleCollapse(450);
    });

    function ptIsMonacoInput(el) {
      if (!el || el.nodeType !== 1) return false;
      var cls = String(el.className || '');
      return cls.indexOf('inputarea') >= 0 || !!(el.closest && el.closest('.monaco-editor'));
    }

    function ptComposerRectScore(el) {
      if (!el || el.isConnected === false) return -1;
      try {
        if (typeof getComputedStyle === 'function') {
          var st = getComputedStyle(el);
          if (st.display === 'none' || st.visibility === 'hidden') return -1;
        }
        var anchor = el;
        if (ptIsMonacoInput(el) && el.closest) {
          var host = el.closest('.monaco-editor');
          if (host) anchor = host;
        }
        if (!anchor.getBoundingClientRect) return -1;
        var r = anchor.getBoundingClientRect();
        if (r.width <= 2 || r.height <= 2) return -1;
        if (anchor === el && typeof getComputedStyle === 'function') {
          var st2 = getComputedStyle(el);
          if (parseFloat(st2.opacity || '1') <= 0.01) return -1;
        }
        return r.bottom * 1000 + r.width;
      } catch (_) {
        return -1;
      }
    }

    function ptFindVisibleComposer() {
      try {
        var ae = document.activeElement;
        while (ae && ae.shadowRoot && ae.shadowRoot.activeElement) {
          ae = ae.shadowRoot.activeElement;
        }
        if (ptIsComposerCandidate(ae) && ptComposerRectScore(ae) > 0) return ae;
      } catch (_) {}

      if (window.__agLastComposer && window.__agLastComposer.isConnected !== false &&
          ptIsComposerCandidate(window.__agLastComposer) && ptComposerRectScore(window.__agLastComposer) > 0) {
        return window.__agLastComposer;
      }

      var primary = [];
      var fallbackInputs = [];
      var roots = ptCollectRoots();
      for (var ri = 0; ri < roots.length; ri++) {
        var r = roots[ri];
        if (!r || !r.querySelectorAll) continue;
        var tas = r.querySelectorAll('textarea:not([disabled]):not([readonly]), [contenteditable]:not([contenteditable="false"]), [role="textbox"]');
        for (var i = 0; i < tas.length; i++) {
          var cand = tas[i];
          if (ptIsComposerCandidate(cand)) {
            var sc = ptComposerRectScore(cand);
            if (sc > 0) primary.push({ el: cand, score: sc });
          }
        }
        var ins = r.querySelectorAll('input:not([disabled]):not([readonly])');
        for (var j = 0; j < ins.length; j++) {
          var inp = ins[j];
          if (ptIsComposerCandidate(inp)) {
            var scIn = ptComposerRectScore(inp);
            if (scIn > 0) {
              var ir = inp.getBoundingClientRect();
              if (ir.width >= 120 && ir.height >= 24) {
                fallbackInputs.push({ el: inp, score: scIn });
              }
            }
          }
        }
      }
      var list = primary.length > 0 ? primary : fallbackInputs;
      if (list.length === 0) return null;
      list.sort(function(a, b) { return b.score - a.score; });
      return list[0].el;
    }

    function ptEditableText(el) {
      return String(el.innerText || el.textContent || '').replace(/[\u200B-\u200D\uFEFF\r\n]/g, '');
    }

    function ptTryInsertInFrame(txt) {
      if (!txt) return false;
      var target = ptFindVisibleComposer();
      if (!target) return false;
      var tag = String(target.tagName || '').toUpperCase();

      if (tag === 'TEXTAREA' || tag === 'INPUT') {
        var cur = String(target.value || '');
        var start = (typeof target.selectionStart === 'number') ? target.selectionStart : cur.length;
        var end = (typeof target.selectionEnd === 'number') ? target.selectionEnd : start;
        if (start < 0 || start > cur.length) start = cur.length;
        if (end < start || end > cur.length) end = start;
        var before = cur.slice(0, start);
        var after = cur.slice(end);
        var prefix = (before.length > 0 && !/\s/.test(before.slice(-1)) && !/^\s/.test(txt)) ? ' ' : '';
        var nextVal = before + prefix + txt + after;
        var proto = tag === 'TEXTAREA' ? window.HTMLTextAreaElement.prototype : window.HTMLInputElement.prototype;
        var setter = proto && Object.getOwnPropertyDescriptor(proto, 'value');
        if (setter && setter.set) {
          setter.set.call(target, nextVal);
        } else {
          target.value = nextVal;
        }
        var caret = before.length + prefix.length + txt.length;
        try { target.focus({ preventScroll: true }); } catch (_) { try { target.focus(); } catch (__) {} }
        try { target.setSelectionRange(caret, caret); } catch (_) {}
        try {
          target.dispatchEvent(new InputEvent('input', { bubbles: true, inputType: 'insertText', data: prefix + txt }));
        } catch (_) {
          target.dispatchEvent(new Event('input', { bubbles: true }));
        }
        target.dispatchEvent(new Event('change', { bubbles: true }));
        return true;
      }

      if (target.isContentEditable || (target.getAttribute && target.getAttribute('contenteditable') !== 'false')) {
        try { target.focus({ preventScroll: true }); } catch (_) { try { target.focus(); } catch (__) {} }
        var sel = window.getSelection ? window.getSelection() : null;
        if (!sel || sel.rangeCount === 0 || !target.contains(sel.anchorNode)) {
          if (sel) {
            var endR = document.createRange();
            endR.selectNodeContents(target);
            endR.collapse(false);
            sel.removeAllRanges();
            sel.addRange(endR);
          }
        }
        var beforeText = ptEditableText(target);
        var hadSelection = !!(sel && sel.rangeCount > 0 && !sel.isCollapsed);
        var charBeforeCaret = '';
        try {
          var firstR = (sel && sel.rangeCount > 0) ? sel.getRangeAt(0) : null;
          if (firstR && target.contains(firstR.startContainer)) {
            var preR = document.createRange();
            preR.setStart(target, 0);
            preR.setEnd(firstR.startContainer, firstR.startOffset);
            var preText = String(preR.toString() || '').replace(/[\u200B-\u200D\uFEFF]/g, '');
            charBeforeCaret = preText.slice(-1);
          } else {
            charBeforeCaret = beforeText.slice(-1);
          }
        } catch (_) {
          charBeforeCaret = beforeText.slice(-1);
        }
        var needSpace = charBeforeCaret.length > 0 && !/\s/.test(charBeforeCaret) && !/^\s/.test(txt);
        var payload = needSpace ? (' ' + txt) : txt;
        var mySeq = ++ptCtrl.insertSeq;

        // Stage A: single execCommand('insertText') with synchronous input spy (never dispatch manual beforeinput before execCommand)
        var sawInputEvent = false;
        var onInSpy = function(ev) {
          if (ev && (ev.target === target || (target.contains && target.contains(ev.target)))) {
            sawInputEvent = true;
          }
        };
        if (typeof document !== 'undefined' && document.addEventListener) {
          document.addEventListener('input', onInSpy, false);
        }
        var execOk = false;
        try {
          execOk = !!(document.execCommand && document.execCommand('insertText', false, payload));
        } catch (_) {
          execOk = false;
        } finally {
          if (typeof document !== 'undefined' && document.removeEventListener) {
            document.removeEventListener('input', onInSpy, false);
          }
        }
        if (ptEditableText(target) !== beforeText || sawInputEvent || (execOk && hadSelection)) {
          return true;
        }

        // Stage B: async 80ms microtask check -> single ClipboardEvent('paste')
        setTimeout(function() {
          try {
            if (ptCtrl.insertSeq !== mySeq || target.isConnected === false) return;
            if (ptEditableText(target) !== beforeText) return;
            try { target.focus({ preventScroll: true }); } catch (_) { try { target.focus(); } catch (__) {} }
            var pasteNotPrevented = true;
            if (typeof ClipboardEvent === 'function' && typeof DataTransfer === 'function') {
              var dt = new DataTransfer();
              dt.setData('text/plain', payload);
              var pasteEv = new ClipboardEvent('paste', { bubbles: true, cancelable: true, clipboardData: dt });
              pasteNotPrevented = target.dispatchEvent(pasteEv);
            }
            if (ptEditableText(target) !== beforeText) return;

            // Stage C: async 80ms check after Stage B -> single TextNode + InputEvent fallback
            setTimeout(function() {
              try {
                if (ptCtrl.insertSeq !== mySeq || target.isConnected === false) return;
                if (ptEditableText(target) !== beforeText || !pasteNotPrevented) return;
                var curSel = window.getSelection ? window.getSelection() : null;
                var tn = document.createTextNode(payload);
                if (curSel && curSel.rangeCount > 0 && target.contains(curSel.anchorNode)) {
                  var rg = curSel.getRangeAt(0);
                  rg.deleteContents();
                  rg.insertNode(tn);
                  rg.setStartAfter(tn);
                  rg.collapse(true);
                  curSel.removeAllRanges();
                  curSel.addRange(rg);
                } else {
                  target.appendChild(tn);
                }
                try {
                  target.dispatchEvent(new InputEvent('input', { bubbles: true, inputType: 'insertText', data: payload }));
                } catch (_) {
                  target.dispatchEvent(new Event('input', { bubbles: true }));
                }
              } catch (_) {}
            }, 80);
          } catch (_) {}
        }, 80);
        return true;
      }
      return false;
    }

    function ptForwardInsertToChildren(txt, reqId) {
      var msg = { type: '__ag_powertools_insert__', text: txt, reqId: reqId };
      var sent = [];
      function sendToFrame(frameEl, cw) {
        if (!cw || sent.indexOf(cw) >= 0) return;
        var tOrigin = (typeof window.__agResolveTrustedFrameOrigin === 'function')
          ? window.__agResolveTrustedFrameOrigin(frameEl)
          : '';
        if (!tOrigin) {
          try {
            var curOrigin = (window.location && window.location.origin) ? String(window.location.origin) : '';
            if (curOrigin && curOrigin !== 'null' && cw.location && cw.location.origin === curOrigin) {
              tOrigin = curOrigin;
            }
          } catch (_) {}
        }
        if (!tOrigin) return;
        sent.push(cw);
        try { cw.postMessage(msg, tOrigin); } catch (_) {}
      }
      try {
        var roots = ptCollectRoots();
        for (var ri = 0; ri < roots.length; ri++) {
          var ifs = roots[ri].querySelectorAll ? roots[ri].querySelectorAll('iframe') : [];
          for (var i = 0; i < ifs.length; i++) {
            sendToFrame(ifs[i], ifs[i].contentWindow);
          }
        }
      } catch (_) {}
    }

    function ptNextInsertReqId() {
      try {
        if (window.crypto && typeof window.crypto.randomUUID === 'function') {
          return 'pt_' + window.crypto.randomUUID();
        }
      } catch (_) {}
      return 'pt_' + Date.now() + '_' + (++ptCtrl.insertSeq) + '_' + Math.random().toString(36).slice(2, 10);
    }

    window.__agPowertoolsInsertPrompt = function(txt, reqId) {
      if (!txt) return false;
      var rid = reqId || ptNextInsertReqId();
      if (ptCtrl.seenInsertReqs.indexOf(rid) >= 0) return false;
      ptCtrl.seenInsertReqs.push(rid);
      if (ptCtrl.seenInsertReqs.length > 64) ptCtrl.seenInsertReqs.shift();

      var inserted = ptTryInsertInFrame(txt);
      if (!inserted) {
        ptForwardInsertToChildren(txt, rid);
      }
      return inserted;
    };

    window.addEventListener('message', function(ev) {
      try {
        var d = ev && ev.data;
        if (!d || d.type !== '__ag_powertools_insert__' || typeof d.text !== 'string') return;
        if (typeof window.__agIsTrustedOrigin === 'function' && !window.__agIsTrustedOrigin(ev.origin)) return;
        if (ev.source !== window.parent && ev.source !== window) return;
        window.__agPowertoolsInsertPrompt(d.text, d.reqId);
      } catch (_) {}
    });
    })();
  """.trimIndent()

  private fun buildSharedModelsQuotaScannerJs(): String = """
    var QUOTA_PRECHECK_RE = /weekly\s+(?:limit|quota|usage)|five[\s-]*hours?|5[\s-]*hours?|5\s+hours?|5[\s-]*hour|\b5h\b|session\s+limit|model\s+quota|resets?\s+in|refresh(?:es)?\s+in|claude\s+models?|每週限制|每週剩餘|每週額度|每週上限|每周限制|五小時|五小时|5\s*小時|5\s*小时|模型配額|claude\s*(?:&|and|和)\s*gpt|gemini\s*(?:models|模型)|%\s*(?:left|remaining|used|剩餘|剩余|已使用|已用)/i;
    var RESET_CUE_RE = /refresh(?:es|ed)?|reset(?:s)?|重設|重置|更新|\bin\s+\d|後|后|<1\s*m|less\s+than\s+a\s+minute|few\s+seconds/i;
    var POOL_PUNCT_RE = /[.。,，:：;；!?%]/;
    var CLAUDE_POOL_HDR_RE = /^(?:claude(?:\s*(?:&|and|和)\s*(?:gpt|partner|other))?|third[\s-]*party|non[\s-]*gemini|other)(?:\s*(?:models|模型))?$/i;
    var GEMINI_POOL_HDR_RE = /^(?:gemini\s*(?:models|模型)|google\s+gemini|gemini)$/i;
    var WEEKLY_HEADER_RE = /(?:^|\b)(?:weekly\s+(?:limit|quota|usage|window|allowance)|7[\s-]*day(?:s)?\s+(?:limit|quota|usage|window))|每週(?:額度|额度)?(?:剩餘|剩余)?(?:限制|上限)?|每周(?:额度|額度)?(?:剩余|剩餘)?(?:限制|上限)?/i;
    var FIVE_HOUR_HEADER_RE = /(?:^|[^\d])(?:five[\s-]*hours?|5[\s-]*hours?|5\s+hours?|\b5h\b|short[\s-]*term|session\s+limit|current\s+session|五小時|五小时|5\s*小時|5\s*小时|每\s*5\s*小時|短期)\s*(?:額度|额度|用量|視窗|窗口)?(?:剩餘|剩余)?(?:限制|上限|limit|quota|usage|window|allowance|reset)?/i;
    var FIVE_HOUR_PROSE_RE = /(?:five[\s-]*hours?|5[\s-]*hours?|5\s+hours?|\b5h\b|short[\s-]*term|session\s+limit|current\s+session|五小時|五小时|5\s*小時|5\s*小时|每\s*5\s*小時|短期額度)/i;
    var EXPLICIT_WEEKLY_EXHAUST_RE = /(?:used\s+all\s+of\s+your|reached\s+your|hit\s+your)[^\n.。]{0,28}weekly|weekly\s+(?:limit|quota)[^\n.。]{0,28}(?:reached|hit|exhausted|used\s+all)|(?:每週|每周)[^\n.。]{0,16}(?:已用盡|已達到|已达)/i;
    var EXPLICIT_FIVE_HOUR_EXHAUST_RE = /(?:used\s+all\s+of\s+your|reached\s+your|hit\s+your)[^\n.。]{0,28}(?:5[\s-]*hours?|five[\s-]*hours?|5h)|(?:5[\s-]*hours?|five[\s-]*hours?|5h|五小時|5\s*小時|五小时|5\s*小时)[^\n.。]{0,28}(?:reached|hit|exhausted|used\s+all|已用盡|已達到|已达)/i;
    var NOT_APPLICABLE_RE = /(?:five[\s-]*hours?|5[\s-]*hours?|5\s*小時|五小時|5\s*小时)[^\n.。]{0,40}(?:does\s+not\s+currently\s+apply|not\s+applicable|目前不適用|目前不适用)/i;

    function normText(s) {
      return String(s || '').replace(/\s+/g, ' ').trim();
    }

    function extractResetClause(s) {
      if (!s || !RESET_CUE_RE.test(s)) return '';
      var enAll = s.match(/(?:refresh(?:es|ed)?|reset(?:s)?)\s+in\s+([^.。!?\n]+)/gi);
      if (enAll && enAll.length) {
        var lastEn = enAll[enAll.length - 1];
        var mEn = lastEn.match(/(?:refresh(?:es|ed)?|reset(?:s)?)\s+in\s+([^.。!?\n]+)/i);
        if (mEn) return mEn[1].trim();
      }
      var zh1All = s.match(/(?:將於|将于|重設倒數[:：]?)\s*([^.。!?\n]+)/g);
      if (zh1All && zh1All.length) {
        var lastZh1 = zh1All[zh1All.length - 1];
        var mZh1 = lastZh1.match(/(?:將於|将于|重設倒數[:：]?)\s*([^.。!?\n]+)/);
        if (mZh1) return mZh1[1].trim();
      }
      var zh2 = s.match(/([^,，.。;；\n]+?)(?:完全)?(?:後重設|后重置|後更新|后刷新)/);
      if (zh2) return zh2[1].trim();
      var mIn = s.match(/\bin\s+([^.。!?\n]+)/i);
      if (mIn) return mIn[1].trim();
      return s;
    }

    function parseQuotaResetDurationMs(s) {
      var clause = extractResetClause(s);
      if (!clause) return 0;
      var low = clause.toLowerCase();
      if (low.indexOf('less than a minute') >= 0 || low.indexOf('less than 1 minute') >= 0 ||
          low.indexOf('<1m') >= 0 || low.indexOf('< 1m') >= 0 ||
          clause.indexOf('不到 1 分') >= 0 || clause.indexOf('不到1分') >= 0) {
        return 30000;
      }
      if (low.indexOf('a few seconds') >= 0 || clause.indexOf('幾秒') >= 0 || clause.indexOf('几秒') >= 0) {
        return 15000;
      }
      var totalSec = 0;
      var matched = false;
      var rx = /(\d+(?:\.\d+)?)\s*(days?|d|hours?|hrs?|h|minutes?|mins?|min|m|seconds?|secs?|sec|s|天|小時|小时|分鐘|分钟|分|秒)/gi;
      var m;
      while ((m = rx.exec(low)) !== null) {
        var val = parseFloat(m[1]);
        if (!(val >= 0)) continue;
        var u = m[2];
        if (u === 'day' || u === 'days' || u === 'd' || u === '天') {
          totalSec += val * 86400; matched = true;
        } else if (u === 'hour' || u === 'hours' || u === 'hr' || u === 'hrs' || u === 'h' || u === '小時' || u === '小时') {
          totalSec += val * 3600; matched = true;
        } else if (u === 'minute' || u === 'minutes' || u === 'min' || u === 'mins' || u === 'm' || u === '分鐘' || u === '分钟' || u === '分') {
          totalSec += val * 60; matched = true;
        } else if (u === 'second' || u === 'seconds' || u === 'sec' || u === 'secs' || u === 's' || u === '秒') {
          totalSec += val; matched = true;
        }
      }
      return matched && totalSec > 0 ? Math.round(totalSec * 1000) : 0;
    }

    function parseTransformFillRatio(styleObj) {
      try {
        var tf = styleObj ? String(styleObj.transform || '') : '';
        if (!tf) return null;
        var tx = tf.match(/translateX\(\s*(-?\d+(?:\.\d+)?)\s*%\s*\)/i);
        if (tx) {
          var v = parseFloat(tx[1]);
          if (v <= 0 && v >= -100) return Math.max(0, Math.min(1, (100 + v) / 100));
        }
        var sx = tf.match(/scaleX\(\s*(\d+(?:\.\d+)?)\s*\)/i);
        if (sx) {
          var s = parseFloat(sx[1]);
          if (s >= 0 && s <= 1) return s;
        }
      } catch (_) {}
      return null;
    }

    function readProgressFillRatio(el) {
      try {
        if (!el || el.nodeType !== 1) return null;
        var role = el.getAttribute ? (el.getAttribute('role') || '') : '';
        if (el.tagName === 'PROGRESS' || role === 'progressbar' || role === 'meter') {
          var vn = parseFloat(el.getAttribute('aria-valuenow') || el.getAttribute('value') || '');
          var vmin = parseFloat(el.getAttribute('aria-valuemin') || '0');
          var vmax = parseFloat(el.getAttribute('aria-valuemax') || el.getAttribute('max') || '100');
          if (!isNaN(vn) && !isNaN(vmax) && vmax > vmin) {
            var r = (vn - (isNaN(vmin) ? 0 : vmin)) / (vmax - (isNaN(vmin) ? 0 : vmin));
            return Math.max(0, Math.min(1, r));
          }
          if (el.children && el.children.length >= 1) {
            for (var ci = 0; ci < el.children.length; ci++) {
              var ch = el.children[ci];
              var sw = ch.style ? String(ch.style.width || '') : '';
              var pm = sw.match(/^(\d+(?:\.\d+)?)\s*%$/);
              if (pm) return Math.max(0, Math.min(1, parseFloat(pm[1]) / 100));
              var tfr = parseTransformFillRatio(ch.style);
              if (tfr !== null) return tfr;
            }
          }
        }
        var cls = typeof el.className === 'string' ? el.className : '';
        var al = el.getAttribute ? (el.getAttribute('aria-label') || '') : '';
        if ((/progress|meter|bar|fill/i.test(cls) || /progress|meter|quota/i.test(al)) && el.style) {
          var wStr = String(el.style.width || '');
          var wm = wStr.match(/^(\d+(?:\.\d+)?)\s*%$/);
          if (wm) return Math.max(0, Math.min(1, parseFloat(wm[1]) / 100));
          var elTf = parseTransformFillRatio(el.style);
          if (elTf !== null) return elTf;
        }
      } catch (_) {}
      return null;
    }

    function scanModelsQuotaResult() {
      var rootEl = document.body || document.documentElement;
      if (!rootEl) return null;

      var hitPrecheck = QUOTA_PRECHECK_RE.test(rootEl.textContent || '');
      var shadows = Array.isArray(window.__agEarlyShadowRoots) ? window.__agEarlyShadowRoots : [];
      if (!hitPrecheck) {
        for (var si = 0; si < shadows.length; si++) {
          var sRoot = shadows[si];
          if (sRoot && sRoot.host && sRoot.host.isConnected && QUOTA_PRECHECK_RE.test(sRoot.textContent || '')) {
            hitPrecheck = true;
            break;
          }
        }
      }
      if (!hitPrecheck) return null;

      var curPool = '';
      var curWin = '';
      var pendingUsed = false;
      var nodesSinceWinHdr = 999;
      var nowMs = Date.now();
      var buckets = {};
      var notAppPools = {};

      function recordObs(pool, winKey, remFrac, resetMs, fromText) {
        if (!pool || !winKey) return;
        if (winKey === 'five_hour' && notAppPools[pool]) return;
        var targetWin = (winKey === 'five_hour' && resetMs && resetMs > 6 * 3600000) ? 'weekly' : winKey;
        if (!buckets[pool]) buckets[pool] = {};
        if (!buckets[pool][targetWin]) buckets[pool][targetWin] = { hasPct: false, hasTextPct: false, rem: 0, used: 0, resetMs: 0 };
        var slot = buckets[pool][targetWin];
        if (remFrac !== null && remFrac !== undefined && !isNaN(remFrac)) {
          var clampedRem = Math.max(0, Math.min(1, remFrac));
          slot.hasPct = true;
          if (fromText) slot.hasTextPct = true;
          slot.rem = clampedRem;
          slot.used = Math.round((1 - clampedRem) * 1000) / 10;
        }
        if (resetMs && resetMs > 0) {
          var rawTarget = nowMs + resetMs;
          slot.resetMs = Math.round(rawTarget / 60000) * 60000;
        }
      }

      function processLabelText(raw) {
        var s = normText(raw);
        if (!s || s.length > 260) return;
        var low = s.toLowerCase();

        var isConcisePool = s.length <= 48 && !POOL_PUNCT_RE.test(s);
        if (isConcisePool) {
          if (CLAUDE_POOL_HDR_RE.test(s)) {
            curPool = 'claude_gpt';
            curWin = '';
            pendingUsed = false;
            nodesSinceWinHdr = 999;
          } else if (GEMINI_POOL_HDR_RE.test(s)) {
            curPool = 'gemini';
            curWin = '';
            pendingUsed = false;
            nodesSinceWinHdr = 999;
          }
        }

        var hasNaPhrase = NOT_APPLICABLE_RE.test(s);
        var isConciseHdr = (
          !hasNaPhrase &&
          s.length <= 48 &&
          low.indexOf('refresh') < 0 &&
          low.indexOf('reset') < 0 &&
          s.indexOf('重設') < 0 &&
          s.indexOf('重置') < 0 &&
          s.indexOf('更新') < 0 &&
          low.indexOf('does not') < 0 &&
          s.indexOf('目前不適用') < 0 &&
          s.indexOf('目前不适用') < 0
        );
        var isInlineLeadingHdr = (
          !hasNaPhrase &&
          s.length <= 110 &&
          low.indexOf('does not') < 0 &&
          s.indexOf('目前不適用') < 0 &&
          s.indexOf('目前不适用') < 0
        );
        var switchedWin = false;
        if (isConciseHdr || isInlineLeadingHdr) {
          var wkHdrM = s.match(WEEKLY_HEADER_RE);
          var fhHdrM = s.match(FIVE_HOUR_HEADER_RE);
          var wkIdx = wkHdrM ? (wkHdrM.index || 0) : 999;
          var fhIdx = fhHdrM ? (fhHdrM.index || 0) : 999;
          var wkValid = !!wkHdrM && (isConciseHdr || wkIdx <= 24);
          var fhValid = !!fhHdrM && (isConciseHdr || fhIdx <= 24);
          if (wkValid && (!fhValid || wkIdx <= fhIdx)) {
            curWin = 'weekly';
            nodesSinceWinHdr = 0;
            switchedWin = true;
            pendingUsed = (s.length <= 45 && /used|已使用|已用/i.test(s) && !/remaining|left|剩餘|剩余/i.test(s));
          } else if (fhValid) {
            curWin = 'five_hour';
            nodesSinceWinHdr = 0;
            switchedWin = true;
            pendingUsed = (s.length <= 45 && /used|已使用|已用/i.test(s) && !/remaining|left|剩餘|剩余/i.test(s));
          }
        }
        if (!switchedWin) {
          nodesSinceWinHdr++;
        }

        if (!curPool) return;

        if (hasNaPhrase) {
          notAppPools[curPool] = true;
          if (buckets[curPool]) delete buckets[curPool].five_hour;
          if (/used\s+all\s+of\s+your|reached\s+your|hit\s+your|已用盡|已達到|已达/i.test(s)) {
            recordObs(curPool, 'weekly', 0, 0, true);
          }
          var naDurMs = parseQuotaResetDurationMs(s);
          if (naDurMs > 0) {
            recordObs(curPool, 'weekly', null, naDurMs, false);
          }
          return;
        }

        var isWeeklyProse = low.indexOf('weekly limit') >= 0 || low.indexOf('weekly quota') >= 0 ||
                            s.indexOf('每週額度') >= 0 || s.indexOf('每周额度') >= 0 ||
                            s.indexOf('每週上限') >= 0 || s.indexOf('每周上限') >= 0;
        var isFiveHourProse = FIVE_HOUR_PROSE_RE.test(s);
        var isExplicitWeeklyExhaust = EXPLICIT_WEEKLY_EXHAUST_RE.test(s);
        var isExplicitFiveHourExhaust = EXPLICIT_FIVE_HOUR_EXHAUST_RE.test(s);
        var pctTargetWin = (isFiveHourProse && !isWeeklyProse) ? 'five_hour' : ((isWeeklyProse && !isFiveHourProse) ? 'weekly' : curWin);

        var durMs = parseQuotaResetDurationMs(s);
        var effectivePctTarget = pctTargetWin || (
          (durMs > 0 && durMs <= 6 * 3600000 && !isWeeklyProse) ? 'five_hour'
          : ((durMs > 6 * 3600000 && !isFiveHourProse) ? 'weekly' : '')
        );

        if (effectivePctTarget) {
          var mRem = s.match(/(\d+(?:\.\d+)?)\s*%\s*(?:left|remaining|剩餘|剩余)/i) ||
                     s.match(/(?:left|remaining|剩餘|剩余)\s*[:：]?\s*(\d+(?:\.\d+)?)\s*%/i);
          var mUsed = s.match(/(\d+(?:\.\d+)?)\s*%\s*(?:used|consumed|已使用|已用)/i) ||
                      s.match(/(?:used|consumed|已使用|已用)\s*[:：]?\s*(\d+(?:\.\d+)?)\s*%/i);

          if (mRem) {
            recordObs(curPool, effectivePctTarget, parseFloat(mRem[1]) / 100, 0, true);
          } else if (mUsed) {
            recordObs(curPool, effectivePctTarget, 1 - parseFloat(mUsed[1]) / 100, 0, true);
          } else if (/used\s+all\s+of\s+your|reached\s+your|hit\s+your|已用盡|已達到|已达/i.test(s)) {
            var exhaustTarget = isExplicitFiveHourExhaust ? 'five_hour' : (isExplicitWeeklyExhaust ? 'weekly' : effectivePctTarget);
            recordObs(curPool, exhaustTarget, 0, 0, true);
          } else {
            var mPct = s.match(/(?:^|[^\d.])(\d+(?:\.\d+)?)\s*%/);
            if (mPct) {
              var pv = parseFloat(mPct[1]);
              if (pv >= 0 && pv <= 100) {
                recordObs(curPool, effectivePctTarget, pendingUsed ? (1 - pv / 100) : (pv / 100), 0, true);
              }
            }
          }
        }

        if (durMs > 0) {
          if ((isWeeklyProse && !isFiveHourProse) || durMs > 6 * 3600000) {
            recordObs(curPool, 'weekly', null, durMs, false);
          } else if (isFiveHourProse && !isWeeklyProse) {
            recordObs(curPool, 'five_hour', null, durMs, false);
          } else if (durMs <= 6 * 3600000) {
            recordObs(curPool, 'five_hour', null, durMs, false);
          } else if (curWin) {
            recordObs(curPool, curWin, null, durMs, false);
          }
        }
      }

      var visitedCount = 0;
      function walkNode(n) {
        if (!n || visitedCount > 2500) return;
        visitedCount++;
        if (n.nodeType === 3) {
          processLabelText(n.nodeValue);
          return;
        }
        if (n.nodeType === 1) {
          var tag = (n.tagName || '').toUpperCase();
          if (tag === 'SCRIPT' || tag === 'STYLE' || tag === 'SVG' || tag === 'NOSCRIPT' || tag === 'PRE' || tag === 'CODE') return;
          if (n.getAttribute) {
            var tid = n.getAttribute('data-testid') || '';
            if (tid === 'planner-response-text' || tid === 'user-input-step') return;
            var al = n.getAttribute('aria-label');
            if (al) processLabelText(al);
          }
          if (n.style && (n.style.display === 'none' || n.style.visibility === 'hidden')) return;
          if (curPool && curWin && nodesSinceWinHdr <= 28) {
            var ratio = readProgressFillRatio(n);
            nodesSinceWinHdr++;
            if (ratio !== null) {
              var curSlot = buckets[curPool] && buckets[curPool][curWin];
              if (!curSlot || !curSlot.hasPct) {
                recordObs(curPool, curWin, pendingUsed ? (1 - ratio) : ratio, 0, false);
              }
            }
          }
          if (n.shadowRoot) {
            walkNode(n.shadowRoot);
          }
        }
        var ch = n.childNodes;
        if (ch) {
          for (var i = 0; i < ch.length; i++) {
            walkNode(ch[i]);
          }
        }
      }

      walkNode(rootEl);
      for (var j = 0; j < shadows.length; j++) {
        var sr = shadows[j];
        if (sr && sr.host && sr.host.isConnected && !rootEl.contains(sr.host)) {
          walkNode(sr);
        }
      }

      var out = {};
      var hasClaude = false;
      var hasGemini = false;
      var hasClaudeComplete = false;
      var hasGeminiComplete = false;
      var poolMap = { claude_gpt: 'claudeGpt', gemini: 'gemini' };
      var poolKeys = ['claude_gpt', 'gemini'];
      for (var pi = 0; pi < poolKeys.length; pi++) {
        var pk = poolKeys[pi];
        var pSrc = buckets[pk];
        var pNa = Boolean(notAppPools[pk]);
        if (!pSrc && !pNa) continue;
        var pOut = {};
        if (pSrc && pSrc.weekly && pSrc.weekly.hasPct) {
          pOut.weekly = {
            usedPercent: pSrc.weekly.used,
            remainingFraction: pSrc.weekly.rem,
            nextResetEpochMs: pSrc.weekly.resetMs
          };
        }
        if (pSrc && pSrc.five_hour && pSrc.five_hour.hasPct && !pNa) {
          pOut.fiveHour = {
            usedPercent: pSrc.five_hour.used,
            remainingFraction: pSrc.five_hour.rem,
            nextResetEpochMs: pSrc.five_hour.resetMs
          };
        }
        if (pNa && !pOut.fiveHour) {
          pOut.fiveHourNotApplicable = true;
        }
        if (pOut.weekly || pOut.fiveHour || pOut.fiveHourNotApplicable) {
          out[poolMap[pk]] = pOut;
          if (pk === 'claude_gpt') {
            if (pOut.weekly || pOut.fiveHour) hasClaude = true;
            if (pOut.weekly && (pOut.fiveHour || pOut.fiveHourNotApplicable)) hasClaudeComplete = true;
          }
          if (pk === 'gemini') {
            if (pOut.weekly || pOut.fiveHour) hasGemini = true;
            if (pOut.weekly && (pOut.fiveHour || pOut.fiveHourNotApplicable)) hasGeminiComplete = true;
          }
        }
      }
      if (!hasClaude && !hasGemini && !out.claudeGpt && !out.gemini) return null;
      return {
        payloadStr: JSON.stringify(out),
        hasClaude: hasClaude,
        hasGemini: hasGemini,
        hasComplete: hasClaudeComplete && hasGeminiComplete
      };
    }
  """.trimIndent()

  /**
   * Ultra-lightweight document-start bootstrap for the silent off-screen quota probe WebView.
   * Never injects the translator runtime; automatically opens Settings -> Models when needed,
   * captures rendered quota metrics, reports via [AntigravityHost], and signals completion so
   * the probe WebView can be destroyed immediately.
   */
  fun buildSilentQuotaProbeBootstrap(
    hostToken: String = "",
    allowedOriginRules: Set<String> = emptySet(),
  ): String = compactJsLines("""
    (function() {
      var __agHostTok = ${JSONObject.quote(hostToken)};
      try {
        function isExcludedAuthHost() {
          try {
            var h = String((typeof location !== 'undefined' && location.hostname) ? location.hostname : '').toLowerCase().replace(/\.+$/, '');
            if (!h) return true;
            return $EXCLUDED_AUTH_HOST_REGEX_JS.test(h);
          } catch (_) {
            return true;
          }
        }
        if (isExcludedAuthHost()) {
          if (window === window.top) {
            try {
              if (window.AntigravityHost && window.AntigravityHost.reportQuotaProbeDone) {
                window.AntigravityHost.reportQuotaProbeDone('auth_required', __agHostTok);
              }
            } catch (_) {}
          }
          return;
        }
        ${buildAllowedTopOriginCheckJs(allowedOriginRules)}
        if (!isAllowedFrameContext()) return;

        if (window.__agSilentProbeRunning) return;
        window.__agSilentProbeRunning = true;
        window.__agEarlyShadowRoots = window.__agEarlyShadowRoots || [];

        if (typeof Element !== 'undefined' && Element.prototype && Element.prototype.attachShadow && !Element.prototype.__agShadowHooked) {
          Element.prototype.__agShadowHooked = true;
          var origAttachShadow = Element.prototype.attachShadow;
          Element.prototype.attachShadow = function(init) {
            var sr = origAttachShadow.call(this, init);
            try {
              if (sr) {
                var arr = window.__agEarlyShadowRoots;
                var w = 0;
                for (var si = 0; si < arr.length; si++) {
                  if (arr[si] && arr[si].host && arr[si].host.isConnected !== false) arr[w++] = arr[si];
                }
                arr.length = w;
                if (arr.length < 250) arr.push(sr);
              }
            } catch (_) {}
            return sr;
          };
        }

        ${buildSharedModelsQuotaScannerJs()}

        function isElemVisible(el) {
          try {
            if (!el || !el.getBoundingClientRect) return false;
            var r = el.getBoundingClientRect();
            if (r.width <= 4 || r.height <= 4) return false;
            if (typeof getComputedStyle === 'function') {
              var st = getComputedStyle(el);
              if (st.display === 'none' || st.visibility === 'hidden' || parseFloat(st.opacity || '1') <= 0.01) return false;
            }
            return true;
          } catch (_) {
            return false;
          }
        }

        function allRootsList() {
          var list = [];
          if (document.body || document.documentElement) list.push(document.body || document.documentElement);
          var shadows = Array.isArray(window.__agEarlyShadowRoots) ? window.__agEarlyShadowRoots : [];
          for (var i = 0; i < shadows.length; i++) {
            if (shadows[i] && shadows[i].host && shadows[i].host.isConnected) list.push(shadows[i]);
          }
          return list;
        }

        function findClickableUsageItem() {
          var roots = allRootsList();
          var usageRe = /^(?:Usage|Model\s+Usage|Usage\s*&\s*Quota|Quota|用量|使用量|額度|模型用量|模型配額)$/i;
          for (var ri = 0; ri < roots.length; ri++) {
            var els = roots[ri].querySelectorAll ? roots[ri].querySelectorAll('button, a, [role="tab"], [role="menuitem"], [role="button"], li, [data-testid*="usage" i], a[href*="usage" i]') : [];
            for (var i = 0; i < els.length; i++) {
              var el = els[i];
              if (!isElemVisible(el)) continue;
              var t = normText(el.textContent || el.getAttribute('aria-label') || '');
              var matchesAttr = false;
              try {
                matchesAttr = !!(el.matches && el.matches('[data-testid*="usage" i], a[href*="usage" i]'));
              } catch (_) {}
              if (usageRe.test(t) || (matchesAttr && t.length <= 48)) {
                return el;
              }
            }
          }
          for (var rj = 0; rj < roots.length; rj++) {
            var rows = roots[rj].querySelectorAll ? roots[rj].querySelectorAll('[role="dialog"] [role="button"], [role="dialog"] [tabindex], [role="dialog"] button, [role="dialog"] a, [role="dialog"] li, [vaul-drawer] [role="button"], [vaul-drawer] [tabindex], [vaul-drawer] button, [vaul-drawer] a, [vaul-drawer] li, [data-vaul-drawer] [role="button"], [data-vaul-drawer] [tabindex], [data-vaul-drawer] button, [data-vaul-drawer] a, [data-vaul-drawer] li, nav [role="button"], nav [tabindex], nav button, nav a, nav li') : [];
            for (var j = 0; j < rows.length; j++) {
              var row = rows[j];
              if (!isElemVisible(row)) continue;
              var firstLine = String(row.innerText || row.textContent || '').split(/\r?\n/)[0].replace(/[^\S\r\n]+/g, ' ').trim();
              if (firstLine && firstLine.length <= 32 && usageRe.test(firstLine)) {
                return row;
              }
            }
          }
          return null;
        }

        function findClickableModelsItem() {
          var roots = allRootsList();
          var modelsRe = /^(?:Models|Models\s*&\s*Usage|Model\s+Quota|驅動模型|驅動模型與用量|模型|模型配額)$/i;
          for (var ri = 0; ri < roots.length; ri++) {
            var els = roots[ri].querySelectorAll ? roots[ri].querySelectorAll('button, a, [role="tab"], [role="menuitem"], [role="button"], li') : [];
            for (var i = 0; i < els.length; i++) {
              var el = els[i];
              if (!isElemVisible(el)) continue;
              var t = normText(el.textContent || el.getAttribute('aria-label') || '');
              if (modelsRe.test(t)) {
                return el;
              }
            }
          }
          for (var rj = 0; rj < roots.length; rj++) {
            var rows = roots[rj].querySelectorAll ? roots[rj].querySelectorAll('[role="dialog"] [role="button"], [role="dialog"] [tabindex], [role="dialog"] button, [role="dialog"] a, [role="dialog"] li, [vaul-drawer] [role="button"], [vaul-drawer] [tabindex], [vaul-drawer] button, [vaul-drawer] a, [vaul-drawer] li, [data-vaul-drawer] [role="button"], [data-vaul-drawer] [tabindex], [data-vaul-drawer] button, [data-vaul-drawer] a, [data-vaul-drawer] li, nav [role="button"], nav [tabindex], nav button, nav a, nav li') : [];
            for (var j = 0; j < rows.length; j++) {
              var row = rows[j];
              if (!isElemVisible(row)) continue;
              var firstLine = String(row.innerText || row.textContent || '').split(/\r?\n/)[0].replace(/[^\S\r\n]+/g, ' ').trim();
              if (firstLine && firstLine.length <= 32 && modelsRe.test(firstLine)) {
                return row;
              }
            }
          }
          return null;
        }

        function elemMeta(el) {
          if (!el) return '';
          var aria = el.getAttribute ? (el.getAttribute('aria-label') || '') : '';
          var title = el.getAttribute ? (el.getAttribute('title') || '') : '';
          var tid = el.getAttribute ? (el.getAttribute('data-testid') || '') : '';
          var cls = typeof el.className === 'string' ? el.className : '';
          var txt = normText(el.textContent || '');
          return (aria + ' ' + title + ' ' + tid + ' ' + cls + ' ' + txt).trim();
        }

        function findClickableSettingsButton() {
          var roots = allRootsList();
          var searchRe = /(?:search|find|搜尋|搜索)/i;
          var skipTopBarRe = /(?:search|find|搜尋|搜索|avatar|user|profile|account|feedback|reload|refresh|back|返回|close|關閉|more)/i;
          var explicitSel = '[aria-label*="Settings" i], [aria-label*="設定"], [aria-label*="设置"], [title*="Settings" i], [title*="設定"], [title*="设置"], [data-testid*="settings" i], a[href*="settings"]';
          for (var ri = 0; ri < roots.length; ri++) {
            var r = roots[ri];
            var exp = r.querySelectorAll ? r.querySelectorAll(explicitSel) : [];
            for (var i = 0; i < exp.length; i++) {
              var cand = exp[i];
              if (!isElemVisible(cand)) continue;
              var cMeta = ((cand.getAttribute('aria-label') || '') + ' ' + (cand.getAttribute('title') || '') + ' ' + normText(cand.textContent || ''));
              if (searchRe.test(cMeta)) continue;
              return cand;
            }
          }
          for (var rj = 0; rj < roots.length; rj++) {
            var btns = roots[rj].querySelectorAll ? roots[rj].querySelectorAll('button, [role="button"], a') : [];
            for (var bi = 0; bi < btns.length; bi++) {
              var b = btns[bi];
              if (!isElemVisible(b)) continue;
              var rect = b.getBoundingClientRect();
              if (rect.top < 0 || rect.top > 140 || rect.width > 72 || rect.height > 72) continue;
              var meta = elemMeta(b);
              if (skipTopBarRe.test(meta)) continue;
              var txt = normText(b.textContent || '').toLowerCase();
              if (txt === 'settings' || txt === '設定' || txt === '设置') return b;
              if (b.querySelector) {
                var iconSpans = b.querySelectorAll('span.material-symbols-outlined, span.material-icons');
                for (var isi = 0; isi < iconSpans.length; isi++) {
                  if (normText(iconSpans[isi].textContent || '').toLowerCase() === 'settings') return b;
                }
              }
              if (b.querySelector && b.querySelector('svg.lucide-settings, svg.lucide-cog, svg[data-lucide="settings"], svg[data-lucide="cog"]')) {
                return b;
              }
              if (b.querySelector) {
                var svg = b.querySelector('svg');
                if (svg) {
                  var svgCls = (svg.getAttribute ? (svg.getAttribute('class') || '') : '') + ' ' + (svg.getAttribute ? (svg.getAttribute('data-lucide') || '') : '');
                  if (searchRe.test(svgCls)) continue;
                  var hasCircle = !!svg.querySelector('circle');
                  var paths = svg.querySelectorAll('path');
                  if (hasCircle) {
                    var hasGearPath = false;
                    for (var pi = 0; pi < paths.length; pi++) {
                      var dAttr = paths[pi].getAttribute ? (paths[pi].getAttribute('d') || '') : '';
                      if (dAttr.length >= 75) {
                        hasGearPath = true;
                        break;
                      }
                    }
                    if (hasGearPath) return b;
                  } else if (!/(?:refresh|reload|feedback|comment|chat|info|help|back|arrow|close|menu|more|search|find)/i.test(svgCls)) {
                    for (var mpi = 0; mpi < paths.length; mpi++) {
                      var mdAttr = paths[mpi].getAttribute ? (paths[mpi].getAttribute('d') || '') : '';
                      var zMatches = mdAttr.match(/[zZ]/g);
                      if (mdAttr.length >= 200 && zMatches && zMatches.length >= 2) {
                        return b;
                      }
                    }
                  }
                }
              }
            }
          }
          return null;
        }

        function findClickableSettingsBackButton() {
          var roots = allRootsList();
          for (var ri = 0; ri < roots.length; ri++) {
            var dlg = roots[ri].querySelectorAll ? roots[ri].querySelectorAll('[role="dialog"] button, [role="dialog"] [role="button"], [vaul-drawer] button, [data-vaul-drawer] button, [data-testid*="settings" i] button') : [];
            for (var i = 0; i < dlg.length; i++) {
              var b = dlg[i];
              if (!isElemVisible(b)) continue;
              var t = normText((b.getAttribute('aria-label') || '') + ' ' + (b.getAttribute('title') || '') + ' ' + (b.textContent || ''));
              if (/^(?:back|settings|返回|設定|设置)$/i.test(t) || (b.querySelector && b.querySelector('svg.lucide-arrow-left, svg.lucide-chevron-left'))) {
                return b;
              }
            }
          }
          return findClickableSettingsButton();
        }

        function findClickableBackToHomeButton() {
          var roots = allRootsList();
          for (var ri = 0; ri < roots.length; ri++) {
            var btns = roots[ri].querySelectorAll ? roots[ri].querySelectorAll('button, [role="button"], a') : [];
            for (var bi = 0; bi < btns.length; bi++) {
              var b = btns[bi];
              if (!isElemVisible(b)) continue;
              var rect = b.getBoundingClientRect();
              if (rect.left > 72 || rect.top < 0 || rect.top > 120 || rect.width > 96 || rect.height > 72) continue;
              var meta = ((b.getAttribute('aria-label') || '') + ' ' + (b.getAttribute('title') || '') + ' ' + normText(b.textContent || ''));
              if (/(?:back|home|all\s+conversations|返回|首頁|所有對話)/i.test(meta)) return b;
              if (b.querySelector && b.querySelector('svg.lucide-arrow-left, svg.lucide-chevron-left')) return b;
            }
          }
          return null;
        }

        function findClickableQuotaTrigger() {
          var roots = allRootsList();
          var qSel = '[aria-label*="quota" i], [title*="quota" i], [aria-label*="配額"], [data-testid*="quota" i], [aria-label*="usage" i], [title*="usage" i], [aria-label*="用量"], [aria-label*="額度"], [data-testid*="usage" i]';
          for (var ri = 0; ri < roots.length; ri++) {
            var els = roots[ri].querySelectorAll ? roots[ri].querySelectorAll(qSel) : [];
            for (var i = 0; i < els.length; i++) {
              if (isElemVisible(els[i])) return els[i];
            }
          }
          return null;
        }

        var settingsClicked = false;
        var settingsReopenedForModels = false;
        var usageClicked = false;
        var usageClickedAt = 0;
        var modelsClicked = false;
        var backClicked = false;
        var quotaTriggerClicked = false;
        var firstPartialAt = 0;
        var lastSentPayload = '';
        var probeStartMs = Date.now();
        var probeDone = false;

        function finishProbe(reason) {
          if (probeDone) return;
          probeDone = true;
          try { clearInterval(tickTimer); } catch (_) {}
          try {
            var reasonStr = String(reason || 'done');
            var canReport = (window === window.top) || reasonStr === 'captured' || reasonStr === 'partial_captured';
            if (canReport && window.AntigravityHost && window.AntigravityHost.reportQuotaProbeDone) {
              window.AntigravityHost.reportQuotaProbeDone(reasonStr, __agHostTok);
            }
          } catch (_) {}
        }

        function tickProbe() {
          if (probeDone) return;
          try {
            if (isExcludedAuthHost()) {
              finishProbe('auth_required');
              return;
            }
            var now = Date.now();
            var res = scanModelsQuotaResult();
            if (res && res.payloadStr) {
              if (res.payloadStr !== lastSentPayload) {
                lastSentPayload = res.payloadStr;
                if (window.AntigravityHost && window.AntigravityHost.reportObservedQuotaJson) {
                  window.AntigravityHost.reportObservedQuotaJson(res.payloadStr, __agHostTok);
                }
              }
              if (res.hasComplete) {
                finishProbe('captured');
                return;
              }
              if (!firstPartialAt) firstPartialAt = now;
              if (now - firstPartialAt >= 3500) {
                finishProbe('partial_captured');
                return;
              }
            }

            if (!usageClicked) {
              var uEl = findClickableUsageItem();
              if (uEl) {
                usageClicked = true;
                usageClickedAt = now;
                uEl.click();
                return;
              }
            }
            if (!modelsClicked && (!usageClicked || (now - usageClickedAt >= 2600))) {
              var mEl = findClickableModelsItem();
              if (mEl) {
                modelsClicked = true;
                mEl.click();
                return;
              }
              if (usageClicked && !settingsReopenedForModels && (now - usageClickedAt >= 2600)) {
                var sbEl = findClickableSettingsBackButton();
                if (sbEl) {
                  settingsReopenedForModels = true;
                  sbEl.click();
                  return;
                }
              }
            }
            if (!settingsClicked) {
              var sEl = findClickableSettingsButton();
              if (sEl) {
                settingsClicked = true;
                sEl.click();
                return;
              }
            }
            if (!backClicked && !settingsClicked && !usageClicked && !modelsClicked && now - probeStartMs >= 2000) {
              var bEl = findClickableBackToHomeButton();
              if (bEl) {
                backClicked = true;
                bEl.click();
                return;
              }
            }
            if (!quotaTriggerClicked && now - probeStartMs > 2500) {
              var qEl = findClickableQuotaTrigger();
              if (qEl) {
                quotaTriggerClicked = true;
                qEl.click();
                return;
              }
            }
            if (now - probeStartMs >= 16000) {
              finishProbe(lastSentPayload ? 'partial_timeout' : 'timeout');
            }
          } catch (_) {}
        }

        var tickTimer = setInterval(tickProbe, 500);
        if (typeof document !== 'undefined' && document.addEventListener) {
          document.addEventListener('DOMContentLoaded', tickProbe, { passive: true });
        }
        if (window.addEventListener) {
          window.addEventListener('load', tickProbe, { passive: true });
        }
        setTimeout(tickProbe, 300);
      } catch (_) {}
    })();
  """.trimIndent())

  /**
   * Builds separate idempotent JS payloads safe under strict CSP / Trusted Types
   * (no `eval` or `new Function`):
   * - Payload 0: removes stale `<style data-ag-plugin-css>`, upserts active CSS, stores
   *   `window.__agPluginConfigs`, and dispatches the live `ag-plugin-settings` event.
   * - Payloads 1..N: executes each active JS plugin in its own isolated evaluateJavascript call
   *   so syntax errors in one custom plugin never break other plugins.
   */
  fun buildApplyPayloads(
    currentUrl: String,
    plugins: List<InstalledPlugin>,
    safeMode: Boolean,
    forceRunJs: Boolean = false,
    translationPackRevision: Long = 0L,
    translatorEngineJs: String = "",
    hostToken: String = "",
    pluginTokenProvider: (String) -> String = { "" },
  ): List<String> {
    val activeCssEntries = mutableListOf<Pair<String, String>>()
    val activeThemeEntries = mutableListOf<Pair<String, String>>()
    val activeJsEntries = mutableListOf<Pair<String, String>>()
    val configEntries = mutableMapOf<String, JSONObject>()
    var localizationLogId: String? = null

    if (!safeMode && !isExcludedAuthOrInternalUrl(currentUrl)) {
      for (plugin in plugins) {
        if (!plugin.enabled) continue
        if (!UrlPatternMatcher.matches(currentUrl, plugin.manifest.urlMatches)) continue

        val effective = plugin.effectiveSettings()
        configEntries[plugin.manifest.id] = JSONObject(effective)

        val hasCssToggle = plugin.manifest.settingsSchema.any { it.key == "injectWebCss" }
        val shouldInjectCss = if (hasCssToggle) {
          plugin.settingBoolean("injectWebCss", true)
        } else {
          true
        }
        if (
          shouldInjectCss &&
          plugin.manifest.permissions.contains(PluginPermission.CSS_INJECT) &&
          plugin.manifest.css.isNotBlank()
        ) {
          activeCssEntries += plugin.manifest.id to plugin.manifest.css
        }
        val themeSpec = plugin.manifest.theme
        if (
          shouldInjectCss &&
          themeSpec != null &&
          themeSpec.webCssVars.isNotEmpty() &&
          (plugin.manifest.permissions.contains(PluginPermission.CSS_INJECT) ||
            plugin.manifest.category == PluginCategory.THEME)
        ) {
          val varsBody = themeSpec.webCssVars.entries
            .filter { (k, v) ->
              SAFE_CSS_VAR_NAME_RE.matches(k.trim()) &&
                v.isNotBlank() &&
                v.length <= 256 &&
                !UNSAFE_CSS_VAR_VALUE_RE.containsMatchIn(v)
            }
            .joinToString("") { (k, v) -> "${k.trim()}:${v.trim()};" }
          if (varsBody.isNotEmpty()) {
            activeThemeEntries += plugin.manifest.id to ":root{$varsBody}"
          }
        }

        if (
          plugin.manifest.permissions.contains(PluginPermission.JS_INJECT) &&
          plugin.manifest.js.isNotBlank()
        ) {
          activeJsEntries += plugin.manifest.id to plugin.manifest.js
          if (plugin.manifest.category == PluginCategory.LOCALIZATION && localizationLogId == null) {
            localizationLogId = plugin.manifest.id
          }
        }
      }
    }

    val cssJson = JSONObject().apply {
      for ((id, css) in activeCssEntries) put(id, css)
    }.toString()

    val themeCssJson = JSONObject().apply {
      for ((id, tCss) in activeThemeEntries) put(id, tCss)
    }.toString()

    val configsJson = JSONObject().apply {
      for ((id, cfg) in configEntries) put(id, cfg)
    }.toString()

    val qHostTok = JSONObject.quote(hostToken)
    val basePayload = """
      (function() {
        var __agHostTok = $qHostTok;
        try {
          if (!window.__agInjectedPlugins) { window.__agInjectedPlugins = {}; }
          var cssMap = $cssJson;
          var themeMap = $themeCssJson;
          var configs = $configsJson;
          window.__agPluginConfigs = configs;
          var head = document.head || document.documentElement;
          if (head) {
            var existing = document.querySelectorAll('style[data-ag-plugin-css]');
            var existingCssById = {};
            for (var i = 0; i < existing.length; i++) {
              var el = existing[i];
              var eid = el.getAttribute('data-ag-plugin-css');
              if (!Object.prototype.hasOwnProperty.call(cssMap, eid)) {
                el.remove();
              } else {
                existingCssById[eid] = el;
              }
            }
            Object.keys(cssMap).forEach(function(id) {
              var node = Object.prototype.hasOwnProperty.call(existingCssById, id) ? existingCssById[id] : null;
              if (!node) {
                node = document.createElement('style');
                node.setAttribute('data-ag-plugin-css', id);
                if (typeof window.__agApplyStyleNonce === 'function') window.__agApplyStyleNonce(node);
                head.appendChild(node);
              }
              if (node.textContent !== cssMap[id]) {
                node.textContent = cssMap[id];
              }
            });
            var existingThemes = document.querySelectorAll('style[data-ag-plugin-theme]');
            var existingThemeById = {};
            for (var ti = 0; ti < existingThemes.length; ti++) {
              var tEl = existingThemes[ti];
              var tId = tEl.getAttribute('data-ag-plugin-theme');
              if (!Object.prototype.hasOwnProperty.call(themeMap, tId)) {
                tEl.remove();
              } else {
                existingThemeById[tId] = tEl;
              }
            }
            Object.keys(themeMap).forEach(function(id) {
              var node = Object.prototype.hasOwnProperty.call(existingThemeById, id) ? existingThemeById[id] : null;
              if (!node) {
                node = document.createElement('style');
                node.setAttribute('data-ag-plugin-theme', id);
                if (typeof window.__agApplyStyleNonce === 'function') window.__agApplyStyleNonce(node);
                head.appendChild(node);
              }
              if (node.textContent !== themeMap[id]) {
                node.textContent = themeMap[id];
              }
            });
          }
          try {
            window.dispatchEvent(new CustomEvent('ag-plugin-settings', { detail: configs }));
          } catch (_) {}
          try {
            if (typeof window.__agSyncPermissionUi === 'function') {
              window.__agSyncPermissionUi();
            }
          } catch (_) {}
          try {
            if (typeof window.__agSyncPowertoolsRuntime === 'function') {
              window.__agSyncPowertoolsRuntime();
            }
          } catch (_) {}
          try {
            if (typeof window.__agSyncLiquidGlassRuntime === 'function') {
              window.__agSyncLiquidGlassRuntime();
            }
          } catch (_) {}
          try {
            var childFrames = document.querySelectorAll ? document.querySelectorAll('iframe') : [];
            var curOrigin = (window.location && window.location.origin && window.location.origin !== 'null') ? String(window.location.origin) : '';
            for (var fi = 0; fi < childFrames.length; fi++) {
              try {
                var cf = childFrames[fi];
                if (!cf || !cf.contentWindow) continue;
                var targetOrigin = (typeof window.__agResolveTrustedFrameOrigin === 'function')
                  ? window.__agResolveTrustedFrameOrigin(cf)
                  : curOrigin;
                if (targetOrigin) {
                  cf.contentWindow.postMessage({ type: '__ag_plugin_sync__' }, targetOrigin);
                }
              } catch (_) {}
            }
          } catch (_) {}
          try {
            if (window.__agScheduleModelsScan) {
              window.__agScheduleModelsScan();
            }
          } catch (_) {}
        } catch (outerErr) {
          if (window.AntigravityHost && window.AntigravityHost.log) {
            window.AntigravityHost.log("host", "ERROR", "Injector failed: " + String(outerErr), __agHostTok);
          }
        }
      })();
    """.trimIndent()

    val result = mutableListOf(basePayload)
    if (translatorEngineJs.isNotBlank() && localizationLogId != null) {
      val quotedEngineLogId = JSONObject.quote(localizationLogId)
      val enginePayload = """
        (function() {
          var __agHostTok = $qHostTok;
          if (typeof window.__agCreateUpstreamTranslator === 'function') return;
          try {
            $translatorEngineJs
          } catch (engineErr) {
            if (window.AntigravityHost && window.AntigravityHost.log) {
              window.AntigravityHost.log($quotedEngineLogId, "ERROR", "Upstream runtime load failed: " + String(engineErr), __agHostTok);
            }
          }
        })();
      """.trimIndent()
      result += enginePayload
    }

    val forceLiteral = if (forceRunJs) "true" else "false"
    for ((id, code) in activeJsEntries) {
      val quotedId = JSONObject.quote(id)
      val quotedCap = JSONObject.quote(pluginTokenProvider(id))
      val cfgJson = (configEntries[id] ?: JSONObject()).toString()
      val pluginPayload = buildString {
        append("(function() {\n")
        append("  var pid = ").append(quotedId).append(";\n")
        append("  var cap = ").append(quotedCap).append(";\n")
        append("  var force = ").append(forceLiteral).append(";\n")
        append("  if (!window.__agInjectedPlugins) { window.__agInjectedPlugins = {}; }\n")
        append("  if (!force && window.__agInjectedPlugins[pid]) return;\n")
        append("  window.__agInjectedPlugins[pid] = true;\n")
        append("  var cfg = ").append(cfgJson).append(";\n")
        append("  if (!window.__agPluginConfigs) { window.__agPluginConfigs = {}; }\n")
        append("  window.__agPluginConfigs[pid] = cfg;\n")
        append("  var hostApi = {\n")
        append("    pluginId: pid,\n")
        append("    getConfig: function() { return (window.__agPluginConfigs && Object.prototype.hasOwnProperty.call(window.__agPluginConfigs, pid)) ? window.__agPluginConfigs[pid] : cfg; },\n")
        append("    getPackRevision: function() { return ").append(translationPackRevision).append("; },\n")
        append("    getAccountLabel: function() {\n")
        append("      return (window.AntigravityHost && window.AntigravityHost.getAccountLabel) ? window.AntigravityHost.getAccountLabel(pid, cap) : \"\";\n")
        append("    },\n")
        append("    getTelemetry: function() {\n")
        append("      if (!window.AntigravityHost || !window.AntigravityHost.getTelemetryJson) return null;\n")
        append("      try { return JSON.parse(window.AntigravityHost.getTelemetryJson(pid, cap)); } catch (_) { return null; }\n")
        append("    },\n")
        append("    getHostInfo: function() {\n")
        append("      if (!window.AntigravityHost || !window.AntigravityHost.getHostInfoJson) return null;\n")
        append("      try { return JSON.parse(window.AntigravityHost.getHostInfoJson(pid, cap)); } catch (_) { return null; }\n")
        append("    },\n")
        append("    getTranslationPack: function(packId) {\n")
        append("      if (!window.AntigravityHost || !window.AntigravityHost.getTranslationPackJson) return null;\n")
        append("      try {\n")
        append("        var raw = window.AntigravityHost.getTranslationPackJson(pid, String(packId || \"\"), cap);\n")
        append("        return raw ? JSON.parse(raw) : null;\n")
        append("      } catch (_) { return null; }\n")
        append("    },\n")
        append("    listTranslationPacks: function() {\n")
        append("      if (!window.AntigravityHost || !window.AntigravityHost.listTranslationPacksJson) return [];\n")
        append("      try {\n")
        append("        var raw = window.AntigravityHost.listTranslationPacksJson(pid, cap);\n")
        append("        return raw ? JSON.parse(raw) : [];\n")
        append("      } catch (_) { return []; }\n")
        append("    },\n")
        append("    log: function(level, msg) {\n")
        append("      if (window.AntigravityHost && window.AntigravityHost.log) {\n")
        append("        window.AntigravityHost.log(pid, String(level || \"INFO\"), String(msg || \"\"), cap);\n")
        append("      }\n")
        append("    },\n")
        append("    storage: {\n")
        append("      get: function(k) {\n")
        append("        if (!window.AntigravityHost || !window.AntigravityHost.storageGetJson) return null;\n")
        append("        try {\n")
        append("          var res = JSON.parse(window.AntigravityHost.storageGetJson(pid, String(k || \"\"), cap));\n")
        append("          return res && res.found ? String(res.value || \"\") : null;\n")
        append("        } catch (_) { return null; }\n")
        append("      },\n")
        append("      set: function(k, v) {\n")
        append("        if (!window.AntigravityHost || !window.AntigravityHost.storageSet) return false;\n")
        append("        try { return !!window.AntigravityHost.storageSet(pid, String(k || \"\"), String(v === undefined || v === null ? \"\" : v), cap); } catch (_) { return false; }\n")
        append("      },\n")
        append("      remove: function(k) {\n")
        append("        if (!window.AntigravityHost || !window.AntigravityHost.storageRemove) return false;\n")
        append("        try { return !!window.AntigravityHost.storageRemove(pid, String(k || \"\"), cap); } catch (_) { return false; }\n")
        append("      },\n")
        append("      keys: function() {\n")
        append("        if (!window.AntigravityHost || !window.AntigravityHost.storageKeysJson) return [];\n")
        append("        try { return JSON.parse(window.AntigravityHost.storageKeysJson(pid, cap)) || []; } catch (_) { return []; }\n")
        append("      }\n")
        append("    },\n")
        append("    updatePullMenuCard: function(card) {\n")
        append("      if (!window.AntigravityHost || !window.AntigravityHost.updatePullMenuCardJson) return false;\n")
        append("      try {\n")
        append("        var payload = (typeof card === \"string\") ? card : JSON.stringify(card || {});\n")
        append("        return !!window.AntigravityHost.updatePullMenuCardJson(pid, payload, cap);\n")
        append("      } catch (_) { return false; }\n")
        append("    },\n")
        append("    setStatusBarSlot: function(slot) {\n")
        append("      if (!window.AntigravityHost || !window.AntigravityHost.setStatusBarSlotJson) return false;\n")
        append("      try {\n")
        append("        var payload = (typeof slot === \"string\") ? slot : JSON.stringify(slot || {});\n")
        append("        return !!window.AntigravityHost.setStatusBarSlotJson(pid, payload, cap);\n")
        append("      } catch (_) { return false; }\n")
        append("    },\n")
        append("    clearStatusBarSlot: function() {\n")
        append("      if (window.AntigravityHost && window.AntigravityHost.clearStatusBarSlot) {\n")
        append("        try { window.AntigravityHost.clearStatusBarSlot(pid, cap); } catch (_) {}\n")
        append("      }\n")
        append("    },\n")
        append("    setHudMetric: function(metric) {\n")
        append("      if (!window.AntigravityHost || !window.AntigravityHost.setHudMetricJson) return false;\n")
        append("      try {\n")
        append("        var payload = (typeof metric === \"string\") ? metric : JSON.stringify(metric || {});\n")
        append("        return !!window.AntigravityHost.setHudMetricJson(pid, payload, cap);\n")
        append("      } catch (_) { return false; }\n")
        append("    },\n")
        append("    clearHudMetric: function() {\n")
        append("      if (window.AntigravityHost && window.AntigravityHost.clearHudMetric) {\n")
        append("        try { window.AntigravityHost.clearHudMetric(pid, cap); } catch (_) {}\n")
        append("      }\n")
        append("    },\n")
        append("    notify: function(title, body) {\n")
        append("      if (!window.AntigravityHost || !window.AntigravityHost.notifyPlugin) return false;\n")
        append("      try { return !!window.AntigravityHost.notifyPlugin(pid, String(title || \"\"), String(body || \"\"), cap); } catch (_) { return false; }\n")
        append("    },\n")
        append("    copyText: function(text) {\n")
        append("      if (!window.AntigravityHost || !window.AntigravityHost.copyText) return false;\n")
        append("      try { return !!window.AntigravityHost.copyText(pid, String(text || \"\"), cap); } catch (_) { return false; }\n")
        append("    },\n")
        append("    showToast: function(msg) {\n")
        append("      if (!window.AntigravityHost || !window.AntigravityHost.showToast) return false;\n")
        append("      try { return !!window.AntigravityHost.showToast(pid, String(msg || \"\"), cap); } catch (_) { return false; }\n")
        append("    },\n")
        append("    insertPrompt: function(text) {\n")
        append("      try {\n")
        append("        var val = String(text || \"\");\n")
        append("        if (!val) return false;\n")
        append("        if (typeof window.__agPowertoolsInsertPrompt === 'function') {\n")
        append("          return !!window.__agPowertoolsInsertPrompt(val);\n")
        append("        }\n")
        append("        var ta = document.querySelector('textarea:not([disabled]):not([readonly])') || document.querySelector('input[type=\"text\"]:not([disabled]):not([readonly])') || document.querySelector('[contenteditable=\"true\"]');\n")
        append("        if (!ta || (ta.closest && ta.closest('.monaco-editor'))) return false;\n")
        append("        ta.focus();\n")
        append("        if (ta.tagName === 'TEXTAREA' || ta.tagName === 'INPUT') {\n")
        append("          var proto = ta.tagName === 'TEXTAREA' ? window.HTMLTextAreaElement.prototype : window.HTMLInputElement.prototype;\n")
        append("          var setter = proto && Object.getOwnPropertyDescriptor(proto, 'value');\n")
        append("          if (setter && setter.set) { setter.set.call(ta, val); } else { ta.value = val; }\n")
        append("          ta.dispatchEvent(new Event('input', { bubbles: true }));\n")
        append("          ta.dispatchEvent(new Event('change', { bubbles: true }));\n")
        append("          return true;\n")
        append("        }\n")
        append("        if (document.execCommand && document.execCommand('insertText', false, val)) return true;\n")
        append("        var tn = document.createTextNode(val);\n")
        append("        ta.appendChild(tn);\n")
        append("        ta.dispatchEvent(new Event('input', { bubbles: true }));\n")
        append("        return true;\n")
        append("      } catch (_) { return false; }\n")
        append("    },\n")
        append("    httpRequest: function(opts) {\n")
        append("      if (!window.AntigravityHost || !window.AntigravityHost.httpRequestJson) return { ok: false, status: 0, body: \"\", error: \"bridge_unavailable\" };\n")
        append("      try {\n")
        append("        var raw = window.AntigravityHost.httpRequestJson(pid, JSON.stringify(opts || {}), cap);\n")
        append("        return raw ? JSON.parse(raw) : { ok: false, status: 0, body: \"\", error: \"empty\" };\n")
        append("      } catch (e) { return { ok: false, status: 0, body: \"\", error: String(e) }; }\n")
        append("    },\n")
        append("    fetch: function(url, opts) {\n")
        append("      var req = Object.assign({ url: String(url || \"\") }, opts || {});\n")
        append("      var r = hostApi.httpRequest(req);\n")
        append("      return Promise.resolve(r);\n")
        append("    }\n")
        append("  };\n")
        append("  try {\n")
        append("    (function(host, config) {\n")
        append(code).append('\n')
        append("    })(hostApi, cfg);\n")
        append("  } catch (err) {\n")
        append("    hostApi.log(\"ERROR\", \"JS execution error: \" + (err && err.message ? err.message : String(err)));\n")
        append("  }\n")
        append("})();")
      }
      result += pluginPayload
    }
    return result
  }

  fun buildDispatchPluginActionJs(pluginId: String, actionId: String, payload: String): String {
    val qPid = JSONObject.quote(pluginId)
    val qAct = JSONObject.quote(actionId)
    val qPayload = JSONObject.quote(payload)
    return """
      (function() {
        try {
          window.dispatchEvent(new CustomEvent('ag-plugin-action', {
            detail: { pluginId: $qPid, actionId: $qAct, payload: $qPayload }
          }));
        } catch (_) {}
      })();
    """.trimIndent()
  }

  fun telemetrySnapshotToJson(t: TelemetrySnapshot): String {
    return JSONObject().apply {
      put("isLiveFromPc", t.isLiveFromPc)
      put("hostName", t.hostName)
      put("themeMode", t.themeMode)
      put("scope", t.scope.wireName)
      put("includeSubagents", t.includeSubagents)
      put("bridgeKind", t.bridgeKind)
      put("protocolVersion", t.protocolVersion)
      put("capabilities", org.json.JSONArray(t.capabilities))
      put("model", JSONObject().apply {
        put("displayName", t.model.displayName)
        put("modelId", t.model.modelId)
        put("element", t.model.element.symbol)
        put("isOrchestrator", t.model.isOrchestrator)
        put("isRunning", t.model.isRunning)
      })
      put("tokens", JSONObject().apply {
        put("promptTokensUncached", t.tokens.promptTokensUncached)
        put("cachedContentTokens", t.tokens.cachedContentTokens)
        put("candidatesTokens", t.tokens.candidatesTokens)
        put("thoughtsTokens", t.tokens.thoughtsTokens)
        put("cacheCreationTokens", t.tokens.cacheCreationTokens)
        put("latestContextTokens", t.tokens.latestContextTokens)
        put("totalTokens", t.tokens.computedTotalTokens)
        put("callCount", t.tokens.callCount)
        put("subagentCount", t.tokens.subagentCount)
      })
      put("providers", runCatching { JSONObject(t.providersJson) }.getOrDefault(JSONObject()))
    }.toString()
  }

  fun buildDispatchTelemetryUpdateJs(telemetryJson: String): String {
    val qJson = JSONObject.quote(telemetryJson.ifBlank { "{}" })
    return """
      (function() {
        try {
          var detailObj = JSON.parse($qJson);
          window.dispatchEvent(new CustomEvent('ag-telemetry-update', { detail: detailObj }));
        } catch (_) {}
      })();
    """.trimIndent()
  }

  fun buildDispatchBridgeStatusJs(
    statusWire: String,
    transportWire: String,
    bridgeKind: String,
    protocolVersion: Int,
    capabilities: List<String>,
    pcOnline: Boolean,
  ): String {
    val obj = JSONObject().apply {
      put("bridgeStatus", statusWire)
      put("transport", transportWire)
      put("bridgeKind", bridgeKind)
      put("protocolVersion", protocolVersion)
      put("capabilities", org.json.JSONArray(capabilities))
      put("pcOnline", pcOnline)
    }
    val qJson = JSONObject.quote(obj.toString())
    return """
      (function() {
        try {
          var detailObj = JSON.parse($qJson);
          window.dispatchEvent(new CustomEvent('ag-bridge-status', { detail: detailObj }));
        } catch (_) {}
      })();
    """.trimIndent()
  }

  fun buildDispatchThemeChangedJs(
    isDark: Boolean,
    liquidGlassActive: Boolean,
    glassVariant: String,
    accentHex: String? = null,
  ): String {
    val obj = JSONObject().apply {
      put("isDark", isDark)
      put("liquidGlassActive", liquidGlassActive)
      put("glassVariant", glassVariant)
      put("accentHex", accentHex ?: "")
    }
    val qJson = JSONObject.quote(obj.toString())
    return """
      (function() {
        try {
          var detailObj = JSON.parse($qJson);
          window.dispatchEvent(new CustomEvent('ag-theme-changed', { detail: detailObj }));
        } catch (_) {}
      })();
    """.trimIndent()
  }

  fun buildApplyPayload(
    currentUrl: String,
    plugins: List<InstalledPlugin>,
    safeMode: Boolean,
    forceRunJs: Boolean = false,
    translationPackRevision: Long = 0L,
    translatorEngineJs: String = "",
    hostToken: String = "",
    pluginTokenProvider: (String) -> String = { "" },
  ): String = buildApplyPayloads(
    currentUrl = currentUrl,
    plugins = plugins,
    safeMode = safeMode,
    forceRunJs = forceRunJs,
    translationPackRevision = translationPackRevision,
    translatorEngineJs = translatorEngineJs,
    hostToken = hostToken,
    pluginTokenProvider = pluginTokenProvider,
  ).joinToString("\n")
}

class AntigravityHostJsBridge(
  private val stateProvider: () -> BridgeHostState,
  private val onLog: (pluginId: String, level: PluginLogLevel, message: String) -> Unit,
  private val translationPackProvider: (packId: String) -> String? = { null },
  private val translationPacksListProvider: () -> String = { "[]" },
  private val onObservedQuota: (payloadJson: String) -> Unit = {},
  private val onQuotaProbeDone: (reason: String) -> Unit = {},
  private val onAgentEvent: (kind: String, title: String, body: String, signature: String) -> Unit = { _, _, _, _ -> },
  private val onStorageGet: (pluginId: String, key: String) -> String? = { _, _ -> null },
  private val onStorageSet: (pluginId: String, key: String, value: String) -> Boolean = { _, _, _ -> false },
  private val onStorageRemove: (pluginId: String, key: String) -> Boolean = { _, _ -> false },
  private val onStorageKeys: (pluginId: String) -> List<String> = { emptyList() },
  private val onUpdatePullMenuCard: (pluginId: String, cardJson: String) -> Boolean = { _, _ -> false },
  private val onSetStatusBarSlot: (pluginId: String, slotJson: String) -> Boolean = { _, _ -> false },
  private val onClearStatusBarSlot: (pluginId: String) -> Unit = {},
  private val onSetHudMetric: (pluginId: String, metricJson: String) -> Boolean = { _, _ -> false },
  private val onClearHudMetric: (pluginId: String) -> Unit = {},
  private val onPluginNotify: (pluginId: String, title: String, body: String) -> Boolean = { _, _, _ -> false },
  private val onCopyText: (pluginId: String, text: String) -> Boolean = { _, _ -> false },
  private val onShowToast: (pluginId: String, message: String) -> Boolean = { _, _ -> false },
  private val onHttpRequest: (pluginId: String, reqJson: String, hostPermissions: List<String>) -> String = { _, _, _ ->
    """{"ok":false,"status":0,"body":"","error":"not_configured"}"""
  },
  private val onDispatchActionToPage: (pluginId: String, actionId: String, payload: String) -> Unit = { _, _, _ -> },
  private val onChatStateChanged: (running: Boolean, title: String) -> Unit = { _, _ -> },
  private val onOpenImageGallery: (payloadJson: String) -> Unit = {},
  private val onRequestPermissionSwitch: (preset: AgentPermissionPreset, scope: String) -> Unit = { _, _ -> },
  private val onRemoteSurfaceDetected: (surface: RemoteSurfaceKind) -> Unit = {},
  private val onOpenSidecarFiles: () -> Unit = {},
) {
  @Volatile
  var onRequestPluginSync: ((pageUrl: String) -> Unit)? = null

  @Volatile
  var onWebOverlayStateChanged: ((Boolean) -> Unit)? = null
    set(value) {
      field = value
      lastReportedWebOverlay = null
      rateLimitTimestamps.remove("web_overlay_0")
      rateLimitTimestamps.remove("web_overlay_1")
    }

  @Volatile
  private var lastReportedWebOverlay: Boolean? = null

  data class BridgeHostState(
    val accountLabel: String,
    val safeMode: Boolean,
    val isLegacyBridgeMode: Boolean = false,
    val plugins: List<InstalledPlugin>,
    val telemetry: TelemetrySnapshot,
    val translationPackRevision: Long = 0L,
    val notificationsActive: Boolean = true,
    val permissionPrefs: PermissionControlPrefs = PermissionControlPrefs(),
    val permissionPreset: AgentPermissionPreset = AgentPermissionPreset.UNKNOWN,
    val defaultPermissionPreset: AgentPermissionPreset = AgentPermissionPreset.DEFAULT,
    val allowRemotePermissionSwitch: Boolean = false,
    val projectName: String = "",
    val hasNamedProject: Boolean = false,
    val useZhPermissionLabels: Boolean = false,
    val sidecarTitleLabel: String = "Sidecar File Viewer",
    val thisConversationLabel: String = "This Conversation",
    val defaultBadgeLabel: String = "Default",
    val reviewDescLabel: String = "Every command requires approval.",
    val defaultDescLabel: String = "Ask before sensitive operations.",
    val autoDescLabel: String = "Automatically decide if commands run.",
    val turboDescLabel: String = "Run all commands without restrictions.",
    val appVersion: String = "0.2.5",
    val appLanguageTag: String = "system",
    val isDarkTheme: Boolean = true,
    val bridgeStatusWire: String = "DISABLED",
    val bridgeTransportWire: String = "",
    val composerActions: List<JSONObject> = emptyList(),
  )

  private val secureRandom = java.security.SecureRandom()
  private val pluginTokens = java.util.concurrent.ConcurrentHashMap<String, String>()
  private val rateLimitTimestamps = java.util.concurrent.ConcurrentHashMap<String, Long>()
  private val safePluginIdRegex = Regex("^[a-zA-Z0-9._-]{1,64}$")
  private val safeProbeReasonRegex = Regex("^[a-zA-Z0-9_-]{1,32}$")
  private val safeImgSrcRegex = Regex("^(?i)(?:https?://|data:image/(?:png|jpeg|jpg|webp|gif);base64,).*$")
  private val allowedAgentEventKinds = setOf(
    "web_notification",
    "permission",
    "question",
    "completed",
    "error",
    "status",
  )
  val hostSessionToken: String = generateCapabilityToken()

  private fun allowRateLimited(bucket: String, minIntervalMs: Long): Boolean {
    val now = System.nanoTime() / 1_000_000L
    val prev = rateLimitTimestamps[bucket]
    if (prev != null && now >= prev && (now - prev) < minIntervalMs) {
      return false
    }
    if (rateLimitTimestamps.size > 128) {
      rateLimitTimestamps.clear()
    }
    rateLimitTimestamps[bucket] = now
    return true
  }

  private fun sanitizeLogText(raw: String, maxLen: Int): String {
    val cleaned = raw.replace(Regex("[\\u0000-\\u001F\\u007F]"), " ").trim()
    return cleaned.take(maxLen)
  }

  private fun generateCapabilityToken(): String {
    val bytes = ByteArray(32)
    secureRandom.nextBytes(bytes)
    return bytes.joinToString("") { "%02x".format(it) }
  }

  fun tokenForPlugin(pluginId: String): String =
    pluginTokens.computeIfAbsent(pluginId) { generateCapabilityToken() }

  private fun constantTimeEquals(a: String, b: String): Boolean {
    if (a.isEmpty() || b.isEmpty()) return false
    return java.security.MessageDigest.isEqual(
      a.toByteArray(java.nio.charset.StandardCharsets.UTF_8),
      b.toByteArray(java.nio.charset.StandardCharsets.UTF_8),
    )
  }

  fun isValidHostToken(token: String): Boolean = constantTimeEquals(hostSessionToken, token)

  fun isValidPluginToken(pluginId: String, token: String): Boolean {
    val expected = pluginTokens[pluginId] ?: return false
    return constantTimeEquals(expected, token)
  }

  private fun activePluginWithPermFrom(
    state: BridgeHostState,
    pluginId: String,
    requiredPerm: PluginPermission? = null,
  ): InstalledPlugin? {
    if (state.safeMode) return null
    val plugin = state.plugins.firstOrNull { it.manifest.id == pluginId && it.enabled } ?: return null
    if (requiredPerm != null && !plugin.manifest.permissions.contains(requiredPerm)) return null
    return plugin
  }

  private fun activePluginWithPerm(pluginId: String, requiredPerm: PluginPermission? = null): InstalledPlugin? =
    activePluginWithPermFrom(stateProvider(), pluginId, requiredPerm)

  fun getAccountLabel(): String = stateProvider().accountLabel

  @JavascriptInterface
  fun getAccountLabel(pluginId: String, capToken: String): String {
    if (!isValidPluginToken(pluginId, capToken)) return ""
    val state = stateProvider()
    activePluginWithPermFrom(state, pluginId) ?: return ""
    return state.accountLabel
  }

  fun getPluginConfig(pluginId: String): String {
    val plugin = activePluginWithPerm(pluginId) ?: return "{}"
    return JSONObject(plugin.effectiveSettings()).toString()
  }

  @JavascriptInterface
  fun getPluginConfig(pluginId: String, capToken: String): String {
    if (!isValidPluginToken(pluginId, capToken)) return "{}"
    return getPluginConfig(pluginId)
  }

  fun getHostInfoJson(pluginId: String): String {
    val state = stateProvider()
    activePluginWithPermFrom(state, pluginId) ?: return """{"error":"plugin_inactive"}"""
    val lgActive = !state.safeMode && state.plugins.any {
      it.enabled && it.manifest.overlayType == PluginOverlayType.LIQUID_GLASS
    }
    val caps = state.telemetry.capabilities
    return JSONObject().apply {
      put("appName", "AntiLink")
      put("appVersion", state.appVersion)
      put("specVersion", "1.1")
      put("locale", state.appLanguageTag)
      put("isDark", state.isDarkTheme)
      put("liquidGlassActive", lgActive)
      put("bridgeStatus", state.bridgeStatusWire)
      put("bridgeTransport", state.bridgeTransportWire)
      put("bridgeKind", state.telemetry.bridgeKind)
      put("protocolVersion", state.telemetry.protocolVersion)
      put("capabilities", org.json.JSONArray(caps))
    }.toString()
  }

  @JavascriptInterface
  fun getHostInfoJson(pluginId: String, capToken: String): String {
    if (!isValidPluginToken(pluginId, capToken)) return """{"error":"unauthorized"}"""
    return getHostInfoJson(pluginId)
  }

  fun getTelemetryJson(pluginId: String): String {
    val state = stateProvider()
    if (state.safeMode) return """{"error":"safe_mode"}"""
    val plugin = state.plugins.firstOrNull { it.manifest.id == pluginId && it.enabled }
      ?: return """{"error":"plugin_inactive"}"""
    if (!plugin.manifest.permissions.contains(PluginPermission.PC_TELEMETRY)) {
      return """{"error":"permission_denied"}"""
    }
    return PluginWebInjector.telemetrySnapshotToJson(state.telemetry)
  }

  @JavascriptInterface
  fun getTelemetryJson(pluginId: String, capToken: String): String {
    if (!isValidPluginToken(pluginId, capToken)) return """{"error":"unauthorized"}"""
    return getTelemetryJson(pluginId)
  }

  fun storageGetJson(pluginId: String, key: String): String {
    val state = stateProvider()
    activePluginWithPermFrom(state, pluginId, PluginPermission.STORAGE) ?: return """{"found":false}"""
    val value = onStorageGet(pluginId, key) ?: return """{"found":false}"""
    return JSONObject().put("found", true).put("value", value).toString()
  }

  @JavascriptInterface
  fun storageGetJson(pluginId: String, key: String, capToken: String): String {
    if (!isValidPluginToken(pluginId, capToken)) return """{"found":false}"""
    return storageGetJson(pluginId, key)
  }

  fun storageSet(pluginId: String, key: String, value: String): Boolean {
    val state = stateProvider()
    activePluginWithPermFrom(state, pluginId, PluginPermission.STORAGE) ?: return false
    return onStorageSet(pluginId, key, value)
  }

  @JavascriptInterface
  fun storageSet(pluginId: String, key: String, value: String, capToken: String): Boolean {
    if (!isValidPluginToken(pluginId, capToken)) return false
    return storageSet(pluginId, key, value)
  }

  fun storageRemove(pluginId: String, key: String): Boolean {
    val state = stateProvider()
    activePluginWithPermFrom(state, pluginId, PluginPermission.STORAGE) ?: return false
    return onStorageRemove(pluginId, key)
  }

  @JavascriptInterface
  fun storageRemove(pluginId: String, key: String, capToken: String): Boolean {
    if (!isValidPluginToken(pluginId, capToken)) return false
    return storageRemove(pluginId, key)
  }

  fun storageKeysJson(pluginId: String): String {
    val state = stateProvider()
    activePluginWithPermFrom(state, pluginId, PluginPermission.STORAGE) ?: return "[]"
    return org.json.JSONArray(onStorageKeys(pluginId)).toString()
  }

  @JavascriptInterface
  fun storageKeysJson(pluginId: String, capToken: String): String {
    if (!isValidPluginToken(pluginId, capToken)) return "[]"
    return storageKeysJson(pluginId)
  }

  fun updatePullMenuCardJson(pluginId: String, cardJson: String): Boolean {
    val state = stateProvider()
    val plugin = activePluginWithPermFrom(state, pluginId, PluginPermission.OVERLAY_HUD) ?: return false
    if (!plugin.manifest.usesPullMenuSlot) return false
    return onUpdatePullMenuCard(pluginId, cardJson)
  }

  @JavascriptInterface
  fun updatePullMenuCardJson(pluginId: String, cardJson: String, capToken: String): Boolean {
    if (!isValidPluginToken(pluginId, capToken)) return false
    return updatePullMenuCardJson(pluginId, cardJson)
  }

  fun setStatusBarSlotJson(pluginId: String, slotJson: String): Boolean {
    val state = stateProvider()
    activePluginWithPermFrom(state, pluginId, PluginPermission.OVERLAY_HUD) ?: return false
    return onSetStatusBarSlot(pluginId, slotJson)
  }

  @JavascriptInterface
  fun setStatusBarSlotJson(pluginId: String, slotJson: String, capToken: String): Boolean {
    if (!isValidPluginToken(pluginId, capToken)) return false
    return setStatusBarSlotJson(pluginId, slotJson)
  }

  fun clearStatusBarSlot(pluginId: String) {
    val state = stateProvider()
    activePluginWithPermFrom(state, pluginId, PluginPermission.OVERLAY_HUD) ?: return
    onClearStatusBarSlot(pluginId)
  }

  @JavascriptInterface
  fun clearStatusBarSlot(pluginId: String, capToken: String) {
    if (!isValidPluginToken(pluginId, capToken)) return
    clearStatusBarSlot(pluginId)
  }

  fun setHudMetricJson(pluginId: String, metricJson: String): Boolean {
    val state = stateProvider()
    activePluginWithPermFrom(state, pluginId, PluginPermission.OVERLAY_HUD) ?: return false
    return onSetHudMetric(pluginId, metricJson)
  }

  @JavascriptInterface
  fun setHudMetricJson(pluginId: String, metricJson: String, capToken: String): Boolean {
    if (!isValidPluginToken(pluginId, capToken)) return false
    return setHudMetricJson(pluginId, metricJson)
  }

  fun clearHudMetric(pluginId: String) {
    val state = stateProvider()
    activePluginWithPermFrom(state, pluginId, PluginPermission.OVERLAY_HUD) ?: return
    onClearHudMetric(pluginId)
  }

  @JavascriptInterface
  fun clearHudMetric(pluginId: String, capToken: String) {
    if (!isValidPluginToken(pluginId, capToken)) return
    clearHudMetric(pluginId)
  }

  fun dispatchComposerAction(pluginId: String, actionId: String, payload: String) {
    val state = stateProvider()
    val plugin = activePluginWithPermFrom(state, pluginId, PluginPermission.OVERLAY_HUD) ?: return
    val spec = plugin.manifest.composerAction ?: return
    if (spec.actionId == actionId.trim()) {
      onDispatchActionToPage(pluginId, spec.actionId, payload.take(512))
    }
  }

  @JavascriptInterface
  fun dispatchComposerAction(pluginId: String, actionId: String, payload: String, hostToken: String) {
    if (!isValidHostToken(hostToken)) return
    dispatchComposerAction(pluginId, actionId, payload)
  }

  fun notifyPlugin(pluginId: String, title: String, body: String): Boolean {
    val state = stateProvider()
    activePluginWithPermFrom(state, pluginId, PluginPermission.NOTIFICATIONS) ?: return false
    return onPluginNotify(pluginId, title, body)
  }

  @JavascriptInterface
  fun notifyPlugin(pluginId: String, title: String, body: String, capToken: String): Boolean {
    if (!isValidPluginToken(pluginId, capToken)) return false
    return notifyPlugin(pluginId, title, body)
  }

  fun copyText(pluginId: String, text: String): Boolean {
    if (text.length > 32_768) return false
    val state = stateProvider()
    activePluginWithPermFrom(state, pluginId) ?: return false
    if (!allowRateLimited("copy:$pluginId", 200L)) return false
    return onCopyText(pluginId, text)
  }

  @JavascriptInterface
  fun copyText(pluginId: String, text: String, capToken: String): Boolean {
    if (!isValidPluginToken(pluginId, capToken)) return false
    return copyText(pluginId, text)
  }

  fun showToast(pluginId: String, message: String): Boolean {
    val state = stateProvider()
    activePluginWithPermFrom(state, pluginId) ?: return false
    if (!allowRateLimited("toast:$pluginId", 300L)) return false
    return onShowToast(pluginId, sanitizeLogText(message, 512))
  }

  @JavascriptInterface
  fun showToast(pluginId: String, message: String, capToken: String): Boolean {
    if (!isValidPluginToken(pluginId, capToken)) return false
    return showToast(pluginId, message)
  }

  fun httpRequestJson(pluginId: String, reqJson: String): String {
    val state = stateProvider()
    val plugin = activePluginWithPermFrom(state, pluginId, PluginPermission.NET_FETCH)
      ?: return """{"ok":false,"status":0,"body":"","error":"permission_denied"}"""
    if (plugin.manifest.hostPermissions.isEmpty()) {
      return """{"ok":false,"status":0,"body":"","error":"host_permissions_empty"}"""
    }
    return onHttpRequest(pluginId, reqJson, plugin.manifest.hostPermissions)
  }

  @JavascriptInterface
  fun httpRequestJson(pluginId: String, reqJson: String, capToken: String): String {
    if (!isValidPluginToken(pluginId, capToken)) {
      return """{"ok":false,"status":0,"body":"","error":"unauthorized"}"""
    }
    return httpRequestJson(pluginId, reqJson)
  }

  fun dispatchActionFromPanel(pluginId: String, actionId: String, payload: String) {
    activePluginWithPerm(pluginId) ?: return
    val cleanAction = actionId.trim().take(64)
    if (cleanAction.isNotEmpty()) {
      onDispatchActionToPage(pluginId, cleanAction, payload.take(512))
    }
  }

  fun getTranslationPackJson(pluginId: String, packId: String): String {
    val state = stateProvider()
    if (state.safeMode) return ""
    val plugin = state.plugins.firstOrNull { it.manifest.id == pluginId && it.enabled } ?: return ""
    if (!plugin.manifest.permissions.contains(PluginPermission.JS_INJECT)) return ""
    return translationPackProvider(packId) ?: ""
  }

  @JavascriptInterface
  fun getTranslationPackJson(pluginId: String, packId: String, authToken: String): String {
    if (!isValidPluginToken(pluginId, authToken) && !isValidHostToken(authToken)) return ""
    return getTranslationPackJson(pluginId, packId)
  }

  fun listTranslationPacksJson(pluginId: String): String {
    val state = stateProvider()
    if (state.safeMode) return "[]"
    val plugin = state.plugins.firstOrNull { it.manifest.id == pluginId && it.enabled } ?: return "[]"
    if (!plugin.manifest.permissions.contains(PluginPermission.JS_INJECT)) return "[]"
    return translationPacksListProvider()
  }

  @JavascriptInterface
  fun listTranslationPacksJson(pluginId: String, capToken: String): String {
    if (!isValidPluginToken(pluginId, capToken)) return "[]"
    return listTranslationPacksJson(pluginId)
  }

  fun getTranslatorRuntimeStateJson(): String {
    val state = stateProvider()
    val trPlugin = state.plugins.firstOrNull {
      it.enabled &&
        it.manifest.category == PluginCategory.LOCALIZATION &&
        it.manifest.permissions.contains(PluginPermission.JS_INJECT)
    }
    val trActive = !state.safeMode && trPlugin != null
    val quotaPlugin = state.plugins.firstOrNull {
      it.enabled &&
        it.manifest.overlayType == PluginOverlayType.API_VALUE_QUOTA &&
        it.manifest.permissions.contains(PluginPermission.PC_TELEMETRY)
    }
    val quotaObserverActive = !state.safeMode && quotaPlugin != null
    val ptPlugin = state.plugins.firstOrNull {
      it.enabled && it.manifest.id == BuiltInPlugins.ID_AGY_POWERTOOLS
    }
    val ptActive = !state.safeMode && ptPlugin != null
    val lgPlugin = state.plugins.firstOrNull {
      it.enabled && it.manifest.id == BuiltInPlugins.ID_LIQUID_GLASS
    }
    val lgActive = !state.safeMode && lgPlugin != null
    val sfPlugin = state.plugins.firstOrNull {
      it.enabled && it.manifest.id == BuiltInPlugins.ID_SIDECAR_FILES
    }
    val sfActive = !state.safeMode && sfPlugin != null
    val sfShowShortcut = sfPlugin?.settingBoolean("showComposerShortcut", true) ?: true
    return JSONObject().apply {
      put("safeMode", state.safeMode)
      put("active", trActive)
      put("pluginId", trPlugin?.manifest?.id ?: BuiltInPlugins.ID_WEB_TRANSLATOR)
      put("revision", state.translationPackRevision)
      put("config", if (!state.safeMode && trPlugin != null) JSONObject(trPlugin.effectiveSettings()) else JSONObject())
      put("quotaObserverActive", quotaObserverActive)
      put("notificationsActive", state.notificationsActive)
      put(
        "powertools",
        JSONObject().apply {
          put("active", ptActive)
          put("config", if (ptActive) JSONObject(ptPlugin.effectiveSettings()) else JSONObject())
        },
      )
      put(
        "liquidGlass",
        JSONObject().apply {
          put("active", lgActive)
          put("variant", lgPlugin?.settingString("variant", "regular") ?: "regular")
          put("refractionEnabled", lgPlugin?.settingBoolean("refractionEnabled", true) ?: true)
          put("refractionStrength", lgPlugin?.settingDouble("refractionStrength", 0.9) ?: 0.9)
          put("chromaticDispersion", lgPlugin?.settingBoolean("chromaticDispersion", false) ?: false)
          put("applyToNativeChrome", lgPlugin?.settingBoolean("applyToNativeChrome", true) ?: true)
          put("reducedTransparency", lgPlugin?.settingBoolean("reducedTransparency", false) ?: false)
        },
      )
      put(
        "sidecarFiles",
        JSONObject().apply {
          put("enabled", sfActive && !state.isLegacyBridgeMode)
          put("showComposerShortcut", sfShowShortcut && !state.isLegacyBridgeMode)
          put("allowRemoteFileView", state.telemetry.allowRemoteFileView)
          put("useZhLabels", state.useZhPermissionLabels)
          put("title", state.sidecarTitleLabel)
        },
      )
      val effectivePolicy = state.telemetry.permissionPolicy
      val resolvedEffective = if (state.permissionPreset != AgentPermissionPreset.UNKNOWN) {
        state.permissionPreset
      } else {
        effectivePolicy.effectivePreset
      }
      val resolvedDefault = effectivePolicy.defaultPreset
      val resolvedAllow = state.allowRemotePermissionSwitch || effectivePolicy.allowRemoteSwitch
      put(
        "permission",
        JSONObject().apply {
          put("enabled", state.permissionPrefs.enabled && !state.safeMode && !state.isLegacyBridgeMode)
          put("injectComposerPill", state.permissionPrefs.injectComposerPill && !state.isLegacyBridgeMode)
          put("effectivePreset", resolvedEffective.wireId)
          put("defaultPreset", resolvedDefault.wireId)
          put("allowRemoteSwitch", resolvedAllow)
          put("hasNamedProject", state.hasNamedProject || effectivePolicy.hasNamedProject)
          put("projectName", state.projectName.ifBlank { effectivePolicy.projectName })
          put("cliConfigPresent", effectivePolicy.cliConfigPresent)
          put("useZhLabels", state.useZhPermissionLabels)
          put(
            "labels",
            JSONObject().apply {
              put("thisConversation", state.thisConversationLabel)
              put("defaultBadge", state.defaultBadgeLabel)
              put("reviewDesc", state.reviewDescLabel)
              put("defaultDesc", state.defaultDescLabel)
              put("autoDesc", state.autoDescLabel)
              put("turboDesc", state.turboDescLabel)
            },
          )
        },
      )
      val composerArr = org.json.JSONArray()
      if (!state.safeMode) {
        if (state.composerActions.isNotEmpty()) {
          for (obj in state.composerActions.take(2)) composerArr.put(obj)
        } else {
          state.plugins.asSequence()
            .filter {
              it.enabled &&
                it.manifest.permissions.contains(PluginPermission.OVERLAY_HUD) &&
                it.manifest.composerAction != null
            }
            .take(2)
            .forEach { p ->
              val ca = p.manifest.composerAction!!
              composerArr.put(
                JSONObject().apply {
                  put("pluginId", p.manifest.id)
                  put("actionId", ca.actionId)
                  put("label", ca.label)
                  put("icon", ca.icon)
                  put("payload", ca.payload)
                },
              )
            }
        }
      }
      put("composerActions", composerArr)
    }.toString()
  }

  @JavascriptInterface
  fun getTranslatorRuntimeStateJson(hostToken: String): String {
    if (!isValidHostToken(hostToken)) return """{"safeMode":true,"active":false}"""
    return getTranslatorRuntimeStateJson()
  }

  fun reportChatState(running: Boolean, title: String) {
    if (stateProvider().safeMode) return
    onChatStateChanged(running, title.trim().take(180))
  }

  @JavascriptInterface
  fun reportChatState(running: Boolean, title: String, hostToken: String) {
    if (!isValidHostToken(hostToken)) return
    reportChatState(running, title)
  }

  fun openImageGallery(payloadJson: String) {
    if (stateProvider().safeMode) return
    val clean = payloadJson.trim()
    if (clean.isEmpty() || clean.length > 262_144) return
    if (!allowRateLimited("gallery", 250L)) return
    val sanitized = try {
      val root = JSONObject(clean)
      val arr = root.optJSONArray("images") ?: return
      if (arr.length() == 0) return
      val safeArr = org.json.JSONArray()
      val maxItems = minOf(arr.length(), 32)
      for (i in 0 until maxItems) {
        val item = arr.optJSONObject(i) ?: continue
        val src = item.optString("src", "").trim()
        if (src.isEmpty() || src.length > 200_000 || !safeImgSrcRegex.matches(src)) continue
        safeArr.put(
          JSONObject().apply {
            put("src", src)
            put("alt", sanitizeLogText(item.optString("alt", ""), 120))
            put("width", item.optInt("width", 0).coerceIn(0, 16_384))
            put("height", item.optInt("height", 0).coerceIn(0, 16_384))
          },
        )
      }
      if (safeArr.length() == 0) return
      val idx = root.optInt("index", 0).coerceIn(0, safeArr.length() - 1)
      JSONObject().apply {
        put("images", safeArr)
        put("index", idx)
      }.toString()
    } catch (_: Exception) {
      return
    }
    if (sanitized.length <= 262_144) {
      onOpenImageGallery(sanitized)
    }
  }

  @JavascriptInterface
  fun openImageGallery(payloadJson: String, hostToken: String) {
    if (!isValidHostToken(hostToken)) return
    openImageGallery(payloadJson)
  }

  fun reportAgentEvent(kind: String, title: String, body: String, signature: String) {
    val state = stateProvider()
    if (state.safeMode || !state.notificationsActive) return
    val cleanKind = kind.trim().lowercase(Locale.ROOT).take(64)
    if (cleanKind !in allowedAgentEventKinds) return
    if (!allowRateLimited("agent_evt:$cleanKind", 200L)) return
    onAgentEvent(cleanKind, sanitizeLogText(title, 180), sanitizeLogText(body, 360), sanitizeLogText(signature, 200))
  }

  @JavascriptInterface
  fun reportAgentEvent(kind: String, title: String, body: String, signature: String, hostToken: String) {
    if (!isValidHostToken(hostToken)) return
    reportAgentEvent(kind, title, body, signature)
  }

  fun reportObservedQuotaJson(payloadJson: String) {
    val state = stateProvider()
    if (state.safeMode) return
    val hasQuotaPlugin = state.plugins.any {
      it.enabled &&
        it.manifest.overlayType == PluginOverlayType.API_VALUE_QUOTA &&
        it.manifest.permissions.contains(PluginPermission.PC_TELEMETRY)
    }
    if (!hasQuotaPlugin) return
    val clean = payloadJson.trim()
    if (clean.isNotEmpty() && clean.length <= 16_384) {
      onObservedQuota(clean)
    }
  }

  @JavascriptInterface
  fun reportObservedQuotaJson(payloadJson: String, hostToken: String) {
    if (!isValidHostToken(hostToken)) return
    reportObservedQuotaJson(payloadJson)
  }

  fun reportQuotaProbeDone(reason: String) {
    if (!allowRateLimited("probe_done", 150L)) return
    val clean = reason.trim().take(32)
    val safeReason = if (safeProbeReasonRegex.matches(clean)) clean else "done"
    onQuotaProbeDone(safeReason)
  }

  @JavascriptInterface
  fun reportQuotaProbeDone(reason: String, hostToken: String) {
    if (!isValidHostToken(hostToken)) return
    reportQuotaProbeDone(reason)
  }

  fun requestPermissionSwitch(presetWireId: String, scope: String) {
    val state = stateProvider()
    if (state.safeMode || state.isLegacyBridgeMode) return
    if (!state.permissionPrefs.enabled) return
    val allowRemote = state.allowRemotePermissionSwitch || state.telemetry.permissionPolicy.allowRemoteSwitch
    if (!allowRemote) return
    val cleanScope = scope.trim().lowercase(Locale.ROOT)
    if (cleanScope != "conversation" && cleanScope != "cli") return
    val parsed = AgentPermissionPreset.fromWire(presetWireId)
    if (parsed == AgentPermissionPreset.UNKNOWN) return
    if (!allowRateLimited("perm_switch", 300L)) return
    onRequestPermissionSwitch(parsed, cleanScope)
  }

  @JavascriptInterface
  fun requestPermissionSwitch(presetWireId: String, scope: String, hostToken: String) {
    if (!isValidHostToken(hostToken)) return
    requestPermissionSwitch(presetWireId, scope)
  }

  fun reportRemoteSurface(surface: String) {
    if (stateProvider().safeMode) return
    if (!allowRateLimited("surface", 250L)) return
    val parsed = RemoteSurfaceKind.fromWire(surface)
    if (parsed != RemoteSurfaceKind.UNKNOWN) {
      onRemoteSurfaceDetected(parsed)
    }
  }

  @JavascriptInterface
  fun reportRemoteSurface(surface: String, hostToken: String) {
    if (!isValidHostToken(hostToken)) return
    reportRemoteSurface(surface)
  }

  fun requestOpenSidecarFiles() {
    val state = stateProvider()
    if (state.safeMode || state.isLegacyBridgeMode) return
    if (!allowRateLimited("sidecar_open", 300L)) return
    val enabled = state.plugins.any { it.enabled && it.manifest.id == BuiltInPlugins.ID_SIDECAR_FILES }
    if (enabled) {
      onOpenSidecarFiles()
    }
  }

  @JavascriptInterface
  fun requestOpenSidecarFiles(hostToken: String) {
    if (!isValidHostToken(hostToken)) return
    requestOpenSidecarFiles()
  }

  fun requestPluginSync(pageUrl: String) {
    if (stateProvider().safeMode) return
    if (!allowRateLimited("plugin_sync", 150L)) return
    onRequestPluginSync?.invoke(pageUrl.trim().take(2048))
  }

  @JavascriptInterface
  fun requestPluginSync(pageUrl: String, hostToken: String) {
    if (!isValidHostToken(hostToken)) return
    requestPluginSync(pageUrl)
  }

  fun reportWebOverlayState(open: Boolean) {
    if (stateProvider().safeMode) return
    if (lastReportedWebOverlay == open) return
    if (!allowRateLimited("web_overlay_${if (open) "1" else "0"}", 40L)) return
    lastReportedWebOverlay = open
    onWebOverlayStateChanged?.invoke(open)
  }

  @JavascriptInterface
  fun reportWebOverlayState(open: Boolean, hostToken: String) {
    if (!isValidHostToken(hostToken)) return
    reportWebOverlayState(open)
  }

  fun log(pluginId: String, level: String, message: String) {
    val trimmedPid = pluginId.trim()
    val safePid = if (safePluginIdRegex.matches(trimmedPid)) trimmedPid else "unknown"
    if (!allowRateLimited("log:$safePid", 50L)) return
    val parsedLevel = when (level.trim().uppercase(Locale.ROOT)) {
      "WARN", "WARNING" -> PluginLogLevel.WARN
      "ERROR", "ERR" -> PluginLogLevel.ERROR
      else -> PluginLogLevel.INFO
    }
    onLog(safePid, parsedLevel, sanitizeLogText(message, 500))
  }

  @JavascriptInterface
  fun log(pluginId: String, level: String, message: String, authToken: String) {
    if (!isValidPluginToken(pluginId, authToken) && !isValidHostToken(authToken)) return
    log(pluginId, level, message)
  }
}

/**
 * Sandboxed Bridge exposed strictly as `window.__agPanelHost` inside Scheme B Mini Web Panels.
 * Locks `pluginId` on the Kotlin side so panel HTML/JS cannot impersonate any other plugin.
 */
class PluginPanelJsBridge(
  private val pluginId: String,
  private val hostBridge: AntigravityHostJsBridge,
) {
  @JavascriptInterface
  fun getPluginId(): String = pluginId

  @JavascriptInterface
  fun getConfigJson(): String = hostBridge.getPluginConfig(pluginId)

  @JavascriptInterface
  fun getAccountLabel(): String = hostBridge.getAccountLabel()

  @JavascriptInterface
  fun getTelemetryJson(): String = hostBridge.getTelemetryJson(pluginId)

  @JavascriptInterface
  fun getHostInfoJson(): String = hostBridge.getHostInfoJson(pluginId)

  @JavascriptInterface
  fun storageGetJson(key: String): String = hostBridge.storageGetJson(pluginId, key)

  @JavascriptInterface
  fun storageSet(key: String, value: String): Boolean = hostBridge.storageSet(pluginId, key, value)

  @JavascriptInterface
  fun storageRemove(key: String): Boolean = hostBridge.storageRemove(pluginId, key)

  @JavascriptInterface
  fun storageKeysJson(): String = hostBridge.storageKeysJson(pluginId)

  @JavascriptInterface
  fun setStatusBarSlotJson(slotJson: String): Boolean = hostBridge.setStatusBarSlotJson(pluginId, slotJson)

  @JavascriptInterface
  fun clearStatusBarSlot() {
    hostBridge.clearStatusBarSlot(pluginId)
  }

  @JavascriptInterface
  fun setHudMetricJson(metricJson: String): Boolean = hostBridge.setHudMetricJson(pluginId, metricJson)

  @JavascriptInterface
  fun clearHudMetric() {
    hostBridge.clearHudMetric(pluginId)
  }

  @JavascriptInterface
  fun notifyPlugin(title: String, body: String): Boolean = hostBridge.notifyPlugin(pluginId, title, body)

  @JavascriptInterface
  fun copyText(text: String): Boolean = hostBridge.copyText(pluginId, text)

  @JavascriptInterface
  fun showToast(message: String): Boolean = hostBridge.showToast(pluginId, message)

  @JavascriptInterface
  fun httpRequestJson(reqJson: String): String = hostBridge.httpRequestJson(pluginId, reqJson)

  @JavascriptInterface
  fun postActionToPage(actionId: String, payload: String) {
    hostBridge.dispatchActionFromPanel(pluginId, actionId, payload)
  }

  @JavascriptInterface
  fun log(level: String, message: String) {
    hostBridge.log(pluginId, level, message)
  }
}
