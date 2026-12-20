package com.bocasana.app

import android.os.Bundle
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import androidx.fragment.app.Fragment
import com.bocasana.app.databinding.FragmentDatosBinding

// Pestaña Datos del Expediente: lee el expediente del paciente desde Cloud Firestore
class DatosFragment : Fragment() {

    private var _binding: FragmentDatosBinding? = null
    private val binding get() = _binding!!

    override fun onCreateView(
        inflater: LayoutInflater, container: ViewGroup?, savedInstanceState: Bundle?
    ): View {
        _binding = FragmentDatosBinding.inflate(inflater, container, false)
        return binding.root
    }

    override fun onViewCreated(view: View, savedInstanceState: Bundle?) {
        super.onViewCreated(view, savedInstanceState)
        CitasStorage.misCitas(
            alTerminar = { citas ->
                val activas = citas.count { it.estado != CitasStorage.ESTADO_CANCELADA }
                _binding?.tvTotal?.text = "Citas registradas: $activas"
            },
            alFallar = { _binding?.tvTotal?.text = "" }
        )
        cargarExpediente()
    }

    private fun cargarExpediente() {
        binding.pbDatos.visibility = View.VISIBLE
        Sesion.cargarUsuarioActual(
            alTerminar = { doc ->
                val b = _binding ?: return@cargarUsuarioActual
                b.pbDatos.visibility = View.GONE

                var personales = "Nombre: ${doc.getString("nombre") ?: "—"}\n" +
                        "Edad: ${doc.getLong("edad")?.let { "$it años" } ?: "—"}\n" +
                        "CURP: ${doc.getString("curp") ?: "—"}\n" +
                        "Teléfono: ${doc.getString("telefono") ?: "—"}"
                if (doc.getBoolean("esMenor") == true) {
                    personales += "\nResponsable: ${doc.getString("tutorNombre") ?: ""} " +
                            "(${doc.getString("tutorParentesco") ?: ""})"
                }
                b.tvPersonales.text = personales

                b.tvMedicos.text = "Tipo de sangre: ${doc.getString("tipoSangre") ?: "—"}\n" +
                        "Alergias: ${doc.getString("alergias") ?: "—"}\n" +
                        "Enfermedades: ${doc.getString("enfermedades") ?: "—"}\n" +
                        "Medicamentos: ${doc.getString("medicamentos") ?: "—"}"
            },
            alFallar = { e ->
                val b = _binding ?: return@cargarUsuarioActual
                b.pbDatos.visibility = View.GONE
                b.tvPersonales.text = "No se pudo cargar el expediente.\n${Sesion.mensajeDeError(e)}"
                b.tvMedicos.text = "—"
            }
        )
    }

    override fun onDestroyView() {
        super.onDestroyView()
        _binding = null
    }
}
