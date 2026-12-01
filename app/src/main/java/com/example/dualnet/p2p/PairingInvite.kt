package com.example.dualnet.p2p

import org.json.JSONObject
import java.net.InetAddress
import java.security.SecureRandom
import java.util.UUID

/** QR/manual exchange payload. QR exchange does not bypass NAT or firewalls. */
data class PairingInvite(val deviceId: String, val host: String, val port: Int, val token: String, val expiresAt: Long) {
    fun toQrPayload() = JSONObject().put("v",1).put("device",deviceId).put("host",host).put("port",port).put("token",token).put("expires",expiresAt).toString()
    companion object {
        fun create(address: InetAddress, port: Int, lifetimeMs: Long = 300000L): PairingInvite {
            val bytes = ByteArray(24).also { SecureRandom().nextBytes(it) }
            return PairingInvite(UUID.randomUUID().toString(), address.hostAddress ?: error("IP tidak tersedia"), port,
                bytes.joinToString("") { "%02x".format(it) }, System.currentTimeMillis()+lifetimeMs)
        }
        fun parse(payload: String): PairingInvite {
            val j=JSONObject(payload); require(j.optInt("v")==1) { "Versi undangan tidak didukung" }
            val x=PairingInvite(j.getString("device"),j.getString("host"),j.getInt("port"),j.getString("token"),j.getLong("expires"))
            require(x.port in 1..65535 && x.expiresAt>System.currentTimeMillis() && x.token.length in 32..128) { "Undangan tidak valid atau kedaluwarsa" }
            return x
        }
    }
}
