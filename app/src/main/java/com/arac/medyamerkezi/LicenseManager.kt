package com.arac.medyamerkezi

import android.content.Context
import android.content.SharedPreferences
import android.net.Uri
import android.os.Build
import android.os.Handler
import android.os.Looper
import android.os.SystemClock
import android.provider.Settings
import android.widget.Toast
import org.json.JSONArray
import org.json.JSONObject
import java.io.BufferedReader
import java.io.InputStreamReader
import java.io.OutputStreamWriter
import java.net.HttpURLConnection
import java.net.URL
import java.security.MessageDigest
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit

class LicenseManager(private val context: Context) {

    companion object {
        const val ADMIN_EMAIL = "osmantopuz92fb@gmail.com"

        // DİKKAT: Buraya Code.gs içindeki CLIENT_API_TOKEN ile BİREBİR aynı değeri yaz.
        // ADMIN_SECRET ve SERVER_HMAC_SECRET kesinlikle APK içine yazılmaz!
        private const val CLIENT_API_TOKEN = "791355"

        private const val TRIAL_DURATION_MS = 24L * 60L * 60L * 1000L // 24 Saat
        private const val TRIAL_RECHECK_INTERVAL_MS = 60_000L
        private const val TRIAL_RETRY_INTERVAL_MS = 10_000L
        private const val CLOUD_RECHECK_INTERVAL_MS = 30_000L
        private const val CLOUD_RETRY_INTERVAL_MS = 30_000L
        private const val LICENSE_OFFLINE_GRACE_MS = 24L * 60L * 60L * 1000L // 24 Saat (Tünel/otopark koruması)
        private const val LICENSE_REVALIDATION_WAIT_MS = 15L * 1000L

        const val DEFAULT_REMOTE_CONFIG_URL =
            "https://raw.githubusercontent.com/oscar1907-fb/OscarMedya-Yayin/main/remote_config.json"
        const val DEFAULT_KOKPIT_URL = "https://veloce-auto.ai.studio"
        const val DEFAULT_LICENSE_API_URL =
            "https://script.google.com/macros/s/AKfycbzxs8UQ8Mal72bTIFvUVSAOR9w_z_sI5uSHKk8NGE-M7hGJxdlP-yPktlYSf4rWWTPq/exec"

        @Volatile
        private var lastActiveKeyCloudCheckMs = 0L

        @Volatile
        private var lastAdminListCloudSyncMs = 0L

        @Volatile
        private var pendingActiveLicenseCheck: String? = null

        @Volatile
        private var activeLicenseCheckStartedElapsedMs = 0L

        @Volatile
        private var pendingTrialCheck = false

        @Volatile
        private var lastTrialCloudCheckMs = 0L

        @Volatile
        private var lastTrialCheckFailed = false

        @Volatile
        private var lastShownTrialToast: String? = null

        @Volatile
        private var transientLoggedInEmail: String? = null
    }

    data class GeneratedLicense(
        val key: String,
        val targetEmail: String,
        val planCode: String,
        val note: String,
        val createdAt: Long,
        var expiresAt: Long,
        var status: String, // "UNUSED", "ACTIVE", "REVOKED", "DELETED"
        var deletedAt: Long = 0L
    )

    data class AccessStatus(
        val isAllowed: Boolean,
        val isAdmin: Boolean,
        val isLicensed: Boolean,
        val remainingTrialMs: Long,
        val planLabel: String,
        val deviceId: String,
        val remainingLicenseMs: Long = 0L,
        val isUnlimited: Boolean = false
    )

    private val mainHandler = Handler(Looper.getMainLooper())

    private fun globalPrefs(): SharedPreferences =
        context.getSharedPreferences("Oscar_SecureGlobal", Context.MODE_PRIVATE)

    private fun userPrefs(email: String): SharedPreferences = context.getSharedPreferences(
        "Oscar_Lic_${email.lowercase(Locale.ROOT).replace(Regex("[^a-z0-9]"), "_")}",
        Context.MODE_PRIVATE
    )

    private fun sha256Hex(input: String): String {
        val digest = MessageDigest.getInstance("SHA-256").digest(input.toByteArray(Charsets.UTF_8))
        return digest.joinToString("") { "%02x".format(it) }
    }

    private fun localBindingTag(data: String, purpose: String): String {
        val androidId = Settings.Secure.getString(context.contentResolver, Settings.Secure.ANDROID_ID) ?: "DEV"
        return sha256Hex("$androidId|$purpose|$data").substring(0, 32)
    }

    private fun showUiToast(msg: String) {
        mainHandler.post {
            try {
                Toast.makeText(context.applicationContext, msg, Toast.LENGTH_LONG).show()
            } catch (_: Exception) {}
        }
    }

    private fun getVersionNameSafe(): String = try {
        context.packageManager.getPackageInfo(context.packageName, 0).versionName.orEmpty()
    } catch (_: Exception) {
        ""
    }

    @Suppress("DEPRECATION")
    private fun getVersionCodeSafe(): Long = try {
        val info = context.packageManager.getPackageInfo(context.packageName, 0)
        if (Build.VERSION.SDK_INT >= 28) info.longVersionCode else info.versionCode.toLong()
    } catch (_: Exception) {
        0L
    }

    fun getDeviceId(): String {
        val raw = Settings.Secure.getString(context.contentResolver, Settings.Secure.ANDROID_ID) ?: "UNKNOWN"
        val hash = sha256Hex("ARAC_MEDYA_DEV_V2|$raw").uppercase(Locale.ROOT)
        return "CAR-${hash.substring(0, 4)}-${hash.substring(4, 8)}"
    }

    fun getLoggedInEmail(): String? {
        val mail = globalPrefs().getString("logged_in_email", null)?.trim()
        return if (!mail.isNullOrEmpty()) mail else transientLoggedInEmail
    }

    fun isRememberLoginEnabled(): Boolean = globalPrefs().getBoolean("remember_login", true)

    fun setRememberLoginEnabled(remember: Boolean) {
        val prefs = globalPrefs()
        val editor = prefs.edit().putBoolean("remember_login", remember)
        if (remember) {
            transientLoggedInEmail?.let { editor.putString("logged_in_email", it) }
        } else {
            editor.remove("logged_in_email")
        }
        editor.apply()
    }

