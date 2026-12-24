package com.badut.slowdnsvpn

import android.app.Activity
import android.content.Intent
import android.net.Uri
import android.net.VpnService
import android.os.Bundle
import android.view.Menu
import android.view.MenuItem
import android.widget.ScrollView
import android.widget.Toast
import androidx.activity.result.contract.ActivityResultContracts
import androidx.appcompat.app.AlertDialog
import androidx.appcompat.app.AppCompatActivity
import androidx.core.content.ContextCompat
import com.badut.slowdnsvpn.databinding.ActivityMainBinding
import com.google.android.material.dialog.MaterialAlertDialogBuilder
import com.google.android.material.textfield.TextInputEditText

class MainActivity : AppCompatActivity() {

    private lateinit var binding: ActivityMainBinding
    private var currentStatus = ConnectionStatus.DISCONNECTED

    private val vpnPermissionLauncher = registerForActivityResult(
        ActivityResultContracts.StartActivityForResult()
    ) { result ->
        if (result.resultCode == Activity.RESULT_OK) {
            startVpnService()
        } else {
            LogManager.error("VPN permission denied")
            setStatus(ConnectionStatus.ERROR)
            Toast.makeText(this, "VPN permission required", Toast.LENGTH_SHORT).show()
        }
    }

    private val saveConfigLauncher = registerForActivityResult(
        ActivityResultContracts.CreateDocument("application/octet-stream")
    ) { uri: Uri? ->
        if (uri != null) {
            val config = collectConfig()
            val ok = ImportExportManager.exportConfig(this, uri, config)
            if (ok) {
                Toast.makeText(this, "Save Successful", Toast.LENGTH_SHORT).show()
                LogManager.success("Config saved")
            } else {
                Toast.makeText(this, "Save failed", Toast.LENGTH_SHORT).show()
                LogManager.error("Save failed")
            }
        }
    }

    private val importConfigLauncher = registerForActivityResult(
        ActivityResultContracts.OpenDocument()
    ) { uri: Uri? ->
        if (uri != null) {
            val config = ImportExportManager.importConfig(this, uri)
            if (config != null) {
                applyConfig(config)
                Toast.makeText(this, "Import Successful", Toast.LENGTH_SHORT).show()
                LogManager.success("Config imported")
            } else {
                Toast.makeText(this, "Import failed – invalid or corrupted file", Toast.LENGTH_LONG).show()
                LogManager.error("Import failed")
            }
        }
    }

    private val logListener: (String) -> Unit = { line ->
        runOnUiThread {
            binding.tvLog.append("$line\n")
            binding.scrollLog.post {
                binding.scrollLog.fullScroll(ScrollView.FOCUS_DOWN)
            }
        }
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        binding = ActivityMainBinding.inflate(layoutInflater)
        setContentView(binding.root)

        setSupportActionBar(binding.toolbar)

        LogManager.addListener(logListener)

        binding.btnConnect.setOnClickListener { onConnectClicked() }
        binding.btnDisconnect.setOnClickListener { onDisconnectClicked() }

        // Load favorite if exists
        FavoriteManager.loadFavorite(this)?.let { applyConfig(it) }

        setStatus(ConnectionStatus.DISCONNECTED)
        LogManager.info("SLOWDNS VPN ready")
    }

    override fun onDestroy() {
        LogManager.removeListener(logListener)
        super.onDestroy()
    }

    override fun onCreateOptionsMenu(menu: Menu): Boolean {
        menuInflater.inflate(R.menu.main_menu, menu)
        return true
    }

    override fun onOptionsItemSelected(item: MenuItem): Boolean {
        return when (item.itemId) {
            R.id.action_favorite -> {
                val config = collectConfig()
                FavoriteManager.saveFavorite(this, config)
                Toast.makeText(this, "Favorite saved", Toast.LENGTH_SHORT).show()
                true
            }
            R.id.action_reset -> {
                confirmReset()
                true
            }
            R.id.action_save_config -> {
                showSaveDialog()
                true
            }
            R.id.action_import_config -> {
                importConfigLauncher.launch(arrayOf("*/*"))
                true
            }
            R.id.action_reset_config -> {
                confirmReset()
                true
            }
            R.id.action_about -> {
                showAbout()
                true
            }
            else -> super.onOptionsItemSelected(item)
        }
    }

    private fun onConnectClicked() {
        val config = collectConfig()
        if (!config.isValid()) {
            Toast.makeText(this, "Please fill Account, Server Name and Public Key", Toast.LENGTH_LONG).show()
            return
        }

        setStatus(ConnectionStatus.CONNECTING)
        LogManager.info("Starting SlowDNS...")

        val intent = VpnService.prepare(this)
        if (intent != null) {
            vpnPermissionLauncher.launch(intent)
        } else {
            startVpnService()
        }
    }

