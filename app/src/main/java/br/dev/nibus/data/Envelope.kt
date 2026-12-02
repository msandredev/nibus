package br.dev.nibus.data

import android.util.Base64
import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream
import java.security.MessageDigest
import java.util.zip.GZIPInputStream
import javax.crypto.Cipher
import javax.crypto.spec.IvParameterSpec
import javax.crypto.spec.SecretKeySpec
import kotlin.random.Random

/**
 * The public Bus2/Mobilibus endpoints wrap JSON in an AES envelope.
 * The key ships in the public web client, so this is not a secret.
 */
object Envelope {
    private const val PASSPHRASE = "AL0EHMARC0"
    private const val SALT_HEADER = "Salted__"
    private val passBytes = PASSPHRASE.toByteArray(Charsets.UTF_8)

    fun encrypt(json: String): String {
        val salt = ByteArray(8).also { Random.nextBytes(it) }
        val (key, iv) = derive(salt)
        val cipher = Cipher.getInstance("AES/CBC/PKCS5Padding")
        cipher.init(Cipher.ENCRYPT_MODE, SecretKeySpec(key, "AES"), IvParameterSpec(iv))
        val encrypted = cipher.doFinal(json.toByteArray(Charsets.UTF_8))
        val out = ByteArrayOutputStream()
        out.write(SALT_HEADER.toByteArray(Charsets.US_ASCII))
        out.write(salt)
        out.write(encrypted)
        return Base64.encodeToString(out.toByteArray(), Base64.NO_WRAP)
    }

    fun decrypt(base64: String, gzip: Boolean): String {
        val raw = Base64.decode(base64, Base64.NO_WRAP)
        require(raw.size > 16) { "Resposta inválida" }
        val salt = raw.copyOfRange(8, 16)
        val (key, iv) = derive(salt)
        val cipher = Cipher.getInstance("AES/CBC/PKCS5Padding")
        cipher.init(Cipher.DECRYPT_MODE, SecretKeySpec(key, "AES"), IvParameterSpec(iv))
        var plain = cipher.doFinal(raw, 16, raw.size - 16)
        if (gzip) {
            plain = GZIPInputStream(ByteArrayInputStream(plain)).use { it.readBytes() }
        }
        return String(plain, Charsets.UTF_8)
    }

    private fun derive(salt: ByteArray): Pair<ByteArray, ByteArray> {
        var block = ByteArray(0)
        val out = ByteArrayOutputStream()
        val md = MessageDigest.getInstance("MD5")
        while (out.size() < 48) {
            md.reset()
            md.update(block)
            md.update(passBytes)
            md.update(salt)
            block = md.digest()
            out.write(block)
        }
        val derived = out.toByteArray()
        return derived.copyOfRange(0, 32) to derived.copyOfRange(32, 48)
    }
}
