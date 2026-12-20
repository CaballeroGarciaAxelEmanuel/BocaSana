package com.bocasana.app

import android.content.Intent
import android.os.Bundle
import androidx.activity.enableEdgeToEdge
import androidx.appcompat.app.AppCompatActivity
import androidx.core.view.ViewCompat
import androidx.core.view.WindowInsetsCompat
import com.bocasana.app.databinding.ActivityCitasBinding
import java.util.Calendar

class CitasActivity : AppCompatActivity() {

    private lateinit var binding: ActivityCitasBinding
    private var fechaSeleccionada = ""

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        binding = ActivityCitasBinding.inflate(layoutInflater)
        setContentView(binding.root)
        ViewCompat.setOnApplyWindowInsetsListener(binding.main) { v, insets ->
            val systemBars = insets.getInsets(WindowInsetsCompat.Type.systemBars())
            v.setPadding(systemBars.left, systemBars.top, systemBars.right, systemBars.bottom)
            insets
        }

        val hoy = Calendar.getInstance()
        fechaSeleccionada = formatear(
            hoy.get(Calendar.DAY_OF_MONTH), hoy.get(Calendar.MONTH), hoy.get(Calendar.YEAR)
        )
        mostrarCitas()

        binding.cvCitas.setOnDateChangeListener { _, anio, mes, dia ->
            fechaSeleccionada = formatear(dia, mes, anio)
            mostrarCitas()
        }

        binding.btnAgendar.setOnClickListener {
            startActivity(Intent(this, AgendarCitaActivity::class.java))
        }
        binding.btnVolver.setOnClickListener { finish() }
    }

    override fun onResume() {
        super.onResume()
        mostrarCitas()
    }

    private fun formatear(dia: Int, mes: Int, anio: Int): String =
        String.format("%02d/%02d/%d", dia, mes + 1, anio)

    // Lee de Firestore las citas del paciente y muestra las del día elegido
    private fun mostrarCitas() {
        val fecha = fechaSeleccionada
        binding.tvDia.text = "Citas del $fecha"
        binding.tvCitasDia.text = "Cargando…"
        CitasStorage.misCitas(
            alTerminar = { todas ->
                if (fecha != fechaSeleccionada) return@misCitas
                val citas = todas.filter { it.fecha == fecha }
                binding.tvCitasDia.text = if (citas.isEmpty()) {
                    "No hay citas este día"
                } else {
                    citas.joinToString("\n") {
                        "${it.hora} – ${CitasStorage.horaFin(it.hora, it.consulta)} · ${it.consulta} · " +
                                CitasStorage.estadoTexto(it.estado)
                    }
                }
            },
            alFallar = { e -> binding.tvCitasDia.text = Sesion.mensajeDeError(e) }
        )
    }

    override fun onStart() {
        super.onStart()
        Sesion.exigirSesion(this)
    }
}