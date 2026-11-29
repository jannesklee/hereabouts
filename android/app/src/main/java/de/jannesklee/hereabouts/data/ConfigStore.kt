package de.jannesklee.hereabouts.data

import android.content.Context
import android.security.keystore.KeyGenParameterSpec
import android.security.keystore.KeyProperties
import android.util.Log
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import java.security.KeyStore
import java.util.Base64
import javax.crypto.Cipher
import javax.crypto.KeyGenerator
import javax.crypto.SecretKey
import javax.crypto.spec.GCMParameterSpec

/**
 * Keeps the app's settings, including the app password, encrypted on the
 * phone. The key lives in Android's Keystore and can't be read out of it, so
 * a copy of the app's files is useless without this phone.
 *
 * The screens and the background sharing service share one instance (see
 * HereaboutsApp) and follow [config], so a change made by one shows up in the
 * other right away.
 */
class ConfigStore(context: Context) {
    private val prefs = context.getSharedPreferences("hereabouts", Context.MODE_PRIVATE)
    private val state = MutableStateFlow(load())

    val config: StateFlow<AppConfig?> = state.asStateFlow()

    @Synchronized
    fun save(config: AppConfig?) {
        if (config == null) {
            prefs.edit().remove(KEY_CONFIG).apply()
        } else {
            prefs.edit().putString(KEY_CONFIG, encrypt(config.toJson())).apply()
        }
        state.value = config
    }

    /** Changes the current settings; reads and writes in one step, so concurrent changes aren't lost. */
    @Synchronized
    fun update(change: (AppConfig) -> AppConfig): AppConfig? {
        val current = state.value ?: return null
        val updated = change(current)
        save(updated)
        return updated
    }

    private fun load(): AppConfig? {
        val stored = prefs.getString(KEY_CONFIG, null) ?: return null
        return try {
            AppConfig.fromJson(decrypt(stored))
        } catch (e: Exception) {
            // E.g. the key is gone after the app's data was restored to another
            // phone. Nothing to recover: the user logs in again.
            Log.w(TAG, "Stored settings can't be read, starting over", e)
            null
        }
    }

    private fun key(): SecretKey {
        val keyStore = KeyStore.getInstance(KEYSTORE).apply { load(null) }
        (keyStore.getKey(KEY_ALIAS, null) as? SecretKey)?.let { return it }
        val generator = KeyGenerator.getInstance(KeyProperties.KEY_ALGORITHM_AES, KEYSTORE)
        generator.init(
            KeyGenParameterSpec.Builder(KEY_ALIAS, KeyProperties.PURPOSE_ENCRYPT or KeyProperties.PURPOSE_DECRYPT)
                .setBlockModes(KeyProperties.BLOCK_MODE_GCM)
                .setEncryptionPaddings(KeyProperties.ENCRYPTION_PADDING_NONE)
                .setKeySize(256)
                .build(),
        )
        return generator.generateKey()
    }

    /** Returns the random IV followed by the ciphertext, Base64-encoded. */
    private fun encrypt(plain: String): String {
        val cipher = Cipher.getInstance(TRANSFORMATION)
        cipher.init(Cipher.ENCRYPT_MODE, key())
        val encrypted = cipher.doFinal(plain.toByteArray(Charsets.UTF_8))
        return Base64.getEncoder().encodeToString(cipher.iv + encrypted)
    }

    private fun decrypt(stored: String): String {
        val bytes = Base64.getDecoder().decode(stored)
        val cipher = Cipher.getInstance(TRANSFORMATION)
        cipher.init(Cipher.DECRYPT_MODE, key(), GCMParameterSpec(128, bytes, 0, IV_LENGTH))
        return String(cipher.doFinal(bytes, IV_LENGTH, bytes.size - IV_LENGTH), Charsets.UTF_8)
    }

    private companion object {
        const val TAG = "Hereabouts"
        const val KEY_CONFIG = "config"
        const val KEYSTORE = "AndroidKeyStore"
        const val KEY_ALIAS = "hereabouts-config"
        const val TRANSFORMATION = "AES/GCM/NoPadding"
        const val IV_LENGTH = 12
    }
}
