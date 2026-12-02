package com.example.dualnet.floating

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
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
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.TextView
import android.graphics.Typeface

class FloatingBrowserService : Service() {
    companion object {
        const val ACTION_SHOW = "com.example.dualnet.floating.SHOW"
        const val ACTION_HIDE = "com.example.dualnet.floating.HIDE"
    }

    private lateinit var cm: ConnectivityManager
    private lateinit var windowManager: WindowManager
    private var mobileCallback: ConnectivityManager.NetworkCallback? = null
    private var expandedView: LinearLayout? = null
    private var bubbleView: ImageView? = null
    private var browser: WebView? = null
    private var status: TextView? = null
    private var networkBound = false
    private var expandedParams: WindowManager.LayoutParams? = null
    private var bubbleParams: WindowManager.LayoutParams? = null
    private val channelId = "dualnet_floating"
    private val bubblePrefs = "dualnet_floating_preferences"
    private val bubbleOpacityKey = "bubble_opacity"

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
        createFloatingBrowser()
        requestCellularNetwork()
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        when (intent?.action) {
            ACTION_SHOW, ACTION_HIDE -> showBubble()
        }
        return START_STICKY
    }

    private fun requestCellularNetwork() {
        val request = NetworkRequest.Builder()
            .addTransportType(NetworkCapabilities.TRANSPORT_CELLULAR)
            .addCapability(NetworkCapabilities.NET_CAPABILITY_INTERNET)
            .build()
        val callback = object : ConnectivityManager.NetworkCallback() {
            override fun onAvailable(network: Network) {
                networkBound = cm.bindProcessToNetwork(network)
                runOnUiThreadCompat {
                    status?.text = if (networkBound) "Mobile Data connected" else "Could not bind Mobile Data"
                }
            }

            override fun onLost(network: Network) {
                if (networkBound) cm.bindProcessToNetwork(null)
                networkBound = false
                runOnUiThreadCompat { status?.text = "Mobile Data disconnected" }
            }

            override fun onUnavailable() {
                runOnUiThreadCompat { status?.text = "Mobile Data is not available" }
            }
        }
        mobileCallback = callback
        try {
            cm.requestNetwork(request, callback, 20_000)
        } catch (_: Exception) {
            status?.text = "Network request failed"
        }
    }

    private fun createFloatingBrowser() {
        if (expandedView != null || bubbleView != null) return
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
            typeface = Typeface.DEFAULT_BOLD
            letterSpacing = 0.08f
        }
        header.addView(title, LinearLayout.LayoutParams(0, dp(38), 1f))
        header.addView(smallButton("Hide", muted) { showBubble() }, LinearLayout.LayoutParams(dp(54), dp(36)))
        header.addView(smallButton("Close", muted) { showBubble() }, LinearLayout.LayoutParams(dp(58), dp(36)))
        root.addView(header)
        enableDragging(header, expanded = true)

        val opacityRow = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            setPadding(0, dp(2), 0, dp(8))
        }
        opacityRow.addView(TextView(this).apply {
            text = "Bubble opacity"
            textSize = 11f
            setTextColor(muted)
        }, LinearLayout.LayoutParams(0, dp(34), 1f))
        listOf(25, 40, 55, 70, 100).forEach { percent ->
            opacityRow.addView(actionButton("$percent%", raised, muted) {
                setBubbleOpacity(percent / 100f)
            }, LinearLayout.LayoutParams(dp(48), dp(34)).apply { leftMargin = dp(4) })
        }
        root.addView(opacityRow)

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
        nav.addView(spacer(6), LinearLayout.LayoutParams(dp(6), 1))
        nav.addView(actionButton("Back", raised, text) { if (browser?.canGoBack() == true) browser?.goBack() }, LinearLayout.LayoutParams(0, dp(42), 1f))
        nav.addView(spacer(6), LinearLayout.LayoutParams(dp(6), 1))
        nav.addView(actionButton("Reload", raised, text) { browser?.reload() }, LinearLayout.LayoutParams(0, dp(42), 1f))
        root.addView(nav)

        browser = WebView(this).apply {
            setBackgroundColor(this@FloatingBrowserService.background)
            settings.javaScriptEnabled = true
            settings.domStorageEnabled = true
            settings.loadsImagesAutomatically = true
            settings.cacheMode = WebSettings.LOAD_DEFAULT
            webViewClient = WebViewClient()
            webChromeClient = WebChromeClient()
            loadUrl("https://www.google.com")
        }
        root.addView(browser, LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, 0, 1f))

        expandedParams = WindowManager.LayoutParams(
            dp(360), dp(560),
            overlayType(),
            WindowManager.LayoutParams.FLAG_NOT_TOUCH_MODAL or WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN,
            PixelFormat.TRANSLUCENT
        ).apply {
            gravity = Gravity.TOP or Gravity.START
            x = dp(16)
            y = dp(80)
            softInputMode = WindowManager.LayoutParams.SOFT_INPUT_ADJUST_RESIZE
        }
        expandedView = root
        showBubble()
    }

    private fun showBubble() {
        removeFromWindow(expandedView)
        val existing = bubbleView
        if (existing != null) {
            if (existing.parent == null) addBubbleToWindow(existing)
            return
        }
        val bubble = ImageView(this).apply {
            setImageResource(com.example.dualnet.R.drawable.ic_dualnet_foreground)
            scaleType = ImageView.ScaleType.CENTER_INSIDE
            setPadding(dp(8), dp(8), dp(8), dp(8))
            background = rounded(surface, 100, accent)
            alpha = savedBubbleOpacity()
            elevation = dp(2).toFloat()
            contentDescription = "DualNet Floating Browser"
            setOnClickListener { showExpanded() }
        }
        bubbleView = bubble
        bubbleParams = WindowManager.LayoutParams(
            dp(46), dp(46), overlayType(),
            WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE or WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN,
            PixelFormat.TRANSLUCENT
        ).apply {
            gravity = Gravity.TOP or Gravity.START
            x = dp(18)
            y = dp(96)
        }
        enableDragging(bubble, expanded = false)
        addBubbleToWindow(bubble)
    }

    private fun showExpanded() {
        removeFromWindow(bubbleView)
        expandedView?.let { view ->
            if (view.parent == null) {
                runCatching { windowManager.addView(view, expandedParams) }
            }
        }
    }

    private fun addBubbleToWindow(view: View) {
        runCatching { windowManager.addView(view, bubbleParams) }
    }

    private fun savedBubbleOpacity(): Float = getSharedPreferences(bubblePrefs, MODE_PRIVATE)
        .getFloat(bubbleOpacityKey, 0.55f)

    private fun setBubbleOpacity(value: Float) {
        val opacity = value.coerceIn(0.25f, 1f)
        getSharedPreferences(bubblePrefs, MODE_PRIVATE).edit()
            .putFloat(bubbleOpacityKey, opacity)
            .apply()
        bubbleView?.alpha = opacity
    }

    private fun removeFromWindow(view: View?) {
        view?.let { if (it.parent != null) runCatching { windowManager.removeView(it) } }
    }

    private fun enableDragging(handle: View, expanded: Boolean) {
        var downX = 0f
        var downY = 0f
        var startX = 0
        var startY = 0
        var moved = false
        handle.setOnTouchListener { _, event ->
            val params = if (expanded) expandedParams else bubbleParams
            if (params == null) return@setOnTouchListener false
            when (event.actionMasked) {
                MotionEvent.ACTION_DOWN -> {
                    downX = event.rawX
                    downY = event.rawY
                    startX = params.x
                    startY = params.y
                    moved = false
                    true
                }
                MotionEvent.ACTION_MOVE -> {
                    val dx = event.rawX - downX
                    val dy = event.rawY - downY
                    moved = moved || dx * dx + dy * dy > dp(8) * dp(8)
                    params.x = startX + dx.toInt()
                    params.y = startY + dy.toInt()
                    runCatching { windowManager.updateViewLayout(if (expanded) expandedView else bubbleView, params) }
                    true
                }
                MotionEvent.ACTION_UP -> {
                    if (!expanded && !moved) showExpanded()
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

    private fun actionButton(label: String, fill: Int, foreground: Int, click: () -> Unit) = Button(this).apply {
        text = label
        textSize = 12f
        isAllCaps = false
        setTextColor(foreground)
        typeface = Typeface.DEFAULT_BOLD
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

    private fun spacer(size: Int) = View(this).apply { minimumWidth = dp(size) }

    private fun overlayType(): Int = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
        WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY
    } else {
        @Suppress("DEPRECATION")
        WindowManager.LayoutParams.TYPE_PHONE
    }

    private fun createNotificationChannel() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            val channel = NotificationChannel(channelId, "DualNet Floating Browser", NotificationManager.IMPORTANCE_LOW)
            getSystemService(NotificationManager::class.java).createNotificationChannel(channel)
        }
    }

    private fun buildNotification(): Notification {
        val showIntent = Intent(this, FloatingBrowserService::class.java).setAction(ACTION_SHOW)
        val flags = PendingIntent.FLAG_UPDATE_CURRENT or if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.M) PendingIntent.FLAG_IMMUTABLE else 0
        val showPendingIntent = PendingIntent.getService(this, 1002, showIntent, flags)
        val builder = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) Notification.Builder(this, channelId) else {
            @Suppress("DEPRECATION")
            Notification.Builder(this)
        }
        return builder
            .setContentTitle("DualNet Floating Browser")
            .setContentText("Tap Show to restore the floating bubble")
            .setSmallIcon(com.example.dualnet.R.drawable.ic_dualnet_notification)
            .setOngoing(true)
            .addAction(Notification.Action.Builder(null, "Show", showPendingIntent).build())
            .build()
    }

    private fun runOnUiThreadCompat(block: () -> Unit) = android.os.Handler(mainLooper).post(block)
    private fun dp(value: Int): Int = (value * resources.displayMetrics.density).toInt()

    override fun onDestroy() {
        removeFromWindow(expandedView)
        removeFromWindow(bubbleView)
        expandedView = null
        bubbleView = null
        browser?.let { runCatching { it.destroy() } }
        browser = null
        expandedParams = null
        bubbleParams = null
        mobileCallback?.let { runCatching { cm.unregisterNetworkCallback(it) } }
        mobileCallback = null
        if (::cm.isInitialized && networkBound) cm.bindProcessToNetwork(null)
        stopForeground(true)
        super.onDestroy()
    }

    override fun onBind(intent: Intent?): IBinder? = null
}
