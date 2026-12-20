package com.bocasana.app

import android.view.LayoutInflater
import android.view.View
import android.widget.LinearLayout
import com.bocasana.app.databinding.ItemTratamientoBinding
import com.google.firebase.firestore.DocumentSnapshot
import com.google.firebase.firestore.FieldValue
import java.text.NumberFormat
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

// Un pago registrado dentro de un tratamiento
data class Pago(val monto: Double, val fecha: String, val metodo: String)

// Tratamiento de uno o varios pasos (por ejemplo, ortodoncia) con su costo y pagos
data class Tratamiento(
    val id: String = "",
    val pacienteUid: String = "",
    val pacienteNombre: String = "",
    val nombre: String = "",
    val costoTotal: Double = 0.0,
    val totalPagado: Double = 0.0,
    val sesionesTotales: Int = 1,
    val sesionesHechas: Int = 0,
    val estado: String = TratamientosRepo.ACTIVO,
    val pagos: List<Pago> = emptyList()
) {
    val pendiente: Double get() = (costoTotal - totalPagado).coerceAtLeast(0.0)
    val anticipo: Double get() = costoTotal * 0.5
}

// Tratamientos en Cloud Firestore (colección "tratamientos").
// El personal los crea y actualiza; el paciente solo los ve.
object TratamientosRepo {

    private const val COL = "tratamientos"
    const val ACTIVO = "activo"
    const val TERMINADO = "terminado"

    private val pesos: NumberFormat = NumberFormat.getCurrencyInstance(Locale("es", "MX"))
    fun dinero(monto: Double): String = pesos.format(monto)

    private fun hoy(): String = SimpleDateFormat("dd/MM/yyyy", Locale.getDefault()).format(Date())

    @Suppress("UNCHECKED_CAST")
    private fun desdeDocumento(d: DocumentSnapshot): Tratamiento {
        val pagos = (d.get("pagos") as? List<Map<String, Any?>>).orEmpty().map { p ->
            Pago(
                monto = (p["monto"] as? Number)?.toDouble() ?: 0.0,
                fecha = p["fecha"] as? String ?: "",
                metodo = p["metodo"] as? String ?: ""
            )
        }
        return Tratamiento(
            id = d.id,
            pacienteUid = d.getString("pacienteUid") ?: "",
            pacienteNombre = d.getString("pacienteNombre") ?: "",
            nombre = d.getString("nombre") ?: "",
            costoTotal = d.getDouble("costoTotal") ?: 0.0,
            totalPagado = d.getDouble("totalPagado") ?: 0.0,
            sesionesTotales = (d.getLong("sesionesTotales") ?: 1L).toInt(),
            sesionesHechas = (d.getLong("sesionesHechas") ?: 0L).toInt(),
            estado = d.getString("estado") ?: ACTIVO,
            pagos = pagos
        )
    }

    // Tratamientos de un paciente: activos primero
    fun delPaciente(uid: String, alTerminar: (List<Tratamiento>) -> Unit, alFallar: (Exception) -> Unit) {
        Sesion.db.collection(COL).whereEqualTo("pacienteUid", uid).get()
            .addOnSuccessListener { r ->
                alTerminar(r.documents.map { desdeDocumento(it) }
                    .sortedWith(compareBy<Tratamiento> { it.estado != ACTIVO }.thenBy { it.nombre }))
            }
            .addOnFailureListener { alFallar(it) }
    }

    fun crear(
        uid: String, nombrePaciente: String, nombre: String, costo: Double, sesiones: Int,
        alTerminar: () -> Unit, alFallar: (Exception) -> Unit
    ) {
        Sesion.db.collection(COL).add(hashMapOf(
            "pacienteUid" to uid,
            "pacienteNombre" to nombrePaciente,
            "nombre" to nombre,
            "costoTotal" to costo,
            "totalPagado" to 0.0,
            "sesionesTotales" to sesiones.toLong(),
            "sesionesHechas" to 0L,
            "estado" to ACTIVO,
            "pagos" to emptyList<Map<String, Any>>(),
            "creadoPor" to (Sesion.auth.currentUser?.uid ?: ""),
            "creadoEn" to FieldValue.serverTimestamp()
        ))
            .addOnSuccessListener { alTerminar() }
            .addOnFailureListener { alFallar(it) }
    }

