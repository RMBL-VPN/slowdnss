package com.badut.slowdnsvpn

import org.json.JSONObject

data class VpnConfig(
    var account: String = "",
    var udpDns: String = "1.1.1.1:53",
    var serverName: String = "",
    var publicKey: String = ""
) {
    fun toJson(): String {
        return JSONObject().apply {
            put("account", account)
            put("udp_dns", udpDns)
            put("server_name", serverName)
            put("public_key", publicKey)
        }.toString()
    }

    companion object {
        fun fromJson(json: String): VpnConfig {
            val obj = JSONObject(json)
            return VpnConfig(
                account = obj.optString("account", ""),
                udpDns = obj.optString("udp_dns", "1.1.1.1:53"),
                serverName = obj.optString("server_name", ""),
                publicKey = obj.optString("public_key", "")
            )
        }
    }

    fun isValid(): Boolean {
        return account.isNotBlank() &&
                account.contains(":") &&
                udpDns.isNotBlank() &&
                serverName.isNotBlank() &&
                publicKey.isNotBlank()
    }
}
