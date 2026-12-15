package com.arac.medyamerkezi

import android.content.Context
import android.content.SharedPreferences
import android.net.Uri
import android.provider.Settings
import org.json.JSONArray
import org.json.JSONObject
import java.io.BufferedReader
import java.io.InputStreamReader
import java.io.OutputStreamWriter
import java.net.HttpURLConnection
import java.net.URL
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import java.util.Random
import javax.crypto.Mac
import javax.crypto.spec.SecretKeySpec

class LicenseManager(private val context: Context) {

    companion object {
        const val ADMIN_EMAIL = "bkmlojfiloyonetimi@gmail.com"
        private const val SECRET_KEY = "BKM_ARAC_MEDYA_2026_HMAC_SECRET_9941"
        private const val CLOUD_API_TOKEN = "BKM_ARAC_MEDYA_2026_CLOUD_9941"
        private const val TRIAL_DURATION_MS = 24L * 60L * 60L * 1000L // 24 Saat
        const val DEFAULT_REMOTE_CONFIG_URL =
            "https://raw.githubusercontent.com/bkmlojfiloyonetimi-gif/AracMedyaMerkezi/main/remote_config.json"
        const val DEFAULT_LICENSE_API_URL =
            "https://script.google.com/macros/s/AKfycby_9IjEmUpSUTvjEYwFG_wD14_Z2G-bCK35x7nj7P0Jdx6_9T-c2TYNIAUI6k8od_z7/exec"

        @Volatile
        private var lastActiveKeyCloudCheckMs = 0L

        @Volatile
        private var lastAdminListCloudSyncMs = 0L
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

    private fun globalPrefs(): SharedPreferences =
        context.getSharedPreferences("AracMedya_SecureGlobal", Context.MODE_PRIVATE)

    private fun userPrefs(email: String): SharedPreferences = context.getSharedPreferences(
        "AracMedya_Lic_${email.lowercase(Locale.ROOT).replace(Regex("[^a-z0-9]"), "_")}",
        Context.MODE_PRIVATE
    )

    fun getDeviceId(): String {
        val raw = Settings.Secure.getString(context.contentResolver, Settings.Secure.ANDROID_ID) ?: "UNKNOWN"
        val hash = hmacHex(raw, "DEV").uppercase(Locale.ROOT)
        return "CAR-${hash.substring(0, 4)}-${hash.substring(4, 8)}"
    }

    fun getLoggedInEmail(): String? {
        val mail = globalPrefs().getString("logged_in_email", null)?.trim()
        return if (mail.isNullOrEmpty()) null else mail
    }

    fun setLoggedInEmail(email: String) {
        val clean = email.trim().lowercase(Locale.ROOT)
        globalPrefs().edit().putString("logged_in_email", clean).apply()
        ensureTrialStarted(clean)
        lastActiveKeyCloudCheckMs = 0L
        lastAdminListCloudSyncMs = 0L
        if (isAdmin(clean)) {
            syncAdminListFromCloudAsync(force = true)
        }
    }

    fun logout() {
        globalPrefs().edit().remove("logged_in_email").apply()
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

    fun isAdmin(email: String?): Boolean {
        val clean = email?.trim()?.lowercase(Locale.ROOT) ?: return false
        if (clean.isEmpty()) return false
        return getAdminEmails().any { it.equals(clean, ignoreCase = true) }
    }

    private fun requireAdmin(): Boolean = isAdmin(getLoggedInEmail())

    fun getLicenseApiUrl(): String {
        val saved = globalPrefs().getString("cloud_license_api_url", "")?.trim() ?: ""
        return if (saved.isNotEmpty()) saved else DEFAULT_LICENSE_API_URL
    }

    // =========================================================
    // KARA LİSTE (İPTAL/SİLİNEN) VE KULLANILMIŞ ANAHTAR DEPOLARI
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

    private fun markKeyConsumed(key: String, email: String) {
        val cleanKey = key.trim().uppercase(Locale.ROOT)
        val globalUsed = getStringSetFromJson(globalPrefs(), "used_license_keys")
        globalUsed.add(cleanKey)
        saveStringSetToJson(globalPrefs(), "used_license_keys", globalUsed)

        val uPrefs = userPrefs(email)
        val userUsed = getStringSetFromJson(uPrefs, "consumed_license_keys")
        userUsed.add(cleanKey)
        saveStringSetToJson(uPrefs, "consumed_license_keys", userUsed)
    }

    private fun isKeyAlreadyConsumed(key: String, email: String): Boolean {
        val cleanKey = key.trim().uppercase(Locale.ROOT)
        if (getStringSetFromJson(globalPrefs(), "used_license_keys").contains(cleanKey)) return true
        if (getStringSetFromJson(userPrefs(email), "consumed_license_keys").contains(cleanKey)) return true
        val item = readLocalAdminLicenses().firstOrNull { it.key.equals(cleanKey, ignoreCase = true) }
        if (item != null && item.status != "UNUSED") return true
        return false
    }

    private fun clearUserActiveLicense(email: String, onlyIfKeyMatches: String? = null) {
        val clean = email.trim().lowercase(Locale.ROOT)
        if (clean.isEmpty()) return
        val prefs = userPrefs(clean)
        val activeKey = prefs.getString("active_license_key", null)
        if (onlyIfKeyMatches == null || activeKey.equals(onlyIfKeyMatches, ignoreCase = true)) {
            prefs.edit()
                .remove("active_license_key")
                .remove("active_license_exp")
                .remove("active_license_sig")
                .apply()
        }
    }

    // =========================================================
    // GOOGLE SHEETS BULUT VERİTABANI İLETİŞİMİ
    // =========================================================
    private fun httpGetFollowRedirects(urlStr: String): String? {
        var current = urlStr
        var conn: HttpURLConnection? = null
        for (i in 0 until 5) {
            conn = (URL(current).openConnection() as HttpURLConnection).apply {
                connectTimeout = 7000
                readTimeout = 9000
                instanceFollowRedirects = false
                setRequestProperty("Cache-Control", "no-cache")
            }
            val code = conn.responseCode
            val loc = conn.getHeaderField("Location")
            if (code in 300..399 && !loc.isNullOrEmpty()) {
                current = URL(URL(current), loc).toString()
                conn.disconnect()
            } else {
                break
            }
        }
        val active = conn ?: return null
        if (active.responseCode != 200) return null
        return BufferedReader(InputStreamReader(active.inputStream, Charsets.UTF_8)).use { it.readText() }
    }

    private fun httpPostJsonFollowRedirects(urlStr: String, payload: JSONObject): String? {
        val conn = (URL(urlStr).openConnection() as HttpURLConnection).apply {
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
            return httpGetFollowRedirects(nextUrl)
        }
        if (code != 200) return null
        return BufferedReader(InputStreamReader(conn.inputStream, Charsets.UTF_8)).use { it.readText() }
    }

    private fun pushLicenseActionToCloudAsync(payload: JSONObject, onResult: ((JSONObject?) -> Unit)? = null) {
        val apiUrl = getLicenseApiUrl()
        if (apiUrl.isEmpty()) return
        Thread {
            try {
                payload.put("token", CLOUD_API_TOKEN)
                val body = httpPostJsonFollowRedirects(apiUrl, payload)
                val json = if (!body.isNullOrBlank()) JSONObject(body) else null
                onResult?.invoke(json)
            } catch (_: Exception) {
                onResult?.invoke(null)
            }
        }.start()
    }

    private fun verifyActiveLicenseWithCloudAsync(email: String, key: String) {
        val apiUrl = getLicenseApiUrl()
        if (apiUrl.isEmpty()) return
        val now = System.currentTimeMillis()
        if (now - lastActiveKeyCloudCheckMs < 30_000L) return
        lastActiveKeyCloudCheckMs = now

        Thread {
            try {
                val queryUrl =
                    "$apiUrl?token=${Uri.encode(CLOUD_API_TOKEN)}&action=check&key=${Uri.encode(key)}&email=${Uri.encode(email)}&t=$now"
                val body = httpGetFollowRedirects(queryUrl) ?: return@Thread
                val json = JSONObject(body)
                if (!json.optBoolean("ok", false)) return@Thread
                val blocked = json.optBoolean("blocked", false)
                val status = json.optString("status", "")
                if (blocked || status == "REVOKED" || status == "DELETED") {
                    addBlockedKey(key)
                    clearUserActiveLicense(email, key)
                }
            } catch (_: Exception) {}
        }.start()
    }

    fun syncAdminListFromCloudAsync(force: Boolean = false, onSynced: (() -> Unit)? = null) {
        val apiUrl = getLicenseApiUrl()
        if (apiUrl.isEmpty() || !requireAdmin()) return
        val now = System.currentTimeMillis()
        if (!force && now - lastAdminListCloudSyncMs < 12_000L) return
        lastAdminListCloudSyncMs = now

        Thread {
            try {
                val listUrl = "$apiUrl?token=${Uri.encode(CLOUD_API_TOKEN)}&action=list&t=$now"
                val body = httpGetFollowRedirects(listUrl) ?: return@Thread
                val json = JSONObject(body)
                if (!json.optBoolean("ok", false)) return@Thread
                val arr = json.optJSONArray("licenses") ?: return@Thread

                val localList = readLocalAdminLicenses()
                val localByKey = localList.associateBy { it.key.uppercase(Locale.ROOT) }

                val cloudMap = LinkedHashMap<String, GeneratedLicense>()
                for (i in 0 until arr.length()) {
                    val o = arr.getJSONObject(i)
                    val k = o.optString("key", "").trim().uppercase(Locale.ROOT)
                    if (k.isEmpty()) continue
                    var st = o.optString("status", "UNUSED").trim().uppercase(Locale.ROOT)
                    val locMatch = localByKey[k]
                    val expVal = o.optLong("exp", locMatch?.expiresAt ?: 0L)

                    if (st == "REVOKED" || st == "DELETED") {
                        addBlockedKey(k)
                    } else if (st == "UNUSED" && locMatch?.status == "ACTIVE") {
                        st = "ACTIVE"
                        pushLicenseActionToCloudAsync(JSONObject().apply {
                            put("action", "activate")
                            put("key", k)
                            put("email", locMatch.targetEmail)
                            put("plan", locMatch.planCode)
                            put("exp", if (expVal > 0L) expVal else locMatch.expiresAt)
                            put("deviceId", getDeviceId())
                        })
                    }

                    cloudMap[k] = GeneratedLicense(
                        key = k,
                        targetEmail = o.optString("email", locMatch?.targetEmail ?: ""),
                        planCode = o.optString("plan", locMatch?.planCode ?: "MO01"),
                        note = o.optString("note", locMatch?.note ?: ""),
                        createdAt = o.optLong("created", locMatch?.createdAt ?: 0L),
                        expiresAt = if (expVal > 0L) expVal else (locMatch?.expiresAt ?: 0L),
                        status = st,
                        deletedAt = o.optLong("deletedAt", locMatch?.deletedAt ?: 0L)
                    )
                }

                val merged = mutableListOf<GeneratedLicense>()
                val seen = HashSet<String>()

                for ((k, item) in cloudMap) {
                    merged.add(item)
                    seen.add(k)
                }
                for (loc in localList) {
                    val k = loc.key.uppercase(Locale.ROOT)
                    if (seen.add(k)) {
                        merged.add(loc)
                        pushLicenseActionToCloudAsync(JSONObject().apply {
                            put("action", "create")
                            put("key", loc.key)
                            put("email", loc.targetEmail)
                            put("plan", loc.planCode)
                            put("note", loc.note)
                            put("created", loc.createdAt)
                            put("exp", loc.expiresAt)
                        })
                        if (loc.status == "ACTIVE") {
                            pushLicenseActionToCloudAsync(JSONObject().apply {
                                put("action", "activate")
                                put("key", loc.key)
                                put("email", loc.targetEmail)
                                put("plan", loc.planCode)
                                put("exp", loc.expiresAt)
                                put("deviceId", getDeviceId())
                            })
                        }
                    }
                }

                merged.sortByDescending { it.createdAt }
                saveAdminGeneratedLicenses(merged)
                onSynced?.invoke()
            } catch (_: Exception) {}
        }.start()
    }

    // =========================================================
    // MERKEZİ BULUT SENKRONİZASYONU (UYGULAMA ADI + YÖNETİCİLER + KARA LİSTE)
    // =========================================================
    fun getAppName(): String {
        return globalPrefs().getString("global_app_name", "MEDIA CAR")?.takeIf { it.isNotBlank() } ?: "MEDIA CAR"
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
                if (apiUrl.isNotEmpty()) {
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

                if (isAdmin(getLoggedInEmail())) {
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
        val urlStr = getRemoteConfigUrl()
        if (!urlStr.contains("script.google.com")) {
            onDone(true, "Yerel ad güncellendi. Tüm telefonlarda değişmesi için GitHub'daki remote_config.json dosyasını güncelleyin.")
            return
        }
        val activeAdmin = getLoggedInEmail() ?: ADMIN_EMAIL
        Thread {
            try {
                val payload = JSONObject().apply {
                    put("appName", newName)
                    put("adminEmail", activeAdmin)
                    put("sig", hmacHex("$activeAdmin|$newName", "APPNAME"))
                }
                val res = httpPostJsonFollowRedirects(urlStr, payload)
                val ok = res != null
                onDone(ok, if (ok) "Uygulama adı buluta yayınlandı! Tüm cihazlarda güncellenecek." else "Bulut güncellemesi başarısız.")
            } catch (_: Exception) {
                onDone(false, "Bulut bağlantısı kurulamadı; sadece bu cihazda güncellendi.")
            }
        }.start()
    }

    // =========================================================
    // LİSANS & DENEME KONTROLÜ (ANLIK İPTAL/SİLME + BULUT SENKRON + GERİ SAYIM)
    // =========================================================
    private fun ensureTrialStarted(email: String) {
        if (isAdmin(email)) return
        val prefs = userPrefs(email)
        if (!prefs.contains("trial_start")) {
            val now = System.currentTimeMillis()
            val sig = hmacHex("$email|$now|${getDeviceId()}", "TRIAL")
            prefs.edit()
                .putLong("trial_start", now)
                .putString("trial_sig", sig)
                .apply()
        }
    }

    fun checkAccess(email: String?): AccessStatus {
        val devId = getDeviceId()
        if (email.isNullOrBlank()) {
            return AccessStatus(false, false, false, 0L, "Giriş Gerekli", devId, 0L, false)
        }
        val clean = email.trim().lowercase(Locale.ROOT)
        if (isAdmin(clean)) {
            return AccessStatus(true, true, true, 0L, "Yönetici (Sınırsız)", devId, 0L, true)
        }

        val prefs = userPrefs(clean)
        val savedKey = prefs.getString("active_license_key", null)
        val savedExp = prefs.getLong("active_license_exp", 0L)
        val savedSig = prefs.getString("active_license_sig", null)

        if (!savedKey.isNullOrEmpty() && savedSig != null) {
            if (isKeyBlocked(savedKey)) {
                clearUserActiveLicense(clean)
            } else {
                val expectedSig = hmacHex("$clean|$savedKey|$savedExp|$devId", "ACT")
                val validPlan = verifyKeyForEmail(savedKey, clean)
                if (savedSig == expectedSig && validPlan != null) {
                    val now = System.currentTimeMillis()
                    if (savedExp == 0L) {
                        verifyActiveLicenseWithCloudAsync(clean, savedKey)
                        return AccessStatus(true, false, true, 0L, "Sınırsız Lisans", devId, 0L, true)
                    } else if (now < savedExp) {
                        verifyActiveLicenseWithCloudAsync(clean, savedKey)
                        val rem = savedExp - now
                        val label = when (validPlan) {
                            "YR01" -> "Senelik Lisans"
                            else -> "Aylık Lisans"
                        }
                        return AccessStatus(true, false, true, 0L, label, devId, rem, false)
                    } else {
                        clearUserActiveLicense(clean)
                    }
                } else {
                    clearUserActiveLicense(clean)
                }
            }
        }

        ensureTrialStarted(clean)
        val trialStart = prefs.getLong("trial_start", 0L)
        val trialSig = prefs.getString("trial_sig", "")
        val expectedTrialSig = hmacHex("$clean|$trialStart|$devId", "TRIAL")
        if (trialSig != expectedTrialSig || trialStart <= 0L) {
            return AccessStatus(false, false, false, 0L, "Deneme Doğrulanamadı", devId, 0L, false)
        }

        val elapsed = System.currentTimeMillis() - trialStart
        val remaining = TRIAL_DURATION_MS - elapsed
        return if (remaining > 0L && elapsed >= 0L) {
            AccessStatus(true, false, false, remaining, "24 Saat Ücretsiz Deneme", devId, 0L, false)
        } else {
            AccessStatus(false, false, false, 0L, "Lisans / Deneme Süresi Doldu", devId, 0L, false)
        }
    }

    fun getEffectiveStatus(item: GeneratedLicense): String {
        if (item.status == "DELETED") return "DELETED"
        if (item.status == "REVOKED") return "REVOKED"
        if (item.expiresAt > 0L && System.currentTimeMillis() > item.expiresAt) return "EXPIRED"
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

    fun generateLicenseKey(targetEmail: String, planCode: String, note: String): GeneratedLicense? {
        if (!requireAdmin()) return null
        val cleanMail = targetEmail.trim().lowercase(Locale.ROOT)
        val chars = "ABCDEFGHJKLMNPQRSTUVWXYZ23456789"
        val rnd = Random()
        val nonce = (1..4).map { chars[rnd.nextInt(chars.length)] }.joinToString("")
        val sig = hmacHex("$cleanMail|$planCode|$nonce", "LIC").uppercase(Locale.ROOT)
        val key = "ABOX-$planCode-$nonce-${sig.substring(0, 4)}-${sig.substring(4, 8)}"

        val now = System.currentTimeMillis()
        val exp = when (planCode) {
            "MO01" -> now + 30L * 24 * 60 * 60 * 1000
            "YR01" -> now + 365L * 24 * 60 * 60 * 1000
            else -> 0L
        }

        val item = GeneratedLicense(key, cleanMail, planCode, note.trim(), now, exp, "UNUSED", 0L)
        val list = readLocalAdminLicenses().toMutableList()
        list.add(0, item)
        saveAdminGeneratedLicenses(list)

        pushLicenseActionToCloudAsync(JSONObject().apply {
            put("action", "create")
            put("key", item.key)
            put("email", item.targetEmail)
            put("plan", item.planCode)
            put("note", item.note)
            put("created", item.createdAt)
            put("exp", item.expiresAt)
        })

        return item
    }

    fun verifyKeyForEmail(rawKey: String, email: String): String? {
        val key = rawKey.trim().uppercase(Locale.ROOT)
        val parts = key.split("-")
        if (parts.size != 5 || parts[0] != "ABOX") return null
        val planCode = parts[1]
        if (planCode != "UNL1" && planCode != "YR01" && planCode != "MO01") return null
        val nonce = parts[2]
        val providedSig = parts[3] + parts[4]
        val cleanMail = email.trim().lowercase(Locale.ROOT)
        val expectedSig = hmacHex("$cleanMail|$planCode|$nonce", "LIC").uppercase(Locale.ROOT).substring(0, 8)
        return if (providedSig == expectedSig) planCode else null
    }

    fun activateLicense(rawKey: String, email: String): Pair<Boolean, String> {
        val cleanMail = email.trim().lowercase(Locale.ROOT)
        val key = rawKey.trim().uppercase(Locale.ROOT)

        if (isKeyBlocked(key)) {
            return Pair(false, "Bu lisans anahtarı yönetici tarafından iptal edilmiş veya silinmiştir.")
        }

        if (isKeyAlreadyConsumed(key, cleanMail)) {
            return Pair(false, "Bu lisans anahtarı daha önce kullanılmış! Aynı anahtar tekrar aktif edilemez.")
        }

        val planCode = verifyKeyForEmail(key, cleanMail)
            ?: return Pair(false, "Geçersiz anahtar veya bu Gmail ($cleanMail) ile uyuşmuyor.")

        val adminList = readLocalAdminLicenses().toMutableList()
        val found = adminList.firstOrNull { it.key.equals(key, ignoreCase = true) }
        val now = System.currentTimeMillis()
        if (found != null && found.expiresAt > 0L && now >= found.expiresAt) {
            return Pair(false, "Bu lisans anahtarının geçerlilik süresi dolmuştur.")
        }

        val exp = when (planCode) {
            "MO01" -> now + 30L * 24 * 60 * 60 * 1000
            "YR01" -> now + 365L * 24 * 60 * 60 * 1000
            else -> 0L
        }
        val devId = getDeviceId()
        val sig = hmacHex("$cleanMail|$key|$exp|$devId", "ACT")

        userPrefs(cleanMail).edit()
            .putString("active_license_key", key)
            .putLong("active_license_exp", exp)
            .putString("active_license_sig", sig)
            .apply()

        markKeyConsumed(key, cleanMail)

        if (found != null) {
            found.status = "ACTIVE"
            found.expiresAt = exp
            saveAdminGeneratedLicenses(adminList)
        } else {
            adminList.add(
                0,
                GeneratedLicense(
                    key = key,
                    targetEmail = cleanMail,
                    planCode = planCode,
                    note = "Cihazda aktifleştirildi",
                    createdAt = now,
                    expiresAt = exp,
                    status = "ACTIVE",
                    deletedAt = 0L
                )
            )
            saveAdminGeneratedLicenses(adminList)
        }

        pushLicenseActionToCloudAsync(JSONObject().apply {
            put("action", "activate")
            put("key", key)
            put("email", cleanMail)
            put("plan", planCode)
            put("exp", exp)
            put("deviceId", devId)
        }) { res ->
            if (res != null && !res.optBoolean("allowed", true)) {
                addBlockedKey(key)
                clearUserActiveLicense(cleanMail, key)
                val updatedList = readLocalAdminLicenses().toMutableList()
                val target = updatedList.firstOrNull { it.key.equals(key, ignoreCase = true) }
                if (target != null) {
                    target.status = "REVOKED"
                    saveAdminGeneratedLicenses(updatedList)
                }
            }
        }

        val label = when (planCode) {
            "UNL1" -> "Sınırsız"
            "YR01" -> "Senelik (365 Gün)"
            else -> "Aylık (30 Gün)"
        }
        return Pair(true, "$label lisans başarıyla etkinleştirildi!")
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

    fun revokeLicense(key: String): Boolean {
        if (!requireAdmin()) return false
        val list = readLocalAdminLicenses().toMutableList()
        val target = list.firstOrNull { it.key.equals(key, ignoreCase = true) }
        if (target != null) {
            target.status = "REVOKED"
            saveAdminGeneratedLicenses(list)
            clearUserActiveLicense(target.targetEmail, target.key)
        }
        addBlockedKey(key)
        pushLicenseActionToCloudAsync(JSONObject().apply {
            put("action", "revoke")
            put("key", key.trim().uppercase(Locale.ROOT))
            put("email", target?.targetEmail ?: "")
        })
        return true
    }

    fun deleteLicense(key: String): Boolean {
        if (!requireAdmin()) return false
        val list = readLocalAdminLicenses().toMutableList()
        val target = list.firstOrNull { it.key.equals(key, ignoreCase = true) }
        val now = System.currentTimeMillis()
        if (target != null) {
            target.status = "DELETED"
            target.deletedAt = now
            saveAdminGeneratedLicenses(list)
            clearUserActiveLicense(target.targetEmail, target.key)
        }
        addBlockedKey(key)
        pushLicenseActionToCloudAsync(JSONObject().apply {
            put("action", "delete")
            put("key", key.trim().uppercase(Locale.ROOT))
            put("email", target?.targetEmail ?: "")
        })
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

    private fun hmacHex(data: String, purpose: String): String {
        val mac = Mac.getInstance("HmacSHA256")
        mac.init(SecretKeySpec("$SECRET_KEY|$purpose".toByteArray(), "HmacSHA256"))
        return mac.doFinal(data.toByteArray()).joinToString("") { "%02x".format(it) }
    }
}