    fun registrarPago(
        t: Tratamiento, monto: Double, metodo: String,
        alTerminar: () -> Unit, alFallar: (Exception) -> Unit
    ) {
        Sesion.db.collection(COL).document(t.id).update(mapOf(
            "totalPagado" to FieldValue.increment(monto),
            "pagos" to FieldValue.arrayUnion(mapOf(
                "monto" to monto,
                "fecha" to hoy(),
                "metodo" to metodo,
                "registro" to System.currentTimeMillis()
            )),
            "actualizadoEn" to FieldValue.serverTimestamp()
        ))
            .addOnSuccessListener { alTerminar() }
            .addOnFailureListener { alFallar(it) }
    }

    // Suma una sesión; al llegar al total, el tratamiento queda terminado
    fun sumarSesion(t: Tratamiento, alTerminar: () -> Unit, alFallar: (Exception) -> Unit) {
        val hechas = (t.sesionesHechas + 1).coerceAtMost(t.sesionesTotales)
        Sesion.db.collection(COL).document(t.id).update(mapOf(
            "sesionesHechas" to hechas.toLong(),
            "estado" to if (hechas >= t.sesionesTotales) TERMINADO else ACTIVO,
            "actualizadoEn" to FieldValue.serverTimestamp()
        ))
            .addOnSuccessListener { alTerminar() }
            .addOnFailureListener { alFallar(it) }
    }

    fun terminar(t: Tratamiento, alTerminar: () -> Unit, alFallar: (Exception) -> Unit) {
        Sesion.db.collection(COL).document(t.id).update(mapOf(
            "estado" to TERMINADO,
            "actualizadoEn" to FieldValue.serverTimestamp()
        ))
            .addOnSuccessListener { alTerminar() }
            .addOnFailureListener { alFallar(it) }
    }

    // Dibuja las tarjetas de tratamientos. Las acciones solo se muestran al personal.
    fun pintar(
        contenedor: LinearLayout, inflater: LayoutInflater, lista: List<Tratamiento>,
        alPagar: ((Tratamiento) -> Unit)? = null,
        alSumarSesion: ((Tratamiento) -> Unit)? = null,
        alTerminar: ((Tratamiento) -> Unit)? = null
    ) {
        contenedor.removeAllViews()
        for (t in lista) {
            val b = ItemTratamientoBinding.inflate(inflater, contenedor, false)
            val terminado = t.estado == TERMINADO
            b.tvNombreTrat.text = if (terminado) "${t.nombre} · Terminado" else t.nombre
            b.tvCostosTrat.text = "Costo: ${dinero(t.costoTotal)} · Pagado: ${dinero(t.totalPagado)}\n" +
                    "Pendiente: ${dinero(t.pendiente)}"
            b.tvAnticipoTrat.text = if (t.totalPagado + 0.001 < t.anticipo) {
                "Anticipo del 50 %: ${dinero(t.anticipo)} (falta ${dinero(t.anticipo - t.totalPagado)})"
            } else {
                "Anticipo del 50 % cubierto"
            }
            b.pbAvanceTrat.max = t.sesionesTotales
            b.pbAvanceTrat.progress = t.sesionesHechas
            b.tvAvanceTrat.text = "Avance: ${t.sesionesHechas} de ${t.sesionesTotales} sesiones"
            b.tvPagosTrat.visibility = if (t.pagos.isEmpty()) View.GONE else View.VISIBLE
            b.tvPagosTrat.text = "Pagos: " + t.pagos.joinToString(" · ") {
                "${it.fecha} ${dinero(it.monto)} (${it.metodo})"
            }

            val esPersonal = alPagar != null
            // Terminado: solo se pueden registrar pagos pendientes
            b.accionesTrat.visibility =
                if (esPersonal && (!terminado || t.pendiente > 0.001)) View.VISIBLE else View.GONE
            b.btnSesionTrat.visibility = if (terminado) View.GONE else View.VISIBLE
            b.btnTerminarTrat.visibility = if (terminado) View.GONE else View.VISIBLE
            b.btnPagoTrat.setOnClickListener { alPagar?.invoke(t) }
            b.btnSesionTrat.setOnClickListener { alSumarSesion?.invoke(t) }
            b.btnTerminarTrat.setOnClickListener { alTerminar?.invoke(t) }
            b.root.alpha = if (terminado) 0.7f else 1f
            contenedor.addView(b.root)
        }
    }
}
