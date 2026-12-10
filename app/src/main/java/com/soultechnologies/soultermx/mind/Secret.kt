package com.soultechnologies.soultermx.mind

import android.content.Context
import android.security.keystore.KeyGenParameterSpec
import android.security.keystore.KeyProperties
import android.util.Base64
import com.soultechnologies.soultermx.Env
import java.security.KeyStore
import javax.crypto.Cipher
import javax.crypto.KeyGenerator
import javax.crypto.SecretKey
import javax.crypto.spec.GCMParameterSpec

/**
 * A secret he typed on the phone, kept on the phone.
 *
 * The value is encrypted with an AES-256-GCM key that lives in the Android keystore: the key bytes
 * are not readable by this app, and the ciphertext sits in the app's private preferences. Nothing
 * here is ever written to the repository, to a log line, or to a message. [get] answers "" when the
 * keystore refuses, which is the only safe answer: a missing key means the feature is off, not that
 * the app should fall back to a weaker place to keep it.
 *
 * The value is never shown back to him either. There is a way in ([put]) and a way to forget it
 * ([clear]), and no way to read it out to the screen.
 */
object Secret {

    private const val KEY_ALIAS = "soultermx.secret.v1"
    private const val PREFS = "soultermx.secret"

    private fun prefs() = Env.app.getSharedPreferences(PREFS, Context.MODE_PRIVATE)

    private fun key(): SecretKey? = runCatching {
        val store = KeyStore.getInstance("AndroidKeyStore").apply { load(null as java.io.InputStream?) }
        (store.getEntry(KEY_ALIAS, null as KeyStore.ProtectionParameter?) as? KeyStore.SecretKeyEntry)?.secretKey ?: run {
            val gen = KeyGenerator.getInstance(KeyProperties.KEY_ALGORITHM_AES, "AndroidKeyStore")
            gen.init(
                KeyGenParameterSpec.Builder(
                    KEY_ALIAS,
                    KeyProperties.PURPOSE_ENCRYPT or KeyProperties.PURPOSE_DECRYPT
                )
                    .setBlockModes(KeyProperties.BLOCK_MODE_GCM)
                    .setEncryptionPaddings(KeyProperties.ENCRYPTION_PADDING_NONE)
                    .setKeySize(256)
                    .build()
            )
            gen.generateKey()
        }
    }.getOrNull()

    /** Store a secret under [name]. An empty value forgets it instead. */
    fun put(name: String, value: String) {
        if (value.isBlank()) return clear(name)
        val k = key() ?: return
        runCatching {
            val cipher = Cipher.getInstance("AES/GCM/NoPadding")
            cipher.init(Cipher.ENCRYPT_MODE, k)
            val body = cipher.doFinal(value.toByteArray(Charsets.UTF_8))
            val packed = Base64.encodeToString(cipher.iv, Base64.NO_WRAP) + ":" +
                Base64.encodeToString(body, Base64.NO_WRAP)
            prefs().edit().putString(name, packed).apply()
        }
    }

    /** The secret, or "" when there is none or the keystore will not open it. */
    fun get(name: String): String {
        val packed = prefs().getString(name, "") ?: ""
        if (packed.isBlank()) return ""
        val k = key() ?: return ""
        return runCatching {
            val parts = packed.split(":")
            if (parts.size != 2) return ""
            val iv = Base64.decode(parts[0], Base64.NO_WRAP)
            val body = Base64.decode(parts[1], Base64.NO_WRAP)
            val cipher = Cipher.getInstance("AES/GCM/NoPadding")
            cipher.init(Cipher.DECRYPT_MODE, k, GCMParameterSpec(128, iv))
            String(cipher.doFinal(body), Charsets.UTF_8)
        }.getOrDefault("")
    }

    fun has(name: String): Boolean = get(name).isNotBlank()

    fun clear(name: String) {
        prefs().edit().remove(name).apply()
    }
}
