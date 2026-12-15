package lmt.app.engine

import android.content.Context
import android.security.keystore.KeyGenParameterSpec
import android.security.keystore.KeyProperties
import android.util.Base64
import lmt.session.CloudProvider
import lmt.session.EngineMode
import lmt.session.StandaloneLang
import java.security.KeyStore
import javax.crypto.Cipher
import javax.crypto.KeyGenerator
import javax.crypto.SecretKey
import javax.crypto.spec.GCMParameterSpec

/** Persists transcription engine selection and encrypts BYOK cloud API keys in AndroidKeyStore (Roadmap D6 / A3d). */
class EnginePrefs(context: Context) {
    private val prefs = context.getSharedPreferences("lmt_engine", Context.MODE_PRIVATE)

    fun loadMode(): EngineMode =
        EngineMode.entries.firstOrNull { it.name == prefs.getString("mode", null) } ?: EngineMode.Laptop

    fun saveMode(mode: EngineMode) = prefs.edit().putString("mode", mode.name).apply()

    fun loadLang(): StandaloneLang =
        StandaloneLang.entries.firstOrNull { it.name == prefs.getString("lang", null) } ?: StandaloneLang.Indonesian

    fun saveLang(lang: StandaloneLang) = prefs.edit().putString("lang", lang.name).apply()

    fun loadProvider(): CloudProvider =
        CloudProvider.entries.firstOrNull { it.name == prefs.getString("provider", null) } ?: CloudProvider.Gemini

    fun saveProvider(p: CloudProvider) = prefs.edit().putString("provider", p.name).apply()

    fun loadApiKey(provider: CloudProvider): String {
        val enc = prefs.getString("key_${provider.name}", null) ?: return ""
        return decrypt(enc).orEmpty()
    }

    fun saveApiKey(provider: CloudProvider, key: String) {
        val trimmed = key.trim()
        prefs.edit().apply {
            if (trimmed.isEmpty()) remove("key_${provider.name}")
            else putString("key_${provider.name}", encrypt(trimmed))
        }.apply()
    }

    private fun key(): SecretKey {
        val ks = KeyStore.getInstance("AndroidKeyStore").apply { load(null) }
        (ks.getKey(ALIAS, null) as? SecretKey)?.let { return it }
        return KeyGenerator.getInstance(KeyProperties.KEY_ALGORITHM_AES, "AndroidKeyStore").apply {
            init(
                KeyGenParameterSpec.Builder(ALIAS, KeyProperties.PURPOSE_ENCRYPT or KeyProperties.PURPOSE_DECRYPT)
                    .setBlockModes(KeyProperties.BLOCK_MODE_GCM)
                    .setEncryptionPaddings(KeyProperties.ENCRYPTION_PADDING_NONE)
                    .setKeySize(256)
                    .build()
            )
        }.generateKey()
    }

    private fun encrypt(plain: String): String {
        val c = Cipher.getInstance("AES/GCM/NoPadding").apply { init(Cipher.ENCRYPT_MODE, key()) }
        return Base64.encodeToString(c.iv + c.doFinal(plain.toByteArray()), Base64.NO_WRAP)
    }

    private fun decrypt(stored: String): String? = try {
        val raw = Base64.decode(stored, Base64.NO_WRAP)
        val c = Cipher.getInstance("AES/GCM/NoPadding").apply {
            init(Cipher.DECRYPT_MODE, key(), GCMParameterSpec(128, raw.copyOfRange(0, 12)))
        }
        String(c.doFinal(raw, 12, raw.size - 12))
    } catch (_: Exception) {
        null
    }

    private companion object {
        const val ALIAS = "lmt_cloud_api_key"
    }
}
