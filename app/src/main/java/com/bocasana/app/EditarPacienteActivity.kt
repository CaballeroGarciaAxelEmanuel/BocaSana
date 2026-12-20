package com.bocasana.app

import android.os.Bundle
import android.text.InputType
import android.view.View
import android.widget.ArrayAdapter
import android.widget.EditText
import android.widget.LinearLayout
import android.widget.RadioButton
import android.widget.RadioGroup
import androidx.appcompat.app.AlertDialog
import androidx.activity.enableEdgeToEdge
import androidx.appcompat.app.AppCompatActivity
import androidx.core.view.ViewCompat
import androidx.core.view.WindowInsetsCompat
import androidx.core.widget.doAfterTextChanged
import com.bocasana.app.databinding.ActivityEditarPacienteBinding
import com.google.android.material.snackbar.Snackbar
import com.google.android.material.textfield.TextInputLayout
import com.google.firebase.firestore.FieldValue

// El personal consulta y corrige el expediente de un paciente, y ve sus citas
class EditarPacienteActivity : AppCompatActivity() {

    companion object {
        const val EXTRA_UID = "PACIENTE_UID"
    }

    private lateinit var binding: ActivityEditarPacienteBinding
    private var uid = ""
    private var nombrePaciente = ""
    private val tiposSangre = listOf("A+", "A-", "B+", "B-", "AB+", "AB-", "O+", "O-", "No sabe")
    private val parentescos = listOf("Madre", "Padre")

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        binding = ActivityEditarPacienteBinding.inflate(layoutInflater)
        setContentView(binding.root)
        ViewCompat.setOnApplyWindowInsetsListener(binding.main) { v, insets ->
            val systemBars = insets.getInsets(WindowInsetsCompat.Type.systemBars())
            v.setPadding(systemBars.left, systemBars.top, systemBars.right, systemBars.bottom)
            insets
        }

        setSupportActionBar(binding.toolbar)
        supportActionBar?.setDisplayHomeAsUpEnabled(true)
        binding.toolbar.setNavigationOnClickListener { finish() }

