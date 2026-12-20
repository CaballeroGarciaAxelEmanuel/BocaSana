package com.bocasana.app

import android.os.Bundle
import android.util.Patterns
import android.view.View
import android.widget.ArrayAdapter
import androidx.activity.enableEdgeToEdge
import androidx.appcompat.app.AlertDialog
import androidx.appcompat.app.AppCompatActivity
import androidx.core.view.ViewCompat
import androidx.core.view.WindowInsetsCompat
import androidx.core.widget.doAfterTextChanged
import com.bocasana.app.databinding.ActivityAltaPacienteBinding
import com.google.android.material.snackbar.Snackbar
import com.google.android.material.textfield.TextInputLayout
import com.google.firebase.FirebaseApp
import com.google.firebase.auth.FirebaseAuth
import com.google.firebase.firestore.FieldValue

// Alta de pacientes por el personal del consultorio (equivale al Signup del Lab 10).
// 1) Crea la cuenta en Firebase Authentication.
// 2) Guarda el expediente en Cloud Firestore: usuarios/{uid}.
class AltaPacienteActivity : AppCompatActivity() {

    private lateinit var binding: ActivityAltaPacienteBinding

    private val tiposSangre = listOf("A+", "A-", "B+", "B-", "AB+", "AB-", "O+", "O-", "No sabe")
    private val parentescos = listOf("Madre", "Padre")

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        binding = ActivityAltaPacienteBinding.inflate(layoutInflater)
        setContentView(binding.root)
        ViewCompat.setOnApplyWindowInsetsListener(binding.main) { v, insets ->
            val systemBars = insets.getInsets(WindowInsetsCompat.Type.systemBars())
            v.setPadding(systemBars.left, systemBars.top, systemBars.right, systemBars.bottom)
            insets
        }

        setSupportActionBar(binding.toolbar)
        supportActionBar?.setDisplayHomeAsUpEnabled(true)
        binding.toolbar.setNavigationOnClickListener { finish() }

        binding.actvSangre.setAdapter(ArrayAdapter(this, android.R.layout.simple_list_item_1, tiposSangre))
        binding.actvParentesco.setAdapter(ArrayAdapter(this, android.R.layout.simple_list_item_1, parentescos))

        // Si es menor de edad, se piden los datos del padre o la madre
        binding.etEdad.doAfterTextChanged { actualizarSeccionTutor() }
        actualizarSeccionTutor()