    private fun startVpnService() {
        val config = collectConfig()
        val intent = Intent(this, VPNService::class.java).apply {
            action = VPNService.ACTION_CONNECT
            putExtra(VPNService.EXTRA_ACCOUNT, config.account)
            putExtra(VPNService.EXTRA_UDP_DNS, config.udpDns)
            putExtra(VPNService.EXTRA_SERVER_NAME, config.serverName)
            putExtra(VPNService.EXTRA_PUBLIC_KEY, config.publicKey)
        }
        ContextCompat.startForegroundService(this, intent)
        setStatus(ConnectionStatus.CONNECTED) // optimistic; real status comes from logs
        binding.btnConnect.isEnabled = false
        binding.btnDisconnect.isEnabled = true
    }

    private fun onDisconnectClicked() {
        setStatus(ConnectionStatus.DISCONNECTING)
        val intent = Intent(this, VPNService::class.java).apply {
            action = VPNService.ACTION_DISCONNECT
        }
        startService(intent)
        setStatus(ConnectionStatus.DISCONNECTED)
        binding.btnConnect.isEnabled = true
        binding.btnDisconnect.isEnabled = false
    }

    private fun collectConfig(): VpnConfig {
        return VpnConfig(
            account = binding.etAccount.text?.toString()?.trim() ?: "",
            udpDns = binding.etUdpDns.text?.toString()?.trim()?.ifEmpty { "1.1.1.1:53" } ?: "1.1.1.1:53",
            serverName = binding.etServerName.text?.toString()?.trim() ?: "",
            publicKey = binding.etPublicKey.text?.toString()?.trim() ?: ""
        )
    }

    private fun applyConfig(config: VpnConfig) {
        binding.etAccount.setText(config.account)
        binding.etUdpDns.setText(config.udpDns.ifEmpty { "1.1.1.1:53" })
        binding.etServerName.setText(config.serverName)
        binding.etPublicKey.setText(config.publicKey)
    }

    private fun showSaveDialog() {
        val input = TextInputEditText(this).apply {
            hint = "Filename (without .dns)"
            setText("config")
        }

        MaterialAlertDialogBuilder(this)
            .setTitle("Save Config")
            .setView(input)
            .setPositiveButton("Save") { _, _ ->
                var name = input.text?.toString()?.trim() ?: "config"
                if (name.endsWith(".dns", ignoreCase = true)) {
                    name = name.dropLast(4)
                }
                if (name.isBlank()) name = "config"
                saveConfigLauncher.launch("$name.dns")
            }
            .setNegativeButton("Cancel", null)
            .show()
    }

    private fun confirmReset() {
        MaterialAlertDialogBuilder(this)
            .setTitle("Reset Config")
            .setMessage("Clear all fields and disconnect?\nSaved .dns files will not be deleted.")
            .setPositiveButton("YES") { _, _ ->
                if (VPNService.isRunning) {
                    onDisconnectClicked()
                }
                binding.etAccount.setText("")
                binding.etUdpDns.setText("1.1.1.1:53")
                binding.etServerName.setText("")
                binding.etPublicKey.setText("")
                binding.tvLog.text = ""
                setStatus(ConnectionStatus.DISCONNECTED)
                LogManager.info("Config reset")
                Toast.makeText(this, "Config reset", Toast.LENGTH_SHORT).show()
            }
            .setNegativeButton("CANCEL", null)
            .show()
    }

    private fun showAbout() {
        MaterialAlertDialogBuilder(this)
            .setTitle("About SLOWDNS VPN")
            .setMessage(
                "SLOWDNS VPN v1.0.0\n\n" +
                "SSH Through DNSTT\n" +
                "AES-256-GCM encrypted .dns configs\n\n" +
                "GitHub: RMBL-VPN/slowdnss"
            )
            .setPositiveButton("OK", null)
            .show()
    }

    private fun setStatus(status: ConnectionStatus) {
        currentStatus = status
        binding.tvStatus.text = status.label
        binding.tvStatus.setTextColor(ContextCompat.getColor(this, status.colorRes))
    }

    enum class ConnectionStatus(val label: String, val colorRes: Int) {
        DISCONNECTED("DISCONNECTED", R.color.status_disconnected),
        CONNECTING("CONNECTING", R.color.status_connecting),
        CONNECTED("CONNECTED", R.color.status_connected),
        DISCONNECTING("DISCONNECTING", R.color.status_connecting),
        ERROR("ERROR", R.color.status_error)
    }
}