    fun setLoggedInEmail(email: String, remember: Boolean = isRememberLoginEnabled()) {
        val clean = email.trim().lowercase(Locale.ROOT)
        if (getLoggedInEmail()?.trim()?.lowercase(Locale.ROOT) != clean) {
            globalPrefs().edit()
                .remove("admin_api_secret")
                .remove("admin_secret_verified")
                .apply()
        }
        transientLoggedInEmail = clean
        globalPrefs().edit()
            .putBoolean("remember_login", remember)
            .apply {
                if (remember) putString("logged_in_email", clean) else remove("logged_in_email")
            }
            .apply()
        lastActiveKeyCloudCheckMs = 0L
        lastAdminListCloudSyncMs = 0L
        lastTrialCloudCheckMs = 0L
        if (isAdmin(clean) && getAdminSecret().isNotEmpty()) {
            syncAdminListFromCloudAsync(force = true)
        } else if (userPrefs(clean).getString("active_license_key", null).isNullOrEmpty()) {
            syncTrialWithCloudAsync(clean, force = true)
        }
        reportOpenTelemetryIfDue(clean)
    }

    fun logout() {
        transientLoggedInEmail = null
        globalPrefs().edit()
            .remove("logged_in_email")
            .remove("admin_api_secret")
            .remove("admin_secret_verified")
            .apply()
    }

    fun reportLaunchTelemetry() {
        val prefs = globalPrefs()
        val currentVersion = getVersionCodeSafe()
        val previousVersion = prefs.getLong("telemetry_version_code", 0L)
        val event = when {
            previousVersion == 0L -> "INSTALL"
            previousVersion != currentVersion -> "UPDATE"
            else -> null
        }
        if (currentVersion > 0L) prefs.edit().putLong("telemetry_version_code", currentVersion).apply()
        if (event != null) sendTelemetry(event, getLoggedInEmail())
        reportOpenTelemetryIfDue(getLoggedInEmail().orEmpty())
    }

    private fun reportOpenTelemetryIfDue(email: String) {
        val prefs = globalPrefs()
        val today = TimeUnit.MILLISECONDS.toDays(System.currentTimeMillis())
        if (prefs.getLong("telemetry_open_day", -1L) == today) return
        prefs.edit().putLong("telemetry_open_day", today).apply()
        sendTelemetry("OPEN", email)
    }

    private fun sendTelemetry(event: String, email: String?) {
        Thread {
            try {
                val payload = JSONObject().apply {
                    put("token", CLIENT_API_TOKEN)
                    put("action", "telemetry")
                    put("event", event)
                    put("email", email.orEmpty())
                    put("deviceId", getDeviceId())
                    put("versionName", getVersionNameSafe())
                    put("versionCode", getVersionCodeSafe())
                    put("deviceModel", "${Build.MANUFACTURER} ${Build.MODEL}".trim())
                }
                httpPostJsonFollowRedirects(getLicenseApiUrl(), payload)
            } catch (_: Exception) {
                // Telemetry uygulama açılışını veya arayüzünü etkilememelidir.
            }
        }.start()
    }

    fun getAdminEmails(): List<String> {
        val raw = globalPrefs().getString("cached_admin_emails_json", null)
        if (!raw.isNullOrBlank()) {
            val out = mutableListOf<String>()
            try {
                val arr = JSONArray(raw)
                for (i in 0 until arr.length()) {
                    val m = arr.optString(i, "").trim().lowercase(Locale.ROOT)
                    if (m.contains("@")) out.add(m)
                }
            } catch (_: Exception) {}
            if (out.isNotEmpty()) return out
        }
        return listOf(ADMIN_EMAIL.lowercase(Locale.ROOT))
    }

    private fun isAdminEmail(email: String?): Boolean {
        val clean = email?.trim()?.lowercase(Locale.ROOT) ?: return false
        if (clean.isEmpty()) return false
        return getAdminEmails().any { it.equals(clean, ignoreCase = true) }
    }

    fun isAdmin(email: String?): Boolean =
        context.packageName == "com.oscar.medya" &&
            isAdminEmail(email) &&
            getAdminSecret().isNotEmpty()

    private fun requireAdmin(): Boolean = isAdmin(getLoggedInEmail())

    private fun getAdminSecret(): String {
        val prefs = globalPrefs()
        val secret = prefs.getString("admin_api_secret", "")?.trim().orEmpty()
        val verification = prefs.getString("admin_secret_verified", "").orEmpty()
        return secret.takeIf {
            it.isNotEmpty() && verification == localBindingTag(it, "ADMIN_SECRET")
        }.orEmpty()
    }

    private fun saveAdminSecret(secret: String) {
        val clean = secret.trim()
        globalPrefs().edit()
            .putString("admin_api_secret", clean)
            .putString("admin_secret_verified", localBindingTag(clean, "ADMIN_SECRET"))
            .apply()
    }

    fun getLicenseApiUrl(): String {
        val saved = globalPrefs().getString("cloud_license_api_url", "")?.trim() ?: ""
        return if (saved.startsWith("https://script.google.com/macros/s/")) {
            saved
        } else {
            DEFAULT_LICENSE_API_URL
        }
    }

    // =========================================================
    // SAAT GERİ ALMA KORUMASI (MONOTONİK SUNUCU SAATİ)
    // =========================================================
    private fun recordServerTime(serverNow: Long) {
        if (serverNow <= 0L) return
        val prefs = globalPrefs()
        val prevHigh = prefs.getLong("last_server_now_ms", 0L)
        val high = maxOf(prevHigh, serverNow)
        prefs.edit()
            .putLong("last_server_now_ms", high)
            .putLong("last_server_elapsed_ms", SystemClock.elapsedRealtime())
            .apply()
    }

    private fun trustedNowMs(): Long {
        val wall = System.currentTimeMillis()
        val prefs = globalPrefs()
        val lastServer = prefs.getLong("last_server_now_ms", 0L)
        val lastElapsed = prefs.getLong("last_server_elapsed_ms", -1L)
        val curElapsed = SystemClock.elapsedRealtime()
        val estimatedServer = if (lastServer > 0L && lastElapsed >= 0L && curElapsed >= lastElapsed) {
            lastServer + (curElapsed - lastElapsed)
        } else {
            lastServer
        }
        return maxOf(wall, estimatedServer)
    }

    fun syncServerTimeAsync() {
        if (context.packageName != "com.oscar.medya") return
        val apiUrl = getLicenseApiUrl()
        if (apiUrl.isEmpty()) return
        Thread {
            try {
                val queryUrl =
                    "$apiUrl?token=${Uri.encode(CLIENT_API_TOKEN)}&action=time" +
                        "&t=${System.currentTimeMillis()}"
                val body = httpGetFollowRedirects(queryUrl) ?: return@Thread
                val response = JSONObject(body)
                if (response.optBoolean("ok", false)) {
                    recordServerTime(response.optLong("serverNow", 0L))
                }
            } catch (_: Exception) {
            }
        }.start()
    }

    // =========================================================
    // KARA LİSTE VE YEREL LİSANS ÖNBELLEĞİ
    // =========================================================
    private fun getStringSetFromJson(prefs: SharedPreferences, prefKey: String): MutableSet<String> {
        val raw = prefs.getString(prefKey, null) ?: return LinkedHashSet()
        val out = LinkedHashSet<String>()
        try {
            val arr = JSONArray(raw)
            for (i in 0 until arr.length()) {
                val v = arr.optString(i, "").trim().uppercase(Locale.ROOT)
                if (v.isNotEmpty()) out.add(v)
            }
        } catch (_: Exception) {}
        return out
    }

