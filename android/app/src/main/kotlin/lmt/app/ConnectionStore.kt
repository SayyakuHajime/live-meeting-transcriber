package lmt.app

import android.content.Context
import android.security.keystore.KeyGenParameterSpec
import android.security.keystore.KeyProperties
import android.util.Base64
import java.security.KeyStore
import javax.crypto.Cipher
import javax.crypto.KeyGenerator
import javax.crypto.SecretKey
import javax.crypto.spec.GCMParameterSpec

/** The computer this phone is paired with. [token] is null only for the debug emulator shortcut (loopback needs none). */
data class Pairing(val host: String, val name: String, val serverId: String, val token: String?, val fingerprint: String? = null) {
    val isDev: Boolean get() = token == null
    val isEncrypted: Boolean get() = !fingerprint.isNullOrEmpty()
}

/** Pairing survives restarts. The token is encrypted with an AndroidKeyStore AES-GCM key; the rest is not secret. */
class ConnectionStore(context: Context) {
    private val prefs = context.getSharedPreferences("lmt_connection", Context.MODE_PRIVATE)

    fun load(): Pairing? {
        val host = prefs.getString("host", null) ?: return null
        val enc = prefs.getString("token", null)
        val token = if (enc == null) null else decrypt(enc) ?: return null     // key lost (restore, new lock screen): pair again
        val fp = prefs.getString("fingerprint", null)?.takeIf { it.isNotBlank() }
        return Pairing(host, prefs.getString("name", "") ?: "", prefs.getString("server_id", "") ?: "", token, fp)
    }

    fun save(p: Pairing) {
        prefs.edit().putString("host", p.host).putString("name", p.name).putString("server_id", p.serverId)
            .apply { if (p.token == null) remove("token") else putString("token", encrypt(p.token)) }
            .apply { if (p.fingerprint.isNullOrBlank()) remove("fingerprint") else putString("fingerprint", p.fingerprint) }
            .apply()
    }

    fun clear() = prefs.edit().clear().apply()

    private fun key(): SecretKey {
        val ks = KeyStore.getInstance("AndroidKeyStore").apply { load(null) }
        (ks.getKey(ALIAS, null) as? SecretKey)?.let { return it }
        return KeyGenerator.getInstance(KeyProperties.KEY_ALGORITHM_AES, "AndroidKeyStore").apply {
            init(KeyGenParameterSpec.Builder(ALIAS, KeyProperties.PURPOSE_ENCRYPT or KeyProperties.PURPOSE_DECRYPT)
                .setBlockModes(KeyProperties.BLOCK_MODE_GCM).setEncryptionPaddings(KeyProperties.ENCRYPTION_PADDING_NONE).setKeySize(256).build())
        }.generateKey()
    }

    private fun encrypt(plain: String): String {
        val c = Cipher.getInstance("AES/GCM/NoPadding").apply { init(Cipher.ENCRYPT_MODE, key()) }
        return Base64.encodeToString(c.iv + c.doFinal(plain.toByteArray()), Base64.NO_WRAP)
    }

    private fun decrypt(stored: String): String? = try {
        val raw = Base64.decode(stored, Base64.NO_WRAP)
        val c = Cipher.getInstance("AES/GCM/NoPadding").apply { init(Cipher.DECRYPT_MODE, key(), GCMParameterSpec(128, raw.copyOfRange(0, 12))) }
        String(c.doFinal(raw, 12, raw.size - 12))
    } catch (_: Exception) { null }

    private companion object { const val ALIAS = "lmt_token_key" }
}
