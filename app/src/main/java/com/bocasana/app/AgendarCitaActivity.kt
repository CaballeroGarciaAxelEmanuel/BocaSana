package com.bocasana.app

import android.app.DatePickerDialog
import android.content.Intent
import android.os.Bundle
import android.widget.ArrayAdapter
import android.widget.SeekBar
import androidx.activity.enableEdgeToEdge
import androidx.appcompat.app.AlertDialog
import androidx.appcompat.app.AppCompatActivity
import androidx.core.view.ViewCompat
import androidx.core.view.WindowInsetsCompat
import com.bocasana.app.databinding.ActivityAgendarCitaBinding
import com.google.android.material.snackbar.Snackbar
import java.util.Calendar

class AgendarCitaActivity : AppCompatActivity() {

    private lateinit var binding: ActivityAgendarCitaBinding
    private var consulta = ""
    private var fecha = ""
    private var hora = ""
    private var molestia = 0
    private var nombrePaciente = ""

    // Si llega una cita para reagendar, esta pantalla la cambia en lugar de crear una nueva
    private var citaAnterior: Cita? = null

    companion object {
        const val EXTRA_REAGENDAR_ID = "REAGENDAR_ID"
        const val EXTRA_REAGENDAR_FECHA = "REAGENDAR_FECHA"
        const val EXTRA_REAGENDAR_HORA = "REAGENDAR_HORA"
        const val EXTRA_REAGENDAR_CONSULTA = "REAGENDAR_CONSULTA"
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        binding = ActivityAgendarCitaBinding.inflate(layoutInflater)
        setContentView(binding.root)
        ViewCompat.setOnApplyWindowInsetsListener(binding.main) { v, insets ->
            val systemBars = insets.getInsets(WindowInsetsCompat.Type.systemBars())
            v.setPadding(systemBars.left, systemBars.top, systemBars.right, systemBars.bottom)
            insets
        }

        configurarConsulta()
        configurarFecha()
        configurarHora()
        configurarMolestia()

        binding.btnConfirmar.setOnClickListener { intentarConfirmar() }
        prepararReagendar()
    }

    // Modo reagendar: muestra la cita actual y deja elegido el mismo tipo de consulta
    private fun prepararReagendar() {
        val id = intent.getStringExtra(EXTRA_REAGENDAR_ID) ?: return
        val anterior = Cita(
            id = id,
            fecha = intent.getStringExtra(EXTRA_REAGENDAR_FECHA) ?: "",
            hora = intent.getStringExtra(EXTRA_REAGENDAR_HORA) ?: "",
            consulta = intent.getStringExtra(EXTRA_REAGENDAR_CONSULTA) ?: ""
        )
        citaAnterior = anterior
        if (anterior.consulta in CitasStorage.TIPOS_CONSULTA) {
            consulta = anterior.consulta
            binding.actvConsulta.setText(consulta, false)
            binding.tvDuracion.text = "Duración aproximada: ${CitasStorage.duracionTexto(consulta)}"
        }
        binding.btnConfirmar.text = "Reagendar cita"
        binding.tvResumen.text =
            "Estás cambiando tu cita de ${anterior.consulta} del ${anterior.fecha} a las ${anterior.hora}. " +
                    "Al confirmar, esa cita se cancela y su horario queda libre."
    }

    // ---------- Tipo de consulta ----------

    private fun configurarConsulta() {
        val tipos = CitasStorage.TIPOS_CONSULTA.keys.toList()
        val adapter = ArrayAdapter(this, android.R.layout.simple_list_item_1, tipos)
        binding.actvConsulta.setAdapter(adapter)
        binding.actvConsulta.setOnItemClickListener { _, _, posicion, _ ->
            consulta = tipos[posicion]
            binding.tvDuracion.text = "Duración aproximada: ${CitasStorage.duracionTexto(consulta)}"
            // La duración cambia qué horarios caben, así que se vuelve a elegir la hora
            limpiarHora()
        }
    }

    // ---------- Fecha ----------

