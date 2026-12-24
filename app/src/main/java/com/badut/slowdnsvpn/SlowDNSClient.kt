package com.badut.slowdnsvpn

import android.content.Context
import java.io.File
import java.io.BufferedReader
import java.io.InputStreamReader

/**
 * Wrapper around the native DNSTT client binary.
 * Expects the binary at jniLibs/arm64-v8a/dnstt-client (extracted to files dir).
 */
class SlowDNSClient(private val context: Context) {

    private var process: Process? = null
    private var running = false

    fun isRunning(): Boolean = running && process?.isAlive == true

    /**
     * Start DNSTT client.
     * Typical command:
     * dnstt-client -udp 1.1.1.1:53 -pubkey <key> <server_name> 127.0.0.1:7000
     *
     * Local listen port is used later by SSH.
     */
    fun start(
        udpDns: String,
        publicKey: String,
        serverName: String,
        localPort: Int = 7000,
        onLog: (String) -> Unit = {}
    ): Boolean {
        return try {
            val binary = prepareBinary()
            if (binary == null) {
                LogManager.error("DNSTT binary not found. Place dnstt-client in jniLibs/arm64-v8a/")
                return false
            }

            // Example args – adjust according to your DNSTT binary flags
            val cmd = listOf(
                binary.absolutePath,
                "-udp", udpDns,
                "-pubkey", publicKey,
                serverName,
                "127.0.0.1:$localPort"
            )

            LogManager.info("Starting DNSTT: ${cmd.joinToString(" ")}")

            val pb = ProcessBuilder(cmd)
            pb.redirectErrorStream(true)
            pb.directory(context.filesDir)

            process = pb.start()
            running = true

            // Read stdout in background
            Thread {
                try {
                    BufferedReader(InputStreamReader(process!!.inputStream)).use { reader ->
                        var line: String?
                        while (reader.readLine().also { line = it } != null) {
                            LogManager.info("DNSTT: $line")
                            onLog(line ?: "")
                        }
                    }
                } catch (e: Exception) {
                    // process ended
                } finally {
                    running = false
                }
            }.start()

            // Give it a moment to start
            Thread.sleep(800)
            if (process?.isAlive != true) {
                LogManager.error("DNSTT process exited immediately")
                running = false
                return false
            }

            LogManager.success("DNSTT process started (local port $localPort)")
            true
        } catch (e: Exception) {
            LogManager.error("Failed to start DNSTT: ${e.message}")
            running = false
            false
        }
    }

    fun stop() {
        try {
            process?.destroy()
            process?.waitFor()
        } catch (_: Exception) {
        }
        process = null
        running = false
        LogManager.info("DNSTT stopped")
    }

    private fun prepareBinary(): File? {
        // Prefer extracted copy in filesDir so we can set executable
        val dest = File(context.filesDir, "dnstt-client")
        if (dest.exists() && dest.canExecute()) {
            return dest
        }

        // Try to copy from native library path if packaged as .so-like or asset
        // Users should place the binary as app/src/main/jniLibs/arm64-v8a/dnstt-client
        // and we extract it at runtime.

        val possiblePaths = listOf(
            File(context.applicationInfo.nativeLibraryDir, "dnstt-client"),
            File(context.applicationInfo.nativeLibraryDir, "libdnstt-client.so")
        )

        for (src in possiblePaths) {
            if (src.exists()) {
                try {
                    src.copyTo(dest, overwrite = true)
                    dest.setExecutable(true, false)
                    return dest
                } catch (e: Exception) {
                    LogManager.warn("Could not copy binary from ${src.absolutePath}")
                }
            }
        }

        // Also check assets as fallback
        try {
            context.assets.open("dnstt-client").use { input ->
                dest.outputStream().use { output ->
                    input.copyTo(output)
                }
            }
            dest.setExecutable(true, false)
            return dest
        } catch (_: Exception) {
        }

        return null
    }
}