    private fun saveStringSetToJson(prefs: SharedPreferences, prefKey: String, set: Set<String>) {
        val arr = JSONArray()
        for (item in set) arr.put(item)
        prefs.edit().putString(prefKey, arr.toString()).apply()
    }

    private fun addBlockedKey(key: String) {
        val cleanKey = key.trim().uppercase(Locale.ROOT)
        if (cleanKey.isEmpty()) return
        val set = getStringSetFromJson(globalPrefs(), "blocked_license_keys")
        if (set.add(cleanKey)) {
            saveStringSetToJson(globalPrefs(), "blocked_license_keys", set)
        }
    }

    private fun isKeyBlocked(key: String): Boolean {
        val cleanKey = key.trim().uppercase(Locale.ROOT)
        if (getStringSetFromJson(globalPrefs(), "blocked_license_keys").contains(cleanKey)) return true
        val item = readLocalAdminLicenses().firstOrNull { it.key.equals(cleanKey, ignoreCase = true) }
        return item != null && (item.status == "REVOKED" || item.status == "DELETED")
    }

    private fun clearUserActiveLicense(email: String, onlyIfKeyMatches: String? = null) {
        val clean = email.trim().lowercase(Locale.ROOT)
        if (clean.isEmpty()) return
        val prefs = userPrefs(clean)
        val activeKey = prefs.getString("active_license_key", null)
        if (onlyIfKeyMatches == null || activeKey.equals(onlyIfKeyMatches, ignoreCase = true)) {
            prefs.edit()
                .remove("active_license_key")
                .remove("active_license_plan")
                .remove("active_license_exp")
                .remove("active_license_sig")
                .remove("active_license_sig_v2")
                .remove("last_server_verified_at")
                .remove("migration_grace_start")
                .apply()
        }
    }

    private fun saveVerifiedLicenseLocal(email: String, key: String, plan: String, exp: Long, serverNow: Long) {
        val clean = email.trim().lowercase(Locale.ROOT)
        val devId = getDeviceId()
        val sigV2 = localBindingTag("$clean|$key|$plan|$exp|$devId", "ACT_V2")
        val verifiedAt = if (serverNow > 0L) serverNow else trustedNowMs()
        recordServerTime(verifiedAt)
        userPrefs(clean).edit()
            .putString("active_license_key", key.trim().uppercase(Locale.ROOT))
            .putString("active_license_plan", plan)
            .putLong("active_license_exp", exp)
            .putString("active_license_sig_v2", sigV2)
            .putLong("last_server_verified_at", verifiedAt)
            .remove("migration_grace_start")
            .apply()
        globalPrefs().edit()
            .putBoolean("device_license_ever_activated", true)
            .remove("device_trial_blocked")
            .remove("device_trial_block_sig")
            .remove("device_trial_block_reason")
            .remove("device_trial_block_verified_at")
            .apply()
    }

    // =========================================================
    // GOOGLE SHEETS BULUT VERİTABANI İLETİŞİMİ
    // =========================================================
    private fun httpGetFollowRedirects(urlStr: String): String? {
        var current = urlStr
        var conn: HttpURLConnection? = null
        try {
            for (i in 0 until 5) {
                conn = (URL(current).openConnection() as HttpURLConnection).apply {
                    connectTimeout = 7000
                    readTimeout = 10000
                    instanceFollowRedirects = false
                    setRequestProperty("Cache-Control", "no-cache")
                }
                val code = conn.responseCode
                val loc = conn.getHeaderField("Location")
                if (code in 300..399 && !loc.isNullOrEmpty()) {
                    current = URL(URL(current), loc).toString()
                    conn.disconnect()
                    conn = null
                } else {
                    break
                }
            }
            val active = conn ?: return null
            if (active.responseCode != 200) return null
            return BufferedReader(InputStreamReader(active.inputStream, Charsets.UTF_8)).use { it.readText() }
        } finally {
            try { conn?.disconnect() } catch (_: Exception) {}
        }
    }

    private fun httpPostJsonFollowRedirects(urlStr: String, payload: JSONObject): String? {
        var conn: HttpURLConnection? = null
        try {
            conn = (URL(urlStr).openConnection() as HttpURLConnection).apply {
                requestMethod = "POST"
                doOutput = true
                connectTimeout = 8000
                readTimeout = 10000
                instanceFollowRedirects = false
                setRequestProperty("Content-Type", "application/json; charset=UTF-8")
            }
            OutputStreamWriter(conn.outputStream, Charsets.UTF_8).use { it.write(payload.toString()) }
            val code = conn.responseCode
            val loc = conn.getHeaderField("Location")
            if (code in 300..399 && !loc.isNullOrEmpty()) {
                val nextUrl = URL(URL(urlStr), loc).toString()
                conn.disconnect()
                conn = null
                return httpGetFollowRedirects(nextUrl)
            }
            if (code != 200) return null
            return BufferedReader(InputStreamReader(conn.inputStream, Charsets.UTF_8)).use { it.readText() }
        } finally {
            try { conn?.disconnect() } catch (_: Exception) {}
        }
    }

    private fun postToServerSync(payload: JSONObject, timeoutSec: Long = 12L): JSONObject? {
        val apiUrl = getLicenseApiUrl()
        if (apiUrl.isEmpty()) return null
        if (Looper.myLooper() != Looper.getMainLooper()) {
            return try {
                val body = httpPostJsonFollowRedirects(apiUrl, payload)
                if (!body.isNullOrBlank()) JSONObject(body) else null
            } catch (_: Exception) {
                null
            }
        }
        var result: JSONObject? = null
        val latch = CountDownLatch(1)
        Thread {
            try {
                val body = httpPostJsonFollowRedirects(apiUrl, payload)
                if (!body.isNullOrBlank()) {
                    result = JSONObject(body)
                }
            } catch (_: Exception) {
            } finally {
                latch.countDown()
            }
        }.start()
        try {
            latch.await(timeoutSec, TimeUnit.SECONDS)
        } catch (_: InterruptedException) {}
        return result
    }

