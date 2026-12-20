package com.bocasana.app

import android.content.Intent
import android.os.Bundle
import android.view.View
import androidx.activity.enableEdgeToEdge
import androidx.appcompat.app.AlertDialog
import androidx.appcompat.app.AppCompatActivity
import androidx.core.view.ViewCompat
import androidx.core.view.WindowInsetsCompat
import com.bocasana.app.databinding.ActivityDentistaBinding
import com.bocasana.app.databinding.ItemBloqueoBinding
import com.bocasana.app.databinding.ItemCitaPanelBinding
import android.widget.EditText
import android.widget.LinearLayout
import android.widget.TextView
import com.google.android.material.snackbar.Snackbar
import java.util.Calendar

// Panel del consultorio: lo usan dentista, recepción y asistente.
class DentistaActivity : AppCompatActivity() {

    private lateinit var binding: ActivityDentistaBinding
    private var fechaSeleccionada = ""

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        binding = ActivityDentistaBinding.inflate(layoutInflater)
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

        binding.cvAgenda.setOnDateChangeListener { _, anio, mes, dia ->
            fechaSeleccionada = formatear(dia, mes, anio)
            mostrarAgenda()
        }

        binding.btnAltaPaciente.setOnClickListener {
            startActivity(Intent(this, AltaPacienteActivity::class.java))
        }
        binding.btnCalificaciones.setOnClickListener { mostrarCalificaciones() }
        binding.btnPacientes.setOnClickListener {
            startActivity(Intent(this, PacientesActivity::class.java))
        }
        binding.btnBloquear.setOnClickListener { elegirBloqueo() }
        binding.btnSalir.setOnClickListener { confirmarSalida() }
    }

    override fun onStart() {
        super.onStart()
        if (!Sesion.exigirSesion(this)) return

        // Lee el nombre y el rol del personal desde Firestore
        Sesion.cargarUsuarioActual(
            alTerminar = { doc ->
                val rol = doc.getString("rol")
                if (!Sesion.esPersonal(rol)) {
                    // Un paciente no debe ver este panel
                    Sesion.abrirPantallaDeRol(this, rol)
                    return@cargarUsuarioActual
                }
                val nombre = doc.getString("nombre") ?: "Consultorio"
                binding.tvPersonal.text = "$nombre · ${Sesion.nombreRol(rol)}"
            },
            alFallar = {
                binding.tvPersonal.text = "Sin conexión: no se pudieron cargar tus datos"
            }
        )
    }

    override fun onResume() {
        super.onResume()
        mostrarAgenda()
    }

    private fun formatear(dia: Int, mes: Int, anio: Int): String =
        String.format("%02d/%02d/%d", dia, mes + 1, anio)

    // Lee de Firestore las citas de todos los pacientes en el día elegido
    private fun mostrarAgenda() {
        val fecha = fechaSeleccionada
        val maximo = CitasStorage.MAX_CITAS_DIA
        binding.tvDiaAgenda.text = "Agenda del $fecha"
        binding.tvAgenda.text = "Cargando…"

        mostrarBloqueos(fecha)
        CitasStorage.citasDelDia(fecha,
            alTerminar = { citas ->
                if (fecha != fechaSeleccionada) return@citasDelDia
                val activas = citas.count { it.estado != CitasStorage.ESTADO_CANCELADA }
                binding.tvResumenDia.text = "Citas del día: $activas"
                binding.pbOcupacion.max = maximo
                binding.pbOcupacion.setProgress(activas.coerceAtMost(maximo), true)
                binding.tvOcupacion.text = "Ocupación del día: $activas de $maximo citas"
                binding.tvAgenda.text = if (citas.isEmpty()) "No hay citas este día" else ""
                binding.tvAgenda.visibility = if (citas.isEmpty()) View.VISIBLE else View.GONE
                pintarAgenda(citas)
            },
            alFallar = { e ->
                binding.tvAgenda.visibility = View.VISIBLE
                binding.tvAgenda.text = "No se pudo cargar la agenda. ${Sesion.mensajeDeError(e)}"
                pintarAgenda(emptyList())
            }
        )
    }

    // Dibuja una tarjeta por cita, con botones Confirmar y Cancelar
    private fun pintarAgenda(citas: List<Cita>) {
        binding.llAgenda.removeAllViews()
        for (c in citas) {
            val b = ItemCitaPanelBinding.inflate(layoutInflater, binding.llAgenda, false)
            b.tvHoraPanel.text = "${c.hora} – ${CitasStorage.horaFin(c.hora, c.consulta)} · ${c.consulta}"
            b.tvPacientePanel.text = c.pacienteNombre.ifEmpty { "Paciente" }
            val molestia = if (c.molestia >= 0) " · molestia ${c.molestia}/10" else ""
            val calificacion = if (c.calificacion > 0) " · ${CitasStorage.estrellas(c.calificacion)}" else ""
            b.tvDetallePanel.text = "Pago: ${c.pago}$molestia$calificacion"
            b.tvEstadoPanel.text = CitasStorage.estadoTexto(c.estado)

            val fondo = when (c.estado) {
                CitasStorage.ESTADO_CONFIRMADA -> R.color.bs_limpieza_fondo
                CitasStorage.ESTADO_CANCELADA -> R.color.bs_fondo
                else -> R.color.bs_revision_fondo
            }
            b.cardCita.setCardBackgroundColor(getColor(fondo))
            b.root.alpha = if (c.estado == CitasStorage.ESTADO_CANCELADA) 0.6f else 1f

            // Pendiente: confirmar o cancelar. Confirmada: solo cancelar. Cancelada: nada.
            b.accionesPanel.visibility =
                if (c.estado == CitasStorage.ESTADO_CANCELADA) View.GONE else View.VISIBLE
            b.btnConfirmarCita.visibility =
                if (c.estado == CitasStorage.ESTADO_PENDIENTE) View.VISIBLE else View.GONE
            b.btnConfirmarCita.setOnClickListener { pedirCambio(c, CitasStorage.ESTADO_CONFIRMADA) }
            b.btnCancelarCita.setOnClickListener { pedirCambio(c, CitasStorage.ESTADO_CANCELADA) }

            // Notas de la consulta
            b.tvNotaPanel.visibility = if (c.notaPaciente.isNotBlank()) View.VISIBLE else View.GONE
            b.tvNotaPanel.text = "Nota para el paciente: ${c.notaPaciente}"
            b.btnNotasCita.visibility =
                if (c.estado == CitasStorage.ESTADO_CANCELADA) View.GONE else View.VISIBLE
            b.btnNotasCita.setOnClickListener { editarNotas(c) }

            binding.llAgenda.addView(b.root)
        }
    }

    // ---------- Notas de la consulta ----------

    // Nota para el paciente (la ve en su historial) y nota privada (solo el consultorio)
    private fun editarNotas(cita: Cita) {
        CitasStorage.notaPrivada(cita.id,
            alTerminar = { privadaActual -> mostrarDialogoNotas(cita, privadaActual) },
            alFallar = { mostrarDialogoNotas(cita, "") }
        )
    }

    private fun mostrarDialogoNotas(cita: Cita, privadaActual: String) {
        val densidad = resources.displayMetrics.density
        val p = (20 * densidad).toInt()
        val contenedor = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(p, p / 2, p, 0)
        }
        val tituloPublica = TextView(this).apply { text = "Para el paciente (diagnóstico, tratamiento, siguiente cita)" }
        val publica = EditText(this).apply {
            setText(cita.notaPaciente)
            minLines = 2
            maxLines = 6
        }
        val tituloPrivada = TextView(this).apply {
            text = "Privada, solo el consultorio"
            setPadding(0, p / 2, 0, 0)
        }
        val privada = EditText(this).apply {
            setText(privadaActual)
            minLines = 2
            maxLines = 6
        }
        contenedor.addView(tituloPublica)
        contenedor.addView(publica)
        contenedor.addView(tituloPrivada)
        contenedor.addView(privada)

        AlertDialog.Builder(this)
            .setTitle("Notas · ${cita.pacienteNombre.ifEmpty { "Paciente" }}")
            .setMessage("${cita.consulta} · ${cita.fecha} ${cita.hora}")
            .setView(contenedor)
            .setPositiveButton("Guardar") { _, _ ->
                CitasStorage.guardarNotas(cita, publica.text.toString().trim(), privada.text.toString().trim(),
                    alTerminar = {
                        Snackbar.make(binding.root, "Notas guardadas", Snackbar.LENGTH_SHORT).show()
                        mostrarAgenda()
                    },
                    alFallar = { e ->
                        Snackbar.make(binding.root, Sesion.mensajeDeError(e), Snackbar.LENGTH_LONG).show()
                    }
                )
            }
            .setNegativeButton("Cancelar", null)
            .show()
    }

    // ---------- Horarios bloqueados ----------

    private fun mostrarBloqueos(fecha: String) {
        binding.llBloqueos.removeAllViews()
        CitasStorage.bloqueosDelDia(fecha,
            alTerminar = { bloqueos ->
                if (fecha != fechaSeleccionada) return@bloqueosDelDia
                binding.llBloqueos.removeAllViews()
                for (bl in bloqueos) {
                    val b = ItemBloqueoBinding.inflate(layoutInflater, binding.llBloqueos, false)
                    val motivo = if (bl.motivo.isNotBlank()) " · ${bl.motivo}" else ""
                    b.tvBloqueo.text = "Cerrado ${CitasStorage.textoHora(bl.inicio)} – " +
                            "${CitasStorage.textoHora(bl.fin)}$motivo"
                    b.btnQuitarBloqueo.setOnClickListener {
                        CitasStorage.quitarBloqueo(bl,
                            alTerminar = {
                                Snackbar.make(binding.root, "Horario abierto de nuevo", Snackbar.LENGTH_SHORT).show()
                                mostrarAgenda()
                            },
                            alFallar = { e ->
                                Snackbar.make(binding.root, Sesion.mensajeDeError(e), Snackbar.LENGTH_LONG).show()
                            }
                        )
                    }
                    binding.llBloqueos.addView(b.root)
                }
            },
            alFallar = { }
        )
    }

    // Paso 1: todo el día o un horario
    private fun elegirBloqueo() {
        val fecha = fechaSeleccionada
        val horas = CitasStorage.horasDelDia(fecha)
        if (horas.size < 2) {
            Snackbar.make(binding.root, "Ese día el consultorio está cerrado.", Snackbar.LENGTH_SHORT).show()
            return
        }
        AlertDialog.Builder(this)
            .setTitle("Bloquear el $fecha")
            .setItems(arrayOf("Todo el día", "Un horario")) { _, i ->
                if (i == 0) pedirMotivo(fecha, horas.first(), horas.last())
                else elegirInicio(fecha, horas)
            }
            .setNegativeButton("Cancelar", null)
            .show()
    }

    // Paso 2: hora de inicio
    private fun elegirInicio(fecha: String, horas: List<Int>) {
        val inicios = horas.dropLast(1)
        AlertDialog.Builder(this)
            .setTitle("¿Desde qué hora?")
            .setItems(inicios.map { CitasStorage.textoHora(it) }.toTypedArray()) { _, i ->
                elegirFin(fecha, inicios[i], horas.filter { it > inicios[i] })
            }
            .setNegativeButton("Cancelar", null)
            .show()
    }

    // Paso 3: hora de fin
    private fun elegirFin(fecha: String, inicio: Int, fines: List<Int>) {
        AlertDialog.Builder(this)
            .setTitle("¿Hasta qué hora?")
            .setItems(fines.map { CitasStorage.textoHora(it) }.toTypedArray()) { _, i ->
                pedirMotivo(fecha, inicio, fines[i])
            }
            .setNegativeButton("Cancelar", null)
            .show()
    }

    // Paso 4: motivo opcional y guardar
    private fun pedirMotivo(fecha: String, inicio: Int, fin: Int) {
        val campo = EditText(this).apply { hint = "Motivo (opcional): vacaciones, comida…" }
        AlertDialog.Builder(this)
            .setTitle("Cerrar ${CitasStorage.textoHora(inicio)} – ${CitasStorage.textoHora(fin)}")
            .setMessage("Los pacientes no podrán agendar en ese horario.")
            .setView(campo)
            .setPositiveButton("Bloquear") { _, _ ->
                CitasStorage.bloquear(fecha, inicio, fin, campo.text.toString().trim(),
                    alTerminar = {
                        Snackbar.make(binding.root, "Horario bloqueado", Snackbar.LENGTH_SHORT).show()
                        mostrarAgenda()
                    },
                    alFallar = { e ->
                        val mensaje = if (e is HorarioOcupadoException) e.message ?: "" else Sesion.mensajeDeError(e)
                        Snackbar.make(binding.root, mensaje, Snackbar.LENGTH_LONG).show()
                    }
                )
            }
            .setNegativeButton("Cancelar", null)
            .show()
    }

    // Promedio y comentarios de las citas calificadas por los pacientes
    private fun mostrarCalificaciones() {
        binding.btnCalificaciones.isEnabled = false
        CitasStorage.calificaciones(
            alTerminar = { citas ->
                binding.btnCalificaciones.isEnabled = true
                val mensaje = if (citas.isEmpty()) {
                    "Todavía no hay calificaciones."
                } else {
                    val promedio = citas.map { it.calificacion }.average()
                    val encabezado = String.format("Promedio: %.1f de 5 (%d calificaciones)", promedio, citas.size)
                    val ultimas = citas.take(15).joinToString("\n\n") { c ->
                        val nota = if (c.comentario.isNotBlank()) "\n“${c.comentario}”" else ""
                        "${CitasStorage.estrellas(c.calificacion)}  ${c.pacienteNombre.ifEmpty { "Paciente" }}\n" +
                                "${c.consulta} · ${c.fecha}$nota"
                    }
                    "$encabezado\n\n$ultimas"
                }
                AlertDialog.Builder(this)
                    .setTitle("Calificaciones de los pacientes")
                    .setMessage(mensaje)
                    .setPositiveButton("Cerrar", null)
                    .show()
            },
            alFallar = { e ->
                binding.btnCalificaciones.isEnabled = true
                Snackbar.make(binding.root, Sesion.mensajeDeError(e), Snackbar.LENGTH_LONG).show()
            }
        )
    }

    // Confirmar o cancelar desde el panel
    private fun pedirCambio(cita: Cita, nuevoEstado: String) {
        val confirmar = nuevoEstado == CitasStorage.ESTADO_CONFIRMADA
        val titulo = if (confirmar) "Confirmar cita" else "Cancelar cita"
        val mensaje = "${cita.pacienteNombre.ifEmpty { "Paciente" }}\n" +
                "${cita.consulta} · ${cita.fecha} a las ${cita.hora}\n\n" +
                if (confirmar) "¿Confirmar esta cita?" else "¿Cancelar esta cita? El horario quedará libre."
        AlertDialog.Builder(this)
            .setTitle(titulo)
            .setMessage(mensaje)
            .setPositiveButton(if (confirmar) "Sí, confirmar" else "Sí, cancelar") { _, _ ->
                CitasStorage.cambiarEstado(cita, nuevoEstado,
                    alTerminar = {
                        Snackbar.make(
                            binding.root,
                            if (confirmar) "Cita confirmada" else "Cita cancelada; el horario quedó libre",
                            Snackbar.LENGTH_SHORT
                        ).show()
                        mostrarAgenda()
                    },
                    alFallar = { e ->
                        Snackbar.make(binding.root, Sesion.mensajeDeError(e), Snackbar.LENGTH_LONG).show()
                    }
                )
            }
            .setNegativeButton("No", null)
            .show()
    }

    private fun confirmarSalida() {
        AlertDialog.Builder(this)
            .setTitle("Cerrar sesión")
            .setMessage("¿Deseas salir del panel del consultorio?")
            .setPositiveButton("Sí, salir") { _, _ -> Sesion.cerrarSesion(this) }
            .setNegativeButton("Cancelar", null)
            .show()
    }
}
