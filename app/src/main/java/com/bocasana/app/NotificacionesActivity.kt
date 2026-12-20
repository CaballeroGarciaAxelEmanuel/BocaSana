package com.bocasana.app

import android.app.TimePickerDialog
import android.graphics.Color
import android.os.Bundle
import android.widget.Button
import android.widget.SeekBar
import androidx.activity.enableEdgeToEdge
import androidx.appcompat.app.AppCompatActivity
import androidx.core.view.ViewCompat
import androidx.core.view.WindowInsetsCompat
import com.bocasana.app.databinding.ActivityNotificacionesBinding
import com.google.android.material.card.MaterialCardView
import java.util.Calendar

class NotificacionesActivity : AppCompatActivity() {

    private lateinit var binding: ActivityNotificacionesBinding
    private var sinLeer = 3

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        binding = ActivityNotificacionesBinding.inflate(layoutInflater)
        setContentView(binding.root)
        ViewCompat.setOnApplyWindowInsetsListener(binding.main) { v, insets ->
            val systemBars = insets.getInsets(WindowInsetsCompat.Type.systemBars())
            v.setPadding(systemBars.left, systemBars.top, systemBars.right, systemBars.bottom)
            insets
        }

        actualizarContador()

        binding.btnLeida1.setOnClickListener { marcarLeida(binding.card1, binding.btnLeida1) }
        binding.btnLeida2.setOnClickListener { marcarLeida(binding.card2, binding.btnLeida2) }
        binding.btnLeida3.setOnClickListener { marcarLeida(binding.card3, binding.btnLeida3) }

        configurarAnticipacion()
        configurarHoraConsejo()

        binding.btnVolver.setOnClickListener { finish() }
    }

    private fun marcarLeida(tarjeta: MaterialCardView, boton: Button) {
        tarjeta.setCardBackgroundColor(Color.WHITE)
        tarjeta.strokeWidth = 2
        tarjeta.strokeColor = Color.LTGRAY
        boton.text = "Leída"
        boton.isEnabled = false
        sinLeer--
        actualizarContador()
    }

    private fun actualizarContador() {
        binding.tvContador.text = when (sinLeer) {
            0 -> "No tienes notificaciones sin leer"
            1 -> "Tienes 1 notificación sin leer"
            else -> "Tienes $sinLeer notificaciones sin leer"
        }
    }

    private fun configurarAnticipacion() {
        binding.sbAnticipacion.setOnSeekBarChangeListener(object : SeekBar.OnSeekBarChangeListener {
            override fun onProgressChanged(seekBar: SeekBar?, progress: Int, fromUser: Boolean) {
                val horas = progress + 1
                binding.tvAnticipacion.text =
                    if (horas == 1) "Avisarme 1 hora antes" else "Avisarme $horas horas antes"
            }

            override fun onStartTrackingTouch(seekBar: SeekBar?) {}
            override fun onStopTrackingTouch(seekBar: SeekBar?) {}
        })
    }

    private fun configurarHoraConsejo() {
        binding.btnHoraConsejo.setOnClickListener {
            val c = Calendar.getInstance()
            TimePickerDialog(this, { _, h, m ->
                binding.tvHoraConsejo.text = String.format("Consejo diario a las %02d:%02d", h, m)
            }, c.get(Calendar.HOUR_OF_DAY), c.get(Calendar.MINUTE), true).show()
        }
    }
}