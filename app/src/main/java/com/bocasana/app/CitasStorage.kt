package com.bocasana.app

import com.google.firebase.Timestamp
import com.google.firebase.firestore.DocumentSnapshot
import com.google.firebase.firestore.FieldValue
import com.google.firebase.firestore.SetOptions
import java.text.SimpleDateFormat
import java.util.Calendar
import java.util.Date
import java.util.Locale

// Una cita guardada en Cloud Firestore (colección "citas")
data class Cita(
    val id: String = "",
    val pacienteUid: String = "",
    val pacienteNombre: String = "",
    val consulta: String = "",
    val fecha: String = "",
    val hora: String = "",
    val pago: String = "",
    val molestia: Int = -1,
    val recordatorio: Boolean = false,
    val estado: String = CitasStorage.ESTADO_PENDIENTE,
    val calificacion: Int = 0,
    val comentario: String = "",
    val notaPaciente: String = ""
)

// Un horario que la dentista cerró (vacaciones, comida, etc.)
data class Bloqueo(
    val id: String,
    val fecha: String,
    val inicio: Int,
    val fin: Int,
    val motivo: String
)

// Se lanza cuando otro usuario ocupó el horario mientras se agendaba
class HorarioOcupadoException(mensaje: String) : Exception(mensaje)

// Citas en Cloud Firestore:
//  - citas/{id}: cada cita con su paciente y su estado.
//  - ocupados/{fecha}: solo los horarios ocupados del día (sin datos del paciente),
//    para que cualquier paciente vea qué horarios están libres.
object CitasStorage {

    private const val COL_CITAS = "citas"
    private const val COL_OCUPADOS = "ocupados"

    const val ESTADO_PENDIENTE = "pendiente"
    const val ESTADO_CONFIRMADA = "confirmada"
    const val ESTADO_CANCELADA = "cancelada"

    private val formato = SimpleDateFormat("dd/MM/yyyy HH:mm", Locale.getDefault())
    private val formatoFecha = SimpleDateFormat("dd/MM/yyyy", Locale.getDefault())

    // ---------- Reglas del consultorio ----------

    const val MAX_CITAS_DIA = 10

    // Horas mínimas de anticipación para que el paciente cancele desde la app.
    // Si lo cambias, cambia también el 24 en firestore.rules (duration.value(24, 'h')).
    const val HORAS_MIN_CANCELAR = 24
    private const val INTERVALO_MIN = 30

    val TIPOS_CONSULTA: Map<String, Int> = linkedMapOf(
        "Valoración" to 30,
        "Limpieza o blanqueamiento" to 30,
        "Resinas" to 60,
        "Coronas" to 90,
        "Prótesis removibles" to 30,
        "Endodoncia" to 60,
        "Cirugía periodontal" to 60,
        "Extracciones" to 60,
        "Revisión" to 30
    )

    fun duracion(consulta: String): Int = TIPOS_CONSULTA[consulta] ?: 30

    fun duracionTexto(consulta: String): String {
        val minutos = duracion(consulta)
        val h = minutos / 60
        val m = minutos % 60
        return when {
            h == 0 -> "$m min"
            m == 0 -> "$h h"
            else -> "$h h $m min"
        }
    }

    // Lunes a viernes 8:00 a 15:00, sábado 8:00 a 13:00, domingo cerrado
    fun horarioDelDia(fecha: String): Pair<Int, Int>? {
        val d = try { formatoFecha.parse(fecha) } catch (e: Exception) { null } ?: return null
        val c = Calendar.getInstance().apply { time = d }
        return when (c.get(Calendar.DAY_OF_WEEK)) {
            Calendar.SUNDAY -> null
            Calendar.SATURDAY -> Pair(8 * 60, 13 * 60)
            else -> Pair(8 * 60, 15 * 60)
        }
    }

    fun abreEseDia(fecha: String): Boolean = horarioDelDia(fecha) != null

    fun estadoTexto(estado: String): String = when (estado) {
        ESTADO_CONFIRMADA -> "Confirmada"
        ESTADO_CANCELADA -> "Cancelada"
        else -> "Pendiente"
    }

    // ---------- Fechas y horas ----------

    private fun aMinutos(hora: String): Int? {
        val partes = hora.split(":")
        if (partes.size != 2) return null
        val h = partes[0].toIntOrNull() ?: return null
        val m = partes[1].toIntOrNull() ?: return null
        return h * 60 + m
    }

