package com.example.data.remote

import android.content.Context
import android.os.Build
import com.example.R
import okhttp3.OkHttpClient
import java.io.InputStream
import java.net.InetAddress
import java.net.Socket
import java.security.KeyStore
import java.security.cert.CertificateFactory
import java.security.cert.X509Certificate
import javax.net.ssl.SSLContext
import javax.net.ssl.SSLSocket
import javax.net.ssl.SSLSocketFactory
import javax.net.ssl.TrustManagerFactory
import javax.net.ssl.X509TrustManager

/**
 * Provides Android 6.0 (API 23) TLS 1.2 + modern root CA compatibility
 * (Let's Encrypt ISRG Root X1/X2, Google Trust Services R1-R4, DigiCert G2/G3, GlobalSign R46/E46)
 * without requiring Google Play Services or disabling certificate verification.
 */
object TlsCompat {

    @Volatile
    private var trustManager: X509TrustManager? = null

    @Volatile
    private var socketFactory: SSLSocketFactory? = null

    fun initialize(context: Context) {
        if (trustManager != null && socketFactory != null) return
        synchronized(this) {
            if (trustManager != null && socketFactory != null) return
            runCatching {
                val systemTm = defaultSystemTrustManager()
                val extraTm = context.resources.openRawResource(R.raw.melodi_extra_roots).use { stream ->
                    buildExtraTrustManager(stream)
                }
                val combinedTm = CompositeX509TrustManager(systemTm, extraTm)
                val sslContext = runCatching {
                    SSLContext.getInstance("TLSv1.2")
                }.getOrElse {
                    SSLContext.getInstance("TLS")
                }
                sslContext.init(null, arrayOf(combinedTm), null)
                val delegate = sslContext.socketFactory
                trustManager = combinedTm
                socketFactory = if (Build.VERSION.SDK_INT < Build.VERSION_CODES.O) {
                    Tls12SocketFactory(delegate)
                } else {
                    delegate
                }
            }
        }
    }

    fun applyTo(builder: OkHttpClient.Builder): OkHttpClient.Builder {
        val tm = trustManager
        val sf = socketFactory
        if (tm != null && sf != null) {
            builder.sslSocketFactory(sf, tm)
        }
        return builder
    }

    private fun defaultSystemTrustManager(): X509TrustManager {
        val tmf = TrustManagerFactory.getInstance(TrustManagerFactory.getDefaultAlgorithm())
        tmf.init(null as KeyStore?)
        return tmf.trustManagers.filterIsInstance<X509TrustManager>().first()
    }

    private fun buildExtraTrustManager(pemStream: InputStream): X509TrustManager {
        val cf = CertificateFactory.getInstance("X.509")
        val keyStore = KeyStore.getInstance(KeyStore.getDefaultType()).apply {
            load(null, null)
        }
        val certs = cf.generateCertificates(pemStream)
        certs.forEachIndexed { index, cert ->
            if (cert is X509Certificate) {
                keyStore.setCertificateEntry("extra_root_$index", cert)
            }
        }
        val tmf = TrustManagerFactory.getInstance(TrustManagerFactory.getDefaultAlgorithm())
        tmf.init(keyStore)
        return tmf.trustManagers.filterIsInstance<X509TrustManager>().first()
    }

    private class CompositeX509TrustManager(
        private val primary: X509TrustManager,
        private val secondary: X509TrustManager
    ) : X509TrustManager {
        private val mergedIssuers: Array<X509Certificate> by lazy {
            (primary.acceptedIssuers.toList() + secondary.acceptedIssuers.toList()).toTypedArray()
        }

        override fun checkClientTrusted(chain: Array<out X509Certificate>, authType: String) {
            try {
                primary.checkClientTrusted(chain, authType)
            } catch (_: Exception) {
                secondary.checkClientTrusted(chain, authType)
            }
        }

        override fun checkServerTrusted(chain: Array<out X509Certificate>, authType: String) {
            try {
                primary.checkServerTrusted(chain, authType)
            } catch (_: Exception) {
                secondary.checkServerTrusted(chain, authType)
            }
        }

        override fun getAcceptedIssuers(): Array<X509Certificate> = mergedIssuers
    }

    private class Tls12SocketFactory(
        private val delegate: SSLSocketFactory
    ) : SSLSocketFactory() {
        override fun getDefaultCipherSuites(): Array<String> = delegate.defaultCipherSuites
        override fun getSupportedCipherSuites(): Array<String> = delegate.supportedCipherSuites

        override fun createSocket(s: Socket, host: String, port: Int, autoClose: Boolean): Socket =
            patch(delegate.createSocket(s, host, port, autoClose))

        override fun createSocket(host: String, port: Int): Socket =
            patch(delegate.createSocket(host, port))

        override fun createSocket(host: String, port: Int, localHost: InetAddress, localPort: Int): Socket =
            patch(delegate.createSocket(host, port, localHost, localPort))

        override fun createSocket(host: InetAddress, port: Int): Socket =
            patch(delegate.createSocket(host, port))

        override fun createSocket(address: InetAddress, port: Int, localAddress: InetAddress, localPort: Int): Socket =
            patch(delegate.createSocket(address, port, localAddress, localPort))

        private fun patch(socket: Socket): Socket {
            if (socket is SSLSocket) {
                val supported = socket.supportedProtocols.toSet()
                val desired = listOf("TLSv1.3", "TLSv1.2", "TLSv1.1", "TLSv1")
                    .filter { it in supported }
                    .toTypedArray()
                if (desired.isNotEmpty()) {
                    socket.enabledProtocols = desired
                }
            }
            return socket
        }
    }
}
