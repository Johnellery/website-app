package com.ellery.finder

import android.app.Activity
import android.content.Intent
import android.graphics.Color
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.provider.Settings
import android.view.Gravity
import android.view.View
import android.widget.*

class MainActivity : Activity() {
    private var status = ""
    private var editing = ""                       // the own list being edited ("" = a new one)
    override fun onCreate(b: Bundle?) {
        super.onCreate(b)
        if (checkSelfPermission(android.Manifest.permission.CAMERA) != android.content.pm.PackageManager.PERMISSION_GRANTED)
            requestPermissions(arrayOf("android.permission.POST_NOTIFICATIONS", android.Manifest.permission.CAMERA), 2)
        build()
    }

    private var shownOn = false
    private var scroll: ScrollView? = null
    private var animated = false
    private var wheelOpen = false
    /** Redraws this screen and the floating buttons with the new look. */
    private fun restyle() { build(); FloatService.me?.restyle() }
    override fun onResume() { super.onResume(); if (shownOn != (AutoType.me != null)) build() }     // refresh the ON / OFF line

    private fun build() {
        shownOn = AutoType.me != null
        val pal = Ui.pal(this); val acc = Ui.accent(this); val sz = if (Ui.big(this)) 1.15f else 1f
        fun dp(v: Int) = Ui.dp(this, v)
        window.statusBarColor = pal.bg; window.navigationBarColor = pal.bg
        if (Build.VERSION.SDK_INT >= 23) window.decorView.systemUiVisibility = if (pal.light) View.SYSTEM_UI_FLAG_LIGHT_STATUS_BAR else 0
        val root = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL; setPadding(dp(20), dp(56), dp(20), dp(32)) }
        fun label(t: String, size: Float, color: Int, bold: Boolean = false) = TextView(this).apply {
            text = t; textSize = size * sz; setTextColor(color); if (bold) setTypeface(typeface, android.graphics.Typeface.BOLD) }
        fun pill(t: String, filled: Boolean, f: () -> Unit) = TextView(this).apply {
            text = t; textSize = 16f * sz; gravity = Gravity.CENTER; setPadding(dp(16), dp(16), dp(16), dp(16))
            setTextColor(if (filled) Color.WHITE else pal.text); background = Ui.round(if (filled) acc else pal.pill, dp(40).toFloat()); setOnClickListener { postDelayed({ f() }, 220) }; magnet(this) }
        fun card(): LinearLayout = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL; setPadding(dp(20), dp(18), dp(20), dp(18)); background = Ui.round(pal.card, dp(24).toFloat()) }
        fun section(t: String) = label(t, 24f, pal.text).apply { setPadding(dp(4), dp(28), 0, dp(10)) }
        fun row(vararg v: View) = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL; v.forEachIndexed { i, x -> addView(x, LinearLayout.LayoutParams(0, -2, 1f).apply { if (i > 0) leftMargin = dp(10) }) } }
        fun toggle(t: String, on: Boolean, f: (Boolean) -> Unit) = LinearLayout(this).apply {
            gravity = Gravity.CENTER_VERTICAL; setPadding(0, dp(14), 0, dp(14))
            addView(label(t, 17f, pal.text), LinearLayout.LayoutParams(0, -2, 1f))
            addView(StretchSwitch(this@MainActivity, on, acc, f))
        }

        root.addView(label("Ellery", 38f, pal.text))
        root.addView(label("Find your customers in Meta Business Suite", 16f, pal.sub).apply { setPadding(0, dp(2), 0, dp(18)) })
        root.addView(row(
            pill("Start bubble", true) {
                when {
                    !Api.paired(this) -> { status = "Paste and save your code first."; build() }
                    !Settings.canDrawOverlays(this) -> { status = "Allow display over other apps first."; build() }
                    else -> { val i = Intent(this, FloatService::class.java); if (Build.VERSION.SDK_INT >= 26) startForegroundService(i) else startService(i); status = "Bubble started. Open Meta Business Suite."; build() }
                }
            },
            pill("Stop bubble", false) { stopService(Intent(this, FloatService::class.java)); status = "Bubble stopped."; build() }))
        if (status.isNotEmpty()) root.addView(label(status, 14f, acc).apply { setPadding(dp(6), dp(12), 0, 0) })

        root.addView(section("Connect"))
        val code = EditText(this).apply { hint = "Paste the code from the website"; setHintTextColor(pal.sub); setTextColor(pal.text); minLines = 3; gravity = Gravity.TOP
            setPadding(dp(14), dp(12), dp(14), dp(12)); background = Ui.round(pal.pill, dp(18).toFloat()); textSize = 14f * sz }
        root.addView(card().apply {
            addView(label(if (Api.paired(this@MainActivity)) "Paired. Paste a new code to replace it." else "On the PC open your site's Phone app page and make a code.", 15f, pal.sub).apply { setPadding(0, 0, 0, dp(12)) })
            addView(code)
            addView(pill("Save code", false) { status = if (Api.save(this@MainActivity, code.text.toString())) "Paired." else "That code is not valid."; build() },
                LinearLayout.LayoutParams(-1, -2).apply { topMargin = dp(12) })
        })

        root.addView(section("Permissions"))
        root.addView(card().apply {
            addView(label(if (AutoType.me != null) "Auto-type is ON" else "Auto-type is OFF", 17f, if (AutoType.me != null) acc else 0xFFF08A24.toInt()))
            addView(label("If it keeps switching off: allow the app to run in the background, and do not force stop it. If Android shows it On but this says OFF, turn it off and on again.", 13f, pal.sub).apply { setPadding(0, dp(4), 0, 0) })
            addView(pill("Keep app running (battery)", false) {
                try { startActivity(Intent(Settings.ACTION_REQUEST_IGNORE_BATTERY_OPTIMIZATIONS, Uri.parse("package:$packageName"))) }
                catch (e: Exception) { startActivity(Intent(Settings.ACTION_IGNORE_BATTERY_OPTIMIZATION_SETTINGS)) }
            }, LinearLayout.LayoutParams(-1, -2).apply { topMargin = dp(10) })
        }, LinearLayout.LayoutParams(-1, -2).apply { bottomMargin = dp(10) })
        root.addView(card().apply {
            addView(label("Show the bubble over other apps", 17f, pal.text))
            addView(pill("Allow display over apps", false) { startActivity(Intent(Settings.ACTION_MANAGE_OVERLAY_PERMISSION, Uri.parse("package:$packageName"))) }.apply { setPadding(dp(16), dp(14), dp(16), dp(14)) },
                LinearLayout.LayoutParams(-1, -2).apply { topMargin = dp(10); bottomMargin = dp(18) })
            addView(label("Type the name for me (optional)", 17f, pal.text))
            addView(label("Turn on \"Ellery Finder auto-type\". Without it the name is copied and you paste it.", 13f, pal.sub).apply { setPadding(0, dp(2), 0, 0) })
            addView(pill("Open accessibility settings", false) { startActivity(Intent(Settings.ACTION_ACCESSIBILITY_SETTINGS)) }.apply { setPadding(dp(16), dp(14), dp(16), dp(14)) },
                LinearLayout.LayoutParams(-1, -2).apply { topMargin = dp(10) })
        })

        root.addView(section("Settings"))
        root.addView(card().apply {
            addView(label("Theme", 17f, pal.text).apply { setPadding(0, 0, 0, dp(10)) })
            val names = listOf("Black", "Glass dark", "Glass light")
            addView(GlideTabs(this@MainActivity, names, Ui.theme(this@MainActivity), acc, pal.pill, pal.text) { i -> Ui.setTheme(this@MainActivity, i); FloatService.me?.restyle(); root.postDelayed({ build() }, 400) })
            addView(label("Color", 17f, pal.text).apply { setPadding(0, dp(22), 0, dp(10)) })
            val dots = LinearLayout(this@MainActivity).apply {
                Ui.colors.forEachIndexed { i, c ->
                    addView(View(this@MainActivity).apply {
                        background = android.graphics.drawable.GradientDrawable().apply { shape = android.graphics.drawable.GradientDrawable.OVAL; setColor(c)
                            if (Ui.custom(this@MainActivity) == null && Ui.color(this@MainActivity) == i) setStroke(dp(4), pal.text) }
                        setOnClickListener { Ui.setColor(this@MainActivity, i); restyle() } }, LinearLayout.LayoutParams(dp(48), dp(48)).apply { rightMargin = dp(14) })
                }
            }
            addView(android.widget.HorizontalScrollView(this@MainActivity).apply { isHorizontalScrollBarEnabled = false; addView(dots) })
            addView(pill(if (wheelOpen) "Close color wheel" else "Pick any color", false) { wheelOpen = !wheelOpen; build() },
                LinearLayout.LayoutParams(-1, -2).apply { topMargin = dp(12) })
            if (wheelOpen) addView(ColorWheel(this@MainActivity, acc) { Ui.setCustom(this@MainActivity, it); restyle() },
                LinearLayout.LayoutParams(dp(240), dp(240)).apply { topMargin = dp(14); gravity = Gravity.CENTER_HORIZONTAL })
            addView(toggle("Bigger text", Ui.big(this@MainActivity)) { Ui.setBig(this@MainActivity, it); restyle() })
            addView(toggle("Vibrate on tap", Ui.vibrate(this@MainActivity)) { Ui.setVibrate(this@MainActivity, it) })
            addView(toggle("Search by first and last name only", Ui.flag(this@MainActivity, "short", true)) { Ui.setFlag(this@MainActivity, "short", it) })
            addView(toggle("Type the name when I tap it", Ui.flag(this@MainActivity, "auto", true)) { Ui.setFlag(this@MainActivity, "auto", it) })
            addView(toggle("Copy the order message when I tap a name", Ui.flag(this@MainActivity, "msg", true)) { Ui.setFlag(this@MainActivity, "msg", it) })
        })

        root.addView(section("Floating buttons"))
        fun setting(t: String, key: String, def: Boolean) = toggle(t, Ui.flag(this@MainActivity, key, def)) { Ui.setFlag(this@MainActivity, key, it); FloatService.me?.applyStyle() }
        root.addView(card().apply {
            addView(setting("Show Next button", "btnNext", true))
            addView(setting("Show Message button", "btnMail", true))
            addView(setting("Show QR button", "btnQr", true))
            addView(setting("Small buttons", "small", false))
            addView(setting("See-through buttons", "faded", false))
            addView(setting("Hide outside Facebook apps", "hide", true))
            addView(setting("Open the first result by itself", "open", false))
            addView(label("Hiding and opening need auto-type on. Always check the right chat opened before you send.", 13f, pal.sub))
        })

        root.addView(section("Backup"))
        fun work(start: String, job: () -> String) { status = start; build(); Thread { val r = try { job() } catch (e: Exception) { e.message ?: "Failed" }; runOnUiThread { status = r; build() } }.start() }
        root.addView(card().apply {
            addView(label("Saves your lists, ticks, messages and settings to your website. The result shows at the top.", 13f, pal.sub).apply { setPadding(0, 0, 0, dp(10)) })
            val up = ProgressButton(this@MainActivity, "Back up now", acc, pal.pill)
            up.setOnClickListener {
                up.start()
                Thread { val r = try { Api.backup(this@MainActivity); "Backup saved \u2713" } catch (e: Exception) { e.message ?: "Failed" }
                    runOnUiThread { up.finish(if (r.length > 30) "Failed, try again" else r); if (r.length > 30) Toast.makeText(this@MainActivity, r, Toast.LENGTH_LONG).show() } }.start()
            }
            addView(up, LinearLayout.LayoutParams(-1, -2))
            addView(HoldButton(this@MainActivity, "Hold to restore", pal.text, pal.pill) {
                work("Restoring…") { Ui.restore(this@MainActivity, Api.get(this@MainActivity, "action=backup_load").getJSONObject("data")); runOnUiThread { FloatService.me?.restyle() }; "Restored." } },
                LinearLayout.LayoutParams(-1, -2).apply { topMargin = dp(10) })
        })

        root.addView(section("My lists"))
        val listName = EditText(this).apply { hint = "List name, e.g. Old customers"; setHintTextColor(pal.sub); setTextColor(pal.text); setText(editing); setSingleLine()
            setPadding(dp(14), dp(12), dp(14), dp(12)); background = Ui.round(pal.pill, dp(18).toFloat()); textSize = 15f * sz }
        val listText = EditText(this).apply { hint = "One customer per line\nMaria Santos = 1250\nJuan Cruz"; setHintTextColor(pal.sub); setTextColor(pal.text); setText(Lists.text(this@MainActivity, editing)); minLines = 6; gravity = Gravity.TOP
            setPadding(dp(14), dp(12), dp(14), dp(12)); background = Ui.round(pal.pill, dp(18).toFloat()); textSize = 14f * sz }
        root.addView(card().apply {
            Lists.names(this@MainActivity).forEach { n ->
                addView(pill("${Lists.MARK}$n (${Lists.customers(this@MainActivity, n).size})", editing == n) { editing = n; build() }, LinearLayout.LayoutParams(-1, -2).apply { bottomMargin = dp(8) })
            }
            addView(listName)
            addView(listText, LinearLayout.LayoutParams(-1, -2).apply { topMargin = dp(8) })
            addView(row(
                pill("Save list", true) {
                    val n = listName.text.toString().trim()
                    if (n.isEmpty()) status = "Give the list a name."
                    else {
                        if (editing.isNotEmpty() && editing != n) Lists.delete(this@MainActivity, editing)     // renamed
                        Lists.save(this@MainActivity, n, listText.text.toString()); editing = n; status = "Saved \"$n\"."
                    }
                    build()
                },
                pill("New list", false) { editing = ""; status = ""; build() }), LinearLayout.LayoutParams(-1, -2).apply { topMargin = dp(12) })
            if (editing.isNotEmpty()) addView(HoldButton(this@MainActivity, "Hold to delete this list", pal.text, pal.pill) { Lists.delete(this@MainActivity, editing); editing = ""; build() },
                LinearLayout.LayoutParams(-1, -2).apply { topMargin = dp(8) })
        })

        root.addView(section("Messages"))
        val cur = Ui.slot(this)
        fun field(v: String, lines: Int) = EditText(this).apply { setText(v); setTextColor(pal.text); minLines = lines; gravity = Gravity.TOP
            setPadding(dp(14), dp(12), dp(14), dp(12)); background = Ui.round(pal.pill, dp(18).toFloat()); textSize = 13f * sz }
        val slotName = field(Ui.slotName(this, cur), 1).apply { setSingleLine() }
        val tpl = field(Ui.slotText(this, cur), 7)
        root.addView(card().apply {
            addView(label("Tap the one you want to use. {total} becomes the customer's total.", 13f, pal.sub).apply { setPadding(0, 0, 0, dp(10)) })
            for (i in 0..3) addView(pill((if (i == cur) "\u2713 " else "") + Ui.slotName(this@MainActivity, i), i == cur) { Ui.setSlot(this@MainActivity, i); status = ""; build() },
                LinearLayout.LayoutParams(-1, -2).apply { bottomMargin = dp(8) })
            addView(slotName)
            addView(tpl, LinearLayout.LayoutParams(-1, -2).apply { topMargin = dp(8) })
            addView(row(
                pill("Save message", true) { Ui.saveSlot(this@MainActivity, cur, slotName.text.toString().trim(), tpl.text.toString()); status = "Message saved."; build() },
                pill("Original", false) { Ui.resetSlot(this@MainActivity, cur); status = "Original restored."; build() }),
                LinearLayout.LayoutParams(-1, -2).apply { topMargin = dp(12) })
        })
        // keep the same scroll view and only swap what is inside, so the page does not flash or jump
        val sv = scroll ?: ScrollView(this).also { scroll = it; setContentView(it) }
        sv.setBackgroundColor(pal.bg); sv.removeAllViews(); sv.addView(root)
        if (!animated) { animated = true; for (i in 0 until root.childCount) Ui.popIn(root.getChildAt(i), dp(24).toFloat(), i * 35L) }
    }
}
