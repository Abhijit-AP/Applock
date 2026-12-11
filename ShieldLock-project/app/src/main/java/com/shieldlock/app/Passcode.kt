package com.shieldlock.app

import android.content.Context
import android.security.keystore.KeyGenParameterSpec
import android.security.keystore.KeyProperties
import android.util.Base64
import java.io.File
import java.security.KeyFactory
import java.security.KeyStore
import java.security.MessageDigest
import java.security.PrivateKey
import java.security.PublicKey
import java.security.SecureRandom
import java.security.spec.MGF1ParameterSpec
import java.security.spec.X509EncodedKeySpec
import javax.crypto.Cipher
import javax.crypto.SecretKeyFactory
import javax.crypto.spec.OAEPParameterSpec
import javax.crypto.spec.PBEKeySpec
import javax.crypto.spec.PSource

/**
 * Passcode storage.
 *
 * - The passcode is never stored; only a salted PBKDF2 hash is.
 * - A backup copy of that hash is encrypted with a biometric-bound RSA key from the Android
 *   Keystore (the public half can encrypt silently, the private half needs a fingerprint/face scan).
 *   It is written to three places, so if the phone loses the main copy (e.g. after a restart) it can be
 *   restored with biometrics.
 */
object Passcode {
    private const val ALIAS = "shield_backup_rsa"
    private const val FILE = "pc_backup.bin"
    private const val TRANSFORM = "RSA/ECB/OAEPWithSHA-256AndMGF1Padding"
    private const val ITERATIONS = 120_000

    private fun p(c: Context) = Store.prefs(c)

    /** True if a passcode exists. If the main copy went missing, silently restores it from a mirror. */
    fun isSet(c: Context): Boolean = p(c).contains("pc_hash") || silentRestore(c)
    fun length(c: Context): Int = p(c).getInt("pc_len", 6)

    private fun b64(b: ByteArray): String = Base64.encodeToString(b, Base64.NO_WRAP)
    private fun unb64(s: String): ByteArray = Base64.decode(s, Base64.NO_WRAP)

    private fun hash(pin: String, salt: ByteArray): ByteArray {
        val spec = PBEKeySpec(pin.toCharArray(), salt, ITERATIONS, 256)
        return SecretKeyFactory.getInstance("PBKDF2WithHmacSHA256").generateSecret(spec).encoded
    }

    private fun save(c: Context, len: Int, salt: ByteArray, h: ByteArray) {
        p(c).edit()
            .putInt("pc_len", len)
            .putString("pc_salt", b64(salt))
            .putString("pc_hash", b64(h))
            .putInt("fails", 0)
            .putLong("lock_until", 0L)
            .commit()
        writeMirror(c, len, salt, h)
    }

    // ------------------------------------------------- mirror (silent restore)

    private const val MIRROR = "pc_mirror.bin"

    private fun mirrorFiles(c: Context): List<File> {
        val list = mutableListOf(File(c.filesDir, MIRROR))
        try {
            list.add(File(c.createDeviceProtectedStorageContext().filesDir, MIRROR))
        } catch (_: Exception) {
        }
        c.getExternalFilesDir(null)?.let { list.add(File(it, MIRROR)) }
        return list
    }

    /** Plain copy of the salted hash (never the passcode itself), in three app-private places. */
    private fun writeMirror(c: Context, len: Int, salt: ByteArray, h: ByteArray) {
        val data = byteArrayOf(len.toByte()) + salt + h
        for (f in mirrorFiles(c)) {
            try {
                f.parentFile?.mkdirs()
                f.writeBytes(data)
            } catch (_: Exception) {
            }
        }
    }

    /** Restores the main copy from any intact mirror, without needing biometrics. */
    private fun silentRestore(c: Context): Boolean {
        for (f in mirrorFiles(c)) {
            try {
                if (!f.exists()) continue
                val d = f.readBytes()
                if (d.size != 49) continue
                val len = d[0].toInt()
                if (len != 4 && len != 6) continue
                save(c, len, d.copyOfRange(1, 17), d.copyOfRange(17, 49))
                return true
            } catch (_: Exception) {
            }
        }
        return false
    }

    /** Sets a new passcode. Returns true if the biometric backup was also written. */
    fun set(c: Context, pin: String): Boolean {
        val salt = ByteArray(16)
        SecureRandom().nextBytes(salt)
        val h = hash(pin, salt)
        save(c, pin.length, salt, h)
        return writeBackup(c, pin.length, salt, h)
    }

    fun lockoutMs(c: Context): Long =
        (p(c).getLong("lock_until", 0L) - System.currentTimeMillis()).coerceAtLeast(0L)

