package com.winer.puente

import android.content.Context
import android.content.Intent
import android.os.Bundle
import android.provider.Settings
import android.widget.*
import androidx.appcompat.app.AppCompatActivity
import org.json.JSONObject
import java.net.HttpURLConnection
import java.net.URL
import kotlin.concurrent.thread

class MainActivity : AppCompatActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)

        val prefs = getSharedPreferences("WinerPrefs", Context.MODE_PRIVATE)
        val scroll = ScrollView(this)
        val layout = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(48, 48, 48, 48)
        }

        val titulo = TextView(this).apply {
            text = "Configuración Puente WINER"
            textSize = 20f
            setPadding(0, 0, 0, 24)
        }

        val switchActivo = Switch(this).apply {
            text = "Activar Respuestas Automáticas"
            isChecked = prefs.getBoolean("activo", true)
            setPadding(0, 0, 0, 24)
        }

        val labelUrl = TextView(this).apply { text = "URL de tu Servidor (/whatsauto):" }
        val inputUrl = EditText(this).apply {
            setText(prefs.getString("url", "https://onrender.com"))
        }

        val labelModo = TextView(this).apply {
            text = "\n¿Qué WhatsApp escuchar?"
            setPadding(0, 16, 0, 8)
        }

        val radioGroup = RadioGroup(this)
        val rbBusiness = RadioButton(this).apply { text = "Solo WhatsApp Business"; id = 1 }
        val rbNormal = RadioButton(this).apply { text = "Solo WhatsApp Normal"; id = 2 }
        val rbAmbos = RadioButton(this).apply { text = "Ambos (Business y Normal)"; id = 3 }
        radioGroup.addView(rbBusiness)
        radioGroup.addView(rbNormal)
        radioGroup.addView(rbAmbos)
        radioGroup.check(prefs.getInt("modo", 3))

        val txtLog = TextView(this).apply {
            text = "\nEstado: " + prefs.getString("ultimo_log", "Esperando mensajes...")
            setPadding(0, 24, 0, 24)
        }

        val btnGuardar = Button(this).apply {
            text = "1. Guardar Configuración"
            setOnClickListener {
                prefs.edit()
                    .putBoolean("activo", switchActivo.isChecked)
                    .putString("url", inputUrl.text.toString().trim())
                    .putInt("modo", radioGroup.checkedRadioButtonId)
                    .apply()
                Toast.makeText(this@MainActivity, "✅ Guardado", Toast.LENGTH_SHORT).show()
            }
        }

        val btnPermisos = Button(this).apply {
            text = "2. Dar Permiso de Notificaciones"
            setOnClickListener {
                startActivity(Intent(Settings.ACTION_NOTIFICATION_LISTENER_SETTINGS))
            }
        }

        val btnProbar = Button(this).apply {
            text = "3. Probar Conexión con Render"
            setOnClickListener {
                val urlTest = inputUrl.text.toString().trim()
                txtLog.text = "\nEnviando prueba a Render..."
                thread {
                    try {
                        val conn = (URL(urlTest).openConnection() as HttpURLConnection).apply {
                            requestMethod = "POST"
                            setRequestProperty("Content-Type", "application/json; charset=UTF-8")
                            doOutput = true
                            connectTimeout = 20000
                            readTimeout = 25000
                        }
                        val body = JSONObject().put("sender", "PruebaApp").put("message", "Hola").toString()
                        conn.outputStream.use { it.write(body.toByteArray(Charsets.UTF_8)) }
                        val code = conn.responseCode
                        val resp = if (code == 200) conn.inputStream.bufferedReader().readText() else "Error HTTP $code"
                        runOnUiThread { txtLog.text = "\nRespuesta Render ($code):\n$resp" }
                    } catch (e: Exception) {
                        runOnUiThread { txtLog.text = "\nFallo de red: ${e.message}" }
                    }
                }
            }
        }

        layout.addView(titulo)
        layout.addView(switchActivo)
        layout.addView(labelUrl)
        layout.addView(inputUrl)
        layout.addView(labelModo)
        layout.addView(radioGroup)
        layout.addView(btnGuardar)
        layout.addView(btnPermisos)
        layout.addView(btnProbar)
        layout.addView(txtLog)
        scroll.addView(layout)
        setContentView(scroll)
    }
}
