package com.iss.antiintrusion

import android.content.Context

object Prefs {
    private fun sp(c: Context) = c.getSharedPreferences("anti_intrusion", Context.MODE_PRIVATE)
    fun url(c: Context): String = sp(c).getString("url", "") ?: ""
    fun token(c: Context): String = sp(c).getString("token", "") ?: ""
    fun save(c: Context, url: String, token: String) =
        sp(c).edit().putString("url", url.trim()).putString("token", token.trim()).apply()
}
