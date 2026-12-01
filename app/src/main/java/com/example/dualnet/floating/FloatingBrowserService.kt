package com.example.dualnet.floating

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.Service
import android.content.Context
import android.content.Intent
import android.graphics.PixelFormat
import android.net.ConnectivityManager
import android.net.Network
import android.net.NetworkCapabilities
import android.net.NetworkRequest
import android.os.Build
import android.os.IBinder
import android.provider.Settings
import android.view.Gravity
import android.view.WindowManager
import android.webkit.WebChromeClient
import android.webkit.WebView
import android.webkit.WebViewClient
import android.widget.Button
import android.widget.EditText
import android.widget.LinearLayout
import android.widget.TextView
import android.widget.Toast

class FloatingBrowserService : Service() {
    private lateinit var cm: ConnectivityManager
    private lateinit var windowManager: WindowManager
    private var mobileCallback: ConnectivityManager.NetworkCallback? = null
    private var floatingView: LinearLayout? = null
    private var browser: WebView? = null
    private var status: TextView? = null
    private var networkBound = false
    private val channelId = "dualnet_floating"

    override fun onCreate() {
        super.onCreate()

        // Must happen before the first WebView is created in this secondary process.
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
            WebView.setDataDirectorySuffix("floating")
        }

        cm = getSystemService(Context.CONNECTIVITY_SERVICE) as ConnectivityManager
        windowManager = getSystemService(Context.WINDOW_SERVICE) as WindowManager
        createNotificationChannel()
        startForeground(1001, buildNotification())

