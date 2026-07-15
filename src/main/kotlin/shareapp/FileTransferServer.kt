package shareapp

import kotlinx.coroutines.*
import java.io.*
import java.net.ServerSocket
import java.net.Socket
import java.security.MessageDigest
import java.nio.ByteBuffer
import kotlin.system.measureTimeMillis

object FileTransferProtocol {
    fun createHeader(filename: String, fileSize: Long, checksum: ByteArray): ByteArray {
        val nameBytes = filename.toByteArray(Charsets.UTF_8)
        val header = ByteArray(4 + nameBytes.size + 8 + 32)
        val buf = ByteBuffer.wrap(header)
        buf.putInt(nameBytes.size)
        buf.put(nameBytes)
        buf.putLong(fileSize)
        buf.put(checksum)
        return header
    }
    fun parseHeader(input: InputStream): Triple<String, Long, ByteArray> {
        val lenBytes = input.readNBytes(4)
        val nameLen = ByteBuffer.wrap(lenBytes).int
        val nameBytes = input.readNBytes(nameLen)
        val filename = String(nameBytes, Charsets.UTF_8)
        val sizeBytes = input.readNBytes(8)
        val fileSize = ByteBuffer.wrap(sizeBytes).long
        val checksum = input.readNBytes(32)
        return Triple(filename, fileSize, checksum)
    }
    fun sha256(file: File): ByteArray {
        val digest = MessageDigest.getInstance("SHA-256")
        file.inputStream().use { fis ->
            val buf = ByteArray(8192)
            var read: Int
            while (fis.read(buf).also { read = it } != -1) {
                digest.update(buf, 0, read)
            }
        }
        return digest.digest()
    }
}

// Unzip utility
fun unzipFile(zipFile: File, targetDir: File) {
    java.util.zip.ZipInputStream(FileInputStream(zipFile)).use { zis ->
        var entry = zis.nextEntry
        while (entry != null) {
            val newFile = File(targetDir, entry.name)
            if (entry.isDirectory) {
                newFile.mkdirs()
            } else {
                newFile.parentFile?.mkdirs()
                FileOutputStream(newFile).use { fos ->
                    val buffer = ByteArray(8192)
                    var len: Int
                    while (zis.read(buffer).also { len = it } > 0) {
                        fos.write(buffer, 0, len)
                    }
                }
            }
            zis.closeEntry()
            entry = zis.nextEntry
        }
    }
}

class FileTransferServer(private val port: Int) {
    fun start() = runBlocking {
        val server = ServerSocket(port)
        println("Server listening on port $port")
        while (true) {
            val client = server.accept()
            launch { handleClient(client) }
        }
    }
    private suspend fun handleClient(socket: Socket) = withContext(Dispatchers.IO) {
        try {
            socket.tcpNoDelay = true
            socket.receiveBufferSize = 1 shl 16
            socket.sendBufferSize = 1 shl 16
            val input = socket.getInputStream()
            val output = socket.getOutputStream()
            val (filename, fileSize, checksum) = FileTransferProtocol.parseHeader(input)
            val file = File("received_$filename")
            val fos = FileOutputStream(file)
            var received = 0L
            val buf = ByteArray(65536) // 64KB buffer
            val start = System.currentTimeMillis()
            var lastUpdate = start
            var lastReceived = 0L
            while (received < fileSize) {
                val toRead = minOf(buf.size, (fileSize - received).coerceAtMost(buf.size.toLong()).toInt())
                val read = input.read(buf, 0, toRead)
                if (read == -1) break
                fos.write(buf, 0, read)
                received += read
                val now = System.currentTimeMillis()
                if (now - lastUpdate > 1000) {
                    val speed = ((received - lastReceived) * 1000) / (now - lastUpdate + 1)
                    println("Speed: $speed B/s, Received: $received/$fileSize bytes")
                    lastUpdate = now
                    lastReceived = received
                }
            }
            fos.close()
            val elapsed = System.currentTimeMillis() - start
            val mbps = (received * 8.0 / 1_000_000) / (elapsed / 1000.0)
            println("Received $filename ($received bytes) in $elapsed ms, throughput: %.2f Mbps".format(mbps))
            val actualChecksum = FileTransferProtocol.sha256(file)
            if (!actualChecksum.contentEquals(checksum)) {
                println("Checksum mismatch!")
            }
            // Unzip if file is a zip
            if (file.extension == "zip") {
                println("Unzipping $filename ...")
                unzipFile(file, File("received_${filename.removeSuffix(".zip")}"))
                println("Unzipped to received_${filename.removeSuffix(".zip")}")
            }
        } catch (e: Exception) {
            println("Error: ${e.message}")
        } finally {
            socket.close()
        }
    }
}

fun main() {
    FileTransferServer(5000).start()
}
