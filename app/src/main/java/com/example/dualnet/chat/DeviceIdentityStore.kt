package com.example.dualnet.chat

import android.content.Context
import android.util.Base64
import java.nio.charset.StandardCharsets
import java.security.KeyPairGenerator
import java.security.KeyStore
import java.security.MessageDigest
import java.security.Signature
import java.security.spec.ECGenParameterSpec

/** Device identity backed by Android Keystore. The private key never leaves the keystore. */
class DeviceIdentityStore(context: Context) {
    private val appContext = context.applicationContext
    private val alias = "dualnet.device.identity.v1"

    data class PublicIdentity(val keyBase64: String, val fingerprint: String)

    fun publicIdentity(): PublicIdentity {
        val certificate = ensureKeyPair().certificate
        val encoded = certificate.publicKey.encoded
        return PublicIdentity(
            keyBase64 = Base64.encodeToString(encoded, Base64.NO_WRAP),
            fingerprint = fingerprint(encoded)
        )
    }

    fun sign(payload: ByteArray): ByteArray {
        val signature = Signature.getInstance("SHA256withECDSA")
        signature.initSign(ensureKeyPair().privateKey)
        signature.update(payload)
        return signature.sign()
    }

    fun signText(payload: String): String = Base64.encodeToString(
        sign(payload.toByteArray(StandardCharsets.UTF_8)), Base64.NO_WRAP
    )

    private fun ensureKeyPair(): KeyStore.PrivateKeyEntry {
        val keyStore = KeyStore.getInstance("AndroidKeyStore").apply { load(null) }
        if (!keyStore.containsAlias(alias)) {
            val generator = KeyPairGenerator.getInstance("EC", "AndroidKeyStore")
            val spec = android.security.keystore.KeyGenParameterSpec.Builder(
                alias,
                android.security.keystore.KeyProperties.PURPOSE_SIGN or
                    android.security.keystore.KeyProperties.PURPOSE_VERIFY
            ).setAlgorithmParameterSpec(ECGenParameterSpec("secp256r1"))
                .setDigests(android.security.keystore.KeyProperties.DIGEST_SHA256)
                .build()
            generator.initialize(spec)
            generator.generateKeyPair()
        }
        return keyStore.getEntry(alias, null) as? KeyStore.PrivateKeyEntry
            ?: error("Device identity key is unavailable")
    }

    private fun fingerprint(publicKey: ByteArray): String = MessageDigest.getInstance("SHA-256")
        .digest(publicKey)
        .joinToString(":") { "%02X".format(it) }
}
