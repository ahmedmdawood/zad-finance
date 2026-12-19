package com.ahmed.zad

import android.content.Context
import android.security.keystore.KeyGenParameterSpec
import android.security.keystore.KeyProperties
import android.util.Base64
import java.security.KeyStore
import javax.crypto.Cipher
import javax.crypto.KeyGenerator
import javax.crypto.SecretKey
import javax.crypto.spec.GCMParameterSpec

/**
 * Keeps the backup password for the scheduled backups.
 *
 * The password the user types is never stored in the clear and never leaves the
 * device: it is encrypted with a non-exportable AES key that lives in the Android
 * Keystore, so a copy of the preferences file on another machine is useless.
 * Turning scheduled backups off deletes both.
 */
internal object BackupPasswordStore {

    private const val KEY_ALIAS = "zad-backup-password"
    private const val PREF = "backup_password_wrapped"
    private const val SEPARATOR = ":"

    private fun keyStore(): KeyStore = KeyStore.getInstance("AndroidKeyStore").apply { load(null) }

    private fun secretKey(): SecretKey {
        val store = keyStore()
        (store.getEntry(KEY_ALIAS, null) as? KeyStore.SecretKeyEntry)?.let { return it.secretKey }
        val generator = KeyGenerator.getInstance(KeyProperties.KEY_ALGORITHM_AES, "AndroidKeyStore")
        generator.init(
            KeyGenParameterSpec.Builder(
                KEY_ALIAS, KeyProperties.PURPOSE_ENCRYPT or KeyProperties.PURPOSE_DECRYPT,
            )
                .setBlockModes(KeyProperties.BLOCK_MODE_GCM)
                .setEncryptionPaddings(KeyProperties.ENCRYPTION_PADDING_NONE)
                .setKeySize(256)
                .build(),
        )
        return generator.generateKey()
    }

    fun save(context: Context, password: CharArray) {
        val cipher = Cipher.getInstance("AES/GCM/NoPadding")
        cipher.init(Cipher.ENCRYPT_MODE, secretKey())
        val encrypted = cipher.doFinal(String(password).toByteArray(Charsets.UTF_8))
        val packed = Base64.encodeToString(cipher.iv, Base64.NO_WRAP) + SEPARATOR +
            Base64.encodeToString(encrypted, Base64.NO_WRAP)
        ZadPrefs(context).backupPasswordWrapped = packed
    }

    fun read(context: Context): CharArray? {
        val packed = ZadPrefs(context).backupPasswordWrapped ?: return null
        return runCatching {
            val (ivPart, dataPart) = packed.split(SEPARATOR, limit = 2)
            val cipher = Cipher.getInstance("AES/GCM/NoPadding")
            cipher.init(
                Cipher.DECRYPT_MODE, secretKey(),
                GCMParameterSpec(128, Base64.decode(ivPart, Base64.NO_WRAP)),
            )
            String(cipher.doFinal(Base64.decode(dataPart, Base64.NO_WRAP)), Charsets.UTF_8).toCharArray()
        }.getOrNull()
    }

    fun clear(context: Context) {
        ZadPrefs(context).backupPasswordWrapped = null
        runCatching { keyStore().deleteEntry(KEY_ALIAS) }
    }
}
