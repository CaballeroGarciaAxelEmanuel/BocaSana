package com.bocasana.app

import android.app.Activity
import android.content.Intent
import com.google.firebase.FirebaseNetworkException
import com.google.firebase.FirebaseTooManyRequestsException
import com.google.firebase.auth.FirebaseAuth
import com.google.firebase.auth.FirebaseAuthInvalidCredentialsException
import com.google.firebase.auth.FirebaseAuthInvalidUserException
import com.google.firebase.auth.FirebaseAuthUserCollisionException
import com.google.firebase.auth.FirebaseAuthWeakPasswordException
import com.google.firebase.firestore.DocumentSnapshot
import com.google.firebase.firestore.FirebaseFirestore

// Punto único de acceso a Firebase Authentication y Cloud Firestore.
// Cada usuario tiene un documento en la colección "usuarios" cuyo ID es su uid.
object Sesion {

    const val COLECCION_USUARIOS = "usuarios"

    // Roles del sistema
    const val ROL_PACIENTE = "paciente"
    const val ROL_DENTISTA = "dentista"
    const val ROL_RECEPCION = "recepcion"
    const val ROL_ASISTENTE = "asistente"
    private val ROLES_PERSONAL = setOf(ROL_DENTISTA, ROL_RECEPCION, ROL_ASISTENTE)

    val auth: FirebaseAuth get() = FirebaseAuth.getInstance()
    val db: FirebaseFirestore get() = FirebaseFirestore.getInstance()

    fun esPersonal(rol: String?): Boolean = rol in ROLES_PERSONAL

    fun nombreRol(rol: String?): String = when (rol) {
        ROL_PACIENTE -> "Paciente"
        ROL_DENTISTA -> "Dentista"
        ROL_RECEPCION -> "Recepción"
        ROL_ASISTENTE -> "Asistente"
        else -> "Sin rol"
    }

    // Lee el documento del usuario que inició sesión
    fun cargarUsuarioActual(
        alTerminar: (DocumentSnapshot) -> Unit,
        alFallar: (Exception) -> Unit
    ) {
        val uid = auth.currentUser?.uid
        if (uid == null) {
            alFallar(IllegalStateException("No hay sesión iniciada"))
            return
        }
        db.collection(COLECCION_USUARIOS).document(uid).get()
            .addOnSuccessListener { alTerminar(it) }
            .addOnFailureListener { alFallar(it) }
    }

    // Abre la pantalla que corresponde al rol
    fun abrirPantallaDeRol(activity: Activity, rol: String?) {
        val destino = if (esPersonal(rol)) DentistaActivity::class.java else MainActivity::class.java
        val intent = Intent(activity, destino)
        intent.flags = Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TASK
        activity.startActivity(intent)
        activity.finish()
    }

    // Lleva al login limpiando la pila: con Atrás no se puede volver a una pantalla protegida
    fun irAlLogin(activity: Activity) {
        val intent = Intent(activity, LoginActivity::class.java)
        intent.flags = Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TASK
        activity.startActivity(intent)
        activity.finish()
    }

    fun cerrarSesion(activity: Activity) {
        auth.signOut()
        irAlLogin(activity)
    }

    // Si no hay sesión, regresa al login. Devuelve true si hay sesión.
    fun exigirSesion(activity: Activity): Boolean {
        if (auth.currentUser == null) {
            irAlLogin(activity)
            return false
        }
        return true
    }

    // Mensajes útiles sin revelar información sensible
    fun mensajeDeError(e: Exception?): String = when (e) {
        is FirebaseAuthInvalidUserException,
        is FirebaseAuthInvalidCredentialsException -> "Correo o contraseña incorrectos."
        is FirebaseAuthUserCollisionException -> "Ya existe una cuenta con ese correo."
        is FirebaseAuthWeakPasswordException -> "La contraseña debe tener al menos 6 caracteres."
        is FirebaseNetworkException -> "Sin conexión a internet. Revisa tu red e inténtalo de nuevo."
        is FirebaseTooManyRequestsException -> "Demasiados intentos. Espera unos minutos e inténtalo de nuevo."
        else -> "Ocurrió un error. Inténtalo de nuevo."
    }
}
