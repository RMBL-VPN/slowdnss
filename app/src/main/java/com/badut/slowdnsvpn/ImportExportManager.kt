package com.badut.slowdnsvpn

import android.content.Context
import android.net.Uri
import java.io.BufferedInputStream
import java.io.BufferedOutputStream

object ImportExportManager {

    fun exportConfig(context: Context, uri: Uri, config: VpnConfig): Boolean {
        return try {
            val encrypted = EncryptionManager.encrypt(config.toJson())
            context.contentResolver.openOutputStream(uri)?.use { os ->
                BufferedOutputStream(os).use { bos ->
                    bos.write(encrypted)
                    bos.flush()
                }
            }
            true
        } catch (e: Exception) {
            e.printStackTrace()
            false
        }
    }

    fun importConfig(context: Context, uri: Uri): VpnConfig? {
        return try {
            val bytes = context.contentResolver.openInputStream(uri)?.use { input ->
                BufferedInputStream(input).readBytes()
            } ?: return null

            val json = EncryptionManager.decrypt(bytes)
            VpnConfig.fromJson(json)
        } catch (e: Exception) {
            e.printStackTrace()
            null
        }
    }
}
