package com.bocasana.app

import android.os.Bundle
import android.util.Patterns
import android.view.View
import android.widget.EditText
import androidx.activity.enableEdgeToEdge
import androidx.appcompat.app.AlertDialog
import androidx.appcompat.app.AppCompatActivity
import androidx.core.view.ViewCompat
import androidx.core.view.WindowInsetsCompat
import com.bocasana.app.databinding.ActivityLoginBinding
import com.google.android.material.snackbar.Snackbar

class LoginActivity : AppCompatActivity() {

    private lateinit var binding: ActivityLoginBinding

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        binding = ActivityLoginBinding.inflate(layoutInflater)
        setContentView(binding.root)
        ViewCompat.setOnApplyWindowInsetsListener(binding.main) { v, insets ->
            val systemBars = insets.getInsets(WindowInsetsCompat.Type.systemBars())
            v.setPadding(systemBars.left, systemBars.top, systemBars.right, systemBars.bottom)
            insets
        }

        binding.btnEntrar.setOnClickListener { iniciarSesion() }
        binding.tvOlvide.setOnClickListener { recuperarContrasena() }
    }

    // Sesión persistente: si ya hay un usuario, no se muestra el login
    override fun onStart() {
        super.onStart()
        if (Sesion.auth.currentUser != null) {
            mostrarCargando(true)
            abrirSegunRol()
        }
    }

    private fun iniciarSesion() {
        val correo = binding.etCorreo.text.toString().trim()
        val clave = binding.etPassword.text.toString()

        binding.tilCorreo.error = null
        binding.tilPassword.error = null

        when {
            correo.isEmpty() -> {
                binding.tilCorreo.error = "Escribe tu correo"
                return
            }
            !Patterns.EMAIL_ADDRESS.matcher(correo).matches() -> {
                binding.tilCorreo.error = "Escribe un correo válido"
                return
            }
            clave.isEmpty() -> {
                binding.tilPassword.error = "Escribe tu contraseña"
                return
            }
        }

        mostrarCargando(true)
        Sesion.auth.signInWithEmailAndPassword(correo, clave)
            .addOnCompleteListener(this) { task ->
                if (task.isSuccessful) {
                    abrirSegunRol()
                } else {
                    mostrarCargando(false)
                    mostrarError(Sesion.mensajeDeError(task.exception))
                }
            }
    }

    // Lee el rol en Firestore y abre la pantalla que corresponde
    private fun abrirSegunRol() {
        Sesion.cargarUsuarioActual(
            alTerminar = { doc ->
                if (!doc.exists()) {
                    Sesion.auth.signOut()
                    mostrarCargando(false)
                    mostrarError("Tu cuenta no tiene un expediente activo. Comunícate con el consultorio.")
                    return@cargarUsuarioActual
                }
                Sesion.abrirPantallaDeRol(this, doc.getString("rol"))
            },
            alFallar = { e ->
                mostrarCargando(false)
                mostrarError(Sesion.mensajeDeError(e))
            }
        )
    }

    private fun recuperarContrasena() {
        val campo = EditText(this).apply {
            hint = "Tu correo"
            setText(binding.etCorreo.text)
            inputType = android.text.InputType.TYPE_CLASS_TEXT or android.text.InputType.TYPE_TEXT_VARIATION_EMAIL_ADDRESS
        }
        AlertDialog.Builder(this)
            .setTitle("Recuperar contraseña")
            .setMessage("Te enviaremos un enlace para crear una nueva contraseña.")
            .setView(campo)
            .setPositiveButton("Enviar") { _, _ ->
                val correo = campo.text.toString().trim()
                if (!Patterns.EMAIL_ADDRESS.matcher(correo).matches()) {
                    mostrarError("Escribe un correo válido")
                    return@setPositiveButton
                }
                Sesion.auth.sendPasswordResetEmail(correo)
                    .addOnCompleteListener {
                        // Mismo mensaje exista o no la cuenta, para no revelar qué correos están registrados
                        Snackbar.make(
                            binding.root,
                            "Si el correo está registrado, recibirás un enlace en unos minutos.",
                            Snackbar.LENGTH_LONG
                        ).show()
                    }
            }
            .setNegativeButton("Cancelar", null)
            .show()
    }

    private fun mostrarCargando(cargando: Boolean) {
        binding.btnEntrar.isEnabled = !cargando
        binding.pbLogin.visibility = if (cargando) View.VISIBLE else View.GONE
    }

    private fun mostrarError(mensaje: String) {
        Snackbar.make(binding.root, mensaje, Snackbar.LENGTH_LONG)
            .setAction("Entendido") { }
            .show()
    }
}
