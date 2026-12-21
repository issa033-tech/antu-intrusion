package com.iss.antiintrusion

import android.content.Intent
import android.net.VpnService
import android.os.ParcelFileDescriptor
import java.io.FileInputStream
import java.io.FileOutputStream
import java.net.DatagramPacket
import java.net.DatagramSocket
import java.net.InetAddress
import java.util.concurrent.Executors

/** VPN local : seules les requêtes DNS passent par ici (route 10.0.0.1/32). Aucune donnée ne quitte l'appareil vers nous. */
class DnsVpnService : VpnService() {
    private var tun: ParcelFileDescriptor? = null
    @Volatile private var running = false
    private val pool = Executors.newCachedThreadPool()
    private val writeLock = Any()

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        if (intent?.action == ACTION_STOP) { stop(); return START_NOT_STICKY }
        start()
        return START_STICKY
    }

    private fun start() {
        if (running) return
        Blocklist.load(this)
        val t = Builder().setSession("Anti-Intrusion").addAddress("10.0.0.2", 32)
            .addDnsServer("10.0.0.1").addRoute("10.0.0.1", 32).setBlocking(true).establish() ?: return
        tun = t
        running = true
        State.vpnOn.value = true
        val input = FileInputStream(t.fileDescriptor)
        val output = FileOutputStream(t.fileDescriptor)
        Thread {
            val buf = ByteArray(32767)
            try {
                while (running) {
                    val n = input.read(buf)
                    if (n <= 0) continue
                    val pkt = buf.copyOf(n)
                    pool.execute { handle(pkt, output) }
                }
            } catch (_: Exception) { }
        }.start()
    }

    private fun stop() {
        running = false
        try { tun?.close() } catch (_: Exception) { }
        tun = null
        State.vpnOn.value = false
        stopSelf()
    }

    override fun onDestroy() { stop(); super.onDestroy() }
    override fun onRevoke() { stop() }

    private fun u8(b: Byte) = b.toInt() and 0xFF

    private fun handle(pkt: ByteArray, out: FileOutputStream) {
        try {
            if (pkt.size < 28 || (u8(pkt[0]) shr 4) != 4) return          // IPv4 seulement
            val ihl = (u8(pkt[0]) and 0x0F) * 4
            if (u8(pkt[9]) != 17) return                                   // UDP
            val dport = (u8(pkt[ihl + 2]) shl 8) or u8(pkt[ihl + 3])
            if (dport != 53) return
            val dns = pkt.copyOfRange(ihl + 8, pkt.size)
            val (name, qend) = parseQuestion(dns) ?: return
            val isBlocked = Blocklist.isBlocked(name)
            State.logDomain(name, isBlocked)
            val resp = if (isBlocked) nxdomain(dns, qend) else (forward(dns) ?: return)
            val reply = buildPacket(pkt, ihl, resp)
            synchronized(writeLock) { out.write(reply) }
        } catch (_: Exception) { }
    }

    private fun parseQuestion(d: ByteArray): Pair<String, Int>? {
        if (d.size < 17) return null
        var pos = 12
        val sb = StringBuilder()
        while (pos < d.size) {
            val len = u8(d[pos])
            if (len == 0) break
            if (len and 0xC0 != 0 || pos + 1 + len > d.size) return null
            if (sb.isNotEmpty()) sb.append('.')
            sb.append(String(d, pos + 1, len, Charsets.US_ASCII))
            pos += len + 1
        }
        val qend = pos + 1 + 4
        return if (qend <= d.size) sb.toString() to qend else null
    }

    private fun nxdomain(d: ByteArray, qend: Int): ByteArray {
        val r = d.copyOf(qend)
        r[2] = 0x81.toByte(); r[3] = 0x83.toByte()          // réponse, RD+RA, NXDOMAIN
        for (i in 6..11) r[i] = 0                            // 0 réponse / autorité / additionnel
        return r
    }

    private fun forward(d: ByteArray): ByteArray? = try {
        DatagramSocket().use { s ->
            protect(s)                                       // sort hors du tunnel
            s.soTimeout = 3000
            s.send(DatagramPacket(d, d.size, InetAddress.getByName("1.1.1.1"), 53))
            val buf = ByteArray(4096)
            val p = DatagramPacket(buf, buf.size)
            s.receive(p)
            buf.copyOf(p.length)
        }
    } catch (_: Exception) { null }

    private fun buildPacket(req: ByteArray, ihl: Int, dns: ByteArray): ByteArray {
        val total = 28 + dns.size
        val o = ByteArray(total)
        o[0] = 0x45; o[2] = (total shr 8).toByte(); o[3] = total.toByte(); o[8] = 64; o[9] = 17
        System.arraycopy(req, 16, o, 12, 4)                 // src = ancien dst
        System.arraycopy(req, 12, o, 16, 4)                 // dst = ancien src
        var sum = 0
        for (i in 0 until 20 step 2) sum += (u8(o[i]) shl 8) or u8(o[i + 1])
        while (sum shr 16 != 0) sum = (sum and 0xFFFF) + (sum shr 16)
        val ck = sum.inv() and 0xFFFF
        o[10] = (ck shr 8).toByte(); o[11] = ck.toByte()
        o[20] = req[ihl + 2]; o[21] = req[ihl + 3]          // ports inversés
        o[22] = req[ihl]; o[23] = req[ihl + 1]
        val ul = 8 + dns.size
        o[24] = (ul shr 8).toByte(); o[25] = ul.toByte()    // checksum UDP = 0 (valide en IPv4)
        System.arraycopy(dns, 0, o, 28, dns.size)
        return o
    }

    companion object { const val ACTION_STOP = "com.iss.antiintrusion.STOP_VPN" }
}