    private fun aHora(minutos: Int): String =
        String.format(Locale.US, "%02d:%02d", minutos / 60, minutos % 60)

    fun horaFin(hora: String, consulta: String): String {
        val inicio = aMinutos(hora) ?: return hora
        return aHora(inicio + duracion(consulta))
    }

    private fun parsear(fecha: String, hora: String): Date? =
        try { formato.parse("$fecha $hora") } catch (e: Exception) { null }

    fun yaPaso(fecha: String, hora: String): Boolean {
        val d = parsear(fecha, hora)
        return d != null && d.before(Date())
    }

    // El paciente puede cancelar si la cita no está cancelada y faltan
    // al menos HORAS_MIN_CANCELAR horas
    fun puedeCancelarPaciente(cita: Cita): Boolean {
        if (cita.estado == ESTADO_CANCELADA) return false
        val inicio = parsear(cita.fecha, cita.hora) ?: return false
        val faltan = inicio.time - System.currentTimeMillis()
        return faltan >= HORAS_MIN_CANCELAR * 60L * 60L * 1000L
    }

    // Una cita futura que ya está dentro del plazo en que no se puede cancelar desde la app
    fun fueraDePlazo(cita: Cita): Boolean {
        if (cita.estado == ESTADO_CANCELADA) return false
        val inicio = parsear(cita.fecha, cita.hora) ?: return false
        return inicio.after(Date()) && !puedeCancelarPaciente(cita)
    }

    // Momento de inicio de la cita en milisegundos (null si la fecha no es válida)
    fun inicioMillis(cita: Cita): Long? = parsear(cita.fecha, cita.hora)?.time

    // Se puede calificar una cita que ya pasó, no cancelada y sin calificar
    fun puedeCalificar(cita: Cita): Boolean {
        if (cita.estado == ESTADO_CANCELADA || cita.calificacion > 0) return false
        val inicio = inicioMillis(cita) ?: return false
        return inicio <= System.currentTimeMillis()
    }

    fun estrellas(n: Int): String = "★".repeat(n.coerceIn(0, 5)) + "☆".repeat(5 - n.coerceIn(0, 5))

    // Próxima cita no cancelada a partir de ahora
    fun proxima(citas: List<Cita>): Cita? {
        val ahora = Date()
        return citas
            .filter { it.estado != ESTADO_CANCELADA }
            .mapNotNull { c -> parsear(c.fecha, c.hora)?.let { c to it } }
            .filter { it.second.after(ahora) }
            .minByOrNull { it.second.time }
            ?.first
    }

    // Ordena por fecha y hora
    fun ordenar(citas: List<Cita>): List<Cita> =
        citas.sortedBy { parsear(it.fecha, it.hora)?.time ?: Long.MAX_VALUE }

    // ---------- Lectura de Firestore ----------

    private fun desdeDocumento(doc: DocumentSnapshot): Cita = Cita(
        id = doc.id,
        pacienteUid = doc.getString("pacienteUid") ?: "",
        pacienteNombre = doc.getString("pacienteNombre") ?: "",
        consulta = doc.getString("consulta") ?: "",
        fecha = doc.getString("fecha") ?: "",
        hora = doc.getString("hora") ?: "",
        pago = doc.getString("pago") ?: "",
        molestia = (doc.getLong("molestia") ?: -1L).toInt(),
        recordatorio = doc.getBoolean("recordatorio") ?: false,
        estado = doc.getString("estado") ?: ESTADO_PENDIENTE,
        calificacion = (doc.getLong("calificacion") ?: 0L).toInt(),
        comentario = doc.getString("comentario") ?: "",
        notaPaciente = doc.getString("notaPaciente") ?: ""
    )

    // Citas del paciente que inició sesión
    fun misCitas(alTerminar: (List<Cita>) -> Unit, alFallar: (Exception) -> Unit) {
        val uid = Sesion.auth.currentUser?.uid
        if (uid == null) {
            alFallar(IllegalStateException("No hay sesión iniciada"))
            return
        }
        Sesion.db.collection(COL_CITAS)
            .whereEqualTo("pacienteUid", uid)
            .get()
            .addOnSuccessListener { r -> alTerminar(ordenar(r.documents.map { desdeDocumento(it) })) }
            .addOnFailureListener { alFallar(it) }
    }

