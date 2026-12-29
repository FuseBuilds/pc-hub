package dev.pchub

import android.security.keystore.KeyGenParameterSpec
import android.security.keystore.KeyProperties
import com.jcraft.jsch.Identity
import java.io.ByteArrayOutputStream
import java.math.BigInteger
import java.nio.ByteBuffer
import java.security.KeyPairGenerator
import java.security.KeyStore
import java.security.PrivateKey
import java.security.Signature
import java.security.interfaces.ECPublicKey
import java.security.spec.ECGenParameterSpec
import java.util.Base64

/**
 * The phone's SSH key. Android's secure hardware makes and holds the private half, which can never be read out.
 * Each PC gets only the public half. Uninstalling the app destroys the key, and every PC then needs setting up again.
 */
object PhoneKey : Identity {
    private const val ALIAS = "pchub-shutdown"
    private const val TYPE = "ecdsa-sha2-nistp256"
    private val store: KeyStore by lazy { KeyStore.getInstance("AndroidKeyStore").apply { load(null) } }

    @Synchronized
    private fun ensure() {
        if (store.containsAlias(ALIAS)) return
        KeyPairGenerator.getInstance(KeyProperties.KEY_ALGORITHM_EC, "AndroidKeyStore").run {
            initialize(
                KeyGenParameterSpec.Builder(ALIAS, KeyProperties.PURPOSE_SIGN)
                    .setAlgorithmParameterSpec(ECGenParameterSpec("secp256r1"))
                    .setDigests(KeyProperties.DIGEST_SHA256)
                    .build(),
            )
            generateKeyPair()
        }
    }

    /** The line that goes in phone.pub, for tools/pc-setup.ps1. */
    fun publicLine(): String = "$TYPE ${Base64.getEncoder().encodeToString(publicKeyBlob)} pchub-phone"

    override fun getPublicKeyBlob(): ByteArray {
        ensure()
        val point = (store.getCertificate(ALIAS).publicKey as ECPublicKey).w
        return parts(TYPE.toByteArray(), "nistp256".toByteArray(), byteArrayOf(4) + fixed(point.affineX) + fixed(point.affineY))
    }

    override fun getSignature(data: ByteArray): ByteArray {
        ensure()
        val der = Signature.getInstance("SHA256withECDSA").run {
            initSign(store.getKey(ALIAS, null) as PrivateKey)
            update(data)
            sign()
        }
        // Android returns 30 len 02 len r 02 len s. SSH wants r and s as two parts of its own.
        val r = der.copyOfRange(4, 4 + der[3])
        val s = der.copyOfRange(6 + der[3], der.size)
        return parts(TYPE.toByteArray(), parts(r, s))
    }

    override fun getSignature(data: ByteArray, alg: String): ByteArray = getSignature(data)
    override fun setPassphrase(passphrase: ByteArray?) = true
    override fun getAlgName() = TYPE
    override fun getName() = ALIAS
    override fun isEncrypted() = false
    override fun clear() = Unit

    private fun fixed(number: BigInteger): ByteArray {
        val bytes = number.toByteArray().takeLast(32).toByteArray()
        return ByteArray(32 - bytes.size) + bytes
    }

    private fun parts(vararg parts: ByteArray): ByteArray = ByteArrayOutputStream().apply {
        parts.forEach {
            write(ByteBuffer.allocate(4).putInt(it.size).array())
            write(it)
        }
    }.toByteArray()
}
