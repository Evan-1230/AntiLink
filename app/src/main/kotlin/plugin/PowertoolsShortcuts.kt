package com.antigravity.remote.shell.plugin

import android.content.res.Resources
import com.antigravity.remote.shell.R
import org.json.JSONArray
import org.json.JSONException
import org.json.JSONObject
import java.util.logging.Logger

data class PowertoolsShortcut(
  val id: String,
  val label: String,
  val text: String,
)

object PowertoolsShortcuts {
  const val SETTING_COMPACT_LAYOUT = "compactLayout"
  const val SETTING_FONT_SCALE = "fontScale"
  const val SETTING_CODE_FONT_SCALE = "codeFontScale"
  const val SETTING_AUTO_COLLAPSE_STAGES = "autoCollapseStages"
  const val SETTING_COLLAPSE_CODE_BLOCKS = "collapseCodeBlocks"
  const val SETTING_KEYBOARD_BAR_ENABLED = "keyboardBarEnabled"
  const val SETTING_AUTO_APPEND_SPACE = "autoAppendSpace"
  const val SETTING_SHORTCUTS_JSON = "shortcutsJson"

  const val MAX_SHORTCUTS = 24

  private val LOGGER: Logger = Logger.getLogger("PowertoolsShortcuts")

  val DEFAULTS: List<PowertoolsShortcut> = listOf(
    PowertoolsShortcut(id = "plan", label = "/plan", text = "/plan"),
    PowertoolsShortcut(id = "compact", label = "/compact", text = "/compact"),
    PowertoolsShortcut(id = "boost", label = "/boost", text = "/boost"),
    PowertoolsShortcut(id = "goal", label = "/goal", text = "/goal"),
    PowertoolsShortcut(id = "grill_me", label = "/grill-me", text = "/grill-me"),
    PowertoolsShortcut(
      id = "review",
      label = "審查修改",
      text = "請審查目前的修改並列出潛在問題",
    ),
    PowertoolsShortcut(
      id = "tests",
      label = "補齊測試",
      text = "請補齊單元測試並執行驗證",
    ),
  )

  val DEFAULT_JSON: String by lazy { encode(DEFAULTS) }

  fun defaultsForLabels(
    reviewLabel: String,
    reviewText: String,
    testsLabel: String,
    testsText: String,
  ): List<PowertoolsShortcut> = listOf(
    PowertoolsShortcut(id = "plan", label = "/plan", text = "/plan"),
    PowertoolsShortcut(id = "compact", label = "/compact", text = "/compact"),
    PowertoolsShortcut(id = "boost", label = "/boost", text = "/boost"),
    PowertoolsShortcut(id = "goal", label = "/goal", text = "/goal"),
    PowertoolsShortcut(id = "grill_me", label = "/grill-me", text = "/grill-me"),
    PowertoolsShortcut(
      id = "review",
      label = reviewLabel.trim().take(32).ifEmpty { "Review changes" },
      text = reviewText.trim().take(300).ifEmpty { "Please review the current changes and list any potential issues" },
    ),
    PowertoolsShortcut(
      id = "tests",
      label = testsLabel.trim().take(32).ifEmpty { "Add tests" },
      text = testsText.trim().take(300).ifEmpty { "Please add unit tests and run verification" },
    ),
  )

  fun defaultsForResources(res: Resources): List<PowertoolsShortcut> = defaultsForLabels(
    reviewLabel = res.getString(R.string.powertools_default_review_label),
    reviewText = res.getString(R.string.powertools_default_review_text),
    testsLabel = res.getString(R.string.powertools_default_tests_label),
    testsText = res.getString(R.string.powertools_default_tests_text),
  )

  fun defaultJsonForResources(res: Resources): String = encode(defaultsForResources(res))

  fun parse(raw: String?): List<PowertoolsShortcut> = parse(raw, DEFAULTS)

  fun parse(raw: String?, res: Resources): List<PowertoolsShortcut> =
    parse(raw, defaultsForResources(res))

