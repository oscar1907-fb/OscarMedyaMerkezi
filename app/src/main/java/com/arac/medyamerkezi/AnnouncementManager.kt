package com.arac.medyamerkezi

import android.app.AlertDialog
import android.content.Context
import android.graphics.Color
import android.graphics.Typeface
import android.graphics.drawable.GradientDrawable
import android.os.Handler
import android.os.Looper
import android.view.Gravity
import android.widget.Button
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextView
import android.widget.Toast
import org.json.JSONObject
import java.io.BufferedReader
import java.io.InputStreamReader
import java.net.HttpURLConnection
import java.net.URL

object AnnouncementManager {

    private const val DUYURU_URL =
        "https://bkmlojfiloyonetimi-gif.github.io/AracMedyaMerkezi/duyuru.json"
    private val mainHandler = Handler(Looper.getMainLooper())

    data class Announcement(
        val id: String,
        val active: Boolean,
        val title: String,
        val message: String,
        val bullets: List<String>
    )

    private fun prefs(context: Context) =
        context.getSharedPreferences("AracMedya_Announcements", Context.MODE_PRIVATE)

    fun hasUnread(context: Context, id: String): Boolean {
        val lastSeen = prefs(context).getString("last_seen_id", "") ?: ""
        return id.isNotEmpty() && lastSeen != id
    }

    fun markRead(context: Context, id: String) {
        prefs(context).edit().putString("last_seen_id", id).apply()
    }

    fun checkAnnouncement(
        context: Context,
        manualOpen: Boolean,
        isPhoneDevice: Boolean,
        onBadgeState: ((hasUnread: Boolean) -> Unit)? = null
    ) {
        Thread {
            val ann = fetchAnnouncement()
            mainHandler.post {
                if (ann == null || !ann.active) {
                    onBadgeState?.invoke(false)
                    if (manualOpen) {
                        Toast.makeText(context, "Şu an aktif bir duyuru bulunmuyor.", Toast.LENGTH_SHORT).show()
                    }
                    return@post
                }
                val unread = hasUnread(context, ann.id)
                onBadgeState?.invoke(unread)
                if (manualOpen || unread) {
                    showCardDialog(context, ann, isPhoneDevice, onBadgeState)
                }
            }
        }.start()
    }

    private fun fetchAnnouncement(): Announcement? {
        return try {
            val conn = URL("$DUYURU_URL?t=${System.currentTimeMillis()}").openConnection() as HttpURLConnection
            conn.connectTimeout = 6000
            conn.readTimeout = 6000
            conn.setRequestProperty("Cache-Control", "no-cache")
            if (conn.responseCode != 200) return null
            val body = BufferedReader(InputStreamReader(conn.inputStream)).use { it.readText() }
            val json = JSONObject(body)
            val active = json.optBoolean("aktif", false)
            val title = json.optString("baslik", "Duyuru").trim()
            val msg = json.optString("mesaj", "").trim()
            val bullets = mutableListOf<String>()
            val arr = json.optJSONArray("yenilikler")
            if (arr != null) {
                for (i in 0 until arr.length()) {
                    val item = arr.optString(i, "").trim()
                    if (item.isNotEmpty()) bullets.add(item)
                }
            }
            val explicitId = json.optString("id", "").trim()
            val computedId = explicitId.ifEmpty { "${title}|${msg}|${bullets.joinToString(",")}".hashCode().toString() }
            Announcement(computedId, active, title, msg, bullets)
        } catch (_: Exception) {
            null
        }
    }

