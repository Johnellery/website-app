package com.ellery.finder

import android.app.*
import android.content.*
import android.graphics.*
import android.graphics.drawable.GradientDrawable
import android.os.*
import android.provider.Settings
import android.view.*
import android.widget.*

class FloatService : Service() {
    private lateinit var wm: WindowManager
    private lateinit var bubble: ImageView
    private lateinit var panel: LinearLayout
    private lateinit var list: LinearLayout
    private lateinit var title: TextView
    private lateinit var warn: TextView
    companion object { var me: FloatService? = null }

    /** Setting "Hide outside Meta": the floating buttons only show over Facebook, Messenger and Business Suite. */
    fun appInFront(meta: Boolean) {
        val show = meta || !Ui.flag(this, "hide", true)
        stack.visibility = if (show) View.VISIBLE else View.GONE
        if (!show) { panel.visibility = View.GONE; hideChip() }
    }

    private lateinit var stackLp: WindowManager.LayoutParams

    /** Rebuilds the floating buttons and list with the current theme and color, keeping their place. */
    fun restyle() {
        val wasOpen = panel.visibility == View.VISIBLE
        val shown = stack.visibility
        val x = stackLp.x; val y = stackLp.y
        closeSearch(); hideChip()
        wm.removeView(stack); wm.removeView(panel)
        buildBubble(); buildPanel(); buildPills(); applyStyle()
        stackLp.x = x; stackLp.y = y; wm.updateViewLayout(stack, stackLp)
        stack.visibility = shown
        if (admin.isNotEmpty()) render()
        panel.visibility = if (wasOpen) View.VISIBLE else View.GONE
    }

    /** Which buttons are shown, their size and how see-through they are. */
    fun applyStyle() {
        val small = Ui.flag(this, "small", false)
        val keys = arrayOf("btnNext", "btnMail", "btnQr")
        for (i in 0 until stack.childCount) {
            val v = stack.getChildAt(i)
            if (i > 0) v.visibility = if (Ui.flag(this, keys[i - 1], true)) View.VISIBLE else View.GONE
            val size = dp(if (i == 0) (if (small) 46 else 56) else (if (small) 38 else 48))
            v.layoutParams = (v.layoutParams as LinearLayout.LayoutParams).apply { width = size; height = size }
            val pad = dp(if (small) 9 else if (i == 0) 14 else 12)
            v.setPadding(pad, pad, pad, pad)
        }
        stack.alpha = if (Ui.flag(this, "faded", false)) 0.6f else 1f
        if (!Ui.flag(this, "hide", true)) stack.visibility = View.VISIBLE
    }

    private fun openResult(term: String, c: Customer, tries: Int) {
        ui.postDelayed({
            if (current !== c) return@postDelayed                    // another customer was picked meanwhile
            if (AutoType.me?.openResult(term) == true) Toast.makeText(this, "Opened $term. Check it is the right person.", Toast.LENGTH_SHORT).show()
            else if (tries > 1) openResult(term, c, tries - 1)
        }, 1300)
    }

    private var closedAt = 0L
    private var query = ""
    private var fresh = false                     // the next render fades its rows in
    private lateinit var menu: LinearLayout
    private lateinit var field: EditText
    private lateinit var findBtn: TextView
    private lateinit var panelLp: WindowManager.LayoutParams
    private var loadedAt = 0L
    private var resetAt = 0L
    private var show = 0                              // 0 = not paid yet, 1 = paid, 2 = everyone
    private lateinit var msgBtn: TextView
    private lateinit var showBtn: TextView
    private var serverAdmins: org.json.JSONArray? = null
    private var current: Customer? = null          // the customer picked last: the message button uses it
    private lateinit var stack: LinearLayout         // bubble + Next + Message, dragged together
    private lateinit var adminRow: LinearLayout
    val ui = Handler(Looper.getMainLooper())
    private var admin = ""
    private lateinit var glass: LiquidGlass           // how much of the list is paid
    private var adminName = ""                       // the name shown on the chosen pill
    private var customers: List<Customer> = emptyList()
    private val prefs by lazy { getSharedPreferences("done", MODE_PRIVATE) }
    private fun dp(v: Int) = (v * resources.displayMetrics.density).toInt()
    private val type = WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY
    private val flags = WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE or WindowManager.LayoutParams.FLAG_LAYOUT_NO_LIMITS

