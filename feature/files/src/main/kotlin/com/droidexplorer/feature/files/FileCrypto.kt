package com.droidexplorer.feature.files

import java.io.DataInputStream
import java.io.DataOutputStream
import java.io.File
import java.io.IOException
import java.security.SecureRandom
import javax.crypto.Cipher
import javax.crypto.CipherInputStream
import javax.crypto.CipherOutputStream
import javax.crypto.SecretKeyFactory
import javax.crypto.spec.GCMParameterSpec
import javax.crypto.spec.PBEKeySpec
import javax.crypto.spec.SecretKeySpec

class WrongPasswordException : IOException("wrong password or damaged file")

/**
 * Password encryption of a single file: AES-256-GCM with a key from PBKDF2-HMAC-SHA256.
 * The original file is never touched; the result is written to a temporary file and renamed only when complete.
 */
object FileCrypto {
    const val EXTENSION = "dxenc"
    private val MAGIC = byteArrayOf('D'.code.toByte(), 'X'.code.toByte(), 'E'.code.toByte(), '1'.code.toByte())
    const val DEFAULT_ITERATIONS = 210_000

    fun isEncrypted(name: String) = name.endsWith(".$EXTENSION", ignoreCase = true)

    /** A name in [dir] that does not exist yet: "a.txt", then "a (2).txt", and so on. */
    fun uniqueTarget(dir: File, name: String): File {
        var f = File(dir, name)
        if (!f.exists()) return f
        val base = name.substringBeforeLast('.', name).let { if (name.contains('.')) it else name }
        val ext = if (name.contains('.')) "." + name.substringAfterLast('.') else ""
        var i = 2
        while (true) {
            f = File(dir, "$base ($i)$ext")
            if (!f.exists()) return f
            i++
        }
    }

    private fun key(password: CharArray, salt: ByteArray, iterations: Int): SecretKeySpec {
        val spec = PBEKeySpec(password, salt, iterations, 256)
        try {
            return SecretKeySpec(SecretKeyFactory.getInstance("PBKDF2WithHmacSHA256").generateSecret(spec).encoded, "AES")
        } finally {
            spec.clearPassword()
        }
    }

    /** Encrypts [source] next to itself as "name.dxenc" and returns the new file. */
    fun encrypt(source: File, password: String, iterations: Int = DEFAULT_ITERATIONS): File {
        require(source.isFile) { "not a file" }
        require(password.isNotEmpty()) { "empty password" }
        val target = uniqueTarget(source.parentFile!!, source.name + "." + EXTENSION)
        val tmp = File(source.parentFile, "." + target.name + ".part")
        try {
            val rnd = SecureRandom()
            val salt = ByteArray(16).also(rnd::nextBytes)
            val iv = ByteArray(12).also(rnd::nextBytes)
            val cipher = Cipher.getInstance("AES/GCM/NoPadding")
            cipher.init(Cipher.ENCRYPT_MODE, key(password.toCharArray(), salt, iterations), GCMParameterSpec(128, iv))
            tmp.outputStream().buffered().use { raw ->
                val out = DataOutputStream(raw)
                out.write(MAGIC); out.writeInt(iterations); out.write(salt); out.write(iv)
                out.flush()
                CipherOutputStream(raw, cipher).use { c -> source.inputStream().buffered().use { it.copyTo(c) } }
            }
            if (!tmp.renameTo(target)) throw IOException("rename failed")
            return target
        } finally {
            if (tmp.exists()) tmp.delete()
        }
    }

    /** Decrypts [source] ("name.dxenc") next to itself. A wrong password or a damaged file leaves nothing behind. */
    fun decrypt(source: File, password: String): File {
        require(source.isFile) { "not a file" }
        val dir = source.parentFile!!
        val plainName = if (isEncrypted(source.name)) source.name.dropLast(EXTENSION.length + 1).ifEmpty { "decrypted" } else source.name + ".decrypted"
        val target = uniqueTarget(dir, plainName)
        val tmp = File(dir, "." + target.name + ".part")
        try {
            source.inputStream().buffered().use { raw ->
                val inp = DataInputStream(raw)
                val magic = ByteArray(4)
                inp.readFully(magic)
                if (!magic.contentEquals(MAGIC)) throw IOException("not an encrypted file")
                val iterations = inp.readInt()
                if (iterations !in 1..5_000_000) throw IOException("damaged header")
                val salt = ByteArray(16).also(inp::readFully)
                val iv = ByteArray(12).also(inp::readFully)
                val cipher = Cipher.getInstance("AES/GCM/NoPadding")
                cipher.init(Cipher.DECRYPT_MODE, key(password.toCharArray(), salt, iterations), GCMParameterSpec(128, iv))
                try {
                    tmp.outputStream().buffered().use { out -> CipherInputStream(raw, cipher).use { it.copyTo(out) } }
                } catch (e: IOException) {
                    throw WrongPasswordException()
                }
            }
            if (!tmp.renameTo(target)) throw IOException("rename failed")
            return target
        } finally {
            if (tmp.exists()) tmp.delete()
        }
    }
}
