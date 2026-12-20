package com.rchdliang.copymanga_neo.multiplatform

import android.app.Activity
import android.content.Intent
import android.os.Bundle
import android.widget.Toast
import com.rchdliang.copymanga_neo.multiplatform.app.parseExternalLink

class ExternalLinkActivity : Activity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        val raw = when (intent.action) {
            Intent.ACTION_VIEW -> intent.dataString
            Intent.ACTION_SEND -> intent.getStringExtra(Intent.EXTRA_TEXT)
                ?.takeIf { it.isNotBlank() }
                ?: intent.getStringExtra(Intent.EXTRA_SUBJECT)
            else -> null
        }
        val link = raw?.let(::parseExternalLink)
        if (link == null) {
            Toast.makeText(this, "无法识别的拷贝漫画链接", Toast.LENGTH_SHORT).show()
        }
        startActivity(
            Intent(this, AndroidSharedActivity::class.java).apply {
                action = if (link != null) OPEN_LINK else Intent.ACTION_MAIN
                link?.let {
                    putExtra(EXTRA_KIND, it.kind)
                    putExtra(EXTRA_PATH, it.path)
                }
                addFlags(
                    Intent.FLAG_ACTIVITY_NEW_TASK or
                        Intent.FLAG_ACTIVITY_CLEAR_TOP or
                        Intent.FLAG_ACTIVITY_SINGLE_TOP
                )
            }
        )
        finish()
    }

    companion object {
        const val OPEN_LINK = "com.rchdliang.copymanga_neo.OPEN_LINK"
        const val EXTRA_KIND = "linkKind"
        const val EXTRA_PATH = "linkPath"
    }
}
