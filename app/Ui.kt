package com.ellery.finder

import android.content.Context
import android.graphics.Color
import android.graphics.drawable.GradientDrawable

/** Look and feel shared by the app screen and the floating panel. Theme: 0 Black, 1 Glass dark, 2 Glass light. */
class Pal(val bg: Int, val card: Int, val pill: Int, val text: Int, val sub: Int, val panel: Int, val light: Boolean)

object Ui {
    val colors = intArrayOf(0xFF1E7FE3.toInt(), 0xFF2AAB6E.toInt(), 0xFFF08A24.toInt(), 0xFFEA5391.toInt(), 0xFF8F5BE8.toInt())
    private fun p(c: Context) = c.getSharedPreferences("ui", Context.MODE_PRIVATE)
    fun theme(c: Context) = p(c).getInt("theme", 0)
    fun setTheme(c: Context, v: Int) = p(c).edit().putInt("theme", v).apply()
    fun color(c: Context) = p(c).getInt("color", 0)
    fun setColor(c: Context, v: Int) = p(c).edit().putInt("color", v).remove("custom").apply()
    fun custom(c: Context): Int? = if (p(c).contains("custom")) p(c).getInt("custom", 0) else null
    fun setCustom(c: Context, v: Int) = p(c).edit().putInt("custom", v).apply()
    fun accent(c: Context): Int {
        var x = custom(c) ?: return colors[color(c).coerceIn(0, colors.size - 1)]
        // very light picks are darkened a little so white text stays readable
        while (Color.luminance(x) > 0.45f) x = Color.rgb((Color.red(x) * 0.92f).toInt(), (Color.green(x) * 0.92f).toInt(), (Color.blue(x) * 0.92f).toInt())
        return x
    }
    fun big(c: Context) = p(c).getBoolean("big", false)
    fun setBig(c: Context, v: Boolean) = p(c).edit().putBoolean("big", v).apply()
    fun vibrate(c: Context) = p(c).getBoolean("vib", true)
    fun setVibrate(c: Context, v: Boolean) = p(c).edit().putBoolean("vib", v).apply()
    fun pal(c: Context) = when (theme(c)) {
        1 -> Pal(0xFF0E1522.toInt(), 0x26FFFFFF, 0x33FFFFFF, Color.WHITE, 0xFFA7B0C0.toInt(), 0xD9141C2C.toInt(), false)
        2 -> Pal(0xFFE8EEF6.toInt(), 0xB3FFFFFF.toInt(), 0x14000000, 0xFF111418.toInt(), 0xFF5A6472.toInt(), 0xDDF4F8FF.toInt(), true)
        else -> Pal(Color.BLACK, 0xFF1C1C1E.toInt(), 0xFF3A3A3C.toInt(), Color.WHITE, 0xFF9A9AA0.toInt(), 0xFF1C1C1E.toInt(), false)
    }
    fun flag(c: Context, k: String, def: Boolean) = p(c).getBoolean(k, def)
    fun setFlag(c: Context, k: String, v: Boolean) = p(c).edit().putBoolean(k, v).apply()

    const val DEFAULT_TPL = "Hi Sis! \uD83E\uDD70\nThank you for trusting Closet by GR Denim Collections!\nPlease see your order details below.\n\nTotal Amount: \u20B1{total}\n\nKindly complete your payment using the QR Code provided.\nAfter payment, please send us a screenshot or photo of your payment receipt so we can verify it and immediately process your shipment.\nThank you so much for your support! \uD83D\uDC96"
    // ---- four saved messages; the chosen one is what gets copied and typed
    private val slotNames = arrayOf("Order details", "Payment reminder", "Shipped", "Custom")
    private val slotTexts = arrayOf(DEFAULT_TPL,
        "Hi Sis! Just a gentle reminder of your order total: \u20B1{total}. Please send your payment screenshot so we can process your shipment. Thank you!",
        "Hi Sis! Your order has been shipped. Thank you for trusting Closet by GR Denim Collections!", "")
    fun slot(c: Context) = p(c).getInt("slot", 0).coerceIn(0, 3)
    fun setSlot(c: Context, i: Int) = p(c).edit().putInt("slot", i).apply()
    fun slotName(c: Context, i: Int) = p(c).getString("tplname$i", null) ?: slotNames[i]
    fun slotText(c: Context, i: Int) = p(c).getString("tpl$i", null) ?: (if (i == 0) p(c).getString("tpl", null) else null) ?: slotTexts[i]
    fun saveSlot(c: Context, i: Int, name: String, text: String) = p(c).edit().putString("tplname$i", name.ifBlank { slotNames[i] }).putString("tpl$i", text).apply()
    fun resetSlot(c: Context, i: Int) = p(c).edit().remove("tplname$i").remove("tpl$i").apply { if (i == 0) remove("tpl") }.apply()
    fun template(c: Context) = slotText(c, slot(c)).ifBlank { DEFAULT_TPL }
    /** 1,250 or 1,250.50; a blank line when there is no amount. */
    fun amount(total: Double): String = if (total <= 0) "________" else if (total % 1.0 == 0.0) String.format(java.util.Locale.US, "%,d", total.toLong()) else String.format(java.util.Locale.US, "%,.2f", total)
    fun message(c: Context, total: Double): String = template(c).replace("{total}", amount(total))

