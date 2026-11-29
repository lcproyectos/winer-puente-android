package com.winer.puente

import android.app.Notification
import android.app.RemoteInput
import android.content.Context
import android.content.Intent
import android.os.Build
import android.os.Bundle
import android.service.notification.NotificationListenerService
import android.service.notification.StatusBarNotification
import org.json.JSONObject
import java.net.HttpURLConnection
import java.net.URL
import java.util.concurrent.ConcurrentHashMap
import kotlin.concurrent.thread

class WinerNotificationService : NotificationListenerService() {

    private val ultimoMensajePorChat = ConcurrentHashMap<String, String>()
    private val ultimaRespuestaBot = ConcurrentHashMap<String, String>()
    private val tiempoUltimaRespuesta = ConcurrentHashMap<String, Long>()

    override fun onNotificationPosted(sbn: StatusBarNotification?) {
        sbn ?: return
        val prefs = getSharedPreferences("WinerPrefs", Context.MODE_PRIVATE)
        if (!prefs.getBoolean("activo", true)) return

        val pkg = sbn.packageName
        if (pkg != "com.whatsapp" && pkg != "com.whatsapp.w4b") return

        val modo = prefs.getInt("modo", 3)
        val permitido = when (modo) {
            1 -> pkg == "com.whatsapp.w4b"
            2 -> pkg == "com.whatsapp"
            3 -> true
            else -> false
        }
        if (!permitido) return

        if (sbn.notification.flags and Notification.FLAG_GROUP_SUMMARY != 0) return

        val extras = sbn.notification.extras

        // 1. FILTRO ANTI-GRUPOS: Ignorar conversaciones grupales
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
            if (extras.getBoolean(Notification.EXTRA_IS_GROUP_CONVERSATION, false)) return
        }
        if (extras.getCharSequence(Notification.EXTRA_CONVERSATION_TITLE) != null) {
            return
        }

        val remitente = extras.getString(Notification.EXTRA_TITLE)?.trim() ?: return
        val mensaje = extras.getCharSequence(Notification.EXTRA_TEXT)?.toString()?.trim() ?: return

        // En versiones anteriores de WhatsApp, los grupos llevan ":" en el título (Ej: "Grupo Ventas: Juan")
        if (remitente.contains(":") || remitente.isEmpty() || mensaje.isEmpty()) return

        // 2. Bloquear si el texto coincide o contiene parte de la última respuesta del bot
        val respAnterior = ultimaRespuestaBot[remitente]
        if (respAnterior != null && (mensaje == respAnterior || respAnterior.contains(mensaje) || mensaje.contains(respAnterior.take(25)))) {
            return
        }

        // 3. Bloquear textos típicos del propio bot WINER
        if (mensaje.contains("WINER") || mensaje.contains("Catálogo Técnico Oficial") || mensaje.contains("calculo el valor referencial") || mensaje.startsWith("Tú:") || mensaje.startsWith("You:")) {
            return
        }

        // 4. Ignorar si es exactamente el mismo mensaje que ya se procesó
        if (ultimoMensajePorChat[remitente] == mensaje) {
            return
        }

        // 5. Cooldown de 6 segundos por chat
        val ahora = System.currentTimeMillis()
        val ultimoTiempo = tiempoUltimaRespuesta[remitente] ?: 0L
        if (ahora - ultimoTiempo < 6000) {
            return
        }

        val accionResponder = buscarAccionResponder(sbn.notification) ?: return
        val serverUrl = prefs.getString("url", "") ?: return
        if (serverUrl.isEmpty()) return

        ultimoMensajePorChat[remitente] = mensaje
        tiempoUltimaRespuesta[remitente] = ahora
        val notifKey = sbn.key

        thread {
            try {
                val respuestaIa = consultarServidor(serverUrl, remitente, mensaje).trim()
                if (respuestaIa.isNotEmpty()) {
                    ultimaRespuestaBot[remitente] = respuestaIa
                    tiempoUltimaRespuesta[remitente] = System.currentTimeMillis()
                    enviarRespuestaNotificacion(accionResponder, respuestaIa)
                    try { cancelNotification(notifKey) } catch (_: Exception) {}
                    guardarLog(prefs, "✅ Respondido a $remitente")
                }
            } catch (e: Exception) {
                guardarLog(prefs, "❌ Error: ${e.message}")
            }
        }
    }

    private fun guardarLog(prefs: android.content.SharedPreferences, texto: String) {
        prefs.edit().putString("ultimo_log", texto).apply()
    }

    private fun buscarAccionResponder(notification: Notification): Notification.Action? {
        val acciones = notification.actions ?: return null
        for (accion in acciones) {
            if (accion.remoteInputs != null && accion.remoteInputs.isNotEmpty()) {
                return accion
            }
        }
        return null
    }

    private fun consultarServidor(urlStr: String, sender: String, message: String): String {
        val conn = (URL(urlStr).openConnection() as HttpURLConnection).apply {
            requestMethod = "POST"
            setRequestProperty("Content-Type", "application/json; charset=UTF-8")
            doOutput = true
            connectTimeout = 20000
            readTimeout = 25000
        }
        val jsonBody = JSONObject().put("sender", sender).put("message", message)
        conn.outputStream.use { it.write(jsonBody.toString().toByteArray(Charsets.UTF_8)) }

        if (conn.responseCode == 200) {
            val respuestaTexto = conn.inputStream.bufferedReader().use { it.readText() }
            return JSONObject(respuestaTexto).optString("reply", "")
        }
        return ""
    }

    private fun enviarRespuestaNotificacion(accion: Notification.Action, texto: String) {
        val intent = Intent()
        val bundle = Bundle()
        for (remoteInput in accion.remoteInputs) {
            bundle.putCharSequence(remoteInput.resultKey, texto)
        }
        RemoteInput.addResultsToIntent(accion.remoteInputs, intent, bundle)
        accion.actionIntent.send(this, 0, intent)
    }
}