    // Todas las citas de un día (solo el personal puede leerlas)
    fun citasDelDia(fecha: String, alTerminar: (List<Cita>) -> Unit, alFallar: (Exception) -> Unit) {
        Sesion.db.collection(COL_CITAS)
            .whereEqualTo("fecha", fecha)
            .get()
            .addOnSuccessListener { r -> alTerminar(ordenar(r.documents.map { desdeDocumento(it) })) }
            .addOnFailureListener { alFallar(it) }
    }

    // ---------- Disponibilidad ----------

    // Bloques ocupados del día: lista de (inicio, fin) en minutos
    @Suppress("UNCHECKED_CAST")
    private fun bloques(doc: DocumentSnapshot): List<Pair<Int, Int>> {
        val mapa = doc.get("bloques") as? Map<String, Any?> ?: return emptyList()
        return mapa.values.mapNotNull { v ->
            val b = v as? Map<String, Any?> ?: return@mapNotNull null
            val inicio = (b["inicio"] as? Number)?.toInt() ?: return@mapNotNull null
            val fin = (b["fin"] as? Number)?.toInt() ?: return@mapNotNull null
            inicio to fin
        }
    }

    // Igual que bloques(), pero sin el bloque de una cita (la que se está reagendando)
    @Suppress("UNCHECKED_CAST")
    private fun bloquesSin(doc: DocumentSnapshot, citaId: String): List<Pair<Int, Int>> {
        val mapa = doc.get("bloques") as? Map<String, Any?> ?: return emptyList()
        return mapa.filterKeys { it != citaId }.values.mapNotNull { v ->
            val b = v as? Map<String, Any?> ?: return@mapNotNull null
            val inicio = (b["inicio"] as? Number)?.toInt() ?: return@mapNotNull null
            val fin = (b["fin"] as? Number)?.toInt() ?: return@mapNotNull null
            inicio to fin
        }
    }

    private fun seEncima(ocupados: List<Pair<Int, Int>>, inicio: Int, minutos: Int): Boolean =
        ocupados.any { (i, f) -> inicio < f && i < inicio + minutos }

    // Los horarios bloqueados se guardan junto a las citas, con este prefijo en su ID
    const val PREFIJO_BLOQUEO = "bloqueo_"

    // Cuántas citas hay en el día (sin contar bloqueos ni la cita que se reagenda)
    @Suppress("UNCHECKED_CAST")
    private fun numCitas(doc: DocumentSnapshot, sin: String = ""): Int {
        val mapa = doc.get("bloques") as? Map<String, Any?> ?: return 0
        return mapa.keys.count { !it.startsWith(PREFIJO_BLOQUEO) && it != sin }
    }

    private fun calcularLibres(
        fecha: String, consulta: String, ocupados: List<Pair<Int, Int>>, citasEnElDia: Int
    ): List<String> {
        val (apertura, cierre) = horarioDelDia(fecha) ?: return emptyList()
        if (citasEnElDia >= MAX_CITAS_DIA) return emptyList()
        val minutos = duracion(consulta)
        val libres = mutableListOf<String>()
        var inicio = apertura
        while (inicio + minutos <= cierre) {
            val hora = aHora(inicio)
            if (!yaPaso(fecha, hora) && !seEncima(ocupados, inicio, minutos)) libres.add(hora)
            inicio += INTERVALO_MIN
        }
        return libres
    }

    // El ID del documento no puede llevar "/", por eso la fecha va con guiones
    private fun idDia(fecha: String) = fecha.replace("/", "-")

    // ignorarCitaId: al reagendar, el horario actual del paciente cuenta como libre
    fun horariosDisponibles(
        fecha: String, consulta: String,
        alTerminar: (List<String>) -> Unit, alFallar: (Exception) -> Unit,
        ignorarCitaId: String = ""
    ) {
        Sesion.db.collection(COL_OCUPADOS).document(idDia(fecha)).get()
            .addOnSuccessListener { doc ->
                val ocupados = if (ignorarCitaId.isEmpty()) bloques(doc) else bloquesSin(doc, ignorarCitaId)
                alTerminar(calcularLibres(fecha, consulta, ocupados, numCitas(doc, ignorarCitaId)))
            }
            .addOnFailureListener { alFallar(it) }
    }

    // ---------- Escritura con transacción ----------

