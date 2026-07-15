package com.example.filetransfer

import android.Manifest
import android.app.Activity
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Bundle
import android.provider.OpenableColumns
import android.widget.*
import androidx.appcompat.app.AppCompatActivity
import androidx.core.app.ActivityCompat
import androidx.core.content.ContextCompat
import java.io.*
import java.net.ServerSocket
import java.net.Socket
import java.util.concurrent.Callable
import java.util.concurrent.Executors
import android.os.Environment

class MainActivity : AppCompatActivity() {
    private val PICK_FILE = 1
    private lateinit var selectButton: Button
    private lateinit var sendButton: Button
    private lateinit var startServerButton: Button
    private lateinit var testConnectionButton: Button
    private lateinit var localIpTextView: TextView
    private lateinit var ipEditText: EditText
    private lateinit var portEditText: EditText
    private lateinit var logTextView: TextView
    private lateinit var metricsTextView: TextView
    private lateinit var selectedFileTextView: TextView
    private var selectedFileUri: Uri? = null
    private val executor = Executors.newSingleThreadExecutor()
    private var serverSocket: ServerSocket? = null
    private var isServerRunning = false
    private fun getLocalIp(): String {
        try {
            val en = java.net.NetworkInterface.getNetworkInterfaces()
            while (en.hasMoreElements()) {
                val intf = en.nextElement()
                val addrs = intf.inetAddresses
                while (addrs.hasMoreElements()) {
                    val addr = addrs.nextElement()
                    if (!addr.isLoopbackAddress && addr is java.net.Inet4Address) {
                        return addr.hostAddress ?: ""
                    }
                }
            }
        } catch (ex: Exception) {}
        return "Unavailable"
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContentView(R.layout.activity_main)

        selectButton = findViewById(R.id.selectButton)
        sendButton = findViewById(R.id.sendButton)
        startServerButton = findViewById(R.id.startServerButton)
        testConnectionButton = findViewById(R.id.testConnectionButton)
        localIpTextView = findViewById(R.id.localIpTextView)
        ipEditText = findViewById(R.id.ipEditText)
        // Show local IP address
        localIpTextView.text = "IP: ${getLocalIp()}"
        portEditText = findViewById(R.id.portEditText)
        logTextView = findViewById(R.id.logTextView)
        metricsTextView = findViewById(R.id.metricsTextView)
        selectedFileTextView = findViewById(R.id.selectedFileTextView)

        selectButton.setOnClickListener { selectFile() }
        sendButton.setOnClickListener { sendFile() }
        startServerButton.setOnClickListener { toggleServer() }
        testConnectionButton.setOnClickListener { testConnection() }

        if (ContextCompat.checkSelfPermission(this, Manifest.permission.READ_EXTERNAL_STORAGE) != PackageManager.PERMISSION_GRANTED) {
            ActivityCompat.requestPermissions(this, arrayOf(Manifest.permission.READ_EXTERNAL_STORAGE), 0)
        }
        if (ContextCompat.checkSelfPermission(this, Manifest.permission.WRITE_EXTERNAL_STORAGE) != PackageManager.PERMISSION_GRANTED) {
            ActivityCompat.requestPermissions(this, arrayOf(Manifest.permission.WRITE_EXTERNAL_STORAGE), 0)
        }

        // Handle share intent if present
        handleShareIntent(intent)

        // Start network scan to autofill server IP
        scanForServer()
    }

    // Scan the local subnet for a reachable server on the given port
    private fun scanForServer() {
        val localIp = getLocalIp()
        val port = portEditText?.text?.toString()?.toIntOrNull() ?: 5000
        val subnet = localIp.substringBeforeLast('.')
        val threadPool = Executors.newFixedThreadPool(10) // Use 10 threads for parallel scanning
        val tasks = mutableListOf<Callable<Boolean>>()

        for (i in 1..254) {
            tasks.add(Callable {
                val host = "$subnet.$i"
                if (host == localIp) return@Callable false
                try {
                    val socket = Socket()
                    socket.connect(java.net.InetSocketAddress(host, port), 120)
                    socket.close()
                    runOnUiThread {
                        ipEditText.setText(host)
                        log("Discovered server at $host:$port")
                    }
                    return@Callable true
                } catch (_: Exception) {
                    return@Callable false
                }
            })
        }

        threadPool.invokeAll(tasks)
        threadPool.shutdown()
    }

