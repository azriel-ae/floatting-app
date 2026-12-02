package com.example.dualnet.chat

import android.app.Activity
import android.Manifest
import android.content.Intent
import android.content.pm.PackageManager
import android.graphics.Color
import android.graphics.Typeface
import android.graphics.drawable.GradientDrawable
import android.os.Bundle
import android.view.Gravity
import android.view.ViewGroup
import android.widget.Button
import android.widget.EditText
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextView
import android.widget.Toast
import com.example.dualnet.p2p.PairingActivity
import java.util.UUID

class ChatActivity : Activity() {
    private lateinit var store: LocalAccountStore
    private lateinit var root: LinearLayout
    private var loggedInUser: String? = null
    private var peerManager: LocalPeerManager? = null
    private var discoveryStatus: TextView? = null
    private var peerList: LinearLayout? = null
    private val discoveredPeers = linkedMapOf<String, LocalPeerManager.DiscoveredPeer>()
    private val background = Color.rgb(11, 15, 20)
    private val surface = Color.rgb(18, 25, 34)
    private val raised = Color.rgb(24, 35, 49)
    private val border = Color.rgb(38, 52, 67)
    private val text = Color.rgb(243, 247, 251)
    private val muted = Color.rgb(145, 164, 183)
    private val accent = Color.rgb(94, 208, 194)
    private val permissionRequestCode = 410

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        store = LocalAccountStore(this)
        val savedUser = getSharedPreferences(SESSION_PREFS, MODE_PRIVATE).getString(SESSION_USER, null)
        if (savedUser != null && savedUser == store.localUsername()) {
            loggedInUser = savedUser
            showChat()
        } else {
            showAuth()
        }
    }

    private fun showAuth() {
        root = baseRoot()
        val title = label("LOCAL CHAT", 22f, text, true)
        root.addView(title)
        root.addView(label("Zero-server account stored on this device", 14f, muted, false))
        root.addView(space(18))

        val username = field("Username")
        val password = field("Password", password = true)
        root.addView(username)
        root.addView(space(10))
        root.addView(password)
        root.addView(space(14))

        val hasAccount = store.localUsername() != null
        val action = button(if (hasAccount) "Log in" else "Create local account", accent, background)
        action.setOnClickListener {
            val name = username.text.toString().trim()
            val secret = password.text.toString().toCharArray()
            val ok = if (hasAccount) store.verifyLocalLogin(name, secret) else store.createLocalAccount(name, secret)
            secret.fill('\u0000')
            if (ok) {
                loggedInUser = name
                getSharedPreferences(SESSION_PREFS, MODE_PRIVATE).edit()
                    .putString(SESSION_USER, name)
                    .apply()
                showChat()
            } else {
                Toast.makeText(this, if (hasAccount) "Login failed" else "Use 3–24 letters/numbers/_ and an 8+ character password", Toast.LENGTH_LONG).show()
            }
        }
        root.addView(action, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, dp(50)))
        root.addView(space(18))
        root.addView(label("Passwords are salted and hashed locally. There is no global username directory.", 12f, muted, false))
        setContentView(root)
    }

    private fun showChat() {
        root = baseRoot()
        val header = LinearLayout(this).apply { gravity = Gravity.CENTER_VERTICAL }
        header.addView(label("CHAT", 22f, text, true), LinearLayout.LayoutParams(0, dp(42), 1f))
        header.addView(label(loggedInUser.orEmpty(), 12f, accent, true))
        val logout = button("Log out", raised, muted)
        logout.setOnClickListener { logout() }
        header.addView(logout, LinearLayout.LayoutParams(dp(82), dp(38)).apply { leftMargin = dp(8) })
        root.addView(header)
        root.addView(label("Local history is ready. Pair a peer before sending private messages over the network.", 13f, muted, false))
        root.addView(space(12))

        val discoveryHeader = LinearLayout(this).apply { gravity = Gravity.CENTER_VERTICAL }
        discoveryHeader.addView(label("NEARBY ON WI-FI", 11f, muted, true), LinearLayout.LayoutParams(0, dp(36), 1f))
        val refresh = button("Refresh", raised, accent)
        refresh.setOnClickListener { startLocalDiscovery() }
        discoveryHeader.addView(refresh, LinearLayout.LayoutParams(dp(92), dp(38)))
        root.addView(discoveryHeader)
        discoveryStatus = label("Preparing local discovery…", 13f, muted, false)
        root.addView(discoveryStatus)
        peerList = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
        root.addView(peerList)
        root.addView(space(10))

        val identityCard = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            background = rounded(surface, 16, border)
            setPadding(dp(14), dp(12), dp(14), dp(12))
        }
        identityCard.addView(label("DEVICE IDENTITY", 11f, muted, true))
        val fingerprint = runCatching { DeviceIdentityStore(this).publicIdentity().fingerprint }
            .getOrDefault("Keystore unavailable on this device")
        identityCard.addView(label(fingerprint, 12f, text, false))
        root.addView(identityCard)
        root.addView(space(12))
        val pair = button("Pair a peer manually", raised, accent)
        pair.setOnClickListener { startActivity(Intent(this, PairingActivity::class.java)) }
        root.addView(pair, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, dp(44)))
        root.addView(space(12))

        val conversation = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(4), dp(4), dp(4), dp(4))
        }
        val scroll = ScrollView(this).apply {
            background = rounded(surface, 16, border)
            addView(conversation)
        }
        root.addView(scroll, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, 0, 1f))
        root.addView(space(10))
        val composer = field("Write a local message")
        val send = button("Save locally", accent, background)
        send.setOnClickListener {
            val body = composer.text.toString().trim()
            if (body.isEmpty()) return@setOnClickListener
            val sender = loggedInUser ?: return@setOnClickListener
            store.saveMessage(UUID.randomUUID().toString(), LOCAL_CONVERSATION, sender, body)
            composer.text.clear()
            renderMessages(conversation)
        }
        root.addView(composer, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, dp(50)))
        root.addView(space(8))
        root.addView(send, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, dp(48)))
        setContentView(root)
        renderMessages(conversation)
        startLocalDiscovery()
    }

    private fun startLocalDiscovery() {
        if (android.os.Build.VERSION.SDK_INT >= android.os.Build.VERSION_CODES.M &&
            checkSelfPermission(Manifest.permission.ACCESS_FINE_LOCATION) != PackageManager.PERMISSION_GRANTED
        ) {
            discoveryStatus?.text = "Allow nearby Wi-Fi access to find devices on this network"
            requestPermissions(arrayOf(Manifest.permission.ACCESS_FINE_LOCATION), permissionRequestCode)
            return
        }
        peerManager?.stop()
        discoveredPeers.clear()
        renderPeers()
        discoveryStatus?.text = "Searching this Wi-Fi network…"
        peerManager = LocalPeerManager(this, loggedInUser ?: "User", object : LocalPeerManager.Listener {
            override fun onPeerFound(peer: LocalPeerManager.DiscoveredPeer) {
                runOnUiThread {
                    discoveredPeers[peer.serviceName] = peer
                    discoveryStatus?.text = "${discoveredPeers.size} device(s) found; approval is still required"
                    renderPeers()
                }
            }

            override fun onPeerLost(serviceName: String) {
                runOnUiThread {
                    discoveredPeers.remove(serviceName)
                    renderPeers()
                    if (discoveredPeers.isEmpty()) discoveryStatus?.text = "Searching this Wi-Fi network…"
                }
            }

            override fun onMessage(fromUsername: String, text: String) = Unit

            override fun onStatus(message: String) {
                runOnUiThread {
                    if (!message.contains("secure session", ignoreCase = true)) discoveryStatus?.text = message
                }
            }
        })
        peerManager?.start()
    }

    private fun renderPeers() {
        val container = peerList ?: return
        container.removeAllViews()
        if (discoveredPeers.isEmpty()) {
            container.addView(label("No nearby DualNet device yet", 13f, muted, false))
            return
        }
        discoveredPeers.values.forEach { peer ->
            val row = LinearLayout(this).apply {
                orientation = LinearLayout.VERTICAL
                background = rounded(surface, 12, border)
                setPadding(dp(12), dp(9), dp(12), dp(9))
            }
            row.addView(label(peer.peerName, 15f, text, true))
            row.addView(label("${peer.host.hostAddress}:${peer.port}  •  discovered", 12f, muted, false))
            row.addView(label("New peers require fingerprint approval before private chat", 12f, accent, false))
            container.addView(row, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT).apply {
                bottomMargin = dp(8)
            })
        }
    }

    override fun onRequestPermissionsResult(requestCode: Int, permissions: Array<out String>, grantResults: IntArray) {
        super.onRequestPermissionsResult(requestCode, permissions, grantResults)
        if (requestCode == permissionRequestCode && grantResults.firstOrNull() == PackageManager.PERMISSION_GRANTED) {
            startLocalDiscovery()
        } else if (requestCode == permissionRequestCode) {
            discoveryStatus?.text = "Nearby Wi-Fi permission was not granted"
        }
    }

    private fun renderMessages(container: LinearLayout) {
        container.removeAllViews()
        val messages = store.listMessages(LOCAL_CONVERSATION)
        if (messages.isEmpty()) {
            container.addView(label("No messages yet", 14f, muted, false))
            return
        }
        messages.forEach { message ->
            val row = LinearLayout(this).apply {
                orientation = LinearLayout.VERTICAL
                background = rounded(raised, 12)
                setPadding(dp(12), dp(9), dp(12), dp(9))
            }
            row.addView(label(message.sender, 11f, accent, true))
            row.addView(label(message.body, 15f, text, false))
            row.addView(label(message.state.name.lowercase(), 10f, muted, false))
            container.addView(row, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT).apply {
                bottomMargin = dp(8)
            })
        }
    }

    private fun baseRoot() = LinearLayout(this).apply {
        orientation = LinearLayout.VERTICAL
        setBackgroundColor(this@ChatActivity.background)
        setPadding(dp(18), dp(14), dp(18), dp(12))
    }

    private fun field(hint: String, password: Boolean = false) = EditText(this).apply {
        this.hint = hint
        setHintTextColor(muted)
        setTextColor(this@ChatActivity.text)
        textSize = 15f
        setSingleLine(true)
        setPadding(dp(14), 0, dp(14), 0)
        background = rounded(surface, 14, border)
        if (password) inputType = android.text.InputType.TYPE_CLASS_TEXT or android.text.InputType.TYPE_TEXT_VARIATION_PASSWORD
    }

    private fun button(title: String, fill: Int, foreground: Int) = Button(this).apply {
        text = title
        isAllCaps = false
        textSize = 14f
        typeface = Typeface.DEFAULT_BOLD
        setTextColor(foreground)
        background = rounded(fill, 14)
        setOnClickListener { }
    }

    private fun label(value: String, size: Float, color: Int, bold: Boolean) = TextView(this).apply {
        text = value
        textSize = size
        setTextColor(color)
        if (bold) typeface = Typeface.DEFAULT_BOLD
        setPadding(0, dp(3), 0, dp(3))
    }

    private fun rounded(fill: Int, radius: Int, stroke: Int? = null) = GradientDrawable().apply {
        setColor(fill)
        cornerRadius = dp(radius).toFloat()
        stroke?.let { setStroke(dp(1), it) }
    }

    private fun space(size: Int) = android.widget.Space(this).apply {
        layoutParams = LinearLayout.LayoutParams(1, dp(size))
    }

    private fun dp(value: Int): Int = (value * resources.displayMetrics.density).toInt()

    override fun onDestroy() {
        peerManager?.stop()
        peerManager = null
        super.onDestroy()
    }

    private fun logout() {
        peerManager?.stop()
        peerManager = null
        getSharedPreferences(SESSION_PREFS, MODE_PRIVATE).edit().clear().apply()
        loggedInUser = null
        showAuth()
    }

    companion object {
        private const val LOCAL_CONVERSATION = "local-not-paired"
        private const val SESSION_PREFS = "dualnet_chat_session"
        private const val SESSION_USER = "username"
    }
}