    // Agenda la cita solo si el horario sigue libre. La transacción evita que
    // dos teléfonos tomen el mismo horario al mismo tiempo.
    fun agendar(cita: Cita, alTerminar: (String) -> Unit, alFallar: (Exception) -> Unit) {
        val db = Sesion.db
        val refDia = db.collection(COL_OCUPADOS).document(idDia(cita.fecha))
        val refCita = db.collection(COL_CITAS).document()
        val inicio = aMinutos(cita.hora)
        if (inicio == null) {
            alFallar(IllegalArgumentException("Hora no válida"))
            return
        }
        val minutos = duracion(cita.consulta)
        val fechaInicio = parsear(cita.fecha, cita.hora)
        if (fechaInicio == null) {
            alFallar(IllegalArgumentException("Fecha no válida"))
            return
        }

        db.runTransaction { tx ->
            val dia = tx.get(refDia)
            if (!calcularLibres(cita.fecha, cita.consulta, bloques(dia), numCitas(dia)).contains(cita.hora)) {
                throw HorarioOcupadoException("Ese horario ya no está disponible")
            }
            tx.set(refCita, hashMapOf(
                "pacienteUid" to cita.pacienteUid,
                "pacienteNombre" to cita.pacienteNombre,
                "consulta" to cita.consulta,
                "fecha" to cita.fecha,
                "hora" to cita.hora,
                "duracion" to minutos.toLong(),
                // Fecha y hora reales: las reglas las usan para el plazo de cancelación
                "inicio" to Timestamp(fechaInicio),
                "pago" to cita.pago,
                "molestia" to cita.molestia.toLong(),
                "recordatorio" to cita.recordatorio,
                "estado" to ESTADO_PENDIENTE,
                "creadaEn" to FieldValue.serverTimestamp()
            ))
            tx.set(
                refDia,
                mapOf("bloques" to mapOf(refCita.id to mapOf(
                    "inicio" to inicio.toLong(),
                    "fin" to (inicio + minutos).toLong()
                ))),
                SetOptions.merge()
            )
            refCita.id
        }
            .addOnSuccessListener { alTerminar(refCita.id) }
            .addOnFailureListener { e ->
                // La excepción propia llega envuelta por Firestore
                val causa = generateSequence(e as Throwable) { it.cause }
                    .firstOrNull { it is HorarioOcupadoException }
                alFallar(if (causa != null) causa as Exception else e)
            }
    }

    // El personal confirma o cancela. Cancelar libera el horario del día.
    fun cambiarEstado(
        cita: Cita, nuevoEstado: String,
        alTerminar: () -> Unit, alFallar: (Exception) -> Unit
    ) {
        val db = Sesion.db
        val refCita = db.collection(COL_CITAS).document(cita.id)
        val refDia = db.collection(COL_OCUPADOS).document(idDia(cita.fecha))
        db.runBatch { b ->
            b.update(refCita, mapOf(
                "estado" to nuevoEstado,
                "actualizadaEn" to FieldValue.serverTimestamp()
            ))
            if (nuevoEstado == ESTADO_CANCELADA) {
                b.set(refDia, mapOf("bloques" to mapOf(cita.id to FieldValue.delete())), SetOptions.merge())
            }
        }
            .addOnSuccessListener { alTerminar() }
            .addOnFailureListener { alFallar(it) }
    }

    // ---------- Reagendar ----------