    // Get the default gateway IP (usually the PC's IP if phone is connected to PC hotspot)
    private fun getGatewayIp(): String {
        try {
            val wifiManager = applicationContext.getSystemService(android.content.Context.WIFI_SERVICE) as? android.net.wifi.WifiManager
            val dhcpInfo = wifiManager?.dhcpInfo
            if (dhcpInfo != null) {
                val gateway = dhcpInfo.gateway
                return String.format("%d.%d.%d.%d",
                    gateway and 0xFF,
                    gateway shr 8 and 0xFF,
                    gateway shr 16 and 0xFF,
                    gateway shr 24 and 0xFF)
            }
        } catch (e: Exception) {}
        return ""
    }

    private fun selectFile() {
        val intent = Intent(Intent.ACTION_GET_CONTENT)
        intent.type = "*/*"
        startActivityForResult(intent, PICK_FILE)
    }

    override fun onActivityResult(requestCode: Int, resultCode: Int, data: Intent?) {
        super.onActivityResult(requestCode, resultCode, data)
        if (requestCode == PICK_FILE && resultCode == Activity.RESULT_OK) {
            selectedFileUri = data?.data
            val name = getFileName(selectedFileUri)
            log("Selected: $name")
            selectedFileTextView.text = if (name.isNotEmpty()) name else "No file selected"
        }
    }

    private fun sendFile() {
        val ip = ipEditText.text.toString()
        val port = portEditText.text.toString().toIntOrNull() ?: 5000
        val uri = selectedFileUri ?: run { log("No file selected"); return }
        executor.execute {
            try {
                val socket = Socket(ip, port)
                val output = socket.getOutputStream()
                val input = contentResolver.openInputStream(uri) ?: throw IOException("Cannot open file")
                val fileName = getFileName(uri).replace(Regex("[^a-zA-Z0-9._-]"), "_")
                val nameBytes = fileName.toByteArray(Charsets.UTF_8)
                val nameLen = nameBytes.size
                val fileSize = contentResolver.openFileDescriptor(uri, "r")?.statSize ?: -1L
                // Write 4 bytes filename length (big-endian)
                output.write(byteArrayOf(
                    (nameLen shr 24).toByte(), (nameLen shr 16).toByte(), (nameLen shr 8).toByte(), nameLen.toByte()
                ))
                // Write filename
                output.write(nameBytes)
                // Write 8 bytes file size (big-endian)
                output.write(byteArrayOf(
                    (fileSize shr 56).toByte(), (fileSize shr 48).toByte(), (fileSize shr 40).toByte(), (fileSize shr 32).toByte(),
                    (fileSize shr 24).toByte(), (fileSize shr 16).toByte(), (fileSize shr 8).toByte(), fileSize.toByte()
                ))
                val buf = ByteArray(65536) // 64KB buffer for faster transfer
                var total = 0L
                var read: Int
                val startTime = System.currentTimeMillis()
                var lastUpdate = startTime
                var lastTotal = 0L
                while (input.read(buf).also { read = it } != -1) {
                    output.write(buf, 0, read)
                    total += read
                    // Only update UI every 1s for speed
                    val now = System.currentTimeMillis()
                    if (now - lastUpdate > 1000) {
                        val speed = ((total - lastTotal) * 1000) / (now - lastUpdate + 1)
                        updateMetrics(speed, total, fileSize)
                        lastUpdate = now
                        lastTotal = total
                    }
                }
                input.close()
                output.close()
                socket.close()
                updateMetrics(0, total, fileSize)
                runOnUiThread { log("Sent $total bytes") }
            } catch (e: Exception) {
                runOnUiThread { log("Send error: ${e.message}") }
            }
        }
    }

    private fun updateMetrics(speed: Long, done: Long, total: Long) {
        runOnUiThread {
            val percent = if (total > 0) (done * 100 / total).toInt() else 0
            val speedStr = if (speed > 1024 * 1024) "${speed / (1024 * 1024)} MB/s" else if (speed > 1024) "${speed / 1024} KB/s" else "$speed B/s"
            metricsTextView.text = "Speed: $speedStr | Progress: $percent% | Bytes: $done/$total"
        }
    }

