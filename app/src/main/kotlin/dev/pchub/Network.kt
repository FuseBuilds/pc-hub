package dev.pchub

import com.jcraft.jsch.ChannelExec
import com.jcraft.jsch.HostKey
import com.jcraft.jsch.HostKeyRepository
import com.jcraft.jsch.JSch
import com.jcraft.jsch.UserInfo
import java.io.ByteArrayOutputStream
import java.io.IOException
import java.net.DatagramPacket
import java.net.DatagramSocket
import java.net.InetAddress
import java.net.InetSocketAddress
import java.net.NetworkInterface
import java.net.Socket
import java.security.MessageDigest
import java.util.Base64
import kotlin.time.Duration.Companion.milliseconds
import kotlin.time.Duration.Companion.seconds
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull

/** Everything the app says to a PC over the home network. */
object Network {
    private const val RDP = 3389

    /** A PC counts as on once Remote Desktop answers. */
    suspend fun isReady(address: String): Boolean = withContext(Dispatchers.IO) {
        try {
            Socket().use { it.connect(InetSocketAddress(address, RDP), 1200) }
            true
        } catch (_: IOException) {
            false
        }
    }

    /** Sends one Wake-on-LAN packet to every home network the phone is on. */
    suspend fun wake(mac: String): Unit = withContext(Dispatchers.IO) {
        val target = mac.chunked(2).map { it.toInt(16).toByte() }.toByteArray()
        val packet = ByteArray(6) { -1 } + (1..16).fold(ByteArray(0)) { all, _ -> all + target }
        val everyone = NetworkInterface.getNetworkInterfaces().asSequence()
            .filter { it.isUp && !it.isLoopback }
            .flatMap { it.interfaceAddresses }
            .mapNotNull { it.broadcast }
            .toSet() + InetAddress.getByName("255.255.255.255")
        DatagramSocket().use { socket ->
            socket.broadcast = true
            everyone.forEach { address ->
                try {
                    socket.send(DatagramPacket(packet, packet.size, address, 9))
                } catch (_: IOException) {
                    // One network may refuse while another works. The PC answering is the real test.
                }
            }
        }
    }

    /**
     * Signs in with the phone's key. The PC then runs its one fixed command, whatever is asked for here.
     * Returns what it printed. Throws if the PC can't be reached, isn't the PC that was added, or refuses.
     */
    suspend fun shutDown(address: String, hostKey: String, port: Int = 22, user: String = "pchub"): String =
        withContext(Dispatchers.IO) {
            val ssh = JSch()
            ssh.hostKeyRepository = OnlyThisPc(hostKey)
            ssh.addIdentity(PhoneKey, null)
            val session = ssh.getSession(user, address, port)
            session.setConfig("StrictHostKeyChecking", "yes")
            session.setConfig("PreferredAuthentications", "publickey")
            session.setConfig("server_host_key", "ecdsa-sha2-nistp256")
            session.setConfig("kex", "ecdh-sha2-nistp256")
            try {
                session.connect(6000)
                val channel = session.openChannel("exec") as ChannelExec
                channel.setCommand("shutdown")
                val output = channel.inputStream
                val errors = ByteArrayOutputStream()
                channel.setErrStream(errors)
                channel.connect(6000)
                val text = try {
                    output.readBytes().decodeToString()
                } catch (_: IOException) {
                    "" // The PC may drop the line as it goes down.
                }
                // The exit code arrives just after the text, unless the PC is already going down.
                withTimeoutOrNull(3.seconds) { while (!channel.isClosed) delay(50.milliseconds) }
                if (channel.exitStatus > 0) throw IOException("The PC refused with error ${channel.exitStatus}: ${errors.toString().trim()}")
                text
            } finally {
                session.disconnect()
            }
        }

    /** Trusts one host key: the one in the PC's QR code. */
    private class OnlyThisPc(private val expected: String) : HostKeyRepository {
        override fun check(host: String?, key: ByteArray): Int {
            val seen = Base64.getEncoder().withoutPadding().encodeToString(MessageDigest.getInstance("SHA-256").digest(key))
            return if (seen == expected) HostKeyRepository.OK else HostKeyRepository.CHANGED
        }

        override fun add(hostkey: HostKey?, ui: UserInfo?) = Unit
        override fun remove(host: String?, type: String?) = Unit
        override fun remove(host: String?, type: String?, key: ByteArray?) = Unit
        override fun getKnownHostsRepositoryID() = "PC Hub"
        override fun getHostKey(): Array<HostKey> = emptyArray()
        override fun getHostKey(host: String?, type: String?): Array<HostKey> = emptyArray()
    }
}
