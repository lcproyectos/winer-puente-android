package com.winer.puente

import android.content.Context
import android.content.Intent
import android.os.Bundle
import android.provider.Settings
import android.widget.*
import androidx.appcompat.app.AppCompatActivity

class MainActivity : AppCompatActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)

        val prefs = getSharedPreferences("WinerPrefs", Context.MODE_PRIVATE)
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

        val modoGuardado = prefs.getInt("modo", 1)
        radioGroup.check(modoGuardado)

        val btnGuardar = Button(this).apply {
            text = "Guardar Configuración"
            setOnClickListener {
                prefs.edit()
                    .putBoolean("activo", switchActivo.isChecked)
                    .putString("url", inputUrl.text.toString().trim())
                    .putInt("modo", radioGroup.checkedRadioButtonId)
                    .apply()
                Toast.makeText(this@MainActivity, "✅ Configuración guardada", Toast.LENGTH_SHORT).show()
            }
        }

        val btnPermisos = Button(this).apply {
            text = "1. Dar Permiso de Notificaciones"
            setOnClickListener {
                startActivity(Intent(Settings.ACTION_NOTIFICATION_LISTENER_SETTINGS))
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

        setContentView(layout)
    }
}