    /** "Mary Jane S. Mesa" -> "Mary Mesa": Meta search often fails on long names, so first + last name only. */
    fun shorten(full: String): String {
        val parts = full.replace(",", " ").trim().split(Regex("\\s+")).filter { it.isNotEmpty() }.toMutableList()
        val suffix = setOf("jr", "jr.", "sr", "sr.", "ii", "iii", "iv")
        while (parts.size > 2 && parts.last().lowercase() in suffix) parts.removeAt(parts.size - 1)
        return if (parts.size <= 2) parts.joinToString(" ") else parts.first() + " " + parts.last()
    }
    fun term(c: Context, full: String) = if (flag(c, "short", true)) shorten(full) else full

    /** Buttons and tiles shrink a little while pressed. */
    @android.annotation.SuppressLint("ClickableViewAccessibility")
    fun press(v: android.view.View) = v.setOnTouchListener { x, e ->
        when (e.action) {
            android.view.MotionEvent.ACTION_DOWN -> x.animate().scaleX(0.93f).scaleY(0.93f).setDuration(80).start()
            android.view.MotionEvent.ACTION_UP, android.view.MotionEvent.ACTION_CANCEL -> x.animate().scaleX(1f).scaleY(1f).setDuration(160).start()
        }
        false                                           // the normal click still happens
    }
    /** Fade and slide in, for panels and cards. */
    fun popIn(v: android.view.View, fromY: Float, delay: Long = 0) {
        v.alpha = 0f; v.translationY = fromY; v.scaleX = 0.96f; v.scaleY = 0.96f
        v.animate().alpha(1f).translationY(0f).scaleX(1f).scaleY(1f).setStartDelay(delay).setDuration(220)
            .setInterpolator(android.view.animation.DecelerateInterpolator()).withEndAction { v.animate().startDelay = 0 }.start()
    }

    @Suppress("DEPRECATION")
    fun buzz(c: Context, ms: Long = 30) {
        if (!vibrate(c)) return
        (c.getSystemService(Context.VIBRATOR_SERVICE) as android.os.Vibrator).vibrate(android.os.VibrationEffect.createOneShot(ms, android.os.VibrationEffect.DEFAULT_AMPLITUDE))
    }

    private val saved = arrayOf("ui", "lists", "done")

    fun export(c: Context): org.json.JSONObject {
        val all = org.json.JSONObject()
        for (name in saved) {
            val o = org.json.JSONObject()
            for ((k, v) in c.getSharedPreferences(name, Context.MODE_PRIVATE).all)
                o.put(k, if (v is Set<*>) org.json.JSONArray(v.toList()) else v)
            all.put(name, o)
        }
        return all
    }
    fun restore(c: Context, data: org.json.JSONObject) {
        if (saved.none { data.has(it) }) throw Exception("No backup found on the website.")
        for (name in saved) {
            val o = data.optJSONObject(name) ?: continue
            val e = c.getSharedPreferences(name, Context.MODE_PRIVATE).edit().clear()
            for (k in o.keys()) when (val v = o.get(k)) {
                is Boolean -> e.putBoolean(k, v)
                is Int -> e.putInt(k, v)
                is String -> e.putString(k, v)
                is org.json.JSONArray -> e.putStringSet(k, (0 until v.length()).map { v.getString(it) }.toSet())
            }
            e.apply()
        }
    }

    fun round(color: Int, radiusPx: Float) = GradientDrawable().apply { setColor(color); cornerRadius = radiusPx }
    fun dp(c: Context, v: Int) = (v * c.resources.displayMetrics.density).toInt()
}
