package com.iss.antiintrusion

import android.content.Context
import org.json.JSONObject
import java.net.HttpURLConnection
import java.net.URL

object ClaudeClient {
    /** mode = "app" (résumé anonymisé d'une app) ou "question" (question libre). L'URL et le jeton viennent des Réglages. */
    fun ask(ctx: Context, mode: String, text: String): String {
        val url = Prefs.url(ctx)
        if (url.isBlank()) return "Aucun serveur configuré. Va dans Réglages et colle l'adresse de ton serveur."
        val c = try { URL(url).openConnection() as HttpURLConnection } catch (e: Exception) { return "Adresse invalide : ${e.message}" }
        return try {
            c.requestMethod = "POST"
            c.doOutput = true
            c.connectTimeout = 15000; c.readTimeout = 40000
            c.setRequestProperty("Content-Type", "application/json")
            val token = Prefs.token(ctx)
            if (token.isNotBlank()) c.setRequestProperty("X-App-Token", token)
            c.outputStream.use { it.write(JSONObject().put("mode", mode).put("text", text).toString().toByteArray()) }
            val body = (if (c.responseCode in 200..299) c.inputStream else c.errorStream).bufferedReader().readText()
            JSONObject(body).optString("text", "Réponse indisponible (HTTP ${c.responseCode})")
        } catch (e: Exception) {
            "Erreur réseau : ${e.message}"
        } finally { c.disconnect() }
    }
}
