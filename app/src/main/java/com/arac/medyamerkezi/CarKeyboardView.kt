package com.arac.medyamerkezi

import android.content.Context
import android.view.Gravity
import android.view.View
import android.webkit.WebView
import android.widget.Button
import android.widget.EditText
import android.widget.LinearLayout
import org.json.JSONObject

class CarKeyboardView(private val context: Context) : LinearLayout(context) {
    var onVisibilityChanged: ((Boolean) -> Unit)? = null

    private var targetEditText: EditText? = null
    private var targetWebView: WebView? = null
    private var onDoneAction: (() -> Unit)? = null
    private var isNumbersMode = false
    private var isUpperCase = false
    private var currentTheme: ThemeEngine.ThemePack = ThemeEngine.themes[0]

    private val letterRows = listOf(
        listOf("q", "w", "e", "r", "t", "y", "u", "ı", "o", "p", "ğ", "ü"),
        listOf("a", "s", "d", "f", "g", "h", "j", "k", "l", "ş", "i"),
        listOf("⇧", "z", "x", "c", "v", "b", "n", "m", "ö", "ç", "⌫")
    )

    private val numberRows = listOf(
        listOf("1", "2", "3", "4", "5", "6", "7", "8", "9", "0"),
        listOf("@", ".", "-", "_", "/", ":", "?", "&", "=", "+"),
        listOf("!", "#", "$", "%", "(", ")", ",", ";", "*", "⌫")
    )

    init {
        orientation = VERTICAL
        isFocusable = false
        isFocusableInTouchMode = false
        val pad = dp(6)
        setPadding(pad, pad, pad, pad)
        visibility = View.GONE
    }

    fun applyTheme(pack: ThemeEngine.ThemePack) {
        currentTheme = pack
        setBackgroundColor(pack.topBarBg)
        rebuildKeys()
    }

    fun showForEditText(editText: EditText, onDone: (() -> Unit)? = null) {
        targetWebView = null
        targetEditText = editText
        onDoneAction = onDone
        editText.requestFocus()
        visibility = View.VISIBLE
        onVisibilityChanged?.invoke(true)
        rebuildKeys()
    }

    fun showForWebView(webView: WebView) {
        targetEditText = null
        targetWebView = webView
        onDoneAction = null
        visibility = View.VISIBLE
        onVisibilityChanged?.invoke(true)
        rebuildKeys()
    }

    fun hide() {
        visibility = View.GONE
        onVisibilityChanged?.invoke(false)
    }

    private fun rebuildKeys() {
        removeAllViews()
        val rows = if (isNumbersMode) numberRows else letterRows

        for (row in rows) {
            val rowLayout = LinearLayout(context).apply {
                orientation = HORIZONTAL
                gravity = Gravity.CENTER
                isFocusable = false
                isFocusableInTouchMode = false
                layoutParams = LayoutParams(LayoutParams.MATCH_PARENT, dp(40)).apply {
                    bottomMargin = dp(4)
                }
            }
            for (rawKey in row) {
                val label = if (!isNumbersMode && isUpperCase && rawKey.length == 1 && rawKey[0].isLetter()) {
                    rawKey.uppercase()
                } else {
                    rawKey
                }
                val btn = Button(context).apply {
                    text = label
                    textSize = 13f
                    isAllCaps = false
                    isFocusable = false
                    isFocusableInTouchMode = false
                    setPadding(0, 0, 0, 0)
                    setTextColor(currentTheme.textPrimary)
                    background = ThemeEngine.card3D(context, currentTheme, 8f, rawKey == "⇧" && isUpperCase)
                    layoutParams = LayoutParams(0, LayoutParams.MATCH_PARENT, 1f).apply {
                        leftMargin = dp(2)
                        rightMargin = dp(2)
                    }
                    setOnClickListener { handleKeyPress(label) }
                }
                rowLayout.addView(btn)
            }
            addView(rowLayout)
        }

        // Alt Kontrol Satırı
        val bottomRow = LinearLayout(context).apply {
            orientation = HORIZONTAL
            isFocusable = false
            isFocusableInTouchMode = false
            layoutParams = LayoutParams(LayoutParams.MATCH_PARENT, dp(40))
        }

        bottomRow.addView(makeActionBtn(if (isNumbersMode) "ABC" else "123", 1.2f, false) {
            isNumbersMode = !isNumbersMode
            rebuildKeys()
        })
        bottomRow.addView(makeActionBtn(".com", 1.1f, false) { insertText(".com") })
        bottomRow.addView(makeActionBtn("Boşluk", 3.0f, false) { insertText(" ") })
        bottomRow.addView(makeActionBtn("↵ Ara / Tamam", 1.8f, true) {
            triggerEnter()
            onDoneAction?.invoke()
            hide()
        })
        bottomRow.addView(makeActionBtn("✕ Kapat", 1.2f, false) { hide() })
        addView(bottomRow)
    }

