package app.filesetu.transfer

import java.io.ByteArrayInputStream
import java.io.File
import java.io.InputStream
import java.io.OutputStream
import java.math.BigInteger
import java.net.InetAddress
import java.net.Socket
import java.security.KeyPairGenerator
import java.security.KeyStore
import java.security.MessageDigest
import java.security.PrivateKey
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
import java.util.concurrent.Executors
import javax.net.ssl.KeyManagerFactory
import javax.net.ssl.SSLContext
import javax.net.ssl.SSLServerSocket
import javax.net.ssl.SSLSocket

/**
 * The phone's own certificate for HTTPS (self-signed, P-256). It is kept from start to start, so
 * the browser's "Advanced > Proceed" is needed only once and [fingerprint] can be compared.
 */
class TlsIdentity(private val key: PrivateKey, val certificate: X509Certificate) {
    /** The first bytes of the SHA-256, the way browsers write it. */
    val fingerprint: String = MessageDigest.getInstance("SHA-256").digest(certificate.encoded)
        .take(6).joinToString(":") { "%02X".format(it) }

    fun context(): SSLContext {
        val ks = KeyStore.getInstance("PKCS12").apply {
            load(null, PASS)
            setKeyEntry(ALIAS, key, PASS, arrayOf(certificate))
        }
        val kmf = KeyManagerFactory.getInstance(KeyManagerFactory.getDefaultAlgorithm()).apply { init(ks, PASS) }
        return SSLContext.getInstance("TLS").apply { init(kmf.keyManagers, null, SecureRandom()) }
    }

    private fun save(file: File) {
        val ks = KeyStore.getInstance("PKCS12").apply {
            load(null, PASS)
            setKeyEntry(ALIAS, key, PASS, arrayOf(certificate))
        }
        file.parentFile?.mkdirs()
        file.outputStream().use { ks.store(it, PASS) }
    }

    companion object {
        private const val ALIAS = "filesetu"

        /** PKCS12 wants one; what protects the file is the app's private folder. */
        private val PASS = "filesetu".toCharArray()

        /** The certificate in [file], or a new one when there is none or it ends within a month. */
        fun loadOrCreate(file: File, addresses: Collection<String>): TlsIdentity {
            runCatching {
                val ks = KeyStore.getInstance("PKCS12").apply { file.inputStream().use { load(it, PASS) } }
                val cert = ks.getCertificate(ALIAS) as X509Certificate
                if (cert.notAfter.toInstant().isAfter(Instant.now().plusSeconds(30 * DAY))) {
                    return TlsIdentity(ks.getKey(ALIAS, PASS) as PrivateKey, cert)
                }
            }
            return create(addresses).also { runCatching { it.save(file) } }
        }

        const val DAY = 86_400L

        fun create(addresses: Collection<String>): TlsIdentity {
            val pair = KeyPairGenerator.getInstance("EC").apply { initialize(ECGenParameterSpec("secp256r1")) }.generateKeyPair()
            val now = Instant.now()
            val algorithm = Der.seq(Der.oid(1, 2, 840, 10045, 4, 3, 2)) // ecdsa-with-SHA256
            val name = Der.seq(
                Der.set(Der.seq(Der.oid(2, 5, 4, 3), Der.utf8("FileSetu Local"))),
                Der.set(Der.seq(Der.oid(2, 5, 4, 10), Der.utf8("FileSetu"))),
            )
            val names = listOf("localhost", "filesetu.local").map { Der.tag(0x82, it.toByteArray()) } +
                (listOf("127.0.0.1") + addresses).distinct().mapNotNull(::ipv4).map { Der.tag(0x87, it) }
            val yes = Der.tag(0x01, byteArrayOf(-1))
            val body = Der.seq(
                Der.tag(0xA0, Der.integer(BigInteger.valueOf(2))), // version 3
                Der.integer(BigInteger(63, SecureRandom()).add(BigInteger.ONE)),
                algorithm,
                name,
                Der.seq(Der.time(now.minusSeconds(DAY)), Der.time(now.plusSeconds(820 * DAY))),
                name,
                pair.public.encoded,
                Der.tag(0xA3, Der.seq(
                    Der.seq(Der.oid(2, 5, 29, 19), yes, Der.octets(Der.seq())), // not a CA
                    Der.seq(Der.oid(2, 5, 29, 15), yes, Der.octets(Der.bits(byteArrayOf(0x80.toByte()), 7))), // signs only
                    Der.seq(Der.oid(2, 5, 29, 37), Der.octets(Der.seq(Der.oid(1, 3, 6, 1, 5, 5, 7, 3, 1)))), // a server
                    Der.seq(Der.oid(2, 5, 29, 17), Der.octets(Der.seq(*names.toTypedArray()))),
                )),
            )
            val sign = Signature.getInstance("SHA256withECDSA").apply { initSign(pair.private); update(body) }.sign()
            val der = Der.seq(body, algorithm, Der.bits(sign, 0))
            val cert = CertificateFactory.getInstance("X.509").generateCertificate(ByteArrayInputStream(der)) as X509Certificate
            cert.verify(pair.public)
            return TlsIdentity(pair.private, cert)
        }

        private fun ipv4(s: String): ByteArray? {
            val p = s.split('.').map { it.toIntOrNull()?.takeIf { n -> n in 0..255 } ?: return null }
            return if (p.size == 4) ByteArray(4) { p[it].toByte() } else null
        }
    }
}