    private fun toggleServer() {
        if (isServerRunning) {
            isServerRunning = false
            serverSocket?.close()
            log("Server stopped")
            startServerButton.text = "Start Server"
        } else {
            val port = portEditText.text.toString().toIntOrNull() ?: 5000
            executor.execute {
                try {
                    serverSocket = ServerSocket(port)
                    isServerRunning = true
                    runOnUiThread { log("Server started on port $port"); startServerButton.text = "Stop Server" }
                    while (isServerRunning) {
                        val client = serverSocket!!.accept()
                        val input = client.getInputStream()
                        // Read 4 bytes filename length (big-endian)
                        val lenBytes = ByteArray(4)
                        input.read(lenBytes)
                        val nameLen = ((lenBytes[0].toInt() and 0xFF) shl 24) or ((lenBytes[1].toInt() and 0xFF) shl 16) or ((lenBytes[2].toInt() and 0xFF) shl 8) or (lenBytes[3].toInt() and 0xFF)
                        // Read filename
                        val nameBytes = ByteArray(nameLen)
                        input.read(nameBytes)
                        var filename = String(nameBytes, Charsets.UTF_8)
                        filename = filename.replace(Regex("[^a-zA-Z0-9._-]"), "_")
                        // Read 8 bytes file size (big-endian)
                        val sizeBytes = ByteArray(8)
                        input.read(sizeBytes)
                        var fileSize = 0L
                        for (i in 0..7) fileSize = (fileSize shl 8) or (sizeBytes[i].toLong() and 0xFF)
                        // Save received file to public Downloads directory
                        val downloadsDir = Environment.getExternalStoragePublicDirectory(Environment.DIRECTORY_DOWNLOADS)
                        val outputFile = File(downloadsDir, "received_" + filename)
                        val output = FileOutputStream(outputFile)
                        val buf = ByteArray(65536) // 64KB buffer for faster transfer
                        var total = 0L
                        var read = -1
                        val startTime = System.currentTimeMillis()
                        var lastUpdate = startTime
                        var lastTotal = 0L
                        do {
                            val toRead = minOf(buf.size, (fileSize - total).coerceAtMost(buf.size.toLong()).toInt())
                            read = input.read(buf, 0, toRead)
                            if (read != -1) {
                                output.write(buf, 0, read)
                                total += read
                                val now = System.currentTimeMillis()
                                if (now - lastUpdate > 1000) {
                                    val speed = ((total - lastTotal) * 1000) / (now - lastUpdate + 1)
                                    updateMetrics(speed, total, fileSize)
                                    lastUpdate = now
                                    lastTotal = total
                                }
                            }
                        } while (read != -1 && total < fileSize)
                        input.close()
                        output.close()
                        client.close()
                        updateMetrics(0, total, fileSize)
                        runOnUiThread { log("Received $total bytes: ${outputFile.absolutePath}") }
                    }
                } catch (e: Exception) {
                    runOnUiThread { log("Server error: ${e.message}") }
                }
            }
        }
    }

    private fun testConnection() {
        val ip = ipEditText.text.toString()
        val port = portEditText.text.toString().toIntOrNull() ?: 5000
        executor.execute {
            try {
                val socket = Socket(ip, port)
                socket.close()
                runOnUiThread { log("Test connection successful to $ip:$port") }
            } catch (e: Exception) {
                runOnUiThread { log("Test connection failed: ${e.message}") }
            }
        }
    }

    private fun getFileName(uri: Uri?): String {
        uri ?: return ""
        var name = ""
        val cursor = contentResolver.query(uri, null, null, null, null)
        cursor?.use {
            if (it.moveToFirst()) {
                name = it.getString(it.getColumnIndex(OpenableColumns.DISPLAY_NAME)) ?: ""
            }
        }
        return name
    }

    private fun log(msg: String) {
        runOnUiThread { logTextView.append("$msg\n") }
    }

    override fun onNewIntent(intent: Intent?) {
        super.onNewIntent(intent)
        if (intent != null) handleShareIntent(intent)
    }

    private fun handleShareIntent(intent: Intent) {
        when (intent.action) {
            Intent.ACTION_SEND -> {
                val uri = intent.getParcelableExtra<Uri>(Intent.EXTRA_STREAM)
                if (uri != null) {
                    selectedFileUri = uri
                    val name = getFileName(uri)
                    log("Selected (share): $name")
                    selectedFileTextView.text = if (name.isNotEmpty()) name else "No file selected"
                }
            }
            Intent.ACTION_SEND_MULTIPLE -> {
                val uris = intent.getParcelableArrayListExtra<Uri>(Intent.EXTRA_STREAM)
                if (uris != null && uris.isNotEmpty()) {
                    selectedFileUri = uris[0]
                    val name = getFileName(uris[0])
                    log("Selected (share): $name")
                    selectedFileTextView.text = if (name.isNotEmpty()) name else "No file selected"
                }
            }
        }
    }
}
