package com.blupie.app.platform.workers

import android.content.BroadcastReceiver
import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.content.Intent
import android.widget.Toast

class PayAssistActionReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        val value = intent.getStringExtra(EXTRA_CLIP_VALUE)?.trim()?.takeIf { it.isNotEmpty() } ?: return
        val label = intent.getStringExtra(EXTRA_CLIP_LABEL).orEmpty().ifBlank { "UPI Payment" }
        val clipboard = context.getSystemService(Context.CLIPBOARD_SERVICE) as? ClipboardManager ?: return
        clipboard.setPrimaryClip(ClipData.newPlainText(label, value))
        Toast.makeText(context, "Copied $value", Toast.LENGTH_SHORT).show()
    }

    companion object {
        const val ACTION_COPY_VALUE = "com.blupie.app.ACTION_COPY_PAY_ASSIST_VALUE"
        const val EXTRA_CLIP_LABEL = "extra_clip_label"
        const val EXTRA_CLIP_VALUE = "extra_clip_value"
    }
}

