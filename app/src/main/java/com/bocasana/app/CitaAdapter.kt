package com.bocasana.app

import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import androidx.recyclerview.widget.RecyclerView
import com.bocasana.app.databinding.ItemCitaBinding

// Las acciones son opcionales: si se dan, aparecen sus botones en las citas que lo permiten
class CitaAdapter(
    private val alCancelar: ((Cita) -> Unit)? = null,
    private val alReagendar: ((Cita) -> Unit)? = null,
    private val alCalificar: ((Cita) -> Unit)? = null
) : RecyclerView.Adapter<CitaAdapter.ViewHolder>() {

    private val todas = ArrayList<Cita>()
    private val visibles = ArrayList<Cita>()

    inner class ViewHolder(val binding: ItemCitaBinding) : RecyclerView.ViewHolder(binding.root) {
        fun bindItem(cita: Cita) {
            binding.tvTipo.text = cita.consulta
            binding.tvFechaHora.text =
                "${cita.fecha} · ${cita.hora} – ${CitasStorage.horaFin(cita.hora, cita.consulta)}"
            val molestia = if (cita.molestia >= 0) "Molestia ${cita.molestia}/10 · " else ""
            binding.tvDetalle.text =
                "${molestia}Pago: ${cita.pago} · ${CitasStorage.estadoTexto(cita.estado)}"

            // Cancelar y reagendar: solo con la anticipación mínima
            val puedeCambiar = CitasStorage.puedeCancelarPaciente(cita)
            binding.btnCancelarPaciente.visibility =
                if (alCancelar != null && puedeCambiar) View.VISIBLE else View.GONE
            binding.btnReagendar.visibility =
                if (alReagendar != null && puedeCambiar) View.VISIBLE else View.GONE
            binding.btnCancelarPaciente.setOnClickListener { alCancelar?.invoke(cita) }
            binding.btnReagendar.setOnClickListener { alReagendar?.invoke(cita) }

            val avisar = alCancelar != null && CitasStorage.fueraDePlazo(cita)
            binding.tvAvisoCancelar.visibility = if (avisar) View.VISIBLE else View.GONE
            binding.tvAvisoCancelar.text =
                "Faltan menos de ${CitasStorage.HORAS_MIN_CANCELAR} h: para cancelar o cambiarla, llama al consultorio."

            // Indicaciones que dejó el consultorio para el paciente
            binding.tvNotaItem.visibility = if (cita.notaPaciente.isNotBlank()) View.VISIBLE else View.GONE
            binding.tvNotaItem.text = "Indicaciones del consultorio: ${cita.notaPaciente}"

            // Calificación: botón si ya pasó y no se ha calificado; estrellas si ya se calificó
            binding.btnCalificar.visibility =
                if (alCalificar != null && CitasStorage.puedeCalificar(cita)) View.VISIBLE else View.GONE
            binding.btnCalificar.setOnClickListener { alCalificar?.invoke(cita) }
            if (cita.calificacion > 0) {
                binding.tvCalificacionItem.visibility = View.VISIBLE
                val comentario = if (cita.comentario.isNotBlank()) " · “${cita.comentario}”" else ""
                binding.tvCalificacionItem.text =
                    "Tu calificación: ${CitasStorage.estrellas(cita.calificacion)}$comentario"
            } else {
                binding.tvCalificacionItem.visibility = View.GONE
            }
        }
    }

    override fun onCreateViewHolder(parent: ViewGroup, viewType: Int): ViewHolder {
        val binding = ItemCitaBinding.inflate(LayoutInflater.from(parent.context), parent, false)
        return ViewHolder(binding)
    }

    override fun onBindViewHolder(holder: ViewHolder, position: Int) {
        holder.bindItem(visibles[position])
    }

    override fun getItemCount(): Int = visibles.size

    // Recibe las citas leídas de Firestore
    fun cargar(citas: List<Cita>) {
        todas.clear()
        todas.addAll(citas)
    }

    fun filtrar(texto: String, tipo: String) {
        val busqueda = texto.lowercase()
        visibles.clear()
        todas.filterTo(visibles) { cita ->
            val coincideTipo = tipo == "Todas" || cita.consulta == tipo
            val coincideTexto = cita.consulta.lowercase().contains(busqueda) ||
                    cita.fecha.contains(busqueda) ||
                    cita.hora.contains(busqueda) ||
                    cita.pago.lowercase().contains(busqueda) ||
                    CitasStorage.estadoTexto(cita.estado).lowercase().contains(busqueda)
            coincideTipo && coincideTexto
        }
        notifyDataSetChanged()
    }
}
