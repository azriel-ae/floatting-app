package com.example.dualnet.floating

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.Service
import android.content.Context
import android.content.Intent
import android.graphics.Color
import android.graphics.PixelFormat
import android.net.ConnectivityManager
import android.net.Network
import android.net.NetworkCapabilities
import android.net.NetworkRequest
import android.os.Build
import android.os.IBinder
import android.provider.Settings
import android.view.Gravity
import android.view.MotionEvent
import android.view.View
import android.view.WindowManager
import android.webkit.WebChromeClient
import android.webkit.WebSettings
import android.webkit.WebView
import android.webkit.WebViewClient
import android.widget.Button
import android.widget.EditText
import android.widget.LinearLayout
import android.widget.TextView

class FloatingBrowserService : Service() {
    private lateinit var cm: ConnectivityManager
    private lateinit var windowManager: WindowManager
    private var mobileCallback: ConnectivityManager.NetworkCallback? = null
    private var floatingView: LinearLayout? = null
    private var browser: WebView? = null
    private var status: TextView? = null
    private var networkBound = false
    private var windowParams: WindowManager.LayoutParams? = null
    private val channelId = "dualnet_floating"

    private val background = Color.rgb(11, 15, 20)
    private val surface = Color.rgb(18, 25, 34)
    private val raised = Color.rgb(24, 35, 49)
    private val border = Color.rgb(38, 52, 67)
    private val text = Color.rgb(243, 247, 251)
    private val muted = Color.rgb(145, 164, 183)
    private val accent = Color.rgb(94, 208, 194)

    override fun onCreate() {
        super.onCreate()
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
            // Separate Chromium storage profile from the main-process WebView.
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
        val request = NetworkRequest.Builder()
            .addTransportType(NetworkCapabilities.TRANSPORT_CELLULAR)
            .addCapability(NetworkCapabilities.NET_CAPABILITY_INTERNET)
            .build()
        val callback = object : ConnectivityManager.NetworkCallback() {
            override fun onAvailable(network: Network) {
                networkBound = cm.bindProcessToNetwork(network)
                if (networkBound) {
                    runOnUiThreadCompat {
                        status?.text = "Mobile Data connected"
                        if (floatingView == null) createFloatingBrowser()
                    }
                } else {
                    runOnUiThreadCompat { status?.text = "Could not bind Mobile Data" }
                }
            }

            override fun onLost(network: Network) {
                cm.bindProcessToNetwork(null)
                networkBound = false
                runOnUiThreadCompat { status?.text = "Mobile Data disconnected" }
            }

            override fun onUnavailable() {
                runOnUiThreadCompat {
                    status?.text = "Mobile Data is not available"
                    if (floatingView == null) createFloatingBrowser()
                }
            }
        }
        mobileCallback = callback
        try {
            cm.requestNetwork(request, callback, 20_000)
        } catch (e: Exception) {
            status?.text = "Network request failed"
        }
    }