    override fun onBind(i: Intent?): IBinder? = null

    override fun onCreate() {
        super.onCreate()
        val ch = "finder"
        (getSystemService(NOTIFICATION_SERVICE) as NotificationManager).createNotificationChannel(NotificationChannel(ch, "Finder bubble", NotificationManager.IMPORTANCE_LOW))
        val note = Notification.Builder(this, ch).setContentTitle("Ellery Finder is running").setSmallIcon(R.drawable.ic_search).build()
        var types = 0
        if (Build.VERSION.SDK_INT >= 34) types = android.content.pm.ServiceInfo.FOREGROUND_SERVICE_TYPE_SPECIAL_USE
        if (Build.VERSION.SDK_INT >= 30 && checkSelfPermission(android.Manifest.permission.CAMERA) == android.content.pm.PackageManager.PERMISSION_GRANTED)
            types = types or android.content.pm.ServiceInfo.FOREGROUND_SERVICE_TYPE_CAMERA       // lets the floating scanner use the camera
        if (Build.VERSION.SDK_INT >= 30 && types != 0) startForeground(1, note, types) else startForeground(1, note)
        wm = getSystemService(WINDOW_SERVICE) as WindowManager
        buildBubble(); buildPanel(); loadAdmins()
        me = this; applyStyle()
    }

    private fun round(c: Int, r: Int) = GradientDrawable().apply { setColor(c); cornerRadius = dp(r).toFloat() }

    /** A tap outside the list already closed it a moment ago, so the tap on the bubble must not open it again. */
    private fun togglePanel() {
        if (SystemClock.uptimeMillis() - closedAt < 600) return
        if (panel.visibility == View.VISIBLE) { closeSearch(); panel.visibility = View.GONE; return }
        warn.visibility = if (AutoType.me == null) View.VISIBLE else View.GONE
        if (SystemClock.uptimeMillis() - loadedAt > 30_000) loadAdmins() else buildPills()   // fresh counts, and lists edited in the app
        labels()
        panel.visibility = View.VISIBLE
        Ui.popIn(panel, dp(48).toFloat())
    }

    /** ▶ : the next name not done yet, typed into the search box, with its message copied. */
    private fun next() {
        if (admin.isEmpty() || customers.isEmpty()) { Toast.makeText(this, "Open the list and pick an admin first.", Toast.LENGTH_SHORT).show(); return }
        val d = done()
        val pd = paid()
        val c = customers.firstOrNull { "${it.no}|${it.search}" !in d && "${it.no}|${it.search}" !in pd }
        if (c == null) { Toast.makeText(this, "All done for this admin.", Toast.LENGTH_SHORT).show(); return }
        use(c, "${c.no}|${c.search}")
        Toast.makeText(this, "Next: ${Ui.term(this, c.search)}", Toast.LENGTH_SHORT).show()
    }

    /** ✉ : after opening the chat, types that customer's order message into the message box. It never presses Send. */
    private fun typeMessage() {
        val c = current ?: run { Toast.makeText(this, "Pick a customer first.", Toast.LENGTH_SHORT).show(); return }
        val m = Ui.message(this, c.total)
        clip(m)
        if (AutoType.me?.type(m) == true) Toast.makeText(this, "Message added for ${Ui.term(this, c.search)}. Check it, then press Send.", Toast.LENGTH_LONG).show()
        else Toast.makeText(this, "Message copied. Tap the message box, then press ✉ again or paste.", Toast.LENGTH_LONG).show()
    }