/** The few DER forms a certificate needs. */
private object Der {
    private val utc = DateTimeFormatter.ofPattern("yyMMddHHmmss'Z'", Locale.US).withZone(ZoneOffset.UTC)

    fun tag(tag: Int, content: ByteArray): ByteArray {
        val n = content.size
        val length = if (n < 128) byteArrayOf(n.toByte()) else {
            val b = BigInteger.valueOf(n.toLong()).toByteArray().dropWhile { it == 0.toByte() }.toByteArray()
            byteArrayOf((0x80 or b.size).toByte()) + b
        }
        return byteArrayOf(tag.toByte()) + length + content
    }

    private fun join(parts: Array<out ByteArray>) = parts.fold(ByteArray(0)) { a, b -> a + b }
    fun seq(vararg parts: ByteArray) = tag(0x30, join(parts))
    fun set(vararg parts: ByteArray) = tag(0x31, join(parts))
    fun integer(v: BigInteger) = tag(0x02, v.toByteArray())
    fun octets(b: ByteArray) = tag(0x04, b)
    fun bits(b: ByteArray, unused: Int) = tag(0x03, byteArrayOf(unused.toByte()) + b)
    fun utf8(s: String) = tag(0x0C, s.toByteArray())
    fun time(t: Instant) = tag(0x17, utc.format(t).toByteArray())

    fun oid(vararg arcs: Int): ByteArray {
        val out = ArrayList<Byte>()
        for (arc in listOf(arcs[0] * 40 + arcs[1]) + arcs.drop(2)) {
            val groups = generateSequence(arc) { (it ushr 7).takeIf { v -> v > 0 } }.map { it and 0x7F }.toList().reversed()
            groups.forEachIndexed { i, g -> out += (if (i < groups.lastIndex) g or 0x80 else g).toByte() }
        }
        return tag(0x06, out.toByteArray())
    }
}

/**
 * Takes HTTPS connections on [port] and passes their plain content to the web server, which only
 * listens on the phone itself at [innerPort].
 */
class TlsTunnel(private val port: Int, private val innerPort: Int, private val tls: SSLContext) {
    private val pool = Executors.newCachedThreadPool { Thread(it, "FileSetu-TLS").apply { isDaemon = true } }
    private val open = ConcurrentHashMap.newKeySet<Socket>()

    /** Port of the inner connection -> address of the PC behind it. */
    private val clients = ConcurrentHashMap<Int, String>()

    @Volatile private var server: SSLServerSocket? = null

    fun clientOf(innerClientPort: Int): String? = clients[innerClientPort]

    fun start() {
        val s = tls.serverSocketFactory.createServerSocket(port, 64) as SSLServerSocket
        s.enabledProtocols = s.supportedProtocols.filter { it == "TLSv1.3" || it == "TLSv1.2" }.toTypedArray()
        server = s
        pool.execute {
            while (!s.isClosed) {
                val client = runCatching { s.accept() as SSLSocket }.getOrNull() ?: continue
                runCatching { pool.execute { serve(client) } }.onFailure { client.close() }
            }
        }
    }

    private fun serve(client: SSLSocket) {
        var inner: Socket? = null
        try {
            open += client
            client.tcpNoDelay = true
            client.soTimeout = 15_000 // for the handshake; later a quiet live connection is normal
            client.startHandshake()
            client.soTimeout = 0
            val up = Socket(InetAddress.getByName("127.0.0.1"), innerPort).also { inner = it }
            open += up
            up.tcpNoDelay = true
            clients[up.localPort] = client.inetAddress.hostAddress.orEmpty()
            val back = pool.submit {
                copy(up.getInputStream(), client.outputStream)
                runCatching { client.close() }
            }
            copy(client.inputStream, up.getOutputStream())
            runCatching { up.shutdownOutput() }
            runCatching { back.get() }
        } catch (_: Exception) {
            // The browser left, or refused the certificate until the user says "Proceed".
        } finally {
            for (s in listOfNotNull(client, inner)) {
                open -= s
                runCatching { s.close() }
            }
            inner?.let { clients.remove(it.localPort) }
        }
    }

    private fun copy(from: InputStream, to: OutputStream) {
        val buf = ByteArray(64 * 1024)
        runCatching {
            while (true) {
                val n = from.read(buf)
                if (n < 0) break
                to.write(buf, 0, n)
                to.flush()
            }
        }
    }

    fun stop() {
        runCatching { server?.close() }
        open.forEach { runCatching { it.close() } }
        pool.shutdownNow()
    }
}