    fun verify(c: Context, pin: String): Boolean {
        if (lockoutMs(c) > 0) return false
        val saltS = p(c).getString("pc_salt", null) ?: return false
        val hashS = p(c).getString("pc_hash", null) ?: return false
        val ok = MessageDigest.isEqual(unb64(hashS), hash(pin, unb64(saltS)))
        val e = p(c).edit()
        if (ok) {
            e.putInt("fails", 0)
        } else {
            val fails = p(c).getInt("fails", 0) + 1
            e.putInt("fails", fails)
            if (fails >= 5) {
                val step = (fails - 5).coerceAtMost(5)
                val wait = (30_000L * (1L shl step)).coerceAtMost(15 * 60_000L)
                e.putLong("lock_until", System.currentTimeMillis() + wait)
            }
        }
        e.apply()
        return ok
    }

    // ---------------------------------------------------------------- backup

    private fun keystore(): KeyStore = KeyStore.getInstance("AndroidKeyStore").apply { load(null) }

    private fun backupFiles(c: Context): List<File> {
        val list = mutableListOf(File(c.filesDir, FILE))
        try {
            list.add(File(c.createDeviceProtectedStorageContext().filesDir, FILE))
        } catch (_: Exception) {
        }
        c.getExternalFilesDir(null)?.let { list.add(File(it, FILE)) }
        return list
    }

    private fun keyExists(): Boolean = try {
        keystore().containsAlias(ALIAS)
    } catch (_: Exception) {
        false
    }

    fun hasBackup(c: Context): Boolean =
        keyExists() && backupFiles(c).any { it.exists() && it.length() > 0 }

    private fun publicKey(): PublicKey {
        val ks = keystore()
        if (!ks.containsAlias(ALIAS)) {
            val gen = java.security.KeyPairGenerator.getInstance(
                KeyProperties.KEY_ALGORITHM_RSA, "AndroidKeyStore"
            )
            val spec = KeyGenParameterSpec.Builder(
                ALIAS, KeyProperties.PURPOSE_ENCRYPT or KeyProperties.PURPOSE_DECRYPT
            )
                .setKeySize(2048)
                .setDigests(KeyProperties.DIGEST_SHA256, KeyProperties.DIGEST_SHA1)
                .setEncryptionPaddings(KeyProperties.ENCRYPTION_PADDING_RSA_OAEP)
                .setUserAuthenticationRequired(true)
                .setUserAuthenticationParameters(0, KeyProperties.AUTH_BIOMETRIC_STRONG)
                .setInvalidatedByBiometricEnrollment(false)
                .build()
            gen.initialize(spec)
            gen.generateKeyPair()
        }
        return keystore().getCertificate(ALIAS).publicKey
    }

    private fun writeBackup(c: Context, len: Int, salt: ByteArray, h: ByteArray): Boolean {
        return try {
            val pub = publicKey()
            val clean = KeyFactory.getInstance(pub.algorithm)
                .generatePublic(X509EncodedKeySpec(pub.encoded))
            val cipher = Cipher.getInstance(TRANSFORM)
            cipher.init(
                Cipher.ENCRYPT_MODE, clean,
                OAEPParameterSpec("SHA-256", "MGF1", MGF1ParameterSpec.SHA1, PSource.PSpecified.DEFAULT)
            )
            val payload = byteArrayOf(len.toByte()) + salt + h
            val blob = cipher.doFinal(payload)
            var wrote = false
            for (f in backupFiles(c)) {
                try {
                    f.parentFile?.mkdirs()
                    f.writeBytes(blob)
                    wrote = true
                } catch (_: Exception) {
                }
            }
            wrote
        } catch (_: Exception) {
            false
        }
    }

    /** Re-writes the backup from the current passcode data. */
    fun refreshBackup(c: Context): Boolean {
        val saltS = p(c).getString("pc_salt", null) ?: return false
        val hashS = p(c).getString("pc_hash", null) ?: return false
        return writeBackup(c, length(c), unb64(saltS), unb64(hashS))
    }

    /** A cipher that must be unlocked by BiometricPrompt before [restore] can use it. */
    fun decryptCipher(): Cipher? {
        return try {
            val key = keystore().getKey(ALIAS, null) as PrivateKey
            val cipher = Cipher.getInstance(TRANSFORM)
            cipher.init(Cipher.DECRYPT_MODE, key)
            cipher
        } catch (_: Exception) {
            null
        }
    }

    fun restore(c: Context, cipher: Cipher): Boolean {
        return try {
            val file = backupFiles(c).firstOrNull { it.exists() && it.length() > 0 } ?: return false
            val d = cipher.doFinal(file.readBytes())
            val len = d[0].toInt()
            val salt = d.copyOfRange(1, 17)
            val h = d.copyOfRange(17, 49)
            save(c, len, salt, h)
            true
        } catch (_: Exception) {
            false
        }
    }
}
