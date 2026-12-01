package com.example.dualnet

import android.app.Activity
import android.content.Intent
import android.net.Network
import android.net.Uri
import android.os.Bundle
import android.provider.Settings
import android.view.Gravity
import android.view.ViewGroup
import android.webkit.WebChromeClient
import android.webkit.WebView
import android.webkit.WebViewClient
import android.widget.Button
import android.widget.EditText
import android.widget.LinearLayout
import android.widget.TextView
import android.widget.Toast
import com.example.dualnet.floating.FloatingBrowserService

class MainActivity : Activity() {
    private lateinit var networkBinding: NetworkBinding
    private lateinit var status: TextView
    private lateinit var webView: WebView
    private lateinit var address: EditText
    private var wifiReady = false

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        networkBinding = NetworkBinding(this)
        buildUi()
        bindMainProcessToWifi()
    }

    private fun buildUi() {
        val page = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(12), dp(12), dp(12), dp(8))
        }

        status = TextView(this).apply {
            text = "Status: mencari Wi-Fi..."
            textSize = 14f
        }
        page.addView(status)

        address = EditText(this).apply {
            hint = "Masukkan URL, contoh: http://192.168.1.1"
            setSingleLine(true)
            setText("https://www.google.com")
        }
        page.addView(address, LinearLayout.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT, dp(48)
        ))

        val controls = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL }
        controls.addView(Button(this).apply {
            text = "Buka"
            setOnClickListener { loadMainPage() }
        }, LinearLayout.LayoutParams(0, dp(48), 1f))
        controls.addView(Button(this).apply {
            text = "Floating Browser"
            setOnClickListener { openFloatingBrowser() }
        }, LinearLayout.LayoutParams(0, dp(48), 1f))
        page.addView(controls)

        webView = WebView(this).apply {
            settings.javaScriptEnabled = true
            settings.domStorageEnabled = true
            settings.loadsImagesAutomatically = true
            webViewClient = WebViewClient()
            webChromeClient = WebChromeClient()
        }
        page.addView(webView, LinearLayout.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT, 0, 1f
        ))
        setContentView(page)
    }

    private fun bindMainProcessToWifi() {
        status.text = "Status: meminta jaringan Wi-Fi..."
        networkBinding.requestWifi(
            onReady = { _: Network ->
                runOnUiThread {
                    wifiReady = true
                    status.text = "Main Browser: terikat ke Wi-Fi (internet Wi-Fi mungkin tidak tersedia)"
                    loadMainPage()
                }
            },
            onUnavailable = {
                runOnUiThread {
                    wifiReady = false
                    status.text = "Wi-Fi belum tersedia. Browser belum diarahkan ke Mobile Data."
                }
            }
        )
    }

    private fun loadMainPage() {
        if (!wifiReady) {
            Toast.makeText(this, "Menunggu Wi-Fi tersambung", Toast.LENGTH_SHORT).show()
            return
        }
        val raw = address.text.toString().trim()
        if (raw.isEmpty()) return
        val url = if (raw.contains("://")) raw else "https://$raw"
        webView.loadUrl(url)
    }

    private fun openFloatingBrowser() {
        if (!Settings.canDrawOverlays(this)) {
            startActivity(Intent(
                Settings.ACTION_MANAGE_OVERLAY_PERMISSION,
                Uri.parse("package:$packageName")
            ))
            Toast.makeText(this, "Aktifkan izin tampil di atas aplikasi lain, lalu tekan Floating Browser lagi.", Toast.LENGTH_LONG).show()
            return
        }
        val intent = Intent(this, FloatingBrowserService::class.java)
        startForegroundService(intent)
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
