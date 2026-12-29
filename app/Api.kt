package com.ellery.finder

import android.content.Context
import org.json.JSONObject
import java.net.HttpURLConnection
import java.net.URL

class Customer(val no: String, val name: String, val profile: String, val total: Double = 0.0) { val search get() = profile.ifBlank { name } }

object Api {
    private fun prefs(c: Context) = c.getSharedPreferences("finder", Context.MODE_PRIVATE)
    fun paired(c: Context) = prefs(c).getString("token", null) != null
    fun save(c: Context, code: String): Boolean {
        val i = code.trim().indexOf('#'); if (i < 8) return false
        prefs(c).edit().putString("base", code.trim().substring(0, i)).putString("token", code.trim().substring(i + 1)).apply(); return true
    }
    /** Runs on a background thread; throws Exception(message) on failure. */
    fun get(c: Context, query: String): JSONObject {
        val p = prefs(c); val base = p.getString("base", "") ?: ""; val tok = p.getString("token", "") ?: ""
        val con = URL("$base/app_api.php?$query").openConnection() as HttpURLConnection
        con.setRequestProperty("Authorization", "Bearer $tok"); con.connectTimeout = 15000; con.readTimeout = 20000
        val code = try { con.responseCode } catch (e: java.io.IOException) { throw Exception("No connection to the website. Check your internet.") }
        val body = (if (code in 200..299) con.inputStream else con.errorStream)?.bufferedReader()?.readText() ?: "{}"
        val j = try { JSONObject(body) } catch (e: Exception) { JSONObject() }
        if (code !in 200..299) throw Exception(j.optString("error", "Error $code"))
        return j
    }
    /** A waybill QR (the code or the link in it) -> that customer, with the item total. */
    fun scan(c: Context, raw: String): Customer {
        val j = get(c, "action=scan&code=" + java.net.URLEncoder.encode(raw, "UTF-8"))
        return Customer(j.optString("no"), j.optString("name"), j.optString("profile"), j.optDouble("total", 0.0))
    }
    /** Saves the phone's backup on your website account. */
    fun backup(c: Context) {
        val p = prefs(c)
        val con = URL("${p.getString("base", "")}/app_api.php?action=backup_save").openConnection() as HttpURLConnection
        con.requestMethod = "POST"; con.doOutput = true; con.connectTimeout = 15000; con.readTimeout = 20000
        con.setRequestProperty("Authorization", "Bearer ${p.getString("token", "")}")
        con.setRequestProperty("Content-Type", "application/json")
        con.outputStream.use { it.write(Ui.export(c).toString().toByteArray()) }
        if (con.responseCode != 200) throw Exception("Backup failed (error ${con.responseCode}). Is the new app_api.php uploaded?")
    }
    fun customers(c: Context, admin: String): List<Customer> {
        val a = get(c, "action=list&admin=" + java.net.URLEncoder.encode(admin, "UTF-8")).getJSONArray("customers")
        return (0 until a.length()).map { a.getJSONObject(it).let { o -> Customer(o.optString("no"), o.optString("name"), o.optString("profile"), o.optDouble("total", 0.0)) } }
    }
}