        if (!Settings.canDrawOverlays(this)) {
            stopSelf()
            return
        }
        requestCellularNetwork()
    }

    private fun requestCellularNetwork() {
        status?.text = "Mencari Mobile Data..."
        val request = NetworkRequest.Builder()
            .addTransportType(NetworkCapabilities.TRANSPORT_CELLULAR)
            .addCapability(NetworkCapabilities.NET_CAPABILITY_INTERNET)
            .build()

        val callback = object : ConnectivityManager.NetworkCallback() {
            override fun onAvailable(network: Network) {
                // This binds only the :floating process, not MainActivity's process.
                networkBound = cm.bindProcessToNetwork(network)
                if (networkBound) {
                    runOnUiThreadCompat {
                        status?.text = "Terhubung ke Mobile Data"
                        if (floatingView == null) createFloatingBrowser()
                    }
                } else {
                    runOnUiThreadCompat { status?.text = "Gagal mengikat proses ke Mobile Data" }
                }
            }

            override fun onLost(network: Network) {
                cm.bindProcessToNetwork(null)
                networkBound = false
                runOnUiThreadCompat { status?.text = "Mobile Data terputus" }
            }

            override fun onUnavailable() {
                runOnUiThreadCompat { status?.text = "Mobile Data tidak tersedia" }
            }
        }
        mobileCallback = callback
        try {
            cm.requestNetwork(request, callback, 20_000)
        } catch (e: Exception) {
            status?.text = "Tidak dapat meminta jaringan: ${e.message}"
        }
    }

    private fun createFloatingBrowser() {
        if (floatingView != null || !networkBound) return

        val root = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(8), dp(8), dp(8), dp(8))
            setBackgroundColor(0xFFF5F5F5.toInt())
        }

        val header = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL }
        val title = TextView(this).apply {
            text = "DualNet • Floating"
            textSize = 14f
            setTextColor(0xFF111111.toInt())
        }
        header.addView(title, LinearLayout.LayoutParams(0, dp(42), 1f))
        header.addView(Button(this).apply {
            text = "−"
            setOnClickListener { minimizeWindow() }
        }, LinearLayout.LayoutParams(dp(48), dp(42)))
        header.addView(Button(this).apply {
            text = "×"
            setOnClickListener { stopSelf() }
        }, LinearLayout.LayoutParams(dp(48), dp(42)))
        root.addView(header)

        status = TextView(this).apply {
            text = "Mobile Data aktif"
            textSize = 12f
            setTextColor(0xFF333333.toInt())
        }
        root.addView(status)

        val address = EditText(this).apply {
            setSingleLine(true)
            textSize = 14f
            setText("https://www.google.com")
            hint = "Alamat website"
        }
        val nav = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL }
        nav.addView(Button(this).apply {
            text = "Go"
            setOnClickListener { loadUrl(address.text.toString()) }
        }, LinearLayout.LayoutParams(0, dp(44), 1f))
        nav.addView(Button(this).apply {
            text = "←"
            setOnClickListener { if (browser?.canGoBack() == true) browser?.goBack() }
        }, LinearLayout.LayoutParams(0, dp(44), 1f))
        nav.addView(Button(this).apply {
            text = "↻"
            setOnClickListener { browser?.reload() }
        }, LinearLayout.LayoutParams(0, dp(44), 1f))
        root.addView(address)
        root.addView(nav)

        browser = WebView(this).apply {
            settings.javaScriptEnabled = true
            settings.domStorageEnabled = true
            settings.loadsImagesAutomatically = true
            webViewClient = WebViewClient()
            webChromeClient = WebChromeClient()
            loadUrl("https://www.google.com")
        }
        root.addView(browser, LinearLayout.LayoutParams(
            LinearLayout.LayoutParams.MATCH_PARENT, 0, 1f
        ))

        val params = WindowManager.LayoutParams(
            dp(340),
            dp(500),
            WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY,
            WindowManager.LayoutParams.FLAG_NOT_TOUCH_MODAL or
                WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN,
            PixelFormat.TRANSLUCENT
        ).apply {
            gravity = Gravity.TOP or Gravity.START
            x = dp(16)
            y = dp(80)
            softInputMode = WindowManager.LayoutParams.SOFT_INPUT_ADJUST_RESIZE
        }

        floatingView = root
        try {
            windowManager.addView(root, params)
        } catch (e: Exception) {
            floatingView = null
            status?.text = "Gagal membuat floating window: ${e.message}"
            stopSelf()
        }
    }

    private fun loadUrl(value: String) {
        val raw = value.trim()
        if (raw.isEmpty()) return
        val url = if (raw.contains("://")) raw else "https://$raw"
        browser?.loadUrl(url)
    }

    private fun minimizeWindow() {
        val view = floatingView ?: return
        try {
            windowManager.removeView(view)
        } catch (_: Exception) {}
        floatingView = null
        browser?.destroy()
        browser = null
        // Service and cellular binding remain alive. Tap app's Floating Browser again
        // only after stopping/restarting service in this starter implementation.
        stopSelf()
    }

    private fun createNotificationChannel() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            val channel = NotificationChannel(
                channelId, "DualNet Floating Browser",
                NotificationManager.IMPORTANCE_LOW
            )
            getSystemService(NotificationManager::class.java).createNotificationChannel(channel)
        }
    }

    private fun buildNotification(): Notification {
        val builder = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            Notification.Builder(this, channelId)
        } else {
            @Suppress("DEPRECATION")
            Notification.Builder(this)
        }
        return builder
            .setContentTitle("DualNet Floating Browser")
            .setContentText("Menyiapkan koneksi Mobile Data")
            .setSmallIcon(android.R.drawable.ic_menu_view)
            .setOngoing(true)
            .build()
    }

    private fun runOnUiThreadCompat(block: () -> Unit) {
        android.os.Handler(mainLooper).post(block)
    }

    private fun dp(value: Int): Int = (value * resources.displayMetrics.density).toInt()

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        return START_NOT_STICKY
    }

    override fun onDestroy() {
        floatingView?.let { view -> runCatching { windowManager.removeView(view) } }
        floatingView = null
        browser?.let { runCatching { it.destroy() } }
        browser = null
        mobileCallback?.let { runCatching { cm.unregisterNetworkCallback(it) } }
        mobileCallback = null
        if (::cm.isInitialized) cm.bindProcessToNetwork(null)
        stopForeground(true)
        super.onDestroy()
    }

    override fun onBind(intent: Intent?): IBinder? = null
}
