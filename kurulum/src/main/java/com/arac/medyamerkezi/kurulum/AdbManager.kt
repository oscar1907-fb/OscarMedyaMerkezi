package com.arac.medyamerkezi.kurulum

import android.content.Context
import android.os.Build
import android.sun.misc.BASE64Encoder
import android.sun.security.x509.AlgorithmId
import android.sun.security.x509.CertificateAlgorithmId
import android.sun.security.x509.CertificateExtensions
import android.sun.security.x509.CertificateIssuerName
import android.sun.security.x509.CertificateSerialNumber
import android.sun.security.x509.CertificateSubjectName
import android.sun.security.x509.CertificateValidity
import android.sun.security.x509.CertificateVersion
import android.sun.security.x509.CertificateX509Key
import android.sun.security.x509.KeyIdentifier
import android.sun.security.x509.PrivateKeyUsageExtension
import android.sun.security.x509.SubjectKeyIdentifierExtension
import android.sun.security.x509.X500Name
import android.sun.security.x509.X509CertImpl
import android.sun.security.x509.X509CertInfo
import io.github.muntashirakon.adb.AbsAdbConnectionManager
import java.io.BufferedReader
import java.io.File
import java.io.FileInputStream
import java.io.FileOutputStream
import java.io.InputStreamReader
import java.security.KeyFactory
import java.security.KeyPairGenerator
import java.security.PrivateKey
import java.security.SecureRandom
import java.security.cert.Certificate
import java.security.cert.CertificateFactory
import java.security.spec.PKCS8EncodedKeySpec
import java.util.Date
import java.util.Random

class AdbManager private constructor(private val appContext: Context) : AbsAdbConnectionManager() {

    companion object {
        @Volatile
        private var instance: AdbManager? = null

        fun getInstance(context: Context): AdbManager {
            return instance ?: synchronized(this) {
                instance ?: AdbManager(context.applicationContext).also { instance = it }
            }
        }
    }

    private var privateKey: PrivateKey? = null
    private var certificate: Certificate? = null

    init {
        setApi(Build.VERSION.SDK_INT)
        loadOrCreateKeys()
    }

    override fun getPrivateKey(): PrivateKey {
        if (privateKey == null) loadOrCreateKeys()
        return privateKey!!
    }

    override fun getCertificate(): Certificate {
        if (certificate == null) loadOrCreateKeys()
        return certificate!!
    }

    override fun getDeviceName(): String = "AracMedyaKurulum"

    private fun loadOrCreateKeys() {
        val keyFile = File(appContext.filesDir, "adb_private.key")
        val certFile = File(appContext.filesDir, "adb_cert.pem")

        if (keyFile.exists() && certFile.exists()) {
            try {
                val keyBytes = keyFile.readBytes()
                val kf = KeyFactory.getInstance("RSA")
                privateKey = kf.generatePrivate(PKCS8EncodedKeySpec(keyBytes))
                FileInputStream(certFile).use { fis ->
                    certificate = CertificateFactory.getInstance("X.509").generateCertificate(fis)
                }
                return
            } catch (_: Throwable) {
                keyFile.delete()
                certFile.delete()
            }
        }

        val kpg = KeyPairGenerator.getInstance("RSA")
        kpg.initialize(2048, SecureRandom.getInstance("SHA1PRNG"))
        val pair = kpg.generateKeyPair()
        val pub = pair.public
        val priv = pair.private

        val subject = "CN=AracMedyaKurulum"
        val algorithmName = "SHA512withRSA"
        val expiryDate = System.currentTimeMillis() + 86400000L * 3650L
        val extensions = CertificateExtensions().apply {
            set("SubjectKeyIdentifier", SubjectKeyIdentifierExtension(KeyIdentifier(pub).identifier))
        }
        val x500Name = X500Name(subject)
        val notBefore = Date()
        val notAfter = Date(expiryDate)
        extensions.set("PrivateKeyUsage", PrivateKeyUsageExtension(notBefore, notAfter))

        val certInfo = X509CertInfo().apply {
            set(X509CertInfo.VERSION, CertificateVersion(CertificateVersion.V3))
            set(X509CertInfo.SERIAL_NUMBER, CertificateSerialNumber(Random().nextInt() and Int.MAX_VALUE))
            set(X509CertInfo.ALGORITHM_ID, CertificateAlgorithmId(AlgorithmId.get(algorithmName)))
            set(X509CertInfo.SUBJECT, CertificateSubjectName(x500Name))
            set(X509CertInfo.KEY, CertificateX509Key(pub))
            set(X509CertInfo.VALIDITY, CertificateValidity(notBefore, notAfter))
            set(X509CertInfo.ISSUER, CertificateIssuerName(x500Name))
            set(X509CertInfo.EXTENSIONS, extensions)
        }

        val x509Cert = X509CertImpl(certInfo)
        x509Cert.sign(priv, algorithmName)

        privateKey = priv
        certificate = x509Cert

        FileOutputStream(keyFile).use { it.write(priv.encoded) }
        FileOutputStream(certFile).use { out ->
            val b64 = BASE64Encoder().encode(x509Cert.encoded)
            out.write("-----BEGIN CERTIFICATE-----\n".toByteArray())
            out.write(b64.toByteArray())
            out.write("\n-----END CERTIFICATE-----\n".toByteArray())
        }
    }

    /**
     * APK dosyasını doğrudan stdin üzerinden Play Store (com.android.vending) kimliğiyle kurar.
     */
    fun installApkAsPlayStore(apkFile: File): Pair<Boolean, String> {
        return try {
            if (!isConnected) {
                return false to "Yerel ADB bağlantısı aktif değil."
            }
            val size = apkFile.length()
            val cmd = "exec:cmd package install -r -i com.android.vending -S $size"
            val stream = openStream(cmd)
            stream.use { s ->
                val out = s.openOutputStream()
                FileInputStream(apkFile).use { fis ->
                    val buf = ByteArray(64 * 1024)
                    var read: Int
                    while (fis.read(buf).also { read = it } != -1) {
                        out.write(buf, 0, read)
                    }
                    out.flush()
                }
                val reader = BufferedReader(InputStreamReader(s.openInputStream()))
                val output = StringBuilder()
                var line: String?
                while (reader.readLine().also { line = it } != null) {
                    output.appendLine(line)
                }
                val text = output.toString().trim()
                val ok = text.contains("Success", ignoreCase = true)
                ok to (if (text.isNotEmpty()) text else if (ok) "Success" else "Bilinmeyen kurulum yanıtı")
            }
        } catch (t: Throwable) {
            false to (t.message ?: t.javaClass.simpleName)
        }
    }
}
