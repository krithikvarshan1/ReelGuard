package dev.reelguard.fixture

import android.app.Activity
import android.content.Intent
import android.graphics.Color
import android.os.Bundle
import android.os.SystemClock
import android.view.Gravity
import android.widget.Button
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextView

/** Synthetic UI only. No real accounts, Internet permission or device data. */
class FeedActivity : Activity() {
    private lateinit var feed: ScrollView
    private var run = 0
    private fun openViewer() = startActivity(Intent(this, ViewerActivity::class.java))

    override fun onCreate(state: Bundle?) {
        super.onCreate(state)
        val root = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(0, 120, 0, 100)
        }
        val rows = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
        repeat(80) { i ->
            rows.addView(TextView(this).apply {
                text = "Sample post ${i + 1}   ·   Open viewer"
                textSize = 19f
                gravity = Gravity.CENTER
                setBackgroundColor(if (i % 2 == 0) Color.WHITE else 0xffd8f6e9.toInt())
                setOnClickListener { openViewer() }
            }, -1, 370)
        }
        feed = ScrollView(this).apply { addView(rows) }
        root.addView(feed, LinearLayout.LayoutParams(-1, 0, 1f))
        val bar = LinearLayout(this)
        listOf("Home", "Reels", "Explore", "Profile").forEachIndexed { i, label ->
            bar.addView(Button(this).apply {
                text = label
                contentDescription = label
                if (i == 0) { id = R.id.feed_tab; isSelected = true }
                if (i == 1) { id = R.id.clips_tab; setOnClickListener { openViewer() } }
            }, LinearLayout.LayoutParams(0, 160, 1f))
        }
        root.addView(bar, -1, 160)
        setContentView(root)
        play(intent)
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        play(intent)
    }

    private fun play(intent: Intent) {
        val id = ++run
        feed.scrollTo(0, 0)
        if (!intent.getBooleanExtra("scroll", false)) return
        feed.postDelayed({
            val start = SystemClock.uptimeMillis()
            feed.postOnAnimation(object : Runnable {
                override fun run() {
                    val elapsed = SystemClock.uptimeMillis() - start
                    if (id != run || elapsed >= 12_000) return
                    feed.scrollTo(0, elapsed.toInt() * 2)
                    feed.postOnAnimation(this)
                }
            })
        }, 500)
    }
}

class ViewerActivity : Activity() {
    override fun onCreate(state: Bundle?) {
        super.onCreate(state)
        setContentView(TextView(this).apply {
            id = R.id.clips_viewer_container
            contentDescription = "Reels viewer"
            text = "Synthetic viewer"
            gravity = Gravity.CENTER
        })
    }
}