    private fun syncTrialWithCloudAsync(email: String, force: Boolean = false) {
        if (context.packageName != "com.oscar.medya") return
        val apiUrl = getLicenseApiUrl()
        if (apiUrl.isEmpty() || pendingTrialCheck) return
        val elapsedNow = SystemClock.elapsedRealtime()
        val hasLocalState =
            globalPrefs().getLong("device_trial_verified_at", 0L) > 0L ||
                globalPrefs().getLong("device_trial_block_verified_at", 0L) > 0L
        val minGap = if (hasLocalState) TRIAL_RECHECK_INTERVAL_MS else TRIAL_RETRY_INTERVAL_MS
        if (!force && lastTrialCloudCheckMs > 0L && elapsedNow - lastTrialCloudCheckMs < minGap) return

        pendingTrialCheck = true
        lastTrialCloudCheckMs = elapsedNow
        val devId = getDeviceId()
        val cleanMail = email.trim().lowercase(Locale.ROOT)

        Thread {
            try {
                val payload = JSONObject().apply {
                    put("token", CLIENT_API_TOKEN)
                    put("action", "trial")
                    put("deviceId", devId)
                    put("email", cleanMail)
                    put("model", "${Build.MANUFACTURER} ${Build.MODEL}".trim())
                    put("versionName", getVersionNameSafe())
                }
                val body = httpPostJsonFollowRedirects(apiUrl, payload)
                if (body.isNullOrBlank()) {
                    lastTrialCheckFailed = true
                    return@Thread
                }
                val json = JSONObject(body)
                if (!json.optBoolean("ok", false)) {
                    lastTrialCheckFailed = true
                    return@Thread
                }
                lastTrialCheckFailed = false
                val serverNow = json.optLong("serverNow", 0L)
                val verifiedAt = if (serverNow > 0L) serverNow else trustedNowMs()
                recordServerTime(verifiedAt)

                val status = json.optString("status", "").uppercase(Locale.ROOT)
                val allowed = json.optBoolean("allowed", false)
                val global = globalPrefs()

                if (allowed && status == "TRIAL_ACTIVE") {
                    val trialStart = json.optLong("trialStart", 0L)
                    val trialExp = json.optLong("trialExp", 0L)
                    if (trialStart <= 0L || trialExp <= 0L) {
                        lastTrialCheckFailed = true
                        return@Thread
                    }
                    val sig = localBindingTag("$devId|$trialStart|$trialExp|$verifiedAt", "DEVICE_TRIAL_V2")
                    global.edit()
                        .putLong("device_trial_start", trialStart)
                        .putLong("device_trial_exp", trialExp)
                        .putLong("device_trial_verified_at", verifiedAt)
                        .putString("device_trial_sig", sig)
                        .putBoolean("device_trial_blocked", false)
                        .remove("device_trial_block_sig")
                        .remove("device_trial_block_reason")
                        .remove("device_trial_block_verified_at")
                        .apply()
                } else {
                    val reasonMsg = json.optString("message", "").trim()
                        .ifEmpty { "Deneme süresi sona erdi veya bu cihazda kullanılamıyor." }
                    val blockSig = localBindingTag("$devId|BLOCKED|$verifiedAt|$reasonMsg", "DEVICE_TRIAL_BLOCK_V2")
                    global.edit()
                        .putBoolean("device_trial_blocked", true)
                        .putString("device_trial_block_reason", reasonMsg)
                        .putLong("device_trial_block_verified_at", verifiedAt)
                        .putString("device_trial_block_sig", blockSig)
                        .remove("device_trial_start")
                        .remove("device_trial_exp")
                        .remove("device_trial_verified_at")
                        .remove("device_trial_sig")
                        .apply {
                            if (status == "LICENSE_ALREADY_USED") {
                                putBoolean("device_license_ever_activated", true)
                            }
                        }
                        .apply()
                    val toastKey = "$devId|$status"
                    if (lastShownTrialToast != toastKey) {
                        lastShownTrialToast = toastKey
                        showUiToast(reasonMsg)
                    }
                }
            } catch (_: Exception) {
                lastTrialCheckFailed = true
            } finally {
                pendingTrialCheck = false
            }
        }.start()
    }

    private fun verifyActiveLicenseWithCloudAsync(
        email: String,
        key: String,
        urgent: Boolean = false,
        force: Boolean = false
    ) {
        val apiUrl = getLicenseApiUrl()
        if (apiUrl.isEmpty()) return
        val checkIdentity = "${email.lowercase(Locale.ROOT)}|${key.uppercase(Locale.ROOT)}"
        if (pendingActiveLicenseCheck == checkIdentity) return
        val elapsedNow = SystemClock.elapsedRealtime()
        val minGap = if (urgent) CLOUD_RETRY_INTERVAL_MS else CLOUD_RECHECK_INTERVAL_MS
        if (!force && elapsedNow - lastActiveKeyCloudCheckMs < minGap) return
        lastActiveKeyCloudCheckMs = elapsedNow
        pendingActiveLicenseCheck = checkIdentity
        activeLicenseCheckStartedElapsedMs = elapsedNow

        val devId = getDeviceId()
        Thread {
            try {
                val queryUrl =
                    "$apiUrl?token=${Uri.encode(CLIENT_API_TOKEN)}&action=check" +
                        "&key=${Uri.encode(key)}&email=${Uri.encode(email)}" +
                        "&deviceId=${Uri.encode(devId)}&t=${System.currentTimeMillis()}"
                val body = httpGetFollowRedirects(queryUrl) ?: return@Thread
                val json = JSONObject(body)
                val serverNow = json.optLong("serverNow", 0L)
                recordServerTime(serverNow)
                val blocked = json.optBoolean("blocked", false)
                val status = json.optString("status")
                    .ifBlank { json.optString("reason") }
                    .uppercase(Locale.ROOT)

                if (blocked || status == "REVOKED" || status == "DELETED") {
                    addBlockedKey(key)
                    clearUserActiveLicense(email, key)
                    globalPrefs().edit().putBoolean("device_license_ever_activated", true).apply()
                    return@Thread
                }

                if (status == "NOT_FOUND" || status == "EMAIL_MISMATCH" ||
                    status == "DEVICE_MISMATCH" || status == "EXPIRED"
                ) {
                    clearUserActiveLicense(email, key)
                    return@Thread
                }
                if (!json.optBoolean("ok", false)) return@Thread
                if (!json.optBoolean("valid", false)) {
                    clearUserActiveLicense(email, key)
                    return@Thread
                }

                val plan = json.optString("plan", parsePlanCode(key) ?: "MO01")
                val exp = json.optLong("exp", 0L)
                saveVerifiedLicenseLocal(email, key, plan, exp, serverNow)
            } catch (_: Exception) {
            } finally {
                if (pendingActiveLicenseCheck == checkIdentity) {
                    pendingActiveLicenseCheck = null
                    activeLicenseCheckStartedElapsedMs = 0L
                }
            }
        }.start()
    }

