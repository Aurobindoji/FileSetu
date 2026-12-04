package app.filesetu.transfer

import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream
import java.io.InputStream
import java.io.OutputStream
import java.math.BigInteger
import java.net.Inet4Address
import java.net.InetAddress
import java.net.ServerSocket
import java.net.Socket
import java.security.KeyPair
import java.security.KeyPairGenerator
import java.security.KeyStore
import java.security.SecureRandom
import java.security.Signature
import java.security.cert.CertificateFactory
import java.security.cert.X509Certificate
import java.security.spec.ECGenParameterSpec
import java.time.Instant
import java.time.ZoneOffset
import java.time.format.DateTimeFormatter
import java.util.Locale
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.ExecutorService
import java.util.concurrent.Executors
import java.util.concurrent.atomic.AtomicBoolean
import javax.net.ssl.KeyManagerFactory
import javax.net.ssl.SSLContext
import javax.net.ssl.SSLServerSocket
import javax.net.ssl.SSLSocket

/**
 * Zero-dependency RFC 5280 X.509 v3 self-signed ECDSA (P-256 / SHA256withECDSA) certificate
 * builder and TLS-terminating TCP tunnel for local HTTPS file transfers on Android (API 26+).
 */
object LocalTls {
    private val utcFmt: DateTimeFormatter =
        DateTimeFormatter.ofPattern("yyMMddHHmmss'Z'", Locale.US).withZone(ZoneOffset.UTC)

    data class TlsMaterial(
        val keyPair: KeyPair,
        val certificate: X509Certificate,
        val sslContext: SSLContext,
    )

    fun createSelfSignedTls(ipAddresses: Collection<String> = emptyList()): TlsMaterial {
        val kpg = KeyPairGenerator.getInstance("EC")
        kpg.initialize(ECGenParameterSpec("secp256r1"), SecureRandom())
        val keyPair = kpg.generateKeyPair()

        val certDer = buildSelfSignedX509Der(keyPair, ipAddresses)
        val cf = CertificateFactory.getInstance("X.509")
        val cert = cf.generateCertificate(ByteArrayInputStream(certDer)) as X509Certificate
        cert.verify(keyPair.public)

        val pass = "filesetu".toCharArray()
        val ks = KeyStore.getInstance("PKCS12").apply {
            load(null, pass)
            setKeyEntry("filesetu", keyPair.private, pass, arrayOf(cert))
        }
        val kmf = KeyManagerFactory.getInstance(KeyManagerFactory.getDefaultAlgorithm()).apply {
            init(ks, pass)
        }
        val sslCtx = SSLContext.getInstance("TLS").apply {
            init(kmf.keyManagers, null, SecureRandom())
        }
        return TlsMaterial(keyPair, cert, sslCtx)
    }

    private fun buildSelfSignedX509Der(keyPair: KeyPair, ipAddresses: Collection<String>): ByteArray {
        val now = Instant.now()
        val notBefore = now.minusSeconds(24L * 3600L) // -1 day for clock skew safety
        val notAfter = now.plusSeconds(820L * 24L * 3600L) // ~2.2 years (within Chrome/Edge limits)

        val serialBytes = ByteArray(8).also { SecureRandom().nextBytes(it) }
        val serial = BigInteger(1, serialBytes).let { if (it == BigInteger.ZERO) BigInteger.ONE else it }

        // ecdsa-with-SHA256 (1.2.840.10045.4.3.2) — per RFC 5758, parameters MUST be omitted
        val sigAlgSeq = derSeq(derOid(intArrayOf(1, 2, 840, 10045, 4, 3, 2)))

        val dnName = derSeq(
            derSet(derSeq(derOid(intArrayOf(2, 5, 4, 3)), derUtf8("FileSetu Local"))),
            derSet(derSeq(derOid(intArrayOf(2, 5, 4, 10)), derUtf8("FileSetu"))),
        )

        val validity = derSeq(
            derUtcTime(utcFmt.format(notBefore)),
            derUtcTime(utcFmt.format(notAfter)),
        )

        val extensions = derTag(
            0xA3, // [3] EXPLICIT
            derSeq(
                // BasicConstraints (2.5.29.19), critical = true, CA = false
                derSeq(
                    derOid(intArrayOf(2, 5, 29, 19)),
                    derBoolean(true),
                    derOctetString(derSeq()),
                ),
                // KeyUsage (2.5.29.15), critical = true, digitalSignature (bit 0 -> 0x80, 7 unused bits)
                derSeq(
                    derOid(intArrayOf(2, 5, 29, 15)),
                    derBoolean(true),
                    derOctetString(derBitString(byteArrayOf(0x80.toByte()), unusedBits = 7)),
                ),
                // ExtendedKeyUsage (2.5.29.37): serverAuth (1.3.6.1.5.5.7.3.1)
                derSeq(
                    derOid(intArrayOf(2, 5, 29, 37)),
                    derOctetString(derSeq(derOid(intArrayOf(1, 3, 6, 1, 5, 5, 7, 3, 1)))),
                ),
                // SubjectAlternativeName (2.5.29.17): localhost + filesetu.local + 127.0.0.1 + active LAN/Hotspot IPs
                derSeq(
                    derOid(intArrayOf(2, 5, 29, 17)),
                    derOctetString(buildSanExtensionValue(ipAddresses)),
                ),
            ),
        )

        val tbs = derSeq(
            derTag(0xA0, derInteger(BigInteger.valueOf(2))), // Version v3 (2)
            derInteger(serial),
            sigAlgSeq,
            dnName, // issuer
            validity,
            dnName, // subject
            keyPair.public.encoded, // already DER SubjectPublicKeyInfo
            extensions,
        )

        val sig = Signature.getInstance("SHA256withECDSA").apply {
            initSign(keyPair.private)
            update(tbs)
        }.sign()

        return derSeq(
            tbs,
            sigAlgSeq,
            derBitString(sig, unusedBits = 0),
        )
    }

