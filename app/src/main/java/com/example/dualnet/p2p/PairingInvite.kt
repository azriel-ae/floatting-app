package com.example.dualnet.p2p

import android.util.Base64
import com.example.dualnet.chat.DeviceIdentityStore
import org.json.JSONObject
import java.net.InetAddress
import java.security.KeyFactory
import java.security.SecureRandom
import java.security.Signature
import java.security.spec.X509EncodedKeySpec
import java.util.UUID

/** QR/manual payload. It does not bypass NAT or firewalls. */
data class PairingInvite(
    val deviceId: String,
    val host: String,
    val port: Int,
    val token: String,
    val expiresAt: Long,
    val publicKeyBase64: String = "",
    val nonceBase64: String = "",
    val signatureBase64: String = ""
) {
    fun isAuthenticated(): Boolean = publicKeyBase64.isNotBlank() && nonceBase64.isNotBlank() && signatureBase64.isNotBlank()

    fun toQrPayload(): String = JSONObject()
        .put("v", if (isAuthenticated()) 2 else 1)
        .put("device", deviceId).put("host", host).put("port", port)
        .put("token", token).put("expires", expiresAt)
        .apply {
            if (isAuthenticated()) {
                put("key", publicKeyBase64).put("nonce", nonceBase64).put("proof", signatureBase64)
            }
        }.toString()

    fun verifyProof(): Boolean {
        if (!isAuthenticated()) return false
        return runCatching {
            val key = KeyFactory.getInstance("EC").generatePublic(
                X509EncodedKeySpec(Base64.decode(publicKeyBase64, Base64.DEFAULT))
            )
            Signature.getInstance("SHA256withECDSA").run {
                initVerify(key)
                update(canonical().toByteArray(Charsets.UTF_8))
                verify(Base64.decode(signatureBase64, Base64.DEFAULT))
            }
        }.getOrDefault(false)
    }

    private fun canonical(): String = listOf(
        "v=2", "device=$deviceId", "host=$host", "port=$port", "token=$token",
        "expires=$expiresAt", "key=$publicKeyBase64", "nonce=$nonceBase64"
    ).joinToString("|")

    companion object {
        fun create(address: InetAddress, port: Int, lifetimeMs: Long = 300000L): PairingInvite {
            val bytes = ByteArray(24).also { SecureRandom().nextBytes(it) }
            return PairingInvite(UUID.randomUUID().toString(), address.hostAddress ?: error("IP tidak tersedia"), port,
                bytes.joinToString("") { "%02x".format(it) }, System.currentTimeMillis() + lifetimeMs)
        }

        fun createAuthenticated(
            address: InetAddress,
            port: Int,
            identity: DeviceIdentityStore,
            lifetimeMs: Long = 300000L
        ): PairingInvite {
            require(port in 1..65535) { "Port tidak valid" }
            val publicIdentity = identity.publicIdentity()
            val tokenBytes = ByteArray(24).also { SecureRandom().nextBytes(it) }
            val nonceBytes = ByteArray(16).also { SecureRandom().nextBytes(it) }
            val unsigned = PairingInvite(
                publicIdentity.fingerprint, address.hostAddress ?: error("IP tidak tersedia"), port,
                tokenBytes.toHex(), System.currentTimeMillis() + lifetimeMs,
                publicIdentity.keyBase64, Base64.encodeToString(nonceBytes, Base64.NO_WRAP)
            )
            return unsigned.copy(signatureBase64 = identity.signText(unsigned.canonical()))
        }

        fun parse(payload: String): PairingInvite {
            val j = JSONObject(payload)
            val version = j.optInt("v", 0)
            require(version == 1 || version == 2) { "Versi undangan tidak didukung" }
            val invite = PairingInvite(
                j.getString("device"), j.getString("host"), j.getInt("port"),
                j.getString("token"), j.getLong("expires"),
                j.optString("key"), j.optString("nonce"), j.optString("proof")
            )
            require(invite.deviceId.length in 3..128 && invite.host.length in 1..255 &&
                invite.port in 1..65535 && invite.expiresAt > System.currentTimeMillis() &&
                invite.token.length in 32..128
            ) { "Undangan tidak valid atau kedaluwarsa" }
            if (version == 2) require(invite.isAuthenticated() && invite.verifyProof()) {
                "Bukti kepemilikan perangkat tidak valid"
            }
            return invite
        }

        private fun ByteArray.toHex(): String = joinToString("") { "%02x".format(it) }
    }
}