        uid = intent.getStringExtra(EXTRA_UID) ?: ""
        binding.actvSangre.setAdapter(ArrayAdapter(this, android.R.layout.simple_list_item_1, tiposSangre))
        binding.actvParentesco.setAdapter(ArrayAdapter(this, android.R.layout.simple_list_item_1, parentescos))
        binding.etEdad.doAfterTextChanged { actualizarTutor() }
        binding.btnGuardar.setOnClickListener { guardar() }
        binding.btnNuevoTratamiento.setOnClickListener { nuevoTratamiento() }
    }

    override fun onStart() {
        super.onStart()
        if (!Sesion.exigirSesion(this)) return
        if (uid.isEmpty()) {
            finish()
            return
        }
        cargar()
        cargarCitas()
        cargarTratamientos()
    }

    private fun esMenor(): Boolean = (binding.etEdad.text.toString().toIntOrNull() ?: 99) < 18

    private fun actualizarTutor() {
        binding.seccionTutor.visibility = if (esMenor()) View.VISIBLE else View.GONE
    }

    private fun cargar() {
        Sesion.db.collection(Sesion.COLECCION_USUARIOS).document(uid).get()
            .addOnSuccessListener { d ->
                nombrePaciente = d.getString("nombre") ?: ""
                binding.toolbar.title = d.getString("nombre") ?: "Expediente del paciente"
                binding.tvCorreoPaciente.text = "Correo de acceso: ${d.getString("correo") ?: "—"}"
                binding.etNombre.setText(d.getString("nombre") ?: "")
                binding.etEdad.setText((d.getLong("edad") ?: 0L).toString())
                binding.etCurp.setText(d.getString("curp") ?: "")
                binding.etTelefono.setText(d.getString("telefono") ?: "")
                binding.actvSangre.setText(d.getString("tipoSangre") ?: "", false)
                binding.etAlergias.setText(d.getString("alergias") ?: "")
                binding.etEnfermedades.setText(d.getString("enfermedades") ?: "")
                binding.etMedicamentos.setText(d.getString("medicamentos") ?: "")
                binding.etTutorNombre.setText(d.getString("tutorNombre") ?: "")
                binding.actvParentesco.setText(d.getString("tutorParentesco") ?: "", false)
                actualizarTutor()
            }
            .addOnFailureListener { e -> mensaje(Sesion.mensajeDeError(e)) }
    }

    // Citas del paciente, de la más reciente a la más antigua
    private fun cargarCitas() {
        Sesion.db.collection("citas").whereEqualTo("pacienteUid", uid).get()
            .addOnSuccessListener { r ->
                val citas = CitasStorage.ordenar(r.documents.map { d ->
                    Cita(
                        id = d.id,
                        consulta = d.getString("consulta") ?: "",
                        fecha = d.getString("fecha") ?: "",
                        hora = d.getString("hora") ?: "",
                        estado = d.getString("estado") ?: CitasStorage.ESTADO_PENDIENTE,
                        calificacion = (d.getLong("calificacion") ?: 0L).toInt()
                    )
                }).reversed()
                binding.tvCitasPaciente.text = if (citas.isEmpty()) "Sin citas registradas" else
                    citas.joinToString("\n") { c ->
                        val estrellas = if (c.calificacion > 0) " · ${CitasStorage.estrellas(c.calificacion)}" else ""
                        "${c.fecha} ${c.hora} · ${c.consulta} · ${CitasStorage.estadoTexto(c.estado)}$estrellas"
                    }
            }
            .addOnFailureListener { binding.tvCitasPaciente.text = "No se pudieron cargar las citas" }
    }

    // ---------- Tratamientos ----------

    private fun cargarTratamientos() {
        TratamientosRepo.delPaciente(uid,
            alTerminar = { lista ->
                binding.tvVacioTratPaciente.visibility = if (lista.isEmpty()) View.VISIBLE else View.GONE
                binding.tvVacioTratPaciente.text = "Sin tratamientos registrados"
                TratamientosRepo.pintar(binding.llTratamientos, layoutInflater, lista,
                    alPagar = { registrarPago(it) },
                    alSumarSesion = { sumarSesion(it) },
                    alTerminar = { terminar(it) }
                )
            },
            alFallar = { e ->
                binding.tvVacioTratPaciente.visibility = View.VISIBLE
                binding.tvVacioTratPaciente.text = Sesion.mensajeDeError(e)
            }
        )
    }

    private fun campo(pista: String, tipo: Int): EditText = EditText(this).apply {
        hint = pista
        inputType = tipo
    }

    private fun contenedor(vararg vistas: View): LinearLayout {
        val p = (20 * resources.displayMetrics.density).toInt()
        return LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(p, p / 2, p, 0)
            vistas.forEach { addView(it) }
        }
    }

    private fun nuevoTratamiento() {
        val nombre = campo("Tratamiento (por ejemplo, Ortodoncia)", InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_FLAG_CAP_SENTENCES)
        val costo = campo("Costo total en pesos", InputType.TYPE_CLASS_NUMBER or InputType.TYPE_NUMBER_FLAG_DECIMAL)
        val sesiones = campo("Número de sesiones", InputType.TYPE_CLASS_NUMBER)
        AlertDialog.Builder(this)
            .setTitle("Nuevo tratamiento")
            .setView(contenedor(nombre, costo, sesiones))
            .setPositiveButton("Crear") { _, _ ->
                val n = nombre.text.toString().trim()
                val c = costo.text.toString().toDoubleOrNull()
                val ses = sesiones.text.toString().toIntOrNull()
                if (n.isEmpty() || c == null || c < 0 || ses == null || ses !in 1..200) {
                    mensaje("Escribe nombre, costo y número de sesiones (1 a 200)")
                    return@setPositiveButton
                }
                TratamientosRepo.crear(uid, nombrePaciente, n, c, ses,
                    alTerminar = { mensaje("Tratamiento creado"); cargarTratamientos() },
                    alFallar = { e -> mensaje(Sesion.mensajeDeError(e)) }
                )
            }
            .setNegativeButton("Cancelar", null)
            .show()
    }

    private fun registrarPago(t: Tratamiento) {
        val monto = campo("Monto en pesos", InputType.TYPE_CLASS_NUMBER or InputType.TYPE_NUMBER_FLAG_DECIMAL)
        if (t.totalPagado < t.anticipo) {
            monto.setText(String.format(java.util.Locale.US, "%.2f", t.anticipo - t.totalPagado))
        }
        val metodos = RadioGroup(this).apply { orientation = RadioGroup.HORIZONTAL }
        val efectivo = RadioButton(this).apply { text = "Efectivo"; id = View.generateViewId() }
        val tarjeta = RadioButton(this).apply { text = "Tarjeta"; id = View.generateViewId() }
        metodos.addView(efectivo)
        metodos.addView(tarjeta)
        efectivo.isChecked = true

        AlertDialog.Builder(this)
            .setTitle("Registrar pago · ${t.nombre}")
            .setMessage("Pendiente: ${TratamientosRepo.dinero(t.pendiente)}")
            .setView(contenedor(monto, metodos))
            .setPositiveButton("Registrar") { _, _ ->
                val m = monto.text.toString().toDoubleOrNull()
                if (m == null || m <= 0) {
                    mensaje("Escribe un monto válido")
                    return@setPositiveButton
                }
                val metodo = if (tarjeta.isChecked) "Tarjeta" else "Efectivo"
                TratamientosRepo.registrarPago(t, m, metodo,
                    alTerminar = { mensaje("Pago registrado"); cargarTratamientos() },
                    alFallar = { e -> mensaje(Sesion.mensajeDeError(e)) }
                )
            }
            .setNegativeButton("Cancelar", null)
            .show()
    }

    private fun sumarSesion(t: Tratamiento) {
        AlertDialog.Builder(this)
            .setTitle("Registrar sesión")
            .setMessage("${t.nombre}: pasará a ${t.sesionesHechas + 1} de ${t.sesionesTotales} sesiones.")
            .setPositiveButton("Registrar") { _, _ ->
                TratamientosRepo.sumarSesion(t,
                    alTerminar = { mensaje("Sesión registrada"); cargarTratamientos() },
                    alFallar = { e -> mensaje(Sesion.mensajeDeError(e)) }
                )
            }
            .setNegativeButton("Cancelar", null)
            .show()
    }

    private fun terminar(t: Tratamiento) {
        AlertDialog.Builder(this)
            .setTitle("Terminar tratamiento")
            .setMessage("¿Marcar ${t.nombre} como terminado? Ya no se podrán registrar sesiones; los pagos pendientes sí.")
            .setPositiveButton("Terminar") { _, _ ->
                TratamientosRepo.terminar(t,
                    alTerminar = { mensaje("Tratamiento terminado"); cargarTratamientos() },
                    alFallar = { e -> mensaje(Sesion.mensajeDeError(e)) }
                )
            }
            .setNegativeButton("Cancelar", null)
            .show()
    }

    private fun texto(til: TextInputLayout): String = til.editText?.text.toString().trim()

    private fun guardar() {
        var ok = true
        if (texto(binding.tilNombre).isEmpty()) {
            binding.tilNombre.error = "Escribe el nombre"; ok = false
        } else binding.tilNombre.error = null

        val edad = texto(binding.tilEdad).toIntOrNull()
        if (edad == null || edad !in 0..120) {
            binding.tilEdad.error = "Edad no válida"; ok = false
        } else binding.tilEdad.error = null

        val curp = texto(binding.tilCurp).uppercase()
        if (!Regex("^[A-Z]{4}\\d{6}[HMX][A-Z]{5}[A-Z0-9]\\d$").matches(curp)) {
            binding.tilCurp.error = "CURP no válida"; ok = false
        } else binding.tilCurp.error = null

        val telefono = texto(binding.tilTelefono).filter { it.isDigit() }
        if (telefono.length != 10) {
            binding.tilTelefono.error = "10 dígitos"; ok = false
        } else binding.tilTelefono.error = null

        if (esMenor() && texto(binding.tilTutorNombre).isEmpty()) {
            binding.tilTutorNombre.error = "Escribe el nombre del padre o la madre"; ok = false
        } else binding.tilTutorNombre.error = null

        if (!ok) {
            mensaje("Revisa los campos marcados")
            return
        }

        val cambios = hashMapOf<String, Any>(
            "nombre" to texto(binding.tilNombre),
            "edad" to edad!!.toLong(),
            "curp" to curp,
            "telefono" to telefono,
            "tipoSangre" to texto(binding.tilSangre),
            "alergias" to texto(binding.tilAlergias).ifEmpty { "Ninguna" },
            "enfermedades" to texto(binding.tilEnfermedades).ifEmpty { "Ninguna" },
            "medicamentos" to texto(binding.tilMedicamentos).ifEmpty { "Ninguno" },
            "esMenor" to esMenor(),
            "tutorNombre" to if (esMenor()) texto(binding.tilTutorNombre) else "",
            "tutorParentesco" to if (esMenor()) texto(binding.tilParentesco) else "",
            "actualizadoPor" to (Sesion.auth.currentUser?.uid ?: ""),
            "actualizadoEn" to FieldValue.serverTimestamp()
        )

        binding.btnGuardar.isEnabled = false
        binding.pbEditar.visibility = View.VISIBLE
        Sesion.db.collection(Sesion.COLECCION_USUARIOS).document(uid).update(cambios)
            .addOnSuccessListener {
                binding.btnGuardar.isEnabled = true
                binding.pbEditar.visibility = View.GONE
                mensaje("Expediente actualizado")
            }
            .addOnFailureListener { e ->
                binding.btnGuardar.isEnabled = true
                binding.pbEditar.visibility = View.GONE
                mensaje(Sesion.mensajeDeError(e))
            }
    }

    private fun mensaje(texto: String) {
        Snackbar.make(binding.root, texto, Snackbar.LENGTH_LONG).show()
    }
}
