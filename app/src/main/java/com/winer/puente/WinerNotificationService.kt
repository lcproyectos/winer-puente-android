package com.winer.puente

import android.app.Notification
import android.app.RemoteInput
import android.content.Context
import android.content.Intent
import android.os.Bundle
import android.service.notification.NotificationListenerService
import android.service.notification.StatusBarNotification
import org.json.JSONObject
import java.net.HttpURLConnection
import java.net.URL
import kotlin.concurrent.thread

class WinerNotificationService : NotificationListenerService() {

    private val mensajesProcesados = HashSet<String>()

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
        if (!permitido) {
            guardarLog(prefs, "Ignorado ($pkg) por modo=$modo")
            return
        }

        if (sbn.notification.flags and Notification.FLAG_GROUP_SUMMARY != 0) return

        val extras = sbn.notification.extras
        val remitente = extras.getString(Notification.EXTRA_TITLE) ?: return
        val mensaje = extras.getCharSequence(Notification.EXTRA_TEXT)?.toString() ?: return

        val claveUnica = "${sbn.key}_${sbn.postTime}_$mensaje"
        if (mensajesProcesados.contains(claveUnica)) return
        mensajesProcesados.add(claveUnica)
        if (mensajesProcesados.size > 100) mensajesProcesados.clear()

        val accionResponder = buscarAccionResponder(sbn.notification)
        if (accionResponder == null) {
            guardarLog(prefs, "Leído de $remitente, pero WhatsApp no dio botón Responder")
            return
        }

        val serverUrl = prefs.getString("url", "") ?: return
        guardarLog(prefs, "Enviando a IA: $remitente -> $mensaje")

        thread {
            try {
                val respuestaIa = consultarServidor(serverUrl, remitente, mensaje)
                if (respuestaIa.isNotEmpty()) {
                    enviarRespuestaNotificacion(accionResponder, respuestaIa)
                    guardarLog(prefs, "✅ Respondido a $remitente")
                } else {
                    guardarLog(prefs, "⚠️ Servidor devolvió vacío")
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