    // Cambia la cita del paciente a otra fecha u hora en una sola transacción:
    // crea la nueva, cancela la anterior y mueve el horario ocupado.
    fun reagendar(
        vieja: Cita, nueva: Cita,
        alTerminar: (String) -> Unit, alFallar: (Exception) -> Unit
    ) {
        val db = Sesion.db
        val refDiaNuevo = db.collection(COL_OCUPADOS).document(idDia(nueva.fecha))
        val refDiaViejo = db.collection(COL_OCUPADOS).document(idDia(vieja.fecha))
        val refNueva = db.collection(COL_CITAS).document()
        val refVieja = db.collection(COL_CITAS).document(vieja.id)
        val inicio = aMinutos(nueva.hora)
        val fechaInicio = parsear(nueva.fecha, nueva.hora)
        if (inicio == null || fechaInicio == null) {
            alFallar(IllegalArgumentException("Fecha u hora no válida"))
            return
        }
        val minutos = duracion(nueva.consulta)
        val mismoDia = idDia(nueva.fecha) == idDia(vieja.fecha)

        db.runTransaction { tx ->
            val dia = tx.get(refDiaNuevo)
            val ocupados = if (mismoDia) bloquesSin(dia, vieja.id) else bloques(dia)
            val citasDia = numCitas(dia, if (mismoDia) vieja.id else "")
            if (!calcularLibres(nueva.fecha, nueva.consulta, ocupados, citasDia).contains(nueva.hora)) {
                throw HorarioOcupadoException("Ese horario ya no está disponible")
            }
            tx.set(refNueva, hashMapOf(
                "pacienteUid" to nueva.pacienteUid,
                "pacienteNombre" to nueva.pacienteNombre,
                "consulta" to nueva.consulta,
                "fecha" to nueva.fecha,
                "hora" to nueva.hora,
                "duracion" to minutos.toLong(),
                "inicio" to Timestamp(fechaInicio),
                "pago" to nueva.pago,
                "molestia" to nueva.molestia.toLong(),
                "recordatorio" to nueva.recordatorio,
                "estado" to ESTADO_PENDIENTE,
                "reagendadaDe" to vieja.id,
                "creadaEn" to FieldValue.serverTimestamp()
            ))
            tx.update(refVieja, mapOf(
                "estado" to ESTADO_CANCELADA,
                "actualizadaEn" to FieldValue.serverTimestamp()
            ))
            val bloqueNuevo = mapOf(
                "inicio" to inicio.toLong(),
                "fin" to (inicio + minutos).toLong()
            )
            if (mismoDia) {
                tx.set(refDiaNuevo, mapOf("bloques" to mapOf(
                    refNueva.id to bloqueNuevo,
                    vieja.id to FieldValue.delete()
                )), SetOptions.merge())
            } else {
                tx.set(refDiaNuevo, mapOf("bloques" to mapOf(refNueva.id to bloqueNuevo)), SetOptions.merge())
                tx.set(refDiaViejo, mapOf("bloques" to mapOf(vieja.id to FieldValue.delete())), SetOptions.merge())
            }
            refNueva.id
        }
            .addOnSuccessListener { alTerminar(refNueva.id) }
            .addOnFailureListener { e ->
                val causa = generateSequence(e as Throwable) { it.cause }
                    .firstOrNull { it is HorarioOcupadoException }
                alFallar(if (causa != null) causa as Exception else e)
            }
    }

    // ---------- Calificaciones ----------

    // El paciente califica una cita que ya pasó (1 a 5 estrellas y comentario opcional)
    fun calificar(
        cita: Cita, estrellas: Int, comentario: String,
        alTerminar: () -> Unit, alFallar: (Exception) -> Unit
    ) {
        Sesion.db.collection(COL_CITAS).document(cita.id)
            .update(mapOf(
                "calificacion" to estrellas.coerceIn(1, 5).toLong(),
                "comentario" to comentario.take(500),
                "calificadaEn" to FieldValue.serverTimestamp()
            ))
            .addOnSuccessListener { alTerminar() }
            .addOnFailureListener { alFallar(it) }
    }

    // Todas las citas calificadas (solo el personal puede leerlas)
    fun calificaciones(alTerminar: (List<Cita>) -> Unit, alFallar: (Exception) -> Unit) {
        Sesion.db.collection(COL_CITAS)
            .whereGreaterThan("calificacion", 0)
            .get()
            .addOnSuccessListener { r ->
                alTerminar(ordenar(r.documents.map { desdeDocumento(it) }).reversed())
            }
            .addOnFailureListener { alFallar(it) }
    }

    // ---------- Horarios bloqueados por la dentista ----------

    fun textoHora(minutos: Int): String = aHora(minutos)

    // Horas posibles del día para elegir un bloqueo, de la apertura al cierre cada 30 min
    fun horasDelDia(fecha: String): List<Int> {
        val (apertura, cierre) = horarioDelDia(fecha) ?: return emptyList()
        return (apertura..cierre step INTERVALO_MIN).toList()
    }