    private fun buildSanExtensionValue(ipAddresses: Collection<String>): ByteArray {
        val entries = mutableListOf<ByteArray>()
        entries += derTag(0x82, "localhost".toByteArray(Charsets.US_ASCII)) // dNSName [2]
        entries += derTag(0x82, "filesetu.local".toByteArray(Charsets.US_ASCII))

        val uniqueIps = LinkedHashSet<String>()
        uniqueIps += "127.0.0.1"
        ipAddresses.forEach { raw ->
            val trimmed = raw.trim()
            if (trimmed.isNotEmpty()) uniqueIps += trimmed
        }
        for (ip in uniqueIps) {
            val octets = parseIpv4Octets(ip) ?: continue
            entries += derTag(0x87, octets) // iPAddress [7]
        }
        return derSeq(*entries.toTypedArray())
    }

    private fun parseIpv4Octets(ip: String): ByteArray? {
        val parts = ip.split('.')
        if (parts.size != 4) return null
        val out = ByteArray(4)
        for (i in 0 until 4) {
            val n = parts[i].toIntOrNull() ?: return null
            if (n !in 0..255) return null
            out[i] = n.toByte()
        }
        return out
    }

    // ---- Minimal DER Encoders ----

    private fun derLength(len: Int): ByteArray {
        if (len < 128) return byteArrayOf(len.toByte())
        val bytes = mutableListOf<Byte>()
        var rem = len
        while (rem > 0) {
            bytes.add(0, (rem and 0xFF).toByte())
            rem = rem ushr 8
        }
        val out = ByteArray(1 + bytes.size)
        out[0] = (0x80 or bytes.size).toByte()
        bytes.forEachIndexed { idx, b -> out[idx + 1] = b }
        return out
    }

    private fun derTag(tag: Int, content: ByteArray): ByteArray {
        val len = derLength(content.size)
        val out = ByteArray(1 + len.size + content.size)
        out[0] = tag.toByte()
        System.arraycopy(len, 0, out, 1, len.size)
        System.arraycopy(content, 0, out, 1 + len.size, content.size)
        return out
    }

    private fun derSeq(vararg items: ByteArray): ByteArray {
        val buf = ByteArrayOutputStream()
        for (i in items) buf.write(i)
        return derTag(0x30, buf.toByteArray())
    }

    private fun derSet(vararg items: ByteArray): ByteArray {
        val buf = ByteArrayOutputStream()
        for (i in items) buf.write(i)
        return derTag(0x31, buf.toByteArray())
    }

    private fun derInteger(v: BigInteger): ByteArray = derTag(0x02, v.toByteArray())

    private fun derBoolean(v: Boolean): ByteArray = derTag(0x01, byteArrayOf(if (v) 0xFF.toByte() else 0x00))

    private fun derOctetString(data: ByteArray): ByteArray = derTag(0x04, data)

    private fun derBitString(data: ByteArray, unusedBits: Int): ByteArray {
        val content = ByteArray(1 + data.size)
        content[0] = unusedBits.toByte()
        System.arraycopy(data, 0, content, 1, data.size)
        return derTag(0x03, content)
    }