  fun parse(raw: String?, fallback: List<PowertoolsShortcut>): List<PowertoolsShortcut> {
    if (raw == null || raw.isBlank()) return fallback
    return try {
      val trimmed = raw.trim()
      val arr = JSONArray(trimmed)
      val out = mutableListOf<PowertoolsShortcut>()
      val seenIds = mutableSetOf<String>()
      for (i in 0 until arr.length()) {
        if (out.size >= MAX_SHORTCUTS) break
        val obj = arr.optJSONObject(i) ?: continue
        val label = obj.optString("label", "").trim().take(32)
        val text = obj.optString("text", "").trim().take(300)
        if (label.isEmpty() || text.isEmpty()) continue
        var id = obj.optString("id", "").trim().ifEmpty { "sc_$i" }
        while (!seenIds.add(id)) {
          id = "${id}_$i"
        }
        out += PowertoolsShortcut(id = id, label = label, text = text)
      }
      out
    } catch (e: JSONException) {
      LOGGER.warning("Malformed shortcuts JSON; falling back to defaults (${e.message ?: "JSONException"})")
      fallback
    }
  }

  fun encode(list: List<PowertoolsShortcut>): String {
    val arr = JSONArray()
    list.take(MAX_SHORTCUTS).forEachIndexed { idx, item ->
      val label = item.label.trim().take(32)
      val text = item.text.trim().take(300)
      if (label.isNotEmpty() && text.isNotEmpty()) {
        val obj = JSONObject()
        obj.put("id", item.id.trim().ifEmpty { "sc_$idx" })
        obj.put("label", label)
        obj.put("text", text)
        arr.put(obj)
      }
    }
    return arr.toString()
  }

  fun formatInsertionText(rawText: String, autoAppendSpace: Boolean): String {
    val trimmed = rawText.trim()
    if (trimmed.isEmpty()) return ""
    return if (autoAppendSpace && trimmed.startsWith("/")) {
      "$trimmed "
    } else {
      trimmed
    }
  }

