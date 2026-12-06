package com.droidexplorer.feature.files

import android.security.keystore.KeyGenParameterSpec
import android.security.keystore.KeyProperties
import android.util.Base64
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import com.droidexplorer.storage.network.NetworkConnection
import com.droidexplorer.storage.network.NetworkProtocol
import java.security.KeyStore
import javax.crypto.Cipher
import javax.crypto.KeyGenerator
import javax.crypto.SecretKey
import javax.crypto.spec.GCMParameterSpec

/** Keeps saved passwords unreadable outside the app. */
interface SecretCipher {
    fun encrypt(plain: String): String
    /** Null when the text cannot be read back (for example after the key was lost). */
    fun decrypt(token: String): String?
}

/** AES-GCM with a key that never leaves the Android Keystore. If the keystore is unusable the password is simply not saved. */
class AndroidKeystoreCipher(private val alias: String = "droid-explorer-net") : SecretCipher {
    private fun key(): SecretKey {
        val ks = KeyStore.getInstance("AndroidKeyStore").apply { load(null) }
        (ks.getKey(alias, null) as? SecretKey)?.let { return it }
        val gen = KeyGenerator.getInstance(KeyProperties.KEY_ALGORITHM_AES, "AndroidKeyStore")
        gen.init(
            KeyGenParameterSpec.Builder(alias, KeyProperties.PURPOSE_ENCRYPT or KeyProperties.PURPOSE_DECRYPT)
                .setBlockModes(KeyProperties.BLOCK_MODE_GCM)
                .setEncryptionPaddings(KeyProperties.ENCRYPTION_PADDING_NONE)
                .setKeySize(256)
                .build(),
        )
        return gen.generateKey()
    }

    override fun encrypt(plain: String): String = try {
        val c = Cipher.getInstance("AES/GCM/NoPadding").apply { init(Cipher.ENCRYPT_MODE, key()) }
        Base64.encodeToString(c.iv + c.doFinal(plain.toByteArray(Charsets.UTF_8)), Base64.NO_WRAP)
    } catch (_: Exception) {
        ""
    }

    override fun decrypt(token: String): String? = try {
        if (token.isEmpty()) "" else {
            val raw = Base64.decode(token, Base64.NO_WRAP)
            val c = Cipher.getInstance("AES/GCM/NoPadding").apply { init(Cipher.DECRYPT_MODE, key(), GCMParameterSpec(128, raw, 0, 12)) }
            String(c.doFinal(raw, 12, raw.size - 12), Charsets.UTF_8)
        }
    } catch (_: Exception) {
        null
    }
}

/** The saved network locations (the "Add a network location" list), stored in the app settings with encrypted passwords. */
class ConnectionStore(private val settings: ExplorerSettings, private val cipher: SecretCipher = AndroidKeystoreCipher()) {
    var connections by mutableStateOf(load()); private set

    fun all(): List<NetworkConnection> = connections

    fun get(id: String): NetworkConnection? = connections.firstOrNull { it.id == id }

    /** Adds the connection, or replaces the one with the same id. */
    fun save(c: NetworkConnection) {
        val clean = c.copy(label = tidy(c.label), host = tidy(c.host), user = tidy(c.user), startPath = tidy(c.startPath).ifEmpty { "/" }, share = tidy(c.share).trim('/', '\\'))
        connections = if (connections.any { it.id == clean.id }) connections.map { if (it.id == clean.id) clean else it } else connections + clean
        persist()
    }

    fun remove(id: String) {
        connections = connections.filterNot { it.id == id }
        persist()
    }

    fun newId(): String {
        var id: String
        do { id = "n" + java.lang.Long.toHexString(java.util.Random().nextLong() and 0xFFFFFFL) } while (get(id) != null)
        return id
    }

    private fun tidy(s: String) = s.replace('\t', ' ').replace('\n', ' ').trim()

    private fun persist() {
        settings.putList(KEY, connections.map { c ->
            listOf(c.id, c.label, c.protocol.name, c.host, c.port.toString(), c.user, cipher.encrypt(c.password), c.startPath, c.share).joinToString("\t")
        })
    }

    private fun load(): List<NetworkConnection> = settings.list(KEY).mapNotNull { line ->
        val f = line.split('\t')
        if (f.size < 8) return@mapNotNull null
        val protocol = runCatching { NetworkProtocol.valueOf(f[2]) }.getOrNull() ?: return@mapNotNull null
        NetworkConnection(f[0], f[1], protocol, f[3], f[4].toIntOrNull() ?: return@mapNotNull null, f[5], cipher.decrypt(f[6]) ?: "", f[7], f.getOrElse(8) { "" })
    }

    private companion object { const val KEY = "netConns" }
}
