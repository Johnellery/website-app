package com.ellery.finder

import android.content.Context
import org.json.JSONObject

/** Your own lists (old customers, a new batch), kept on this phone. One name per line, optionally "Name = 1250". */
object Lists {
    const val MARK = "★ "
    private fun p(c: Context) = c.getSharedPreferences("lists", Context.MODE_PRIVATE)
    private fun read(c: Context) = try { JSONObject(p(c).getString("all", "{}") ?: "{}") } catch (e: Exception) { JSONObject() }
    fun names(c: Context): List<String> = read(c).keys().asSequence().toList().sorted()
    fun text(c: Context, name: String): String = read(c).optString(name, "")
    fun save(c: Context, name: String, text: String) { val j = read(c); j.put(name, text); p(c).edit().putString("all", j.toString()).apply() }
    fun delete(c: Context, name: String) { val j = read(c); j.remove(name); p(c).edit().putString("all", j.toString()).apply() }
    fun customers(c: Context, name: String): List<Customer> = text(c, name).lines().mapNotNull { line ->
        val i = line.lastIndexOf('=')
        val who = (if (i >= 0) line.substring(0, i) else line).trim()
        val amount = if (i >= 0) line.substring(i + 1).replace(",", "").replace("₱", "").trim().toDoubleOrNull() ?: 0.0 else 0.0
        if (who.isEmpty()) null else Customer("", who, who, amount)
    }
    /** Adds one customer to a list (used by a long press on a name). Returns false if already there. */
    fun add(c: Context, name: String, x: Customer): Boolean {
        if (customers(c, name).any { it.search.equals(x.search, true) }) return false
        val line = if (x.total > 0) "${x.search} = ${x.total}" else x.search
        save(c, name, (text(c, name).trimEnd() + "\n" + line).trim()); return true
    }
}
