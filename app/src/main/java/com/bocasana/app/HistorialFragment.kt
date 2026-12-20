package com.bocasana.app

import android.content.Intent
import android.os.Bundle
import android.view.Gravity
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import android.widget.AdapterView
import android.widget.ArrayAdapter
import android.widget.EditText
import android.widget.LinearLayout
import android.widget.RatingBar
import androidx.appcompat.app.AlertDialog
import androidx.fragment.app.Fragment
import androidx.recyclerview.widget.LinearLayoutManager
import com.bocasana.app.databinding.FragmentHistorialBinding
import com.google.android.material.snackbar.Snackbar

class HistorialFragment : Fragment() {

    private var _binding: FragmentHistorialBinding? = null
    private val binding get() = _binding!!
    private val adapter = CitaAdapter(
        alCancelar = { confirmarCancelacion(it) },
        alReagendar = { reagendar(it) },
        alCalificar = { pedirCalificacion(it) }
    )
    private var texto = ""
    private var tipo = "Todas"

    override fun onCreateView(
        inflater: LayoutInflater, container: ViewGroup?, savedInstanceState: Bundle?
    ): View {
        _binding = FragmentHistorialBinding.inflate(inflater, container, false)
        return binding.root
    }

    override fun onViewCreated(view: View, savedInstanceState: Bundle?) {
        super.onViewCreated(view, savedInstanceState)

        binding.rvCitas.layoutManager = LinearLayoutManager(requireContext())
        binding.rvCitas.adapter = adapter

        // Recibe el texto del SearchView que está en la Toolbar de la Activity
        parentFragmentManager.setFragmentResultListener("filtro", viewLifecycleOwner) { _, bundle ->
            texto = bundle.getString("texto") ?: ""
            aplicarFiltros()
        }

        configurarSpinner(emptyList())
    }

    // Se recarga al volver de reagendar o de cualquier otra pantalla
    override fun onResume() {
        super.onResume()
        cargarCitas()
    }

    // Lee de Firestore las citas del paciente, de la más reciente a la más antigua
    private fun cargarCitas() {
        binding.tvVacio.text = "Cargando citas…"
        binding.tvVacio.visibility = View.VISIBLE
        CitasStorage.misCitas(
            alTerminar = { citas ->
                if (_binding == null) return@misCitas
                adapter.cargar(citas.reversed())
                Recordatorios.programar(requireContext(), citas)
                configurarSpinner(citas)
                binding.tvVacio.text = "No hay citas que coincidan"
                aplicarFiltros()
            },
            alFallar = { e ->
                if (_binding == null) return@misCitas
                binding.tvVacio.text = "No se pudieron cargar tus citas. ${Sesion.mensajeDeError(e)}"
                binding.tvVacio.visibility = View.VISIBLE
            }
        )
    }

    // Filtros: "Todas" + los tipos de consulta del consultorio
    // (y los tipos viejos que tenga alguna cita guardada)
    private fun configurarSpinner(citas: List<Cita>) {
        val tiposActuales = CitasStorage.TIPOS_CONSULTA.keys.toList()
        val tiposViejos = citas.map { it.consulta }.distinct().filter { it !in tiposActuales }
        val tipos = listOf("Todas") + tiposActuales + tiposViejos

        val spinnerAdapter = ArrayAdapter(
            requireContext(), android.R.layout.simple_spinner_item, tipos
        )
        spinnerAdapter.setDropDownViewResource(android.R.layout.simple_spinner_dropdown_item)
        binding.spTipo.adapter = spinnerAdapter
        val posicion = tipos.indexOf(tipo).coerceAtLeast(0)
        binding.spTipo.setSelection(posicion)
        binding.spTipo.onItemSelectedListener = object : AdapterView.OnItemSelectedListener {
            override fun onItemSelected(
                parent: AdapterView<*>, v: View?, position: Int, id: Long
            ) {
                tipo = parent.getItemAtPosition(position).toString()
                aplicarFiltros()
            }

            override fun onNothingSelected(parent: AdapterView<*>) {}
        }
    }

