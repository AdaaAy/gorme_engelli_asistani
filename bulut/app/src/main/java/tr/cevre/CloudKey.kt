package tr.cevre

import android.content.Context
import android.security.keystore.KeyGenParameterSpec
import android.security.keystore.KeyProperties
import android.util.Base64
import java.security.KeyStore
import javax.crypto.Cipher
import javax.crypto.KeyGenerator
import javax.crypto.SecretKey
import javax.crypto.spec.GCMParameterSpec

internal class CloudKey(context: Context) {
    private val prefs = context.getSharedPreferences("cloud_access", Context.MODE_PRIVATE)
    private val alias = "cevre.cloud.key.v1"
    private val store get() = KeyStore.getInstance("AndroidKeyStore").apply { load(null) }
    private fun encode(bytes: ByteArray) = Base64.encodeToString(bytes, Base64.NO_WRAP)
    private fun decode(text: String) = Base64.decode(text, Base64.NO_WRAP)

    fun read(): String {
        val cipherText = prefs.getString("ciphertext", null) ?: return ""
        val iv = requireNotNull(prefs.getString("iv", null))
        val cipher = Cipher.getInstance("AES/GCM/NoPadding")
        cipher.init(Cipher.DECRYPT_MODE, store.getKey(alias, null), GCMParameterSpec(128, decode(iv)))
        return cipher.doFinal(decode(cipherText)).toString(Charsets.UTF_8)
    }
    fun save(value: String) {
        if (value.isEmpty()) {
            check(prefs.edit().clear().commit())
            clearRates()
            store.deleteEntry(alias)
            return
        }
        val key = store.getKey(alias, null) as? SecretKey ?: KeyGenerator.getInstance("AES", "AndroidKeyStore").run {
            init(KeyGenParameterSpec.Builder(alias, KeyProperties.PURPOSE_ENCRYPT or KeyProperties.PURPOSE_DECRYPT)
                .setBlockModes(KeyProperties.BLOCK_MODE_GCM)
                .setEncryptionPaddings(KeyProperties.ENCRYPTION_PADDING_NONE).build())
            generateKey()
        }
        val cipher = Cipher.getInstance("AES/GCM/NoPadding")
        cipher.init(Cipher.ENCRYPT_MODE, key)
        val bytes = cipher.doFinal(value.toByteArray(Charsets.UTF_8))
        check(prefs.edit().putString("ciphertext", encode(bytes)).putString("iv", encode(cipher.iv)).commit())
        clearRates()
    }

    private val rates = context.getSharedPreferences(RATE_PREFS, Context.MODE_PRIVATE)
    private fun clearRates() {
        rates.edit().clear().apply()
        modelPacing.values.forEach { it.configure(null) }
    }
}
