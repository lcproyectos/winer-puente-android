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

        val modo = prefs.getInt("modo", 1)
        val pkg = sbn.packageName

        val permitido = when (modo) {
            1 -> pkg == "com.whatsapp.w4b"
            2 -> pkg == "com.whatsapp"
            3 -> pkg == "com.whatsapp.w4b" || pkg == "com.whatsapp"
            else -> false
        }
        if (!permitido) return

        val extras = sbn.notification.extras
        val remitente = extras.getString(Notification.EXTRA_TITLE) ?: return
        val mensaje = extras.getCharSequence(Notification.EXTRA_TEXT)?.toString() ?: return

        if (sbn.notification.flags and Notification.FLAG_GROUP_SUMMARY != 0) return

        val claveUnica = "${sbn.key}_${sbn.postTime}_$mensaje"
        if (mensajesProcesados.contains(claveUnica)) return
        mensajesProcesados.add(claveUnica)
        if (mensajesProcesados.size > 100) mensajesProcesados.clear()

        val accionResponder = buscarAccionResponder(sbn.notification) ?: return
        val serverUrl = prefs.getString("url", "") ?: return
        if (serverUrl.isEmpty()) return

        thread {
            try {
                val respuestaIa = consultarServidor(serverUrl, remitente, mensaje)
                if (respuestaIa.isNotEmpty()) {
                    enviarRespuestaNotificacion(accionResponder, respuestaIa)
                }
            } catch (e: Exception) {
                e.printStackTrace()
            }
        }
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
        val url = URL(urlStr)
        val conn = url.openConnection() as HttpURLConnection
        conn.requestMethod = "POST"
        conn.setRequestProperty("Content-Type", "application/json; charset=UTF-8")
        conn.doOutput = true
        conn.connectTimeout = 15000
        conn.readTimeout = 20000

        val jsonBody = JSONObject().apply {
            put("sender", sender)
            put("message", message)
        }

        conn.outputStream.use { os ->
            os.write(jsonBody.toString().toByteArray(Charsets.UTF_8))
        }

        if (conn.responseCode == 200) {
            val respuestaTexto = conn.inputStream.bufferedReader().use { it.readText() }
            val jsonResp = JSONObject(respuestaTexto)
            return jsonResp.optString("reply", "")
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