    private fun parseLicenseArray(arr: JSONArray): MutableList<GeneratedLicense> {
        val out = mutableListOf<GeneratedLicense>()
        for (i in 0 until arr.length()) {
            val o = arr.getJSONObject(i)
            val k = o.optString("key", "").trim().uppercase(Locale.ROOT)
            if (k.isEmpty()) continue
            val st = o.optString("status", "UNUSED").trim().uppercase(Locale.ROOT)
            if (st == "REVOKED" || st == "DELETED") addBlockedKey(k)
            out.add(
                GeneratedLicense(
                    key = k,
                    targetEmail = o.optString("email", ""),
                    planCode = o.optString("plan", "MO01"),
                    note = o.optString("note", ""),
                    createdAt = o.optLong("created", 0L),
                    expiresAt = o.optLong("exp", 0L),
                    status = st,
                    deletedAt = o.optLong("deletedAt", 0L)
                )
            )
        }
        out.sortByDescending { it.createdAt }
        return out
    }

    fun syncAdminListFromCloudAsync(force: Boolean = false, onSynced: (() -> Unit)? = null) {
        val apiUrl = getLicenseApiUrl()
        val adminSecret = getAdminSecret()
        if (apiUrl.isEmpty() || !requireAdmin() || adminSecret.isEmpty()) return
        val now = SystemClock.elapsedRealtime()
        if (!force && now - lastAdminListCloudSyncMs < 12_000L) return
        lastAdminListCloudSyncMs = now

        Thread {
            try {
                val payload = JSONObject().apply {
                    put("adminSecret", adminSecret)
                    put("action", "list")
                }
                val body = httpPostJsonFollowRedirects(apiUrl, payload) ?: return@Thread
                val json = JSONObject(body)
                if (!json.optBoolean("ok", false)) return@Thread
                recordServerTime(json.optLong("serverNow", 0L))
                val arr = json.optJSONArray("licenses") ?: return@Thread
                val merged = parseLicenseArray(arr)
                saveAdminGeneratedLicenses(merged)
                onSynced?.invoke()
            } catch (_: Exception) {}
        }.start()
    }

    // =========================================================
    // MERKEZİ BULUT SENKRONİZASYONU (UYGULAMA ADI + YAYIN AYARLARI)
    // =========================================================
    fun getAppName(): String {
        return globalPrefs().getString("global_app_name", "Oscar")?.takeIf { it.isNotBlank() } ?: "Oscar"
    }

    fun getKokpitUrl(): String =
        globalPrefs().getString("global_kokpit_url", DEFAULT_KOKPIT_URL)
            ?.takeIf { it.startsWith("https://", true) || it.startsWith("http://", true) }
            ?: DEFAULT_KOKPIT_URL

    fun setKokpitUrl(url: String): Boolean {
        if (!requireAdmin()) return false
        val clean = url.trim()
        if (!clean.startsWith("https://", true) && !clean.startsWith("http://", true)) return false
        globalPrefs().edit().putString("global_kokpit_url", clean).apply()
        return true
    }

    fun setAppName(newName: String): Boolean {
        if (!requireAdmin()) return false
        val clean = newName.trim()
        if (clean.isEmpty()) return false
        globalPrefs().edit().putString("global_app_name", clean).apply()
        return true
    }

    fun getRemoteConfigUrl(): String {
        return globalPrefs().getString("remote_config_url", DEFAULT_REMOTE_CONFIG_URL)
            ?.takeIf { it.isNotBlank() } ?: DEFAULT_REMOTE_CONFIG_URL
    }

    fun setRemoteConfigUrl(url: String): Boolean {
        if (!requireAdmin()) return false
        val clean = url.trim()
        globalPrefs().edit().putString("remote_config_url", clean.ifEmpty { DEFAULT_REMOTE_CONFIG_URL }).apply()
        return true
    }

    fun syncRemoteAppName(onUpdated: (String) -> Unit) {
        val targetUrl = getRemoteConfigUrl()
        Thread {
            try {
                val sep = if (targetUrl.contains("?")) "&" else "?"
                val body = httpGetFollowRedirects("$targetUrl${sep}t=${System.currentTimeMillis()}") ?: return@Thread
                val json = JSONObject(body)
                val editor = globalPrefs().edit()
                var changed = false

                val remoteName = json.optString("appName", "").trim()
                if (remoteName.isNotEmpty() && remoteName != getAppName()) {
                    editor.putString("global_app_name", remoteName)
                    changed = true
                }

                val remoteKokpitUrl = json.optString("kokpitUrl", "").trim()
                if (remoteKokpitUrl.startsWith("https://", ignoreCase = true) ||
                    remoteKokpitUrl.startsWith("http://", ignoreCase = true)
                ) {
                    if (remoteKokpitUrl != getKokpitUrl()) {
                        editor.putString("global_kokpit_url", remoteKokpitUrl)
                        changed = true
                    }
                }

                val adminsArr = json.optJSONArray("adminEmails")
                val parsedAdmins = JSONArray()
                if (adminsArr != null) {
                    for (i in 0 until adminsArr.length()) {
                        val m = adminsArr.optString(i, "").trim().lowercase(Locale.ROOT)
                        if (m.contains("@")) parsedAdmins.put(m)
                    }
                } else {
                    val singleAdmin = json.optString("adminEmail", "").trim().lowercase(Locale.ROOT)
                    if (singleAdmin.contains("@")) parsedAdmins.put(singleAdmin)
                }
                if (parsedAdmins.length() > 0) {
                    editor.putString("cached_admin_emails_json", parsedAdmins.toString())
                    changed = true
                }

                val apiUrl = json.optString("licenseApiUrl", "").trim()
                if (apiUrl.startsWith("https://script.google.com/macros/s/")) {
                    editor.putString("cloud_license_api_url", apiUrl)
                }

                editor.apply()

                val blockedArr = json.optJSONArray("blockedKeys")
                if (blockedArr != null) {
                    val set = getStringSetFromJson(globalPrefs(), "blocked_license_keys")
                    for (i in 0 until blockedArr.length()) {
                        val bk = blockedArr.optString(i, "").trim().uppercase(Locale.ROOT)
                        if (bk.isNotEmpty()) set.add(bk)
                    }
                    saveStringSetToJson(globalPrefs(), "blocked_license_keys", set)
                    changed = true
                }

                if (isAdmin(getLoggedInEmail()) && getAdminSecret().isNotEmpty()) {
                    syncAdminListFromCloudAsync(force = true)
                } else {
                    lastActiveKeyCloudCheckMs = 0L
                }

                if (changed) {
                    onUpdated(getAppName())
                }
            } catch (_: Exception) {}
        }.start()
    }

    fun pushAppNameToCloud(newName: String, onDone: (Boolean, String) -> Unit) {
        if (!requireAdmin()) {
            onDone(false, "Bu işlem için yönetici yetkisi gereklidir.")
            return
        }
        onDone(
            true,
            "Yerel ad güncellendi. Tüm telefonlarda değişmesi için Oscar yayın deposundaki remote_config.json dosyasını güncelleyin."
        )
    }

