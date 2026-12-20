package com.bocasana.app

import android.os.Bundle
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import androidx.fragment.app.Fragment
import com.bocasana.app.databinding.FragmentTratamientosBinding

// Pestaña Tratamientos del Expediente: el paciente ve sus tratamientos, pagos y avance
class TratamientosFragment : Fragment() {

    private var _binding: FragmentTratamientosBinding? = null
    private val binding get() = _binding!!

    override fun onCreateView(
        inflater: LayoutInflater, container: ViewGroup?, savedInstanceState: Bundle?
    ): View {
        _binding = FragmentTratamientosBinding.inflate(inflater, container, false)
        return binding.root
    }

    override fun onResume() {
        super.onResume()
        val uid = Sesion.auth.currentUser?.uid ?: return
        TratamientosRepo.delPaciente(uid,
            alTerminar = { lista ->
                val b = _binding ?: return@delPaciente
                b.tvVacioTrat.visibility = if (lista.isEmpty()) View.VISIBLE else View.GONE
                b.tvVacioTrat.text = "Aún no tienes tratamientos registrados"
                TratamientosRepo.pintar(b.llTratamientos, layoutInflater, lista)
            },
            alFallar = { e ->
                val b = _binding ?: return@delPaciente
                b.tvVacioTrat.visibility = View.VISIBLE
                b.tvVacioTrat.text = "No se pudieron cargar tus tratamientos. ${Sesion.mensajeDeError(e)}"
            }
        )
    }

    override fun onDestroyView() {
        super.onDestroyView()
        _binding = null
    }
}