  fun buildSmartInsertPromptJs(rawText: String, autoAppendSpace: Boolean): String {
    val insertText = formatInsertionText(rawText, autoAppendSpace)
    if (insertText.isEmpty()) return "void 0;"
    val quoted = JSONObject.quote(insertText)
    return """
      (function() {
        var txt = $quoted;
        var curProto = String((window.location && window.location.protocol) || '').toLowerCase();
        var curHost = String((window.location && window.location.hostname) || '').toLowerCase();
        var isTrustedOrigin =
          (curProto === 'https:' && /^(?:[a-z0-9-]+\.)*antigravity\.google(?:\.com)?$/.test(curHost)) ||
          (curProto === 'http:' && /^(localhost|127\.0\.0\.1|10\.\d{1,3}\.\d{1,3}\.\d{1,3}|192\.168\.\d{1,3}\.\d{1,3}|172\.(1[6-9]|2\d|3[01])\.\d{1,3}\.\d{1,3})$/.test(curHost));
        if (!isTrustedOrigin) return false;
        var reqId = 'ag_pt_' + Date.now() + '_' + Math.random().toString(36).slice(2, 8);
        if (typeof window.__agPowertoolsInsertPrompt === 'function') {
          return window.__agPowertoolsInsertPrompt(txt, reqId);
        }
        try {
          var targetOrigin = (window.location && typeof window.location.origin === 'string' && window.location.origin !== 'null') ? window.location.origin : '';
          if (targetOrigin && window.frames && window.frames.length) {
            var msg = { type: '__ag_powertools_insert__', text: txt, reqId: reqId };
            for (var wi = 0; wi < window.frames.length; wi++) {
              try {
                var fw = window.frames[wi];
                if (!fw || fw === window) continue;
                if (fw.location.origin !== targetOrigin) continue;
                fw.postMessage(msg, targetOrigin);
              } catch (_) {}
            }
          }
        } catch (_) {}
        function isVisible(el) {
          if (!el || el.disabled || el.readOnly) return false;
          var r = el.getBoundingClientRect ? el.getBoundingClientRect() : null;
          if (!r) return false;
          return r.width > 8 && r.height > 8;
        }
        function isComposerCandidate(el) {
          if (!el || el.nodeType !== 1) return false;
          var tag = String(el.tagName || '').toUpperCase();
          if (tag === 'TEXTAREA') return !el.disabled && !el.readOnly;
          return !!el.isContentEditable;
        }
        var active = document.activeElement;
        var target = (isComposerCandidate(active) && isVisible(active)) ? active : null;
        if (!target) {
          var list = document.querySelectorAll(
            'textarea:not([disabled]):not([readonly]), [contenteditable]:not([contenteditable="false"]), [role="textbox"]'
          );
          for (var i = list.length - 1; i >= 0; i--) {
            if (isComposerCandidate(list[i]) && isVisible(list[i])) {
              target = list[i];
              break;
            }
          }
        }
        if (!target) return false;

        var tag = String(target.tagName || '').toUpperCase();
        if (tag === 'TEXTAREA') {
          var cur = String(target.value || '');
          var start = (typeof target.selectionStart === 'number') ? target.selectionStart : cur.length;
          var end = (typeof target.selectionEnd === 'number') ? target.selectionEnd : start;
          if (start < 0 || start > cur.length) start = cur.length;
          if (end < start || end > cur.length) end = start;
          var before = cur.slice(0, start);
          var after = cur.slice(end);
          var prefix = (before.length > 0 && !/\s$/.test(before) && !/^\s/.test(txt)) ? ' ' : '';
          var nextVal = before + prefix + txt + after;
          var proto = window.HTMLTextAreaElement.prototype;
          var setter = proto && Object.getOwnPropertyDescriptor(proto, 'value');
          if (setter && setter.set) {
            setter.set.call(target, nextVal);
          } else {
            target.value = nextVal;
          }
          var caret = before.length + prefix.length + txt.length;
          try { target.focus(); } catch (_) {}
          try { target.setSelectionRange(caret, caret); } catch (_) {}
          target.dispatchEvent(new Event('input', { bubbles: true }));
          target.dispatchEvent(new Event('change', { bubbles: true }));
          return true;
        }

        if (target.isContentEditable) {
          try { target.focus(); } catch (_) {}
          var sel = window.getSelection ? window.getSelection() : null;
          var atEnd = !sel || sel.rangeCount === 0 || !target.contains(sel.anchorNode);
          if (atEnd && sel) {
            var endRange = document.createRange();
            endRange.selectNodeContents(target);
            endRange.collapse(false);
            sel.removeAllRanges();
            sel.addRange(endRange);
          }
          var textBeforeCaret = '';
          if (sel && sel.rangeCount > 0 && target.contains(sel.anchorNode)) {
            try {
              var activeRange = sel.getRangeAt(0);
              if (activeRange && target.contains(activeRange.startContainer)) {
                var preRange = document.createRange();
                preRange.selectNodeContents(target);
                preRange.setEnd(activeRange.startContainer, activeRange.startOffset);
                textBeforeCaret = String(preRange.toString() || '').replace(/[\u200B-\u200D\uFEFF]/g, '');
              }
            } catch (_) {
              textBeforeCaret = String(target.innerText || target.textContent || '').replace(/[\u200B-\u200D\uFEFF]/g, '');
            }
          } else {
            textBeforeCaret = String(target.innerText || target.textContent || '').replace(/[\u200B-\u200D\uFEFF]/g, '');
          }
          var needLeadSpace = textBeforeCaret.trim().length > 0 && !/\s$/.test(textBeforeCaret) && !/^\s/.test(txt);
          var payload = needLeadSpace ? (' ' + txt) : txt;
          var ok = false;
          try {
            ok = document.execCommand && document.execCommand('insertText', false, payload);
          } catch (_) {
            ok = false;
          }
          if (!ok) {
            var tn = document.createTextNode(payload);
            if (sel && sel.rangeCount > 0 && target.contains(sel.anchorNode)) {
              var r = sel.getRangeAt(0);
              r.deleteContents();
              r.insertNode(tn);
              r.setStartAfter(tn);
              r.collapse(true);
              sel.removeAllRanges();
              sel.addRange(r);
            } else {
              target.appendChild(tn);
            }
            try {
              target.dispatchEvent(new InputEvent('input', { bubbles: true, inputType: 'insertText', data: payload }));
            } catch (_) {
              target.dispatchEvent(new Event('input', { bubbles: true }));
            }
          }
          return true;
        }
        return false;
      })();
    """.trimIndent()
  }
}
