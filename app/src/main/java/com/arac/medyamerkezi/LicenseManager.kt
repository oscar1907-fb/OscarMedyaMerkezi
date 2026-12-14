package com.arac.medyamerkezi

import android.content.Context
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
        private const val TRIAL_DURATION_MS = 24L * 60L * 60L * 1000L // 24 Saat
        const val DEFAULT_REMOTE_CONFIG_URL =
            "https://raw.githubusercontent.com/bkmlojfiloyonetimi-gif/AracMedyaMerkezi/main/remote_config.json"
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

    private fun globalPrefs() = context.getSharedPreferences("AracMedya_SecureGlobal", Context.MODE_PRIVATE)

    private fun userPrefs(email: String) = context.getSharedPreferences(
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
    }

    fun logout() {
        globalPrefs().edit().remove("logged_in_email").apply()
    }

    fun isAdmin(email: String?): Boolean {
        return email?.trim()?.equals(ADMIN_EMAIL, ignoreCase = true) == true
    }

    private fun requireAdmin(): Boolean = isAdmin(getLoggedInEmail())

    // =========================================================
    // KARA LİSTE (İPTAL/SİLİNEN) VE KULLANILMIŞ ANAHTAR DEPOLARI
    // =========================================================
    private fun getStringSetFromJson(prefs: android.content.SharedPreferences, prefKey: String): MutableSet<String> {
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

    private fun saveStringSetToJson(prefs: android.content.SharedPreferences, prefKey: String, set: Set<String>) {
        val arr = JSONArray()
        for (item in set) arr.put(item)
        prefs.edit().putString(prefKey, arr.toString()).apply()
    }

    private fun addBlockedKey(key: String) {
        val cleanKey = key.trim().uppercase(Locale.ROOT)
        if (cleanKey.isEmpty()) return
        val set = getStringSetFromJson(globalPrefs(), "blocked_license_keys")
        set.add(cleanKey)
        saveStringSetToJson(globalPrefs(), "blocked_license_keys", set)
    }

    private fun isKeyBlocked(key: String): Boolean {
        val cleanKey = key.trim().uppercase(Locale.ROOT)
        if (getStringSetFromJson(globalPrefs(), "blocked_license_keys").contains(cleanKey)) return true
        val item = getAdminGeneratedLicenses().firstOrNull { it.key.equals(cleanKey, ignoreCase = true) }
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
        val item = getAdminGeneratedLicenses().firstOrNull { it.key.equals(cleanKey, ignoreCase = true) }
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
    // MERKEZİ UYGULAMA ADI + BULUT KARA LİSTE SENKRONİZASYONU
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
                val conn = URL("$targetUrl${sep}t=${System.currentTimeMillis()}").openConnection() as HttpURLConnection
                conn.connectTimeout = 6000
                conn.readTimeout = 6000
                conn.setRequestProperty("Cache-Control", "no-cache")
                if (conn.responseCode == 200) {
                    val body = BufferedReader(InputStreamReader(conn.inputStream)).use { it.readText() }
                    val json = JSONObject(body)
                    val remoteName = json.optString("appName", "").trim()
                    if (remoteName.isNotEmpty() && remoteName != getAppName()) {
                        globalPrefs().edit().putString("global_app_name", remoteName).apply()
                        onUpdated(remoteName)
                    }
                    // Bulut kara liste senkronizasyonu (uzaktan iptal/silme desteği)
                    val blockedArr = json.optJSONArray("blockedKeys")
                    if (blockedArr != null) {
                        val set = getStringSetFromJson(globalPrefs(), "blocked_license_keys")
                        for (i in 0 until blockedArr.length()) {
                            val bk = blockedArr.optString(i, "").trim().uppercase(Locale.ROOT)
                            if (bk.isNotEmpty()) set.add(bk)
                        }
                        saveStringSetToJson(globalPrefs(), "blocked_license_keys", set)
                    }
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
            onDone(true, "Yerel ad güncellendi. Tüm telefonlarda otomatik değişmesi için GitHub'daki remote_config.json dosyasını veya Apps Script bağlantısını güncelleyin.")
            return
        }
        Thread {
            try {
                val conn = URL(urlStr).openConnection() as HttpURLConnection
                conn.requestMethod = "POST"
                conn.doOutput = true
                conn.connectTimeout = 8000
                conn.readTimeout = 8000
                conn.setRequestProperty("Content-Type", "application/json; charset=UTF-8")
                val payload = JSONObject().apply {
                    put("appName", newName)
                    put("adminEmail", ADMIN_EMAIL)
                    put("sig", hmacHex("$ADMIN_EMAIL|$newName", "APPNAME"))
                }
                OutputStreamWriter(conn.outputStream).use { it.write(payload.toString()) }
                val ok = conn.responseCode in 200..302
                onDone(ok, if (ok) "Uygulama adı buluta yayınlandı! Tüm cihazlarda güncellenecek." else "Bulut güncellemesi başarısız (Kod: ${conn.responseCode})")
            } catch (_: Exception) {
                onDone(false, "Bulut bağlantısı kurulamadı; sadece bu cihazda güncellendi.")
            }
        }.start()
    }

    // =========================================================
    // LİSANS & DENEME KONTROLÜ (ANLIK İPTAL/SİLME + GERİ SAYIM)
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
            // 1. Silinen veya iptal edilen anahtarı anında geçersiz kıl ve kullanıcıyı düşür
            if (isKeyBlocked(savedKey)) {
                clearUserActiveLicense(clean)
            } else {
                val expectedSig = hmacHex("$clean|$savedKey|$savedExp|$devId", "ACT")
                val validPlan = verifyKeyForEmail(savedKey, clean)
                if (savedSig == expectedSig && validPlan != null) {
                    val now = System.currentTimeMillis()
                    if (savedExp == 0L) {
                        return AccessStatus(true, false, true, 0L, "Sınırsız Lisans", devId, 0L, true)
                    } else if (now < savedExp) {
                        val rem = savedExp - now
                        val label = when (validPlan) {
                            "YR01" -> "Senelik Lisans"
                            else -> "Aylık Lisans"
                        }
                        return AccessStatus(true, false, true, 0L, label, devId, rem, false)
                    } else {
                        // Süresi dolmuş lisansı temizle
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
        val list = getAdminGeneratedLicenses().toMutableList()
        list.add(0, item)
        saveAdminGeneratedLicenses(list)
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

        // 1. İptal edilmiş veya silinmiş anahtar kesinlikle kabul edilmez
        if (isKeyBlocked(key)) {
            return Pair(false, "Bu lisans anahtarı yönetici tarafından iptal edilmiş veya silinmiştir.")
        }

        // 2. Daha önce kullanılmış anahtarın tekrar kullanılmasını engelle
        if (isKeyAlreadyConsumed(key, cleanMail)) {
            return Pair(false, "Bu lisans anahtarı daha önce kullanılmış! Aynı anahtar tekrar aktif edilemez.")
        }

        // 3. Kriptografik Gmail + Plan doğrulaması
        val planCode = verifyKeyForEmail(key, cleanMail)
            ?: return Pair(false, "Geçersiz anahtar veya bu Gmail ($cleanMail) ile uyuşmuyor.")

        val adminList = getAdminGeneratedLicenses().toMutableList()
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
        }

        val label = when (planCode) {
            "UNL1" -> "Sınırsız"
            "YR01" -> "Senelik (365 Gün)"
            else -> "Aylık (30 Gün)"
        }
        return Pair(true, "$label lisans başarıyla etkinleştirildi!")
    }

    fun getAdminGeneratedLicenses(): List<GeneratedLicense> {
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
        val list = getAdminGeneratedLicenses().toMutableList()
        val target = list.firstOrNull { it.key.equals(key, ignoreCase = true) }
        if (target != null) {
            target.status = "REVOKED"
            saveAdminGeneratedLicenses(list)
            clearUserActiveLicense(target.targetEmail, target.key)
        }
        addBlockedKey(key)
        return true
    }

    /** Soft-delete: Kayıt listede 'DELETED' olarak kalır, kullanıcı anında düşürülür ve anahtar tekrar kullanılamaz */
    fun deleteLicense(key: String): Boolean {
        if (!requireAdmin()) return false
        val list = getAdminGeneratedLicenses().toMutableList()
        val target = list.firstOrNull { it.key.equals(key, ignoreCase = true) }
        if (target != null) {
            target.status = "DELETED"
            target.deletedAt = System.currentTimeMillis()
            saveAdminGeneratedLicenses(list)
            clearUserActiveLicense(target.targetEmail, target.key)
        }
        addBlockedKey(key)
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