    // =========================================================
    // LİSANS & DENEME KONTROLÜ (SUNUCU ZORUNLU + SİL-YÜKLE KORUMALI)
    // =========================================================
    fun checkAccess(email: String?, forceCloudRefresh: Boolean = false): AccessStatus {
        val devId = getDeviceId()
        val clean = email?.trim()?.lowercase(Locale.ROOT).orEmpty()
        if (context.packageName != "com.oscar.medya") {
            return AccessStatus(false, false, false, 0L, "Uygulama kimliği doğrulanamadı", devId, 0L, false)
        }
        if (clean.isNotEmpty() && isAdmin(clean) && getAdminSecret().isNotEmpty()) {
            return AccessStatus(true, true, true, 0L, "Yönetici (Sınırsız)", devId, 0L, true)
        }

        val now = trustedNowMs()
        if (clean.isNotEmpty()) {
            val prefs = userPrefs(clean)
            val savedKey = prefs.getString("active_license_key", null)
            val savedExp = prefs.getLong("active_license_exp", 0L)
            val savedPlan = prefs.getString("active_license_plan", null) ?: parsePlanCode(savedKey ?: "")
            val savedSigV2 = prefs.getString("active_license_sig_v2", null)
            val lastVerified = prefs.getLong("last_server_verified_at", 0L)

            if (!savedKey.isNullOrEmpty()) {
                globalPrefs().edit().putBoolean("device_license_ever_activated", true).apply()
                if (savedPlan == null || isKeyBlocked(savedKey)) {
                    clearUserActiveLicense(clean)
                    return AccessStatus(false, false, false, 0L, "Lisans artık etkin değil", devId, 0L, false)
                }
                if (savedExp > 0L && now >= savedExp) {
                    clearUserActiveLicense(clean)
                    return AccessStatus(false, false, false, 0L, "Lisans süresi doldu veya doğrulanamadı", devId, 0L, false)
                }
                val expectedSigV2 = localBindingTag("$clean|$savedKey|$savedPlan|$savedExp|$devId", "ACT_V2")
                if (!savedSigV2.isNullOrEmpty() && savedSigV2 != expectedSigV2) {
                    clearUserActiveLicense(clean)
                    return AccessStatus(false, false, false, 0L, "Lisans doğrulanamadı", devId, 0L, false)
                }

                val checkIdentity = "$clean|${savedKey.uppercase(Locale.ROOT)}"
                if (savedSigV2.isNullOrEmpty() || forceCloudRefresh || lastVerified <= 0L ||
                    now - lastVerified >= CLOUD_RECHECK_INTERVAL_MS ||
                    pendingActiveLicenseCheck == checkIdentity
                ) {
                    verifyActiveLicenseWithCloudAsync(
                        clean,
                        savedKey,
                        urgent = true,
                        force = forceCloudRefresh
                    )
                    val verificationAge = now - lastVerified
                    val withinOfflineGrace =
                        !savedSigV2.isNullOrEmpty() &&
                            lastVerified > 0L &&
                            verificationAge in 0..LICENSE_OFFLINE_GRACE_MS
                    val checkStarted = activeLicenseCheckStartedElapsedMs
                    val withinRevalidationWait =
                        !savedSigV2.isNullOrEmpty() &&
                            lastVerified > 0L &&
                            pendingActiveLicenseCheck == checkIdentity &&
                            checkStarted > 0L &&
                            SystemClock.elapsedRealtime() - checkStarted in 0..LICENSE_REVALIDATION_WAIT_MS
                    if (!withinOfflineGrace && !withinRevalidationWait) {
                        return AccessStatus(false, false, false, 0L, "Lisans sunucuda doğrulanıyor", devId, 0L, false)
                    }
                }

                return if (savedExp == 0L) {
                    AccessStatus(true, false, true, 0L, "Sınırsız Lisans", devId, 0L, true)
                } else {
                    val rem = (savedExp - now).coerceAtLeast(0L)
                    val label = if (savedPlan == "YR01") "Senelik Lisans" else "Aylık Lisans"
                    AccessStatus(true, false, true, 0L, label, devId, rem, false)
                }
            }
        }

        val global = globalPrefs()
        if (global.getBoolean("device_license_ever_activated", false)) {
            return AccessStatus(false, false, false, 0L, "Lisans / Deneme Süresi Doldu", devId, 0L, false)
        }

        if (global.getBoolean("device_trial_blocked", false)) {
            val blockSig = global.getString("device_trial_block_sig", null)
            val blockVerifiedAt = global.getLong("device_trial_block_verified_at", 0L)
            val blockReason = global.getString("device_trial_block_reason", "").orEmpty()
            val expectedBlockSig =
                localBindingTag("$devId|BLOCKED|$blockVerifiedAt|$blockReason", "DEVICE_TRIAL_BLOCK_V2")
            if (blockSig == expectedBlockSig && blockVerifiedAt > 0L) {
                if (forceCloudRefresh || now - blockVerifiedAt >= TRIAL_RECHECK_INTERVAL_MS) {
                    syncTrialWithCloudAsync(clean, force = forceCloudRefresh)
                }
                return AccessStatus(
                    false,
                    false,
                    false,
                    0L,
                    blockReason.ifEmpty { "Lisans / Deneme Süresi Doldu" },
                    devId,
                    0L,
                    false
                )
            }
        }

        val trialStart = global.getLong("device_trial_start", 0L)
        val trialExp = global.getLong("device_trial_exp", 0L)
        val trialVerifiedAt = global.getLong("device_trial_verified_at", 0L)
        val trialSig = global.getString("device_trial_sig", null)
        val expectedTrialSig =
            localBindingTag("$devId|$trialStart|$trialExp|$trialVerifiedAt", "DEVICE_TRIAL_V2")

        // Yerel olarak doğrulanmış sunucu deneme kaydı yoksa (ilk kurulum veya sil-yükle sonrası)
        // sunucu onay verene kadar yerel deneme BAŞLATILMAZ.
        if (trialStart <= 0L || trialExp <= 0L || trialVerifiedAt <= 0L || trialSig != expectedTrialSig) {
            syncTrialWithCloudAsync(clean, force = forceCloudRefresh)
            val msg = if (lastTrialCheckFailed) {
                "Deneme için internet bağlantısı gerekli"
            } else {
                "Deneme süresi sunucuda doğrulanıyor"
            }
            return AccessStatus(false, false, false, 0L, msg, devId, 0L, false)
        }

        if (forceCloudRefresh || now - trialVerifiedAt >= TRIAL_RECHECK_INTERVAL_MS) {
            syncTrialWithCloudAsync(clean, force = forceCloudRefresh)
        }

        val remaining = (trialExp - now).coerceAtMost(TRIAL_DURATION_MS)
        return if (remaining > 0L) {
            AccessStatus(true, false, false, remaining, "24 Saat Ücretsiz Deneme", devId, 0L, false)
        } else {
            AccessStatus(false, false, false, 0L, "Deneme süresi doldu", devId, 0L, false)
        }
    }