    private fun createFloatingBrowser() {
        if (floatingView != null) return
        val root = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(12), dp(12), dp(12), dp(12))
            background = rounded(surface, 20, border)
        }

        val header = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
        }
        val title = TextView(this).apply {
            text = "DUALNET  /  FLOATING"
            textSize = 12f
            setTextColor(accent)
            typeface = android.graphics.Typeface.DEFAULT_BOLD
            letterSpacing = 0.08f
        }
        header.addView(title, LinearLayout.LayoutParams(0, dp(38), 1f))
        header.addView(smallButton("Hide", muted) { hideWindow() }, LinearLayout.LayoutParams(dp(54), dp(36)))
        header.addView(smallButton("Close", muted) { stopSelf() }, LinearLayout.LayoutParams(dp(58), dp(36)))
        root.addView(header)
        enableDragging(header)

        status = TextView(this).apply {
            text = if (networkBound) "Mobile Data connected" else "Waiting for Mobile Data"
            textSize = 12f
            setTextColor(muted)
            setPadding(0, dp(5), 0, dp(10))
        }
        root.addView(status)

        val address = EditText(this).apply {
            setSingleLine(true)
            textSize = 14f
            setTextColor(this@FloatingBrowserService.text)
            setHintTextColor(muted)
            setText("https://www.google.com")
            hint = "Enter a URL"
            setPadding(dp(12), 0, dp(12), 0)
            background = rounded(raised, 12, border)
        }
        root.addView(address, LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, dp(46)))

        val nav = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            setPadding(0, dp(8), 0, dp(8))
        }
        nav.addView(actionButton("Open", accent, background) { loadUrl(address.text.toString()) }, LinearLayout.LayoutParams(0, dp(42), 1f))
        nav.addView(spacer(6, true))
        nav.addView(actionButton("Back", raised, text) { if (browser?.canGoBack() == true) browser?.goBack() }, LinearLayout.LayoutParams(0, dp(42), 1f))
        nav.addView(spacer(6, true))
        nav.addView(actionButton("Reload", raised, text) { browser?.reload() }, LinearLayout.LayoutParams(0, dp(42), 1f))
        root.addView(nav)

        browser = WebView(this).apply {
            setBackgroundColor(this@FloatingBrowserService.background)
            settings.javaScriptEnabled = true
            settings.domStorageEnabled = true
            settings.loadsImagesAutomatically = true
            settings.cacheMode = WebSettings.LOAD_DEFAULT
            // Do not spoof the user agent. A website may still fingerprint a browser;
            // this profile separation only prevents shared cookies/storage/cache.
            webViewClient = WebViewClient()
            webChromeClient = WebChromeClient()
            loadUrl("https://www.google.com")
        }
        root.addView(browser, LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, 0, 1f))

        windowParams = WindowManager.LayoutParams(
            dp(360), dp(560),
            WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY,
            WindowManager.LayoutParams.FLAG_NOT_TOUCH_MODAL or WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN,
            PixelFormat.TRANSLUCENT
        ).apply {
            gravity = Gravity.TOP or Gravity.START
            x = dp(16)
            y = dp(80)
            softInputMode = WindowManager.LayoutParams.SOFT_INPUT_ADJUST_RESIZE
        }
        floatingView = root
        try {
            windowManager.addView(root, windowParams)
        } catch (e: Exception) {
            floatingView = null
            windowParams = null
            stopSelf()
        }
    }

    private fun enableDragging(handle: View) {
        var downX = 0f
        var downY = 0f
        var startX = 0
        var startY = 0
        handle.setOnTouchListener { _, event ->
            val params = windowParams ?: return@setOnTouchListener false
            when (event.actionMasked) {
                MotionEvent.ACTION_DOWN -> {
                    downX = event.rawX
                    downY = event.rawY
                    startX = params.x
                    startY = params.y
                    true
                }
                MotionEvent.ACTION_MOVE -> {
                    params.x = startX + (event.rawX - downX).toInt()
                    params.y = startY + (event.rawY - downY).toInt()
                    runCatching { windowManager.updateViewLayout(floatingView, params) }
                    true
                }
                else -> true
            }
        }
    }

    private fun loadUrl(value: String) {
        val raw = value.trim()
        if (raw.isNotEmpty()) browser?.loadUrl(if (raw.contains("://")) raw else "https://$raw")
    }

    private fun hideWindow() {
        floatingView?.let { runCatching { windowManager.removeView(it) } }
        floatingView = null
        browser?.let { runCatching { it.destroy() } }
        browser = null
        stopSelf()
    }

    private fun actionButton(label: String, fill: Int, foreground: Int, click: () -> Unit) = Button(this).apply {
        text = label
        textSize = 12f
        isAllCaps = false
        setTextColor(foreground)
        typeface = android.graphics.Typeface.DEFAULT_BOLD
        background = rounded(fill, 12)
        setPadding(dp(3), 0, dp(3), 0)
        setOnClickListener { click() }
    }

    private fun smallButton(label: String, foreground: Int, click: () -> Unit) = actionButton(label, raised, foreground, click)

    private fun rounded(fill: Int, radius: Int, stroke: Int? = null) = android.graphics.drawable.GradientDrawable().apply {
        setColor(fill)
        cornerRadius = dp(radius).toFloat()
        stroke?.let { setStroke(dp(1), it) }
    }

    private fun spacer(size: Int, horizontal: Boolean) = View(this).apply {
        layoutParams = if (horizontal) LinearLayout.LayoutParams(dp(size), 1) else LinearLayout.LayoutParams(1, dp(size))
    }

    private fun createNotificationChannel() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            val channel = NotificationChannel(channelId, "DualNet Floating Browser", NotificationManager.IMPORTANCE_LOW)
            getSystemService(NotificationManager::class.java).createNotificationChannel(channel)
        }
    }

    private fun buildNotification(): Notification {
        val builder = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) Notification.Builder(this, channelId) else {
            @Suppress("DEPRECATION")
            Notification.Builder(this)
        }
        return builder
            .setContentTitle("DualNet Floating Browser")
            .setContentText("Mobile Data profile is isolated from Main Browser")
            .setSmallIcon(com.example.dualnet.R.drawable.ic_dualnet_notification)
            .setOngoing(true)
            .build()
    }

    private fun runOnUiThreadCompat(block: () -> Unit) = android.os.Handler(mainLooper).post(block)
    private fun dp(value: Int): Int = (value * resources.displayMetrics.density).toInt()

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int = START_NOT_STICKY

    override fun onDestroy() {
        floatingView?.let { runCatching { windowManager.removeView(it) } }
        floatingView = null
        browser?.let { runCatching { it.destroy() } }
        browser = null
        windowParams = null
        mobileCallback?.let { runCatching { cm.unregisterNetworkCallback(it) } }
        mobileCallback = null
        if (::cm.isInitialized) cm.bindProcessToNetwork(null)
        stopForeground(true)
        super.onDestroy()
    }

    override fun onBind(intent: Intent?): IBinder? = null
}
