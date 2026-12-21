package com.iss.antiintrusion

import org.json.JSONObject
import java.net.HttpURLConnection
import java.net.URL

object ClaudeClient {
    /** Envoie uniquement le résumé anonymisé à ton proxy, qui appelle l'API Claude. */
    fun analyse(summary: String): String {
        val c = URL(BuildConfig.PROXY_URL).openConnection() as HttpURLConnection
        return try {
            c.requestMethod = "POST"
            c.doOutput = true
            c.connectTimeout = 15000; c.readTimeout = 30000
            c.setRequestProperty("Content-Type", "application/json")
            c.outputStream.use { it.write(JSONObject().put("summary", summary).toString().toByteArray()) }
            val body = (if (c.responseCode in 200..299) c.inputStream else c.errorStream).bufferedReader().readText()
            JSONObject(body).optString("text", "Réponse indisponible")
        } catch (e: Exception) {
            "Erreur réseau : ${e.message}"
        } finally { c.disconnect() }
    }
}