    fun getEffectiveStatus(item: GeneratedLicense): String {
        if (item.status == "DELETED") return "DELETED"
        if (item.status == "REVOKED") return "REVOKED"
        if (item.expiresAt > 0L && trustedNowMs() > item.expiresAt) return "EXPIRED"
        if (item.status == "ACTIVE") return "ACTIVE"
        return "UNUSED"
    }

    fun formatDate(ms: Long): String {
        if (ms <= 0L) return "-"
        return SimpleDateFormat("dd.MM.yyyy", Locale.getDefault()).format(Date(ms))
    }

    fun formatExpiry(item: GeneratedLicense): String {
        return if (item.expiresAt <= 0L) "Sınırsız" else formatDate(item.expiresAt)
    }

    // =========================================================
    // YÖNETİCİ İŞLEMLERİ (100% SUNUCU TARAFLI - ADMIN_SECRET GEREKTİRİR)
    // =========================================================
    fun generateLicenseKeyAsync(
        targetEmail: String,
        planCode: String,
        note: String,
        onResult: (GeneratedLicense?) -> Unit
    ) {
        Thread {
            val created = generateLicenseKey(targetEmail, planCode, note)
            mainHandler.post { onResult(created) }
        }.start()
    }

    fun generateLicenseKey(targetEmail: String, planCode: String, note: String): GeneratedLicense? {
        if (!requireAdmin()) return null
        val adminSecret = getAdminSecret()
        if (adminSecret.isEmpty()) {
            showUiToast("Yönetici işlemi için önce lisans hesabınızı doğrulayın.")
            return null
        }

        val cleanMail = targetEmail.trim().lowercase(Locale.ROOT)
        val res = postToServerSync(JSONObject().apply {
            put("adminSecret", adminSecret)
            put("action", "create")
            put("email", cleanMail)
            put("plan", planCode)
            put("note", note.trim())
        })

        if (res == null) {
            showUiToast("Sunucuya ulaşılamadı. İnternet bağlantınızı kontrol edin.")
            return null
        }
        if (!res.optBoolean("ok", false)) {
            showUiToast("Yönetici doğrulaması başarısız oldu veya sunucu hatası oluştu.")
            return null
        }
        recordServerTime(res.optLong("serverNow", 0L))

        val o = res.optJSONObject("license") ?: return null
        val item = GeneratedLicense(
            key = o.optString("key", "").trim().uppercase(Locale.ROOT),
            targetEmail = o.optString("email", cleanMail),
            planCode = o.optString("plan", planCode),
            note = o.optString("note", note.trim()),
            createdAt = o.optLong("created", trustedNowMs()),
            expiresAt = o.optLong("exp", 0L),
            status = o.optString("status", "UNUSED"),
            deletedAt = o.optLong("deletedAt", 0L)
        )
        if (item.key.isEmpty()) return null

        val list = readLocalAdminLicenses().toMutableList()
        list.removeAll { it.key.equals(item.key, ignoreCase = true) }
        list.add(0, item)
        saveAdminGeneratedLicenses(list)
        return item
    }

    private fun parsePlanCode(rawKey: String): String? {
        val key = rawKey.trim().uppercase(Locale.ROOT)
        val parts = key.split("-")
        if (parts.size != 5 || parts[0] != "ABOX") return null
        val planCode = parts[1]
        if (planCode != "UNL1" && planCode != "YR01" && planCode != "MO01") return null
        if (parts[2].length != 4 || parts[3].length != 4 || parts[4].length != 4) return null
        return planCode
    }

    fun verifyKeyForEmail(rawKey: String, email: String): String? {
        if (email.isBlank() || !email.contains("@")) return null
        return parsePlanCode(rawKey)
    }

    // =========================================================
    // LİSANS ETKİNLEŞTİRME (YALNIZCA SUNUCU ONAYLI)
    // =========================================================
    fun activateLicenseAsync(
        rawKey: String,
        email: String,
        onResult: (Boolean, String) -> Unit
    ) {
        Thread {
            val (ok, msg) = activateLicense(rawKey, email)
            mainHandler.post { onResult(ok, msg) }
        }.start()
    }

    fun activateLicense(rawKey: String, email: String): Pair<Boolean, String> {
        if (context.packageName != "com.oscar.medya") {
            return Pair(false, "Uygulama kimliği doğrulanamadı.")
        }
        val cleanMail = email.trim().lowercase(Locale.ROOT)
        val trimmedInput = rawKey.trim()

        // Yönetici telefonunda ADMIN_SECRET doğrulama kısayolu (APK içinde şifre tutulmaz)
        if (trimmedInput.startsWith("ADMIN:", ignoreCase = true) && isAdminEmail(cleanMail)) {
            val candidateSecret = trimmedInput.substringAfter(":").trim()
            if (candidateSecret.isEmpty()) {
                return Pair(false, "Lisans bilgisi eksik.")
            }
            val res = postToServerSync(JSONObject().apply {
                put("adminSecret", candidateSecret)
                put("action", "list")
            })
            if (res == null) {
                return Pair(false, "Sunucuya ulaşılamadı. İnterneti kontrol edin.")
            }
            if (!res.optBoolean("ok", false)) {
                return Pair(false, "Yönetici doğrulaması başarısız oldu.")
            }
            recordServerTime(res.optLong("serverNow", 0L))
            saveAdminSecret(candidateSecret)
            res.optJSONArray("licenses")?.let { saveAdminGeneratedLicenses(parseLicenseArray(it)) }
            return Pair(true, "✅ Yönetici yetkisi sunucuda doğrulandı! Liste eşitlendi.")
        }

        val key = trimmedInput.uppercase(Locale.ROOT)
        if (parsePlanCode(key) == null) {
            return Pair(false, "Anahtar formatı geçersiz. Örnek: ABOX-MO01-XXXX-XXXX-XXXX")
        }

        if (isKeyBlocked(key)) {
            return Pair(false, "Bu lisans anahtarı yönetici tarafından iptal edilmiş veya silinmiştir.")
        }

        val devId = getDeviceId()
        val res = postToServerSync(JSONObject().apply {
            put("token", CLIENT_API_TOKEN)
            put("action", "activate")
            put("key", key)
            put("email", cleanMail)
            put("deviceId", devId)
        }) ?: return Pair(false, "Sunucuya ulaşılamadı. Lisans etkinleştirmek için internet bağlantısı gereklidir.")

        if (!res.optBoolean("ok", false)) {
            return Pair(false, "Sunucu yetkilendirme hatası. Lütfen uygulamanın güncel sürümünü yükleyin.")
        }

        val serverNow = res.optLong("serverNow", 0L)
        recordServerTime(serverNow)

        if (!res.optBoolean("allowed", false)) {
            val reason = res.optString("reason", "")
            if (reason == "REVOKED" || reason == "DELETED") {
                addBlockedKey(key)
            }
            if (reason == "REVOKED" || reason == "DELETED" ||
                reason == "DEVICE_MISMATCH" || reason == "EXPIRED"
            ) {
                val hadActiveKey = userPrefs(cleanMail)
                    .getString("active_license_key", null)
                    .equals(key, ignoreCase = true)
                clearUserActiveLicense(cleanMail, key)
                if (hadActiveKey) {
                    globalPrefs().edit().putBoolean("device_license_ever_activated", true).apply()
                }
            }
            val serverMsg = res.optString("message", "").trim()
            return Pair(false, serverMsg.ifEmpty { "Lisans anahtarı doğrulanamadı ($reason)." })
        }

        val confirmedPlan = res.optString("plan", parsePlanCode(key) ?: "MO01")
        val confirmedExp = res.optLong("exp", 0L)
        saveVerifiedLicenseLocal(cleanMail, key, confirmedPlan, confirmedExp, serverNow)

        val label = when (confirmedPlan) {
            "UNL1" -> "Sınırsız"
            "YR01" -> "Senelik (365 Gün)"
            else -> "Aylık (30 Gün)"
        }
        return Pair(true, "✅ $label lisans sunucuda doğrulandı ve etkinleştirildi!")
    }

