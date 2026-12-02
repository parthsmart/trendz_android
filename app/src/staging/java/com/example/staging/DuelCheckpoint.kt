package com.example.staging

import android.content.Context
import android.security.keystore.KeyGenParameterSpec
import android.security.keystore.KeyProperties
import android.util.AtomicFile
import java.io.File
import java.security.KeyStore
import java.util.UUID
import javax.crypto.Cipher
import javax.crypto.KeyGenerator
import javax.crypto.SecretKey
import javax.crypto.spec.GCMParameterSpec
import org.json.JSONObject

/** Device-private checkpoints. A signed-in student can only restore their own round. */
internal class DuelCheckpoint(context: Context) {
    private val directory = context.noBackupFilesDir
    private val session = AtomicFile(File(directory, "duel-session"))
    private fun draft(user: String) = AtomicFile(File(directory, "duel-${UUID.fromString(user)}"))
    private fun write(file: AtomicFile, data: ByteArray) {
        val stream = file.startWrite()
        try {
            stream.write(data)
            file.finishWrite(stream)
        } catch (e: Exception) {
            file.failWrite(stream)
            throw e
        }
    }

    fun save(user: String, state: JSONObject) = write(draft(user), state.toString().toByteArray())
    fun read(user: String): JSONObject? = draft(user).let {
        if (it.baseFile.exists()) JSONObject(it.readFully().decodeToString()) else null
    }
    fun clear(user: String) = draft(user).delete()

    private fun key(): SecretKey {
        val store = KeyStore.getInstance("AndroidKeyStore").apply { load(null) }
        val alias = "trendz-staging-duels"
        (store.getKey(alias, null) as? SecretKey)?.let { return it }
        val generator = KeyGenerator.getInstance("AES", "AndroidKeyStore")
        generator.init(KeyGenParameterSpec.Builder(alias, KeyProperties.PURPOSE_ENCRYPT or KeyProperties.PURPOSE_DECRYPT)
            .setBlockModes(KeyProperties.BLOCK_MODE_GCM)
            .setEncryptionPaddings(KeyProperties.ENCRYPTION_PADDING_NONE).build())
        return generator.generateKey()
    }

    fun saveSession(refresh: String) {
        val cipher = Cipher.getInstance("AES/GCM/NoPadding")
        cipher.init(Cipher.ENCRYPT_MODE, key())
        write(session, cipher.iv + cipher.doFinal(refresh.toByteArray()))
    }
    fun refreshToken(): String? {
        if (!session.baseFile.exists()) return null
        val bytes = session.readFully()
        val cipher = Cipher.getInstance("AES/GCM/NoPadding")
        cipher.init(Cipher.DECRYPT_MODE, key(), GCMParameterSpec(128, bytes.copyOfRange(0, 12)))
        return cipher.doFinal(bytes.copyOfRange(12, bytes.size)).decodeToString()
    }
    fun forgetSession() = session.delete()
}
