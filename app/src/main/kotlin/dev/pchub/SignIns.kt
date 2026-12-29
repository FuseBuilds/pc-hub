package dev.pchub

import android.content.Context
import android.security.keystore.KeyGenParameterSpec
import android.security.keystore.KeyPermanentlyInvalidatedException
import android.security.keystore.KeyProperties
import android.security.keystore.UserNotAuthenticatedException
import androidx.core.content.edit
import java.security.GeneralSecurityException
import java.security.KeyStore
import java.util.Base64
import javax.crypto.Cipher
import javax.crypto.KeyGenerator
import javax.crypto.SecretKey
import javax.crypto.spec.GCMParameterSpec
import org.json.JSONObject

/** The Windows username and password for one PC. */
class SignIn(val username: String, val password: String) {
    /** Windows wants a Microsoft account's email to come with this in front of it. */
    val domain: String get() = if ('\\' in username) username.substringBefore('\\') else if ('@' in username) "MicrosoftAccount" else ""
    val user: String get() = username.substringAfter('\\')

    // Keeps the password out of logs.
    override fun toString() = "SignIn"
}

/**
 * Keeps the Windows passwords, encrypted with a key that never leaves the phone's secure hardware. The hardware refuses to
 * use the key unless you gave a fingerprint or PIN in the last few minutes, and the methods here then throw
 * [UserNotAuthenticatedException].
 */
class SignIns(context: Context) {
    private val file = context.getSharedPreferences("sign-ins", Context.MODE_PRIVATE)
    private val keys: KeyStore = KeyStore.getInstance("AndroidKeyStore").apply { load(null) }

    fun has(id: String) = file.contains(id)

    fun save(id: String, signIn: SignIn) {
        val cipher = try {
            encryptor()
        } catch (_: KeyPermanentlyInvalidatedException) {
            // The phone's screen lock was removed, which destroys the key and with it every saved password.
            forgetAll()
            encryptor()
        }
        cipher.updateAAD(id.toByteArray())
        val plain = JSONObject().put("username", signIn.username).put("password", signIn.password).toString().toByteArray()
        file.edit { putString(id, Base64.getEncoder().encodeToString(cipher.iv + cipher.doFinal(plain))) }
    }

    /** Null if there is none, or if it can no longer be read and has to be typed again. */
    fun load(id: String): SignIn? {
        val saved = Base64.getDecoder().decode(file.getString(id, null) ?: return null)
        return try {
            val cipher = Cipher.getInstance(CIPHER)
            cipher.init(Cipher.DECRYPT_MODE, key(), GCMParameterSpec(TAG_BITS, saved, 0, IV_BYTES))
            cipher.updateAAD(id.toByteArray())
            val json = JSONObject(String(cipher.doFinal(saved, IV_BYTES, saved.size - IV_BYTES)))
            SignIn(json.getString("username"), json.getString("password"))
        } catch (e: UserNotAuthenticatedException) {
            throw e
        } catch (_: KeyPermanentlyInvalidatedException) {
            forgetAll()
            null
        } catch (_: GeneralSecurityException) {
            forget(id)
            null
        }
    }

    fun forget(id: String) = file.edit { remove(id) }

    private fun forgetAll() {
        file.edit { clear() }
        keys.deleteEntry(ALIAS)
    }

    private fun encryptor() = Cipher.getInstance(CIPHER).apply { init(Cipher.ENCRYPT_MODE, key()) }

    private fun key(): SecretKey = keys.getKey(ALIAS, null) as SecretKey? ?: KeyGenerator.getInstance(KeyProperties.KEY_ALGORITHM_AES, "AndroidKeyStore").run {
        init(
            KeyGenParameterSpec.Builder(ALIAS, KeyProperties.PURPOSE_ENCRYPT or KeyProperties.PURPOSE_DECRYPT)
                .setBlockModes(KeyProperties.BLOCK_MODE_GCM)
                .setEncryptionPaddings(KeyProperties.ENCRYPTION_PADDING_NONE)
                .setKeySize(256)
                .setUserAuthenticationRequired(true)
                .setUserAuthenticationParameters(PROOF_SECONDS, KeyProperties.AUTH_BIOMETRIC_STRONG or KeyProperties.AUTH_DEVICE_CREDENTIAL)
                .build(),
        )
        generateKey()
    }

    private companion object {
        const val ALIAS = "pchub-sign-ins"
        const val CIPHER = "AES/GCM/NoPadding"
        const val IV_BYTES = 12
        const val TAG_BITS = 128
        const val PROOF_SECONDS = 5 * 60
    }
}
