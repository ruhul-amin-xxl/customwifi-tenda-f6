package com.customwifi.tendaf6

import android.util.Base64
import java.security.MessageDigest
import java.security.SecureRandom
import javax.crypto.Cipher
import javax.crypto.spec.IvParameterSpec
import javax.crypto.spec.SecretKeySpec

/**
 * Native Kotlin implementation of Tenda eCos verified login & POST wire crypto:
 *  - Login hash: hex_md5(base64_utf8(password) + random32hex)
 *  - POST transport (src/aes_cbc.c): __enc=<urlencode(Base64(IV || AES-128-CBC(plaintext)))>
 *    Key = "AbDu2ZdTFut6eQ7f" (XORed with 16-byte random salt during /login/Auth)
 * Created by Ruhul Amin Bokshi
 */
object TendaCrypto {
    private val STATIC_KEY = "AbDu2ZdTFut6eQ7f".toByteArray(Charsets.US_ASCII)
    private val rng = SecureRandom()

    fun hexMd5(input: String): String {
        val digest = MessageDigest.getInstance("MD5").digest(input.toByteArray(Charsets.UTF_8))
        return digest.joinToString("") { "%02x".format(it) }
    }

    fun loginPasswordHash(plainPassword: String, saltHex32: String): String {
        val b64 = Base64.encodeToString(plainPassword.toByteArray(Charsets.UTF_8), Base64.NO_WRAP)
        return hexMd5(b64 + saltHex32)
    }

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

    fun encryptWire(plainForm: String, randomHex32: String? = null): String {
        val iv = ByteArray(16).also { rng.nextBytes(it) }
        val cipher = Cipher.getInstance("AES/CBC/PKCS5Padding")
        cipher.init(
            Cipher.ENCRYPT_MODE,
            SecretKeySpec(deriveKey(randomHex32), "AES"),
            IvParameterSpec(iv)
        )
        val ct = cipher.doFinal(plainForm.toByteArray(Charsets.UTF_8))
        val wire = ByteArray(iv.size + ct.size)
        System.arraycopy(iv, 0, wire, 0, iv.size)
        System.arraycopy(ct, 0, wire, iv.size, ct.size)
        return Base64.encodeToString(wire, Base64.NO_WRAP)
    }
}