    private fun makeActionBtn(label: String, weight: Float, accent: Boolean, onClick: () -> Unit): Button {
        return Button(context).apply {
            text = label
            textSize = 12f
            isAllCaps = false
            isFocusable = false
            isFocusableInTouchMode = false
            setPadding(0, 0, 0, 0)
            setTextColor(if (accent) 0xFFFFFFFF.toInt() else currentTheme.textPrimary)
            background = if (accent) {
                ThemeEngine.accentButton3D(context, currentTheme, 8f)
            } else {
                ThemeEngine.card3D(context, currentTheme, 8f)
            }
            layoutParams = LayoutParams(0, LayoutParams.MATCH_PARENT, weight).apply {
                leftMargin = dp(2)
                rightMargin = dp(2)
            }
            setOnClickListener { onClick() }
        }
    }

    private fun handleKeyPress(key: String) {
        when (key) {
            "⇧" -> {
                isUpperCase = !isUpperCase
                rebuildKeys()
            }
            "⌫" -> deleteChar()
            else -> insertText(key)
        }
    }

    private fun insertText(txt: String) {
        val et = targetEditText
        if (et != null) {
            val start = et.selectionStart.coerceAtLeast(0)
            val end = et.selectionEnd.coerceAtLeast(0)
            et.text.replace(minOf(start, end), maxOf(start, end), txt)
            return
        }
        val wv = targetWebView
        if (wv != null) {
            val encodedText = JSONObject.quote(txt)
            val js = """
                (function() {
                    var el = document.activeElement;
                    if (el && (el.tagName === 'INPUT' || el.tagName === 'TEXTAREA')) {
                        var proto = el.tagName === 'TEXTAREA' ? window.HTMLTextAreaElement.prototype : window.HTMLInputElement.prototype;
                        var descriptor = Object.getOwnPropertyDescriptor(proto, 'value');
                        if (!descriptor || !descriptor.set) return;
                        var start = el.value.length;
                        var end = start;
                        try {
                            if (typeof el.selectionStart === 'number') start = el.selectionStart;
                            if (typeof el.selectionEnd === 'number') end = el.selectionEnd;
                        } catch (_) {}
                        descriptor.set.call(el, el.value.slice(0, start) + $encodedText + el.value.slice(end));
                        var caret = start + $encodedText.length;
                        try { if (el.setSelectionRange) el.setSelectionRange(caret, caret); } catch (_) {}
                        el.dispatchEvent(new Event('input', { bubbles: true }));
                        el.dispatchEvent(new Event('change', { bubbles: true }));
                    }
                })();
            """.trimIndent()
            wv.evaluateJavascript(js, null)
        }
    }

    private fun deleteChar() {
        val et = targetEditText
        if (et != null) {
            val start = et.selectionStart.coerceAtLeast(0)
            val end = et.selectionEnd.coerceAtLeast(0)
            if (start != end) {
                et.text.delete(minOf(start, end), maxOf(start, end))
            } else if (start > 0) {
                et.text.delete(start - 1, start)
            }
            return
        }
        val wv = targetWebView
        if (wv != null) {
            val js = """
                (function() {
                    var el = document.activeElement;
                    if (el && (el.tagName === 'INPUT' || el.tagName === 'TEXTAREA') && el.value.length > 0) {
                        var proto = el.tagName === 'TEXTAREA' ? window.HTMLTextAreaElement.prototype : window.HTMLInputElement.prototype;
                        var descriptor = Object.getOwnPropertyDescriptor(proto, 'value');
                        if (!descriptor || !descriptor.set) return;
                        var start = el.value.length;
                        var end = start;
                        try {
                            if (typeof el.selectionStart === 'number') start = el.selectionStart;
                            if (typeof el.selectionEnd === 'number') end = el.selectionEnd;
                        } catch (_) {}
                        if (start === end && start > 0) start--;
                        descriptor.set.call(el, el.value.slice(0, start) + el.value.slice(end));
                        try { if (el.setSelectionRange) el.setSelectionRange(start, start); } catch (_) {}
                        el.dispatchEvent(new Event('input', { bubbles: true }));
                        el.dispatchEvent(new Event('change', { bubbles: true }));
                    }
                })();
            """.trimIndent()
            wv.evaluateJavascript(js, null)
        }
    }

    private fun triggerEnter() {
        val wv = targetWebView ?: return
        val js = """
            (function() {
                var el = document.activeElement;
                if (el) {
                    el.dispatchEvent(new KeyboardEvent('keydown', { key: 'Enter', code: 'Enter', keyCode: 13, which: 13, bubbles: true }));
                    el.dispatchEvent(new KeyboardEvent('keyup', { key: 'Enter', code: 'Enter', keyCode: 13, which: 13, bubbles: true }));
                    if (el.form) el.form.submit();
                }
            })();
        """.trimIndent()
        wv.evaluateJavascript(js, null)
    }

    private fun dp(v: Int): Int = (v * context.resources.displayMetrics.density).toInt()
}