    @Suppress("UNCHECKED_CAST")
    fun bloqueosDelDia(fecha: String, alTerminar: (List<Bloqueo>) -> Unit, alFallar: (Exception) -> Unit) {
        Sesion.db.collection(COL_OCUPADOS).document(idDia(fecha)).get()
            .addOnSuccessListener { doc ->
                val mapa = doc.get("bloques") as? Map<String, Any?> ?: emptyMap()
                val lista = mapa.filterKeys { it.startsWith(PREFIJO_BLOQUEO) }.mapNotNull { (id, v) ->
                    val b = v as? Map<String, Any?> ?: return@mapNotNull null
                    val inicio = (b["inicio"] as? Number)?.toInt() ?: return@mapNotNull null
                    val fin = (b["fin"] as? Number)?.toInt() ?: return@mapNotNull null
                    Bloqueo(id, fecha, inicio, fin, b["motivo"] as? String ?: "")
                }.sortedBy { it.inicio }
                alTerminar(lista)
            }
            .addOnFailureListener { alFallar(it) }
    }

    // Cierra un horario. Si ya hay citas en ese rango, no se bloquea.
    @Suppress("UNCHECKED_CAST")
    fun bloquear(
        fecha: String, inicio: Int, fin: Int, motivo: String,
        alTerminar: () -> Unit, alFallar: (Exception) -> Unit
    ) {
        val db = Sesion.db
        val refDia = db.collection(COL_OCUPADOS).document(idDia(fecha))
        val id = PREFIJO_BLOQUEO + java.util.UUID.randomUUID().toString().take(8)
        db.runTransaction { tx ->
            val dia = tx.get(refDia)
            val mapa = dia.get("bloques") as? Map<String, Any?> ?: emptyMap()
            val hayCitas = mapa.filterKeys { !it.startsWith(PREFIJO_BLOQUEO) }.values.any { v ->
                val b = v as? Map<String, Any?> ?: return@any false
                val i = (b["inicio"] as? Number)?.toInt() ?: return@any false
                val f = (b["fin"] as? Number)?.toInt() ?: return@any false
                i < fin && inicio < f
            }
            if (hayCitas) {
                throw HorarioOcupadoException("Hay citas en ese horario. Cancélalas primero.")
            }
            tx.set(refDia, mapOf("bloques" to mapOf(id to mapOf(
                "inicio" to inicio.toLong(),
                "fin" to fin.toLong(),
                "motivo" to motivo.take(100)
            ))), SetOptions.merge())
            id
        }
            .addOnSuccessListener { alTerminar() }
            .addOnFailureListener { e ->
                val causa = generateSequence(e as Throwable) { it.cause }
                    .firstOrNull { it is HorarioOcupadoException }
                alFallar(if (causa != null) causa as Exception else e)
            }
    }

    fun quitarBloqueo(bloqueo: Bloqueo, alTerminar: () -> Unit, alFallar: (Exception) -> Unit) {
        Sesion.db.collection(COL_OCUPADOS).document(idDia(bloqueo.fecha))
            .set(mapOf("bloques" to mapOf(bloqueo.id to FieldValue.delete())), SetOptions.merge())
            .addOnSuccessListener { alTerminar() }
            .addOnFailureListener { alFallar(it) }
    }

    // ---------- Notas de la consulta ----------

    private const val COL_NOTAS_PRIVADAS = "notasPrivadas"

    // Nota privada de una cita: solo el personal puede leerla
    fun notaPrivada(citaId: String, alTerminar: (String) -> Unit, alFallar: (Exception) -> Unit) {
        Sesion.db.collection(COL_NOTAS_PRIVADAS).document(citaId).get()
            .addOnSuccessListener { alTerminar(it.getString("texto") ?: "") }
            .addOnFailureListener { alFallar(it) }
    }

    // Guarda las dos notas: la del paciente va en la cita; la privada, en otra colección
    fun guardarNotas(
        cita: Cita, paraPaciente: String, privada: String,
        alTerminar: () -> Unit, alFallar: (Exception) -> Unit
    ) {
        val db = Sesion.db
        db.runBatch { b ->
            b.update(db.collection(COL_CITAS).document(cita.id), mapOf(
                "notaPaciente" to paraPaciente.take(2000),
                "notaActualizadaEn" to FieldValue.serverTimestamp()
            ))
            b.set(db.collection(COL_NOTAS_PRIVADAS).document(cita.id), mapOf(
                "texto" to privada.take(2000),
                "pacienteUid" to cita.pacienteUid,
                "actualizadaPor" to (Sesion.auth.currentUser?.uid ?: ""),
                "actualizadaEn" to FieldValue.serverTimestamp()
            ))
        }
            .addOnSuccessListener { alTerminar() }
            .addOnFailureListener { alFallar(it) }
    }
}
