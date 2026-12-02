package com.example.dualnet

import android.app.Activity
import android.Manifest
import android.content.Intent
import android.content.pm.PackageManager
import android.graphics.Color
import android.graphics.Typeface
import android.graphics.drawable.GradientDrawable
import android.net.Network
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.provider.Settings
import android.view.Gravity
import android.view.View
import android.view.ViewGroup
import android.webkit.WebChromeClient
import android.webkit.WebSettings
import android.webkit.WebView
import android.webkit.WebViewClient
import android.widget.Button
import android.widget.EditText
import android.widget.LinearLayout
import android.widget.Space
import android.widget.TextView
import android.widget.Toast
import com.example.dualnet.chat.ChatActivity
import com.example.dualnet.floating.FloatingBrowserService

class MainActivity : Activity() {
    private lateinit var networkBinding: NetworkBinding
    private lateinit var status: TextView
    private lateinit var webView: WebView
    private lateinit var address: EditText
    private var wifiReady = false
    private val notificationPermissionRequestCode = 420

    private val background = Color.rgb(11, 15, 20)
    private val surface = Color.rgb(18, 25, 34)
    private val raised = Color.rgb(24, 35, 49)
    private val border = Color.rgb(38, 52, 67)
    private val text = Color.rgb(243, 247, 251)
    private val muted = Color.rgb(145, 164, 183)
    private val accent = Color.rgb(94, 208, 194)

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
            // Explicit profile name: it is separate from the :floating process profile.
            WebView.setDataDirectorySuffix("main")
        }
        window.statusBarColor = background
        window.navigationBarColor = background
        networkBinding = NetworkBinding(this)
        buildUi()
        bindMainProcessToWifi()
    }

    private fun buildUi() {
        val page = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setBackgroundColor(this@MainActivity.background)
            setPadding(dp(18), dp(14), dp(18), dp(10))
        }

        val header = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
        }
        val brand = TextView(this).apply {
            text = "DUALNET"
            textSize = 22f
            setTextColor(this@MainActivity.text)
            typeface = Typeface.create("sans", Typeface.BOLD)
            letterSpacing = 0.12f
        }
        header.addView(brand, LinearLayout.LayoutParams(0, dp(42), 1f))
        val mode = TextView(this).apply {
            text = "MAIN  /  WI-FI"
            textSize = 11f
            setTextColor(accent)
            typeface = Typeface.DEFAULT_BOLD
            gravity = Gravity.CENTER
            background = rounded(raised, 10)
            setPadding(dp(12), 0, dp(12), 0)
        }
        header.addView(mode, LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, dp(32)))
        page.addView(header)

        val subtitle = TextView(this).apply {
            text = "Private browsing, split by design"
            textSize = 14f
            setTextColor(muted)
        }
        page.addView(subtitle)
        page.addView(space(14))

        val connectionCard = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            background = rounded(surface, 18, border)
            setPadding(dp(16), dp(14), dp(16), dp(14))
        }
        val connectionTitle = TextView(this).apply {
            text = "Connection status"
            textSize = 13f
            setTextColor(muted)
        }
        connectionCard.addView(connectionTitle)
        status = TextView(this).apply {
            text = "Waiting for Wi-Fi..."
            textSize = 16f
            setTextColor(this@MainActivity.text)
            typeface = Typeface.DEFAULT_BOLD
            setPadding(0, dp(8), 0, 0)
        }
        connectionCard.addView(status)
        page.addView(connectionCard)
        page.addView(space(14))

        address = EditText(this).apply {
            hint = "Enter a URL"
            setHintTextColor(muted)
            setTextColor(this@MainActivity.text)
            textSize = 15f
            setSingleLine(true)
            setPadding(dp(14), 0, dp(14), 0)
            background = rounded(surface, 14, border)
            setSelectAllOnFocus(true)
            setText("https://www.google.com")
        }
        page.addView(address, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, dp(52)))
        page.addView(space(10))

        val controls = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
        }
        controls.addView(actionButton("Open page", accent, background) { loadMainPage() }, LinearLayout.LayoutParams(0, dp(48), 1f))
        controls.addView(space(10, horizontal = true))
        controls.addView(actionButton("Floating", raised, accent) { openFloatingBrowser() }, LinearLayout.LayoutParams(0, dp(48), 1f))
        page.addView(controls)
        page.addView(space(10))
        page.addView(
            actionButton("Open Local Chat", raised, accent) {
                startActivity(Intent(this, ChatActivity::class.java))
            },
            LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, dp(44))
        )
        page.addView(space(16))

        val browserLabel = TextView(this).apply {
            text = "BROWSER"
            textSize = 11f
            setTextColor(muted)
            typeface = Typeface.DEFAULT_BOLD
            letterSpacing = 0.16f
        }
        page.addView(browserLabel)
        page.addView(space(8))

        webView = WebView(this).apply {
            setBackgroundColor(surface)
            settings.javaScriptEnabled = true
            settings.domStorageEnabled = true
            settings.loadsImagesAutomatically = true
            settings.cacheMode = WebSettings.LOAD_DEFAULT
            webViewClient = WebViewClient()
            webChromeClient = WebChromeClient()
        }
        page.addView(webView, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, 0, 1f))
        setContentView(page)
    }

    private fun bindMainProcessToWifi() {
        status.text = "Requesting Wi-Fi..."
        networkBinding.requestWifi(
            onReady = { _: Network ->
                runOnUiThread {
                    wifiReady = true
                    status.text = "Connected to Wi-Fi"
                    loadMainPage()
                }
            },
            onUnavailable = {
                runOnUiThread {
                    wifiReady = false
                    status.text = "Wi-Fi is not available"
                }
            }
        )
    }

    private fun loadMainPage() {
        if (!wifiReady) {
            Toast.makeText(this, "Waiting for Wi-Fi connection", Toast.LENGTH_SHORT).show()
            return
        }
        val raw = address.text.toString().trim()
        if (raw.isEmpty()) return
        webView.loadUrl(if (raw.contains("://")) raw else "https://$raw")
    }

    private fun openFloatingBrowser() {
        if (!Settings.canDrawOverlays(this)) {
            startActivity(Intent(Settings.ACTION_MANAGE_OVERLAY_PERMISSION, Uri.parse("package:$packageName")))
            Toast.makeText(this, "Allow display over other apps, then tap Floating again.", Toast.LENGTH_LONG).show()
            return
        }
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU &&
            checkSelfPermission(Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED
        ) {
            requestPermissions(arrayOf(Manifest.permission.POST_NOTIFICATIONS), notificationPermissionRequestCode)
            return
        }
        startForegroundService(Intent(this, FloatingBrowserService::class.java))
    }

    override fun onRequestPermissionsResult(requestCode: Int, permissions: Array<out String>, grantResults: IntArray) {
        super.onRequestPermissionsResult(requestCode, permissions, grantResults)
        if (requestCode == notificationPermissionRequestCode && grantResults.firstOrNull() == PackageManager.PERMISSION_GRANTED) {
            openFloatingBrowser()
        }
    }

    private fun actionButton(label: String, fill: Int, foreground: Int, click: () -> Unit) = Button(this).apply {
        text = label
        textSize = 14f
        setTextColor(foreground)
        typeface = Typeface.DEFAULT_BOLD
        isAllCaps = false
        background = rounded(fill, 14)
        setPadding(dp(8), 0, dp(8), 0)
        setOnClickListener { click() }
    }

    private fun rounded(fill: Int, radius: Int, stroke: Int? = null) = GradientDrawable().apply {
        setColor(fill)
        cornerRadius = dp(radius).toFloat()
        stroke?.let { setStroke(dp(1), it) }
    }

    private fun space(size: Int, horizontal: Boolean = false) = Space(this).apply {
        layoutParams = if (horizontal) LinearLayout.LayoutParams(dp(size), 1) else LinearLayout.LayoutParams(1, dp(size))
    }

    private fun dp(value: Int): Int = (value * resources.displayMetrics.density).toInt()

    override fun onDestroy() {
        if (::networkBinding.isInitialized) networkBinding.release()
        if (::webView.isInitialized) {
            (webView.parent as? ViewGroup)?.removeView(webView)
            webView.destroy()
        }
        super.onDestroy()
    }
}
