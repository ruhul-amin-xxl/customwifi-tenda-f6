package com.customwifi.tendaf6

import java.security.MessageDigest
import java.security.SecureRandom
import java.util.Base64
import javax.crypto.Cipher
import javax.crypto.spec.IvParameterSpec
import javax.crypto.spec.SecretKeySpec

/**
 * Native Kotlin implementation of the Tenda eCos login & POST wire crypto,
 * matching overlay/www/crypto.js exactly:
 *  - Login hash: hex_md5(base64_utf8(password) + random32hex)
 *  - Login POST: __enc=Base64(IV || AES-128-CBC("password=<hash>")),
 *    key = "AbDu2ZdTFut6eQ7f" XORed with the 16-byte getstok salt.
 *  - Normal goform POSTs: __enc=Base64(IV || AES-128-CBC(form)),
 *    key = static "AbDu2ZdTFut6eQ7f" (fresh page has no salt set).
 * Pure JVM (java.util.Base64) so it is unit-testable off-device.
 * Created by Ruhul Amin Bokshi
 */
object TendaCrypto {
    private val STATIC_KEY = "AbDu2ZdTFut6eQ7f".toByteArray(Charsets.US_ASCII)
    private val rng = SecureRandom()

    fun hexMd5(input: String): String {
        val digest = MessageDigest.getInstance("MD5").digest(input.toByteArray(Charsets.UTF_8))
        return digest.joinToString("") { "%02x".format(it) }
    }

    fun base64Utf8(value: String): String =
        Base64.getEncoder().encodeToString(value.toByteArray(Charsets.UTF_8))

    fun loginPasswordHash(plainPassword: String, saltHex32: String): String =
        hexMd5(base64Utf8(plainPassword) + saltHex32)

    fun deriveKey(randomHex32: String?): ByteArray {
        val key = STATIC_KEY.copyOf()
        if (!randomHex32.isNullOrEmpty() && randomHex32.length == 32) {
            for (i in 0 until 16) {
                val rb = randomHex32.substring(i * 2, i * 2 + 2).toInt(16)
                key[i] = (key[i].toInt() xor rb).toByte()
            }
        }
        return key
    }

    /** AES-128-CBC encrypt; returns Base64(IV || ciphertext), the __enc wire value. */
    fun encryptWire(plainForm: String, randomHex32: String? = null): String {
        val iv = ByteArray(16).also { rng.nextBytes(it) }
        return encryptWireWithIv(plainForm, randomHex32, iv)
    }

    fun encryptWireWithIv(plainForm: String, randomHex32: String?, iv: ByteArray): String {
        require(iv.size == 16) { "IV must be 16 bytes" }
        val cipher = Cipher.getInstance("AES/CBC/PKCS5Padding")
        cipher.init(
            Cipher.ENCRYPT_MODE,
            SecretKeySpec(deriveKey(randomHex32), "AES"),
            IvParameterSpec(iv)
        )
        val ct = cipher.doFinal(plainForm.toByteArray(Charsets.UTF_8))
        return Base64.getEncoder().encodeToString(iv + ct)
    }
}