    private var scanner: FloatScanner? = null
    private fun toggleScanner() {
        val sc = scanner ?: FloatScanner(this, wm, { raw ->
            Ui.buzz(this, 60)
            bg({ val c = Api.scan(this, raw); ui.post { use(c, null) } }, { Toast.makeText(this, it, Toast.LENGTH_LONG).show() })
        }, { Toast.makeText(this, it, Toast.LENGTH_LONG).show() }).also { scanner = it }
        if (sc.isOpen) sc.close()
        else if (checkSelfPermission(android.Manifest.permission.CAMERA) != android.content.pm.PackageManager.PERMISSION_GRANTED)
            Toast.makeText(this, "Open the Ellery app and allow Camera, then stop and start the bubble.", Toast.LENGTH_LONG).show()
        else sc.open()
    }

    private fun buildBubble() {
        bubble = ImageView(this).apply { contentDescription = "Open customer list"; setImageResource(R.drawable.ic_search); setPadding(dp(14), dp(14), dp(14), dp(14)); background = round(Ui.accent(this@FloatService), 30) }
        val lp = WindowManager.LayoutParams(-2, -2, type, flags, PixelFormat.TRANSLUCENT).apply { gravity = Gravity.TOP or Gravity.START; x = dp(8); y = dp(240) }
        stackLp = lp
        var sx = 0f; var sy = 0f; var ox = 0; var oy = 0; var moved = false; var px = 0f; var pt = 0L
        bubble.setOnTouchListener { _, e ->
            when (e.action) {
                MotionEvent.ACTION_DOWN -> { sx = e.rawX; sy = e.rawY; ox = lp.x; oy = lp.y; moved = false; px = e.rawX; pt = e.eventTime; bubble.animate().scaleX(0.9f).scaleY(0.9f).setDuration(80).start() }
                MotionEvent.ACTION_MOVE -> { if (Math.abs(e.rawX - sx) + Math.abs(e.rawY - sy) > dp(8)) moved = true
                    lp.x = ox + (e.rawX - sx).toInt(); lp.y = oy + (e.rawY - sy).toInt(); wm.updateViewLayout(stack, lp)
                    val speed = (e.rawX - px) / maxOf(1L, e.eventTime - pt); px = e.rawX; pt = e.eventTime
                    bubble.rotation = bubble.rotation * 0.6f + (speed * 14f).coerceIn(-35f, 35f) * 0.4f }
                MotionEvent.ACTION_UP -> { bubble.animate().rotation(0f).setInterpolator(android.view.animation.OvershootInterpolator(5f)).setDuration(450); bubble.animate().scaleX(1f).scaleY(1f).setDuration(160).start(); if (!moved) togglePanel() }
            }
            true
        }
        stack = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL; gravity = Gravity.CENTER_HORIZONTAL }
        fun mini(icon: Int, label: String, f: () -> Unit) = ImageView(this).apply { contentDescription = label; setImageResource(icon); setPadding(dp(12), dp(12), dp(12), dp(12))
            background = round(Ui.accent(this@FloatService), 30); setOnClickListener { f() }; Ui.press(this) }
        fun small() = LinearLayout.LayoutParams(dp(48), dp(48)).apply { topMargin = dp(8) }
        stack.addView(bubble, LinearLayout.LayoutParams(dp(56), dp(56)))
        stack.addView(mini(R.drawable.ic_next, "Next customer") { next() }, small())
        stack.addView(mini(R.drawable.ic_mail, "Type the message") { typeMessage() }, small())
        stack.addView(mini(R.drawable.ic_qr, "Scan a waybill") { panel.visibility = View.GONE; toggleScanner() }, small())
        wm.addView(stack, lp)
    }

    private fun buildPanel() {
        panel = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL; background = round(Ui.pal(this@FloatService).panel, 24); setPadding(dp(16), dp(12), dp(16), dp(12)); visibility = View.GONE; elevation = 12f }
        val top = LinearLayout(this).apply { gravity = Gravity.CENTER_VERTICAL }
        title = TextView(this).apply { text = "Pick an admin"; textSize = 15f; setTypeface(null, Typeface.BOLD); setTextColor(Ui.pal(this@FloatService).text) }
        fun small(t: String, filled: Boolean, f: () -> Unit) = TextView(this).apply { text = t; textSize = 13f; gravity = Gravity.CENTER; setPadding(dp(14), 0, dp(14), 0)
            setTextColor(if (filled) Color.WHITE else Ui.pal(this@FloatService).text); background = round(if (filled) Ui.accent(this@FloatService) else Ui.pal(this@FloatService).pill, 30); setOnClickListener { f() }; Ui.press(this) }
        fun gap() = LinearLayout.LayoutParams(-2, dp(44)).apply { leftMargin = dp(6) }
        glass = LiquidGlass(this, Ui.accent(this)).apply { visibility = View.GONE }
        top.addView(glass, LinearLayout.LayoutParams(dp(22), dp(30)).apply { rightMargin = dp(8) })
        top.addView(title, LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f))
        top.addView(small("Scan QR", true) { panel.visibility = View.GONE; toggleScanner() }, gap())
        top.addView(HoldButton(this, "Hold: reset", Ui.pal(this).text, Ui.pal(this).pill) { if (admin.isNotEmpty()) { prefs.edit().remove(admin).remove("paid:$admin").apply(); render() } }, gap())
        top.addView(small("Hide", false) { closeSearch(); panel.visibility = View.GONE }, gap())
        adminRow = LinearLayout(this)
        list = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
        warn = TextView(this).apply { text = "Auto-type is OFF. Tap here to turn it on."; textSize = 13f; setTextColor(Color.WHITE); visibility = View.GONE
            setPadding(dp(12), dp(8), dp(12), dp(8)); background = round(0xFFE07B00.toInt(), 14)
            setOnClickListener { startActivity(Intent(Settings.ACTION_ACCESSIBILITY_SETTINGS).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)) } }
        fun chipBtn(f: () -> Unit) = TextView(this).apply { textSize = 13f; minHeight = dp(44); gravity = Gravity.CENTER; setPadding(dp(12), dp(7), dp(12), dp(7)); maxLines = 1
            setTextColor(Ui.pal(this@FloatService).text); background = round(Ui.pal(this@FloatService).pill, 30); setOnClickListener { f() }; Ui.press(this) }
        menu = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL; visibility = View.GONE; setPadding(dp(8), dp(6), dp(8), dp(6)); background = round(Ui.pal(this@FloatService).pill, 18) }
        msgBtn = chipBtn {
            if (menu.visibility == View.VISIBLE) menu.visibility = View.GONE
            else {
                menu.removeAllViews()
                for (i in 0..3) menu.addView(TextView(this).apply { text = (if (i == Ui.slot(this@FloatService)) "\u2713 " else "    ") + Ui.slotName(this@FloatService, i); textSize = 14f
                    setTextColor(Ui.pal(this@FloatService).text); setPadding(dp(8), dp(9), dp(8), dp(9)); setOnClickListener { Ui.setSlot(this@FloatService, i); menu.visibility = View.GONE; labels() } })
                growFrom(menu, msgBtn)
            }
        }
        showBtn = chipBtn { show = (show + 1) % 3; labels(); if (admin.isNotEmpty()) render() }
        val bar = LinearLayout(this)
        field = EditText(this).apply { hint = "Find a name"; textSize = 14f; setSingleLine(); minHeight = dp(44); visibility = View.GONE; setTextColor(Ui.pal(this@FloatService).text); setHintTextColor(Ui.pal(this@FloatService).sub)
            setPadding(dp(14), dp(7), dp(14), dp(7)); background = round(Ui.pal(this@FloatService).pill, 30)
            addTextChangedListener(object : android.text.TextWatcher {
                override fun beforeTextChanged(t: CharSequence?, a: Int, b: Int, c: Int) {}
                override fun onTextChanged(t: CharSequence?, a: Int, b: Int, c: Int) { query = t?.toString()?.trim() ?: ""; if (admin.isNotEmpty()) render() }
                override fun afterTextChanged(t: android.text.Editable?) {}
            }) }
        findBtn = chipBtn { openSearch() }.apply { text = "\uD83D\uDD0D"; contentDescription = "Search names" }
        bar.addView(findBtn, LinearLayout.LayoutParams(-2, -2).apply { rightMargin = dp(8) }); bar.addView(field, LinearLayout.LayoutParams(0, -2, 1f))
        bar.addView(msgBtn, LinearLayout.LayoutParams(0, -2, 1f)); bar.addView(showBtn, LinearLayout.LayoutParams(-2, -2).apply { leftMargin = dp(8) })
        labels()
        panel.addView(top); panel.addView(bar, LinearLayout.LayoutParams(-1, -2).apply { topMargin = dp(6) }); panel.addView(menu, LinearLayout.LayoutParams(-1, -2).apply { topMargin = dp(4) }); panel.addView(warn, LinearLayout.LayoutParams(-1, -2).apply { topMargin = dp(4) })
        panel.addView(HorizontalScrollView(this).apply { addView(adminRow) })
        panel.addView(ScrollView(this).apply { addView(list) }, LinearLayout.LayoutParams(-1, 0, 1f))
        val h = (resources.displayMetrics.heightPixels * 0.46).toInt()
        // a touch anywhere outside the list closes it (the touch still reaches the app underneath)
        panel.setOnTouchListener { _, e -> if (e.action == MotionEvent.ACTION_OUTSIDE && panel.visibility == View.VISIBLE) { panel.visibility = View.GONE; closedAt = SystemClock.uptimeMillis(); closeSearch() }; false }
        panelLp = WindowManager.LayoutParams(resources.displayMetrics.widthPixels - dp(24), h, type, flags or WindowManager.LayoutParams.FLAG_WATCH_OUTSIDE_TOUCH, PixelFormat.TRANSLUCENT).apply { gravity = Gravity.BOTTOM or Gravity.CENTER_HORIZONTAL; y = dp(12) }
        wm.addView(panel, panelLp)
    }

    private fun clip(t: String) = (getSystemService(CLIPBOARD_SERVICE) as ClipboardManager).setPrimaryClip(ClipData.newPlainText("text", t))

    private var chip: View? = null
    private fun hideChip() { chip?.let { runCatching { wm.removeView(it) } }; chip = null }

    /** A draggable box with the name. Drop it on the search bar (or tap it) and the name is typed there. */
    private fun showChip(name: String) {
        hideChip()
        val v = LinearLayout(this).apply { gravity = Gravity.CENTER_VERTICAL; background = round(Ui.accent(this@FloatService), 40); setPadding(dp(16), dp(10), dp(6), dp(10)); elevation = 14f }
        val label = TextView(this).apply { text = "⠿  $name"; textSize = 17f; setTextColor(Color.WHITE); maxWidth = dp(240); maxLines = 1; ellipsize = android.text.TextUtils.TruncateAt.END }
        val close = TextView(this).apply { text = "✕"; textSize = 17f; setTextColor(Color.WHITE); setPadding(dp(14), dp(4), dp(12), dp(4)); setOnClickListener { hideChip() } }
        v.addView(label); v.addView(close)
        val lp = WindowManager.LayoutParams(-2, -2, type, flags, PixelFormat.TRANSLUCENT).apply { gravity = Gravity.TOP or Gravity.START; x = dp(24); y = dp(150) }
        var sx = 0f; var sy = 0f; var ox = 0; var oy = 0; var moved = false
        label.setOnTouchListener { _, e ->
            when (e.action) {
                MotionEvent.ACTION_DOWN -> { sx = e.rawX; sy = e.rawY; ox = lp.x; oy = lp.y; moved = false }
                MotionEvent.ACTION_MOVE -> { if (Math.abs(e.rawX - sx) + Math.abs(e.rawY - sy) > dp(8)) moved = true
                    lp.x = ox + (e.rawX - sx).toInt(); lp.y = oy + (e.rawY - sy).toInt(); wm.updateViewLayout(v, lp) }
                MotionEvent.ACTION_UP -> {
                    val t = AutoType.me
                    Ui.buzz(this)
                    if (t == null) Toast.makeText(this, "Auto-type is OFF. Open the Ellery app > Open accessibility settings > turn on Ellery Finder auto-type. The name is copied, so you can paste it now.", Toast.LENGTH_LONG).show()
                    else {
                        val ok = if (moved) t.typeAt(e.rawX.toInt(), e.rawY.toInt(), name) else t.type(name)
                        if (ok) { Toast.makeText(this, "Typed", Toast.LENGTH_SHORT).show(); hideChip() }
                        else Toast.makeText(this, "Could not find a text box. Tap the search bar so the cursor shows, then drop it again (the name is copied).", Toast.LENGTH_LONG).show()
                    }
                }
            }
            true
        }
        wm.addView(v, lp); chip = v; Ui.popIn(v, -dp(24).toFloat())
    }

    private fun bg(block: () -> Unit, fail: (String) -> Unit) = Thread {
        try { block() } catch (e: Exception) { ui.post { fail(e.message ?: "Network error") } }
    }.start()

    private fun loadAdmins() {
        buildPills()
        loadedAt = SystemClock.uptimeMillis()
        bg({
            val resp = Api.get(this, "action=admins"); val a = resp.getJSONArray("admins")
            ui.post { serverAdmins = a; buildPills(); if (admin.isEmpty()) title.text = if (resp.optBoolean("ready", true)) "Pick a list" else "Run Distribute to admins on the PC first" }
        }, { title.text = it })
    }

    private fun pill(t: String, faded: Boolean, key: String) = adminRow.addView(TextView(this).apply {
        text = t; textSize = 14f; setTextColor(Color.WHITE); setPadding(dp(14), dp(8), dp(14), dp(8)); background = round(Ui.accent(this@FloatService), 40)
        alpha = if (faded) 0.45f else 1f; setOnClickListener { adminName = t.substringBeforeLast(" ("); pick(key) }; Ui.press(this) }, LinearLayout.LayoutParams(-2, -2).apply { rightMargin = dp(8); topMargin = dp(4); bottomMargin = dp(4) })

    /** Your own lists first, then Admin 1 to 9 from the website. */
    private fun buildPills() {
        adminRow.removeAllViews()
        Lists.names(this).forEach { n -> pill("${Lists.MARK}$n (${Lists.customers(this, n).size})", false, Lists.MARK + n) }
        val a = serverAdmins ?: return
        for (i in 0 until a.length()) { val o = a.getJSONObject(i); val n = o.getInt("orders"); pill("${o.getString("label")} ($n)", n == 0, o.getString("key")) }
    }

    private fun pick(key: String) { admin = key; title.text = "Loading…"; fresh = true
        if (key.startsWith(Lists.MARK)) { customers = Lists.customers(this, key.removePrefix(Lists.MARK)); render(); return }
        list.removeAllViews(); list.addView(Skeleton(this, Ui.pal(this).pill))
        bg({ val c = Api.customers(this, key); ui.post { customers = c; render() } }, { title.text = it }) }

    private fun done() = prefs.getStringSet(admin, emptySet()) ?: emptySet()
    private fun paid() = prefs.getStringSet("paid:$admin", emptySet()) ?: emptySet()
    private fun labels() { msgBtn.text = "Message: ${Ui.slotName(this, Ui.slot(this))}  \u21BB"; showBtn.text = "Show: " + arrayOf("Not paid", "Paid", "All")[show] }

    /** Type the name into the search box and copy the order message. Used by a tap on a name and by a scanned waybill QR. */
    private fun use(c: Customer, key: String?) {
        current = c
                val term = Ui.term(this@FloatService, c.search)
                val t = AutoType.me
                val msg = Ui.flag(this@FloatService, "msg", true)
                Ui.buzz(this@FloatService)
                // the order message goes on the clipboard; the name is typed straight into the search box (no dragging)
                if (t != null && Ui.flag(this@FloatService, "auto", true)) {
                    if (msg) clip(Ui.message(this@FloatService, c.total))
                    if (t.type(term)) {
                        Toast.makeText(this, if (msg) "Typed. Order message copied." else "Typed", Toast.LENGTH_SHORT).show()
                        if (Ui.flag(this, "open", false)) openResult(term, c, 2)
                    }
                    else { showChip(term); panel.visibility = View.GONE; Toast.makeText(this@FloatService, "Tap the search bar first, or drop the blue box on it.", Toast.LENGTH_LONG).show() }
                } else {
                    clip(term)
                    Toast.makeText(this@FloatService, if (t == null) "Auto-type is off: name copied. Paste it in the search box." else "Name copied. Paste it in the search box.", Toast.LENGTH_LONG).show()
                }
                if (key != null) { prefs.edit().putStringSet(admin, HashSet(done()).apply { add(key) }).apply(); render() }
                }

    /** The icon unrolls into a search field; the chips slide aside. The panel moves up so the keyboard does not cover it. */
    private fun openSearch() {
        findBtn.visibility = View.GONE; menu.visibility = View.GONE; msgBtn.visibility = View.GONE; showBtn.visibility = View.GONE
        field.visibility = View.VISIBLE; field.pivotX = 0f; field.scaleX = 0.1f; field.animate().scaleX(1f).setDuration(260).start()
        panelLp.flags = panelLp.flags and WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE.inv() or WindowManager.LayoutParams.FLAG_NOT_TOUCH_MODAL
        panelLp.gravity = Gravity.TOP or Gravity.CENTER_HORIZONTAL; panelLp.y = dp(60); wm.updateViewLayout(panel, panelLp)
        field.requestFocus()
        ui.postDelayed({ (getSystemService(INPUT_METHOD_SERVICE) as android.view.inputmethod.InputMethodManager).showSoftInput(field, 0) }, 250)
    }
    private fun closeSearch() {
        if (field.visibility != View.VISIBLE) return
        (getSystemService(INPUT_METHOD_SERVICE) as android.view.inputmethod.InputMethodManager).hideSoftInputFromWindow(field.windowToken, 0)
        field.setText(""); field.visibility = View.GONE; findBtn.visibility = View.VISIBLE; msgBtn.visibility = View.VISIBLE; showBtn.visibility = View.VISIBLE
        panelLp.flags = panelLp.flags or WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE
        panelLp.gravity = Gravity.BOTTOM or Gravity.CENTER_HORIZONTAL; panelLp.y = dp(12); wm.updateViewLayout(panel, panelLp)
    }

    private fun render() {
        list.removeAllViews(); val d = done(); val pal = Ui.pal(this); val acc = Ui.accent(this)
        val pd = paid()
        title.text = "$adminName  ·  ${customers.count { "${it.no}|${it.search}" in pd }} paid, ${customers.count { "${it.no}|${it.search}" !in pd }} left"
        glass.visibility = if (customers.isEmpty()) View.GONE else View.VISIBLE
        if (customers.isNotEmpty()) glass.set(customers.count { "${it.no}|${it.search}" in pd } / customers.size.toFloat())
        val big = Ui.big(this)
        // names still to do first, finished ones at the bottom
        customers.filter { it.search.contains(query, true) || it.name.contains(query, true) }.filter { show == 2 || ("${it.no}|${it.search}" in pd) == (show == 1) }.sortedBy { "${it.no}|${it.search}" in d }.forEach { c ->
            val key = "${c.no}|${c.search}"; val isDone = key in d
            val tile = LinearLayout(this).apply {
                gravity = Gravity.CENTER_VERTICAL; setPadding(dp(14), dp(11), dp(14), dp(11))
                background = round(if (isDone) 0x00000000 else pal.pill, 16)
            }
            val col = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
            col.addView(TextView(this).apply { text = c.search; textSize = if (big) 19f else 16f; setTypeface(null, Typeface.BOLD)
                setTextColor(if (isDone) pal.sub else pal.text); maxLines = 1; ellipsize = android.text.TextUtils.TruncateAt.END })
            val sub = listOf(if (c.no.isNotBlank()) "No. ${c.no}" else "", "Search: " + Ui.term(this, c.search), if (c.total > 0) "₱" + Ui.amount(c.total) else "").filter { it.isNotEmpty() }.joinToString("  ·  ")
            if (sub.isNotEmpty()) col.addView(TextView(this).apply { text = sub; textSize = if (big) 14f else 12f; setTextColor(pal.sub); maxLines = 1; ellipsize = android.text.TextUtils.TruncateAt.END })
            val isPaid = key in pd
            tile.addView(TextView(this).apply { text = if (isPaid) "\u2611" else "\u2610"; textSize = 24f; setTextColor(if (isPaid) 0xFF2AAB6E.toInt() else pal.sub); setPadding(dp(2), dp(8), dp(14), dp(8)); contentDescription = if (isPaid) "Paid, tap to undo" else "Mark paid"
                setOnClickListener {                                           // tick = paid; tick again to undo
                    val set = HashSet(paid()); if (!set.remove(key)) set.add(key)
                    prefs.edit().putStringSet("paid:$admin", set).apply(); render()
                    if (key in set) Toast.makeText(this@FloatService, "${c.search} marked paid", Toast.LENGTH_SHORT).show()
                } })
            tile.addView(col, LinearLayout.LayoutParams(0, -2, 1f))
            tile.addView(TextView(this).apply { text = "✉"; textSize = 20f; setTextColor(acc); setPadding(dp(12), dp(4), dp(12), dp(4)); minWidth = dp(44); minHeight = dp(44); gravity = Gravity.CENTER; contentDescription = "Copy message"
                setOnClickListener { clip(Ui.message(this@FloatService, c.total)); Toast.makeText(this@FloatService, "Message copied (total ${Ui.amount(c.total)})", Toast.LENGTH_SHORT).show() } })
            tile.addView(TextView(this).apply { text = if (isDone) "✓" else "›"; textSize = 20f; setTextColor(if (isDone) acc else pal.sub); setPadding(dp(6), 0, 0, 0) })
            tile.setOnClickListener { if (field.visibility == View.VISIBLE) { closeSearch(); ui.postDelayed({ use(c, key) }, 450) } else use(c, key) }
            tile.setOnLongClickListener {
                val added = Lists.add(this, "Saved", c); buildPills()
                Toast.makeText(this, if (added) "Added to your Saved list" else "Already in your Saved list", Toast.LENGTH_SHORT).show(); true
            }
            Ui.press(tile)
            if (fresh && list.childCount < 8) Ui.popIn(tile, dp(14).toFloat(), list.childCount * 45L)
            list.addView(tile, LinearLayout.LayoutParams(-1, -2).apply { bottomMargin = dp(6) })
        }
        fresh = false
    }

    override fun onDestroy() { me = null; scanner?.close(); hideChip(); runCatching { wm.removeView(stack); wm.removeView(panel) }; super.onDestroy() }
}