    private fun derUtf8(s: String): ByteArray = derTag(0x0C, s.toByteArray(Charsets.UTF_8))

    private fun derUtcTime(s: String): ByteArray = derTag(0x17, s.toByteArray(Charsets.US_ASCII))

    private fun derOid(arcs: IntArray): ByteArray {
        val buf = ByteArrayOutputStream()
        buf.write(arcs[0] * 40 + arcs[1])
        for (i in 2 until arcs.size) {
            var v = arcs[i]
            val stack = ByteArray(5)
            var count = 0
            stack[count++] = (v and 0x7F).toByte()
            v = v ushr 7
            while (v > 0) {
                stack[count++] = ((v and 0x7F) or 0x80).toByte()
                v = v ushr 7
            }
            for (j in count - 1 downTo 0) buf.write(stack[j].toInt())
        }
        return derTag(0x06, buf.toByteArray())
    }
}

/**
 * Lightweight TLS-terminating TCP reverse proxy:
 * accepts HTTPS connections on `0.0.0.0:<publicPort>` and pipes raw HTTP/1.1 + SSE + Range
 * traffic cleanly to Ktor CIO bound strictly on `127.0.0.1:<internalPort>`.
 */
class HttpsTunnelServer(
    private val publicPort: Int,
    private val internalPort: Int,
    private val sslContext: SSLContext,
) {
    private val running = AtomicBoolean(false)
    private var serverSocket: SSLServerSocket? = null
    private var executor: ExecutorService? = null
    private val activeSockets = ConcurrentHashMap.newKeySet<Socket>()

    fun start() {
        if (!running.compareAndSet(false, true)) return
        val factory = sslContext.serverSocketFactory
        val srv = (factory.createServerSocket(publicPort, 64, InetAddress.getByName("0.0.0.0")) as SSLServerSocket).apply {
            reuseAddress = true
            val preferred = supportedProtocols.filter { it == "TLSv1.3" || it == "TLSv1.2" }
            if (preferred.isNotEmpty()) enabledProtocols = preferred.toTypedArray()
        }
        serverSocket = srv
        val pool = Executors.newCachedThreadPool { r ->
            Thread(r, "FileSetu-TLS").apply { isDaemon = true }
        }
        executor = pool

        pool.execute {
            while (running.get() && !srv.isClosed) {
                val client = try {
                    srv.accept() as SSLSocket
                } catch (_: Throwable) {
                    if (!running.get()) break
                    continue
                }
                pool.execute { handleClient(client, pool) }
            }
        }
    }

    private fun handleClient(client: SSLSocket, pool: ExecutorService) {
        activeSockets += client
        var upstream: Socket? = null
        try {
            client.tcpNoDelay = true
            client.soTimeout = 15_000
            client.startHandshake()
            client.soTimeout = 0 // Allow long-lived SSE / large downloads without idle socket timeout

            val up = Socket("127.0.0.1", internalPort).apply {
                tcpNoDelay = true
            }
            upstream = up
            activeSockets += up

            val cIn = client.inputStream
            val cOut = client.outputStream
            val uIn = up.inputStream
            val uOut = up.outputStream

            val reverseJob = pool.submit {
                pump(uIn, cOut, flushEveryChunk = true)
                runCatching { client.close() }
            }
            pump(cIn, uOut, flushEveryChunk = true)
            runCatching { up.shutdownOutput() }
            runCatching { reverseJob.get() }
        } catch (_: Throwable) {
            // Normal client disconnect or browser rejecting untrusted self-signed cert before Proceed
        } finally {
            activeSockets.remove(client)
            runCatching { client.close() }
            upstream?.let {
                activeSockets.remove(it)
                runCatching { it.close() }
            }
        }
    }

    private fun pump(input: InputStream, output: OutputStream, flushEveryChunk: Boolean) {
        val buf = ByteArray(64 * 1024)
        try {
            while (running.get()) {
                val n = input.read(buf)
                if (n < 0) break
                output.write(buf, 0, n)
                if (flushEveryChunk) output.flush()
            }
        } catch (_: Throwable) {
            // Peer closed socket
        }
    }

    fun stop() {
        if (!running.compareAndSet(true, false)) return
        runCatching { serverSocket?.close() }
        serverSocket = null
        activeSockets.forEach { runCatching { it.close() } }
        activeSockets.clear()
        runCatching { executor?.shutdownNow() }
        executor = null
    }
}