    private fun showCardDialog(
        context: Context,
        ann: Announcement,
        isPhoneDevice: Boolean,
        onBadgeState: ((Boolean) -> Unit)?
    ) {
        val d = context.resources.displayMetrics.density
        fun dp(v: Int) = (v * d).toInt()
        fun round(color: Int, radius: Int) = GradientDrawable().apply {
            setColor(color)
            cornerRadius = dp(radius).toFloat()
        }

        val root = LinearLayout(context).apply {
            orientation = LinearLayout.VERTICAL
            background = round(0xFF0F172A.toInt(), 18)
            setPadding(dp(20), dp(18), dp(20), dp(16))
        }

        val badge = TextView(context).apply {
            text = "🔔 DUYURU & BİLDİRİM"
            textSize = 11f
            setTypeface(null, Typeface.BOLD)
            setTextColor(0xFF38BDF8.toInt())
        }
        val titleTv = TextView(context).apply {
            text = ann.title
            textSize = 18f
            setTypeface(null, Typeface.BOLD)
            setTextColor(Color.WHITE)
            setPadding(0, dp(4), 0, dp(8))
        }

        val scroll = ScrollView(context).apply {
            layoutParams = LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT,
                LinearLayout.LayoutParams.WRAP_CONTENT
            ).apply { bottomMargin = dp(12) }
        }
        val contentBox = LinearLayout(context).apply { orientation = LinearLayout.VERTICAL }
        if (ann.message.isNotEmpty()) {
            contentBox.addView(TextView(context).apply {
                text = ann.message
                textSize = 13.5f
                setTextColor(0xFFE2E8F0.toInt())
                setLineSpacing(0f, 1.2f)
                setPadding(0, 0, 0, dp(10))
            })
        }
        if (ann.bullets.isNotEmpty()) {
            val listCard = LinearLayout(context).apply {
                orientation = LinearLayout.VERTICAL
                background = round(0xFF1E293B.toInt(), 12)
                setPadding(dp(12), dp(10), dp(12), dp(10))
            }
            listCard.addView(TextView(context).apply {
                text = "✨ Yenilikler & Notlar"
                textSize = 12f
                setTypeface(null, Typeface.BOLD)
                setTextColor(0xFF38BDF8.toInt())
                setPadding(0, 0, 0, dp(6))
            })
            for (b in ann.bullets) {
                listCard.addView(TextView(context).apply {
                    text = "• $b"
                    textSize = 12.5f
                    setTextColor(0xFFCBD5E1.toInt())
                    setPadding(0, dp(2), 0, dp(2))
                })
            }
            contentBox.addView(listCard)
        }
        scroll.addView(contentBox)

        val btnRow = LinearLayout(context).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.END
        }

        val dlg = AlertDialog.Builder(context).setView(root).create()
        dlg.window?.setBackgroundDrawableResource(android.R.color.transparent)

        val btnUpdate = Button(context).apply {
            text = "⬇ Güncelleme Kontrolü"
            textSize = 12f; isAllCaps = false; setTextColor(Color.WHITE)
            background = round(0xFF0284C7.toInt(), 10)
            setPadding(dp(14), 0, dp(14), 0)
            layoutParams = LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.WRAP_CONTENT, dp(40)
            ).apply { rightMargin = dp(8) }
            setOnClickListener {
                markRead(context, ann.id)
                onBadgeState?.invoke(false)
                dlg.dismiss()
                UpdateManager.checkForUpdate(context, manualCheck = true, isPhoneDevice = isPhoneDevice)
            }
        }

        val btnOk = Button(context).apply {
            text = "✓ Okudum"
            textSize = 12f; isAllCaps = false; setTextColor(Color.WHITE)
            background = round(0xFF10B981.toInt(), 10)
            setPadding(dp(16), 0, dp(16), 0)
            layoutParams = LinearLayout.LayoutParams(LinearLayout.LayoutParams.WRAP_CONTENT, dp(40))
            setOnClickListener {
                markRead(context, ann.id)
                onBadgeState?.invoke(false)
                dlg.dismiss()
            }
        }

        btnRow.addView(btnUpdate)
        btnRow.addView(btnOk)

        root.addView(badge)
        root.addView(titleTv)
        root.addView(scroll)
        root.addView(btnRow)
        dlg.show()
    }
}
