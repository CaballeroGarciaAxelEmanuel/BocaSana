package com.bocasana.app

import android.content.Intent
import android.os.Bundle
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import androidx.activity.enableEdgeToEdge
import androidx.appcompat.app.AppCompatActivity
import androidx.core.view.ViewCompat
import androidx.core.view.WindowInsetsCompat
import androidx.core.widget.doAfterTextChanged
import androidx.recyclerview.widget.LinearLayoutManager
import androidx.recyclerview.widget.RecyclerView
import com.bocasana.app.databinding.ActivityPacientesBinding
import com.bocasana.app.databinding.ItemPacienteBinding

// Un paciente en la lista del consultorio
data class PacienteResumen(
    val uid: String,
    val nombre: String,
    val curp: String,
    val telefono: String,
    val edad: Long,
    val esMenor: Boolean
)

// Lista de pacientes para el personal, con búsqueda
class PacientesActivity : AppCompatActivity() {

    private lateinit var binding: ActivityPacientesBinding
    private val todos = ArrayList<PacienteResumen>()
    private val adapter = PacientesAdapter { abrir(it) }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        binding = ActivityPacientesBinding.inflate(layoutInflater)
        setContentView(binding.root)
        ViewCompat.setOnApplyWindowInsetsListener(binding.main) { v, insets ->
            val systemBars = insets.getInsets(WindowInsetsCompat.Type.systemBars())
            v.setPadding(systemBars.left, systemBars.top, systemBars.right, systemBars.bottom)
            insets
        }

        setSupportActionBar(binding.toolbar)
        supportActionBar?.setDisplayHomeAsUpEnabled(true)
        binding.toolbar.setNavigationOnClickListener { finish() }

        binding.rvPacientes.layoutManager = LinearLayoutManager(this)
        binding.rvPacientes.adapter = adapter
        binding.etBuscar.doAfterTextChanged { filtrar() }
    }

    override fun onStart() {
        super.onStart()
        if (!Sesion.exigirSesion(this)) return
        cargar()
    }

    // Lee de Firestore todos los usuarios con rol paciente
    private fun cargar() {
        Sesion.db.collection(Sesion.COLECCION_USUARIOS)
            .whereEqualTo("rol", Sesion.ROL_PACIENTE)
            .get()
            .addOnSuccessListener { r ->
                todos.clear()
                r.documents.mapTo(todos) { d ->
                    PacienteResumen(
                        uid = d.id,
                        nombre = d.getString("nombre") ?: "Sin nombre",
                        curp = d.getString("curp") ?: "",
                        telefono = d.getString("telefono") ?: "",
                        edad = d.getLong("edad") ?: 0L,
                        esMenor = d.getBoolean("esMenor") ?: false
                    )
                }
                todos.sortBy { it.nombre.lowercase() }
                filtrar()
            }
            .addOnFailureListener { e ->
                binding.tvVacioPacientes.visibility = View.VISIBLE
                binding.tvVacioPacientes.text = "No se pudo cargar la lista. ${Sesion.mensajeDeError(e)}"
            }
    }

    private fun filtrar() {
        val q = binding.etBuscar.text.toString().trim().lowercase()
        val lista = if (q.isEmpty()) todos else todos.filter {
            it.nombre.lowercase().contains(q) || it.curp.lowercase().contains(q) || it.telefono.contains(q)
        }
        adapter.mostrar(lista)
        binding.tvVacioPacientes.visibility = if (lista.isEmpty()) View.VISIBLE else View.GONE
        binding.tvVacioPacientes.text =
            if (todos.isEmpty()) "Todavía no hay pacientes dados de alta" else "Ningún paciente coincide con la búsqueda"
    }

    private fun abrir(p: PacienteResumen) {
        startActivity(Intent(this, EditarPacienteActivity::class.java).putExtra(EditarPacienteActivity.EXTRA_UID, p.uid))
    }
}

class PacientesAdapter(
    private val alTocar: (PacienteResumen) -> Unit
) : RecyclerView.Adapter<PacientesAdapter.ViewHolder>() {

    private val lista = ArrayList<PacienteResumen>()

    class ViewHolder(val binding: ItemPacienteBinding) : RecyclerView.ViewHolder(binding.root)

    fun mostrar(nueva: List<PacienteResumen>) {
        lista.clear()
        lista.addAll(nueva)
        notifyDataSetChanged()
    }

    override fun onCreateViewHolder(parent: ViewGroup, viewType: Int): ViewHolder =
        ViewHolder(ItemPacienteBinding.inflate(LayoutInflater.from(parent.context), parent, false))

    override fun getItemCount(): Int = lista.size

    override fun onBindViewHolder(holder: ViewHolder, position: Int) {
        val p = lista[position]
        holder.binding.tvNombrePaciente.text = p.nombre
        val menor = if (p.esMenor) " · menor de edad" else ""
        holder.binding.tvDatosPaciente.text = "${p.edad} años · Tel. ${p.telefono}$menor"
        holder.binding.root.setOnClickListener { alTocar(p) }
    }
}