    private fun readLocalAdminLicenses(): List<GeneratedLicense> {
        val jsonStr = globalPrefs().getString("admin_licenses_json", null) ?: return emptyList()
        val result = mutableListOf<GeneratedLicense>()
        try {
            val arr = JSONArray(jsonStr)
            for (i in 0 until arr.length()) {
                val o = arr.getJSONObject(i)
                result.add(
                    GeneratedLicense(
                        key = o.getString("key"),
                        targetEmail = o.getString("email"),
                        planCode = o.getString("plan"),
                        note = o.optString("note", ""),
                        createdAt = o.optLong("created", 0L),
                        expiresAt = o.optLong("exp", 0L),
                        status = o.optString("status", "UNUSED"),
                        deletedAt = o.optLong("deletedAt", 0L)
                    )
                )
            }
        } catch (_: Exception) {}
        return result
    }

    fun getAdminGeneratedLicenses(): List<GeneratedLicense> {
        syncAdminListFromCloudAsync(force = false)
        return readLocalAdminLicenses()
    }

    private fun saveAdminGeneratedLicenses(list: List<GeneratedLicense>) {
        val arr = JSONArray()
        for (it in list) {
            val o = JSONObject()
            o.put("key", it.key)
            o.put("email", it.targetEmail)
            o.put("plan", it.planCode)
            o.put("note", it.note)
            o.put("created", it.createdAt)
            o.put("exp", it.expiresAt)
            o.put("status", it.status)
            o.put("deletedAt", it.deletedAt)
            arr.put(o)
        }
        globalPrefs().edit().putString("admin_licenses_json", arr.toString()).apply()
    }

    fun revokeLicenseAsync(key: String, onResult: (Boolean) -> Unit) {
        Thread {
            val ok = revokeLicense(key)
            mainHandler.post { onResult(ok) }
        }.start()
    }

    fun revokeLicense(key: String): Boolean {
        if (!requireAdmin()) return false
        val adminSecret = getAdminSecret()
        if (adminSecret.isEmpty()) {
            showUiToast("Yönetici işlemi için önce lisans hesabınızı doğrulayın.")
            return false
        }
        val cleanKey = key.trim().uppercase(Locale.ROOT)
        val res = postToServerSync(JSONObject().apply {
            put("adminSecret", adminSecret)
            put("action", "revoke")
            put("key", cleanKey)
        })
        if (res == null || !res.optBoolean("ok", false)) {
            showUiToast("Sunucuda iptal işlemi başarısız oldu.")
            return false
        }
        recordServerTime(res.optLong("serverNow", 0L))
        val list = readLocalAdminLicenses().toMutableList()
        val target = list.firstOrNull { it.key.equals(cleanKey, ignoreCase = true) }
        if (target != null) {
            target.status = "REVOKED"
            saveAdminGeneratedLicenses(list)
            clearUserActiveLicense(target.targetEmail, target.key)
        }
        addBlockedKey(cleanKey)
        return true
    }

    fun deleteLicenseAsync(key: String, onResult: (Boolean) -> Unit) {
        Thread {
            val ok = deleteLicense(key)
            mainHandler.post { onResult(ok) }
        }.start()
    }

    fun deleteLicense(key: String): Boolean {
        if (!requireAdmin()) return false
        val adminSecret = getAdminSecret()
        if (adminSecret.isEmpty()) {
            showUiToast("Yönetici işlemi için önce lisans hesabınızı doğrulayın.")
            return false
        }
        val cleanKey = key.trim().uppercase(Locale.ROOT)
        val res = postToServerSync(JSONObject().apply {
            put("adminSecret", adminSecret)
            put("action", "delete")
            put("key", cleanKey)
        })
        if (res == null || !res.optBoolean("ok", false)) {
            showUiToast("Sunucuda silme işlemi başarısız oldu.")
            return false
        }
        val serverNow = res.optLong("serverNow", trustedNowMs())
        recordServerTime(serverNow)
        val list = readLocalAdminLicenses().toMutableList()
        val target = list.firstOrNull { it.key.equals(cleanKey, ignoreCase = true) }
        if (target != null) {
            target.status = "DELETED"
            target.deletedAt = serverNow
            saveAdminGeneratedLicenses(list)
            clearUserActiveLicense(target.targetEmail, target.key)
        }
        addBlockedKey(cleanKey)
        return true
    }

    fun formatCountdown(ms: Long): String {
        if (ms <= 0L) return "00:00:00"
        val totalSec = ms / 1000
        val h = totalSec / 3600
        val m = (totalSec % 3600) / 60
        val s = totalSec % 60
        return String.format(Locale.ROOT, "%02d:%02d:%02d", h, m, s)
    }

    fun formatLicenseCountdown(ms: Long): String {
        if (ms <= 0L) return "00:00:00"
        val totalSec = ms / 1000
        val days = totalSec / 86400
        val remAfterDays = totalSec % 86400
        val h = remAfterDays / 3600
        val m = (remAfterDays % 3600) / 60
        val s = remAfterDays % 60
        return if (days > 0) {
            String.format(Locale.ROOT, "%dg %02d:%02d:%02d", days, h, m, s)
        } else {
            String.format(Locale.ROOT, "%02d:%02d:%02d", h, m, s)
        }
    }
}