    // El paciente cancela su cita (con la anticipación mínima)
    private fun confirmarCancelacion(cita: Cita) {
        AlertDialog.Builder(requireContext())
            .setTitle("Cancelar cita")
            .setMessage(
                "${cita.consulta}\n${cita.fecha} a las ${cita.hora}\n\n" +
                        "¿Seguro que quieres cancelarla? El horario quedará libre para otro paciente."
            )
            .setPositiveButton("Sí, cancelar") { _, _ ->
                if (!CitasStorage.puedeCancelarPaciente(cita)) {
                    mostrarMensaje("Ya faltan menos de ${CitasStorage.HORAS_MIN_CANCELAR} h. Llama al consultorio.")
                    return@setPositiveButton
                }
                CitasStorage.cambiarEstado(cita, CitasStorage.ESTADO_CANCELADA,
                    alTerminar = {
                        mostrarMensaje("Tu cita se canceló")
                        cargarCitas()
                    },
                    alFallar = { e -> mostrarMensaje(Sesion.mensajeDeError(e)) }
                )
            }
            .setNegativeButton("No", null)
            .show()
    }

    // Abre Agendar cita en modo reagendar, con los datos de la cita actual
    private fun reagendar(cita: Cita) {
        val intent = Intent(requireContext(), AgendarCitaActivity::class.java).apply {
            putExtra(AgendarCitaActivity.EXTRA_REAGENDAR_ID, cita.id)
            putExtra(AgendarCitaActivity.EXTRA_REAGENDAR_FECHA, cita.fecha)
            putExtra(AgendarCitaActivity.EXTRA_REAGENDAR_HORA, cita.hora)
            putExtra(AgendarCitaActivity.EXTRA_REAGENDAR_CONSULTA, cita.consulta)
        }
        startActivity(intent)
    }

    // Diálogo con estrellas y comentario opcional
    private fun pedirCalificacion(cita: Cita) {
        val contexto = requireContext()
        val densidad = resources.displayMetrics.density
        val contenedor = LinearLayout(contexto).apply {
            orientation = LinearLayout.VERTICAL
            val p = (20 * densidad).toInt()
            setPadding(p, p / 2, p, 0)
        }
        val estrellas = RatingBar(contexto).apply {
            numStars = 5
            stepSize = 1f
            rating = 0f
        }
        val filaEstrellas = LinearLayout(contexto).apply {
            gravity = Gravity.CENTER_HORIZONTAL
            addView(estrellas, LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.WRAP_CONTENT, LinearLayout.LayoutParams.WRAP_CONTENT
            ))
        }
        val comentario = EditText(contexto).apply {
            hint = "Comentario (opcional)"
            maxLines = 4
        }
        contenedor.addView(filaEstrellas)
        contenedor.addView(comentario)

        AlertDialog.Builder(contexto)
            .setTitle("¿Cómo fue tu atención?")
            .setMessage("${cita.consulta} · ${cita.fecha}")
            .setView(contenedor)
            .setPositiveButton("Enviar") { _, _ ->
                val n = estrellas.rating.toInt()
                if (n < 1) {
                    mostrarMensaje("Elige de 1 a 5 estrellas")
                    return@setPositiveButton
                }
                CitasStorage.calificar(cita, n, comentario.text.toString().trim(),
                    alTerminar = {
                        mostrarMensaje("¡Gracias por tu calificación!")
                        cargarCitas()
                    },
                    alFallar = { e -> mostrarMensaje(Sesion.mensajeDeError(e)) }
                )
            }
            .setNegativeButton("Ahora no", null)
            .show()
    }

    private fun mostrarMensaje(texto: String) {
        val b = _binding ?: return
        Snackbar.make(b.root, texto, Snackbar.LENGTH_LONG).show()
    }

    private fun aplicarFiltros() {
        if (_binding == null) return
        adapter.filtrar(texto, tipo)
        binding.tvVacio.visibility = if (adapter.itemCount == 0) View.VISIBLE else View.GONE
    }

    override fun onDestroyView() {
        super.onDestroyView()
        _binding = null
    }
}
