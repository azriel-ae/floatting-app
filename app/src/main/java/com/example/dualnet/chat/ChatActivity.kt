package com.example.dualnet.chat

import android.app.Activity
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
    private val background = Color.rgb(11, 15, 20)
    private val surface = Color.rgb(18, 25, 34)
    private val raised = Color.rgb(24, 35, 49)
    private val border = Color.rgb(38, 52, 67)
    private val text = Color.rgb(243, 247, 251)
    private val muted = Color.rgb(145, 164, 183)
    private val accent = Color.rgb(94, 208, 194)

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        store = LocalAccountStore(this)
        showAuth()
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
        root.addView(header)
        root.addView(label("Local history is ready. Pair a peer before sending private messages over the network.", 13f, muted, false))
        root.addView(space(12))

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
        pair.setOnClickListener { startActivity(android.content.Intent(this, PairingActivity::class.java)) }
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
        val send = button("Save message", accent, background)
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

    companion object { private const val LOCAL_CONVERSATION = "local-not-paired" }
}
