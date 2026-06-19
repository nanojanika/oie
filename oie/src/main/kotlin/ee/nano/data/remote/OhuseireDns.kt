package ee.nano.data.remote

import okhttp3.Dns
import java.net.InetAddress
import java.net.UnknownHostException

class OhuseireDns(
    private val systemDns: Dns = Dns.SYSTEM
) : Dns {

    override fun lookup(hostname: String): List<InetAddress> {
        return try {
            systemDns.lookup(hostname)
        } catch (e: UnknownHostException) {
            if (hostname.equals(OHUSEIRE_WWW_HOST, ignoreCase = true) ||
                hostname.equals(OHUSEIRE_APEX_HOST, ignoreCase = true)
            ) {
                listOf(OHUSEIRE_FALLBACK_ADDRESS)
            } else {
                throw e
            }
        }
    }

    private companion object {
        private const val OHUSEIRE_WWW_HOST = "www.ohuseire.ee"
        private const val OHUSEIRE_APEX_HOST = "ohuseire.ee"

        private val OHUSEIRE_FALLBACK_ADDRESS: InetAddress = InetAddress.getByAddress(
            OHUSEIRE_WWW_HOST,
            byteArrayOf(90.toByte(), 190.toByte(), 150.toByte(), 135.toByte())
        )
    }
}
