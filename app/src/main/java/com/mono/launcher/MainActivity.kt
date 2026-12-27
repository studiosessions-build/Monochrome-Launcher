package com.mono.launcher

import android.app.Activity
import android.content.*
import android.graphics.*
import android.graphics.drawable.Drawable
import android.os.Bundle
import android.text.Editable
import android.text.TextWatcher
import android.text.format.DateFormat
import android.view.*
import android.widget.*
import java.util.Date

data class App(val name: String, val pkg: String, val cls: String, val icon: Drawable)

class DotClock(c: Context) : View(c) {
    private val glyphs = mapOf(
        '0' to "111101101101111", '1' to "010110010010111", '2' to "111001111100111",
        '3' to "111001111001111", '4' to "101101111001001", '5' to "111100111001111",
        '6' to "111100111101111", '7' to "111001001001001", '8' to "111101111101111",
        '9' to "111101111001111", ':' to "000010000010000")
    private val paint = Paint(Paint.ANTI_ALIAS_FLAG)
    var time = ""
        set(v) { field = v; contentDescription = v; invalidate() }

    override fun onDraw(canvas: Canvas) {
        val step = width / 20f
        time.forEachIndexed { i, ch ->
            paint.color = if (ch == ':') Color.RED else Color.WHITE
            glyphs[ch]?.forEachIndexed { n, bit ->
                if (bit == '1') canvas.drawCircle(
                    (i * 4 + n % 3 + .5f) * step, (n / 3 + .5f) * step, step * .4f, paint)
            }
        }
    }
}

class MainActivity : Activity() {
    private var apps = listOf<App>()
    private var query = ""
    private var inDrawer = false
    private lateinit var clock: DotClock
    private lateinit var date: TextView
    private lateinit var dock: GridLayout
    private var list: GridLayout? = null
    private val prefs by lazy { getSharedPreferences("mono", MODE_PRIVATE) }
    private val tick = object : BroadcastReceiver() {
        override fun onReceive(c: Context, i: Intent) = updateClock()
    }

    private fun dp(v: Int) = (v * resources.displayMetrics.density).toInt()

    override fun onCreate(b: Bundle?) {
        super.onCreate(b)
        window.statusBarColor = Color.BLACK
        window.navigationBarColor = Color.BLACK
        showHome()
    }

    override fun onStart() {
        super.onStart()
        registerReceiver(tick, IntentFilter(Intent.ACTION_TIME_TICK))
    }
    override fun onStop() { unregisterReceiver(tick); super.onStop() }
    override fun onResume() { super.onResume(); updateClock(); loadApps() }
    override fun onNewIntent(i: Intent) { super.onNewIntent(i); showHome() }
    @Deprecated("Deprecated in Java")
    override fun onBackPressed() { if (inDrawer) showHome() }

    private fun loadApps() = Thread {
        val main = Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_LAUNCHER)
        val found = packageManager.queryIntentActivities(main, 0)
            .filter { it.activityInfo.packageName != packageName }
            .map { App(it.loadLabel(packageManager).toString(), it.activityInfo.packageName,
                it.activityInfo.name, it.loadIcon(packageManager)) }
            .sortedBy { it.name.lowercase() }
        runOnUiThread { apps = found; fill() }
    }.start()

    private fun updateClock() {
        val pattern = if (DateFormat.is24HourFormat(this)) "HH:mm" else "hh:mm"
        clock.time = DateFormat.format(pattern, Date()).toString()
        date.text = DateFormat.format("EEEE, d MMMM", Date()).toString().uppercase()
    }

    private fun label(s: String, size: Float) = TextView(this).apply {
        text = s; textSize = size; typeface = Typeface.MONOSPACE; setTextColor(Color.WHITE)
    }

    private fun column() = LinearLayout(this).apply {
        orientation = LinearLayout.VERTICAL
        setBackgroundColor(Color.BLACK)
        setPadding(dp(24), dp(32), dp(24), dp(16))
    }

    private fun showHome() {
        inDrawer = false; query = ""; list = null
        var startY = 0f
        val root = column()
        clock = DotClock(this)
        date = label("", 14f)
        dock = GridLayout(this).apply { columnCount = 4 }
        root.addView(clock, LinearLayout.LayoutParams(-1, dp(100)))
        root.addView(date)
        root.addView(View(this), LinearLayout.LayoutParams(-1, 0, 1f))
        root.addView(dock)
        root.addView(label("● ALL APPS", 14f).apply {
            gravity = Gravity.CENTER; setPadding(0, dp(20), 0, dp(12))
            setOnClickListener { showDrawer() }
        }, LinearLayout.LayoutParams(-1, -2))
        root.setOnTouchListener { _, e ->
            if (e.action == MotionEvent.ACTION_DOWN) startY = e.y
            if (e.action == MotionEvent.ACTION_UP && startY - e.y > dp(80)) showDrawer()
            true
        }
        setContentView(root)
        updateClock(); fill()
    }

    private fun showDrawer() {
        inDrawer = true
        val root = column()
        val search = EditText(this).apply {
            hint = "SEARCH"; isSingleLine = true; typeface = Typeface.MONOSPACE
            addTextChangedListener(object : TextWatcher {
                override fun beforeTextChanged(s: CharSequence?, a: Int, b: Int, c: Int) {}
                override fun onTextChanged(s: CharSequence?, a: Int, b: Int, c: Int) {}
                override fun afterTextChanged(s: Editable?) { query = s.toString(); fill() }
            })
        }
        list = GridLayout(this).apply { columnCount = 4 }
        root.addView(search)
        root.addView(ScrollView(this).apply { addView(list) })
        setContentView(root)
        fill()
    }

    private fun fill() {
        val pins = prefs.getStringSet("pins", emptySet())!!
        val target = if (inDrawer) list ?: return else dock
        val shown = if (inDrawer) apps.filter { it.name.contains(query, true) }
            else apps.filter { it.pkg + "/" + it.cls in pins }
        target.removeAllViews()
        shown.forEach { target.addView(tile(it)) }
    }

    private fun tile(app: App) = LinearLayout(this).apply {
        orientation = LinearLayout.VERTICAL
        gravity = Gravity.CENTER_HORIZONTAL
        setPadding(dp(4), dp(12), dp(4), dp(8))
        layoutParams = ViewGroup.LayoutParams((resources.displayMetrics.widthPixels - dp(48)) / 4, -2)
        addView(ImageView(context).apply {
            setImageDrawable(app.icon)
            colorFilter = ColorMatrixColorFilter(ColorMatrix().apply { setSaturation(0f) })
        }, LinearLayout.LayoutParams(dp(52), dp(52)))
        addView(label(app.name, 11f).apply {
            isSingleLine = true; gravity = Gravity.CENTER
            ellipsize = android.text.TextUtils.TruncateAt.END
        })
        setOnClickListener {
            startActivity(Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_LAUNCHER)
                .setClassName(app.pkg, app.cls).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
        }
        setOnLongClickListener { togglePin(app); true }
    }

    private fun togglePin(app: App) {
        val key = app.pkg + "/" + app.cls
        val pins = prefs.getStringSet("pins", emptySet())!!.toMutableSet()
        val msg = when {
            pins.remove(key) -> "Unpinned"
            pins.size >= 8 -> "Home is full (8 apps)"
            else -> { pins.add(key); "Pinned to home" }
        }
        prefs.edit().putStringSet("pins", pins).apply()
        Toast.makeText(this, msg, Toast.LENGTH_SHORT).show()
        fill()
    }
}