        binding.btnCrear.setOnClickListener { validarYCrear() }
    }

    override fun onStart() {
        super.onStart()
        Sesion.exigirSesion(this)
    }

    private fun esMenor(): Boolean {
        val edad = binding.etEdad.text.toString().toIntOrNull() ?: return false
        return edad < 18
    }

    private fun actualizarSeccionTutor() {
        binding.seccionTutor.visibility = if (esMenor()) View.VISIBLE else View.GONE
        binding.tvAvisoCuenta.text = if (esMenor()) {
            "La cuenta la manejará el padre o la madre. Usa su correo."
        } else {
            "El paciente usará este correo y contraseña para entrar a la app."
        }
    }

    private fun texto(til: TextInputLayout): String = til.editText?.text.toString().trim()

    private fun requerido(til: TextInputLayout, mensaje: String): Boolean {
        return if (texto(til).isEmpty()) {
            til.error = mensaje
            false
        } else {
            til.error = null
            true
        }
    }

    private fun validarYCrear() {
        var ok = true
        ok = requerido(binding.tilNombre, "Escribe el nombre completo") && ok

        val edad = texto(binding.tilEdad).toIntOrNull()
        if (edad == null || edad !in 0..120) {
            binding.tilEdad.error = "Escribe una edad válida"
            ok = false
        } else binding.tilEdad.error = null

        val curp = texto(binding.tilCurp).uppercase()
        if (!Regex("^[A-Z]{4}\\d{6}[HMX][A-Z]{5}[A-Z0-9]\\d$").matches(curp)) {
            binding.tilCurp.error = "La CURP debe tener 18 caracteres válidos"
            ok = false
        } else binding.tilCurp.error = null

        val telefono = texto(binding.tilTelefono).filter { it.isDigit() }
        if (telefono.length != 10) {
            binding.tilTelefono.error = "Escribe un teléfono de 10 dígitos"
            ok = false
        } else binding.tilTelefono.error = null

        ok = requerido(binding.tilSangre, "Elige el tipo de sangre") && ok

        if (esMenor()) {
            ok = requerido(binding.tilTutorNombre, "Escribe el nombre del padre o la madre") && ok
            ok = requerido(binding.tilParentesco, "Elige el parentesco") && ok
        }

        val correo = texto(binding.tilCorreo)
        if (!Patterns.EMAIL_ADDRESS.matcher(correo).matches()) {
            binding.tilCorreo.error = "Escribe un correo válido"
            ok = false
        } else binding.tilCorreo.error = null

        val clave = texto(binding.tilClave)
        if (clave.length < 6) {
            binding.tilClave.error = "Mínimo 6 caracteres"
            ok = false
        } else binding.tilClave.error = null

        if (!binding.cbConsentimiento.isChecked) {
            binding.cbConsentimiento.error = "Se necesita el consentimiento"
            ok = false
        } else binding.cbConsentimiento.error = null

        if (!ok) {
            Snackbar.make(binding.root, "Revisa los campos marcados", Snackbar.LENGTH_SHORT).show()
            return
        }

        val expediente = hashMapOf(
            "rol" to Sesion.ROL_PACIENTE,
            "nombre" to texto(binding.tilNombre),
            "edad" to edad!!.toLong(),
            "curp" to curp,
            "telefono" to telefono,
            "correo" to correo,
            "tipoSangre" to texto(binding.tilSangre),
            "alergias" to texto(binding.tilAlergias).ifEmpty { "Ninguna" },
            "enfermedades" to texto(binding.tilEnfermedades).ifEmpty { "Ninguna" },
            "medicamentos" to texto(binding.tilMedicamentos).ifEmpty { "Ninguno" },
            "esMenor" to esMenor(),
            "tutorNombre" to if (esMenor()) texto(binding.tilTutorNombre) else "",
            "tutorParentesco" to if (esMenor()) texto(binding.tilParentesco) else "",
            "consentimientoDatos" to true,
            "creadoPor" to (Sesion.auth.currentUser?.uid ?: ""),
            "creadoEn" to FieldValue.serverTimestamp()
        )

        crearCuenta(correo, clave, expediente)
    }

    // Se usa una segunda instancia de Firebase para crear la cuenta del paciente
    // sin cerrar la sesión del personal que está dando de alta.
    private fun authSecundaria(): FirebaseAuth {
        val nombre = "altaPacientes"
        val app = FirebaseApp.getApps(this).firstOrNull { it.name == nombre }
            ?: FirebaseApp.initializeApp(this, FirebaseApp.getInstance().options, nombre)
        return FirebaseAuth.getInstance(app)
    }

    private fun crearCuenta(correo: String, clave: String, expediente: HashMap<String, Any>) {
        mostrarCargando(true)
        val authAlta = authSecundaria()

        // Paso 1: cuenta en Authentication
        authAlta.createUserWithEmailAndPassword(correo, clave)
            .addOnCompleteListener(this) { task ->
                val uid = if (task.isSuccessful) task.result?.user?.uid else null
                if (uid == null) {
                    mostrarCargando(false)
                    mostrarError(Sesion.mensajeDeError(task.exception))
                    return@addOnCompleteListener
                }
                authAlta.signOut()

                // Paso 2: expediente en Firestore, con el uid como ID del documento
                Sesion.db.collection(Sesion.COLECCION_USUARIOS).document(uid)
                    .set(expediente)
                    .addOnSuccessListener {
                        mostrarCargando(false)
                        mostrarExito(expediente["nombre"].toString(), correo)
                    }
                    .addOnFailureListener {
                        mostrarCargando(false)
                        mostrarError(
                            "La cuenta se creó, pero no se pudo guardar el expediente. " +
                                    "Revisa la conexión y las reglas de Firestore."
                        )
                    }
            }
    }

    private fun mostrarExito(nombre: String, correo: String) {
        AlertDialog.Builder(this)
            .setTitle("Paciente dado de alta")
            .setMessage(
                "$nombre ya tiene su expediente.\n\n" +
                        "Entrega estos datos para entrar a la app:\n" +
                        "Correo: $correo\n" +
                        "Contraseña: la que escribiste.\n\n" +
                        "Puede cambiarla con \"¿Olvidaste tu contraseña?\"."
            )
            .setCancelable(false)
            .setPositiveButton("Listo") { _, _ -> finish() }
            .show()
    }

    private fun mostrarCargando(cargando: Boolean) {
        binding.btnCrear.isEnabled = !cargando
        binding.pbAlta.visibility = if (cargando) View.VISIBLE else View.GONE
    }

    private fun mostrarError(mensaje: String) {
        Snackbar.make(binding.root, mensaje, Snackbar.LENGTH_LONG)
            .setAction("Entendido") { }
            .show()
    }
}