    private fun configurarFecha() {
        binding.btnFecha.setOnClickListener {
            val c = Calendar.getInstance()
            val dialogo = DatePickerDialog(this, { _, anio, mes, dia ->
                val elegida = String.format("%02d/%02d/%d", dia, mes + 1, anio)
                limpiarHora()

                if (CitasStorage.abreEseDia(elegida)) {
                    fecha = elegida
                    binding.tvFecha.text = "Fecha: $fecha"
                } else {
                    fecha = ""
                    binding.tvFecha.text = "Fecha: sin seleccionar"
                    Snackbar.make(
                        binding.root,
                        "Los domingos no hay servicio. Elige de lunes a sábado.",
                        Snackbar.LENGTH_LONG
                    ).setAction("Entendido") { }.show()
                }
            }, c.get(Calendar.YEAR), c.get(Calendar.MONTH), c.get(Calendar.DAY_OF_MONTH))
            dialogo.datePicker.minDate = System.currentTimeMillis() - 1000
            dialogo.show()
        }
    }

    // ---------- Hora: solo horarios disponibles ----------

    private fun configurarHora() {
        binding.btnHora.setOnClickListener {
            if (consulta.isEmpty()) {
                Snackbar.make(binding.root, "Primero elige el tipo de consulta", Snackbar.LENGTH_SHORT).show()
                return@setOnClickListener
            }
            if (fecha.isEmpty()) {
                Snackbar.make(binding.root, "Primero elige la fecha", Snackbar.LENGTH_SHORT).show()
                return@setOnClickListener
            }

            binding.btnHora.isEnabled = false
            CitasStorage.horariosDisponibles(fecha, consulta, ignorarCitaId = citaAnterior?.id ?: "",
                alTerminar = { disponibles ->
                    binding.btnHora.isEnabled = true
                    mostrarHorarios(disponibles)
                },
                alFallar = { e ->
                    binding.btnHora.isEnabled = true
                    Snackbar.make(binding.root, Sesion.mensajeDeError(e), Snackbar.LENGTH_LONG).show()
                }
            )
        }
    }

    private fun mostrarHorarios(disponibles: List<String>) {
        run {
            if (disponibles.isEmpty()) {
                Snackbar.make(
                    binding.root,
                    "No hay horarios disponibles el $fecha para $consulta. Elige otra fecha.",
                    Snackbar.LENGTH_LONG
                ).setAction("Entendido") { }.show()
                return
            }

            // Se muestra el rango completo, por ejemplo "09:00 – 10:00"
            val opciones = disponibles.map { "$it – ${CitasStorage.horaFin(it, consulta)}" }

            AlertDialog.Builder(this)
                .setTitle("Horarios disponibles · $fecha")
                .setItems(opciones.toTypedArray()) { _, i ->
                    hora = disponibles[i]
                    binding.tvHora.text = "Hora: ${opciones[i]}"
                }
                .setNegativeButton("Cancelar", null)
                .show()
        }
    }

    private fun limpiarHora() {
        hora = ""
        binding.tvHora.text = "Hora: sin seleccionar"
    }

    // ---------- Molestia (opcional para cualquier consulta) ----------

    private fun configurarMolestia() {
        binding.sbMolestia.setOnSeekBarChangeListener(object : SeekBar.OnSeekBarChangeListener {
            override fun onProgressChanged(seekBar: SeekBar?, progress: Int, fromUser: Boolean) {
                molestia = progress
                binding.tvMolestia.text = "$progress / 10"
            }

            override fun onStartTrackingTouch(seekBar: SeekBar?) {}
            override fun onStopTrackingTouch(seekBar: SeekBar?) {}
        })
    }

    // ---------- Confirmar ----------

