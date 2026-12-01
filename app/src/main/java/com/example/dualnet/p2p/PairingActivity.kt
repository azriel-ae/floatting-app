package com.example.dualnet.p2p

import android.app.Activity
import android.graphics.Color
import android.graphics.Typeface
import android.graphics.drawable.GradientDrawable
import android.os.Bundle
import android.view.ViewGroup
import android.widget.Button
import android.widget.EditText
import android.widget.LinearLayout
import android.widget.TextView
import android.widget.Toast
import com.example.dualnet.chat.LocalAccountStore

class PairingActivity : Activity() {
    private lateinit var store: LocalAccountStore
    private val background = Color.rgb(11, 15, 20)
    private val surface = Color.rgb(18, 25, 34)
    private val border = Color.rgb(38, 52, 67)
    private val text = Color.rgb(243, 247, 251)
    private val muted = Color.rgb(145, 164, 183)
    private val accent = Color.rgb(94, 208, 194)

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        store = LocalAccountStore(this)
        val root = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setBackgroundColor(this@PairingActivity.background)
            setPadding(dp(18), dp(16), dp(18), dp(14))
        }
        root.addView(label("PAIR DEVICE", 22f, text, true))
        root.addView(label("Paste a signed invite exchanged directly with the other device.", 14f, muted, false))
        root.addView(space(16))
        val payload = EditText(this).apply {
            hint = "Pairing payload"
            setHintTextColor(muted)
            setTextColor(this@PairingActivity.text)
            gravity = android.view.Gravity.TOP
            minLines = 5
            setPadding(dp(14), dp(12), dp(14), dp(12))
            background = rounded(surface, 14, border)
        }
        root.addView(payload, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, dp(150)))
        root.addView(space(10))
        val result = label("No invite checked", 13f, muted, false)
        root.addView(result)
        root.addView(space(10))
        val check = button("Check invite", accent, background)
        root.addView(check, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, dp(48)))
        setContentView(root)

        check.setOnClickListener {
            val invite = runCatching { PairingInvite.parse(payload.text.toString().trim()) }.getOrElse {
                result.text = "Invalid or expired invite: ${it.message ?: "unknown error"}"
                result.setTextColor(Color.rgb(243, 185, 95))
                return@setOnClickListener
            }
            if (!invite.isAuthenticated()) {
                result.text = "Legacy invite rejected: it has no signed device identity."
                result.setTextColor(Color.rgb(243, 185, 95))
                return@setOnClickListener
            }
            result.text = "Fingerprint:\n${invite.deviceId}\n\nEndpoint: ${invite.host}:${invite.port}\n\nApprove only if this fingerprint matches the other device."
            result.setTextColor(text)
            check.text = "Approve this peer"
            check.setOnClickListener {
                if (store.approvePeer(invite.deviceId, invite.publicKeyBase64, invite.host, invite.port)) {
                    Toast.makeText(this, "Peer approved and stored locally", Toast.LENGTH_LONG).show()
                    finish()
                } else {
                    Toast.makeText(this, "Could not store peer", Toast.LENGTH_LONG).show()
                }
            }
        }
    }

    private fun label(value: String, size: Float, color: Int, bold: Boolean) = TextView(this).apply {
        text = value
        textSize = size
        setTextColor(color)
        if (bold) typeface = Typeface.DEFAULT_BOLD
        setPadding(0, dp(3), 0, dp(3))
    }

    private fun button(title: String, fill: Int, foreground: Int) = Button(this).apply {
        text = title
        isAllCaps = false
        textSize = 14f
        typeface = Typeface.DEFAULT_BOLD
        setTextColor(foreground)
        background = rounded(fill, 14)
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
}