    private fun intentarConfirmar() {
        var pago = ""
        when {
            binding.rbEfectivo.isChecked -> pago = "Efectivo"
            binding.rbTarjeta.isChecked -> pago = "Tarjeta"
        }

        if (consulta.isEmpty() || pago.isEmpty() || fecha.isEmpty() || hora.isEmpty()) {
            Snackbar.make(
                binding.root,
                "Selecciona consulta, fecha, hora y método de pago",
                Snackbar.LENGTH_LONG
            ).setAction("Entendido") { }.show()
            return
        }

        if (CitasStorage.yaPaso(fecha, hora)) {
            limpiarHora()
            Snackbar.make(
                binding.root,
                "Esa hora ya pasó. Elige otra.",
                Snackbar.LENGTH_LONG
            ).setAction("Entendido") { }.show()
            return
        }

        var mensaje = "Consulta: $consulta" +
                "\nDuración: ${CitasStorage.duracionTexto(consulta)}" +
                "\nFecha: $fecha" +
                "\nHora: $hora – ${CitasStorage.horaFin(hora, consulta)}"
        if (molestia > 0) {
            mensaje += "\nNivel de molestia: $molestia / 10"
        }
        mensaje += "\nPago: $pago" +
                "\nAnticipo: 50% del costo para confirmar la cita" +
                "\n\n¿Deseas agendar esta cita?"

        AlertDialog.Builder(this)
            .setTitle(if (citaAnterior != null) "Reagendar cita" else "Confirmar cita")
            .setMessage(mensaje)
            .setPositiveButton("Sí, agendar") { _, _ -> agendar(pago) }
            .setNegativeButton("Cancelar") { dialog, _ ->
                dialog.dismiss()
                Snackbar.make(binding.root, "La cita no se agendó", Snackbar.LENGTH_SHORT).show()
            }
            .show()
    }

    private fun agendar(pago: String) {
        val uid = Sesion.auth.currentUser?.uid
        if (uid == null) {
            Sesion.irAlLogin(this)
            return
        }
        val molestiaFinal = if (molestia > 0) molestia else -1
        val recordatorio = binding.cbRecordatorio.isChecked
        val cita = Cita(
            pacienteUid = uid,
            pacienteNombre = nombrePaciente,
            consulta = consulta,
            fecha = fecha,
            hora = hora,
            pago = pago,
            molestia = molestiaFinal,
            recordatorio = recordatorio
        )

        // Se guarda en Firestore con una transacción: si otro paciente tomó
        // el horario un instante antes, la cita no se guarda
        binding.btnConfirmar.isEnabled = false
        // Al reagendar, revisa que la cita anterior todavía se pueda cambiar
        val anterior = citaAnterior
        if (anterior != null && !CitasStorage.puedeCancelarPaciente(anterior)) {
            binding.btnConfirmar.isEnabled = true
            Snackbar.make(
                binding.root,
                "Tu cita actual es en menos de ${CitasStorage.HORAS_MIN_CANCELAR} h. Llama al consultorio para cambiarla.",
                Snackbar.LENGTH_LONG
            ).setAction("Entendido") { }.show()
            return
        }
        val alTerminar: (String) -> Unit = {
                val intent = Intent(this, DetalleCitaActivity::class.java).apply {
                    putExtra("EXTRA_CONSULTA", consulta)
                    putExtra("EXTRA_FECHA", fecha)
                    putExtra("EXTRA_HORA", hora)
                    putExtra("EXTRA_MOLESTIA", molestiaFinal)
                    putExtra("EXTRA_PAGO", pago)
                    putExtra("EXTRA_RECORDATORIO", recordatorio)
                }
                startActivity(intent)
                finish()
            }
        val alFallar: (Exception) -> Unit = { e ->
                binding.btnConfirmar.isEnabled = true
                val mensaje = if (e is HorarioOcupadoException) {
                    limpiarHora()
                    "Ese horario acaba de ocuparse. Elige otra hora."
                } else {
                    Sesion.mensajeDeError(e)
                }
                Snackbar.make(binding.root, mensaje, Snackbar.LENGTH_LONG)
                    .setAction("Entendido") { }.show()
            }

        if (anterior != null) {
            CitasStorage.reagendar(anterior, cita, alTerminar, alFallar)
        } else {
            CitasStorage.agendar(cita, alTerminar, alFallar)
        }
    }

    // Sesión obligatoria y nombre del paciente para la agenda del consultorio
    override fun onStart() {
        super.onStart()
        if (!Sesion.exigirSesion(this)) return
        Sesion.cargarUsuarioActual(
            alTerminar = { doc -> nombrePaciente = doc.getString("nombre") ?: "" },
            alFallar = { }
        )
    }
}
