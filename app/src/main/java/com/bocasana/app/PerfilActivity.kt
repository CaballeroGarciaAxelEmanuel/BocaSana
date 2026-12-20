package com.bocasana.app

import android.content.Context
import android.os.Bundle
import androidx.activity.enableEdgeToEdge
import androidx.appcompat.app.AppCompatActivity
import androidx.core.view.ViewCompat
import androidx.core.view.WindowInsetsCompat
import com.bocasana.app.databinding.ActivityPerfilBinding

// Perfil: datos de la cuenta (leídos de Firestore) y preferencias de recordatorio.
// Los datos clínicos están en Expediente > Datos.
class PerfilActivity : AppCompatActivity() {

    private lateinit var binding: ActivityPerfilBinding
    private val prefs by lazy { getSharedPreferences("bocasana", Context.MODE_PRIVATE) }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        binding = ActivityPerfilBinding.inflate(layoutInflater)
        setContentView(binding.root)
        ViewCompat.setOnApplyWindowInsetsListener(binding.main) { v, insets ->
            val systemBars = insets.getInsets(WindowInsetsCompat.Type.systemBars())
            v.setPadding(systemBars.left, systemBars.top, systemBars.right, systemBars.bottom)
            insets
        }

        // Flecha de regreso en la Toolbar
        setSupportActionBar(binding.toolbar)
        supportActionBar?.setDisplayHomeAsUpEnabled(true)
        binding.toolbar.setNavigationOnClickListener { finish() }

        cargarPerfil()

        binding.tvProxima.text = "Próxima cita: cargando…"
        CitasStorage.misCitas(
            alTerminar = { citas ->
                val proxima = CitasStorage.proxima(citas)
                binding.tvProxima.text = if (proxima == null) {
                    "Próxima cita: sin citas próximas"
                } else {
                    "Próxima cita: ${proxima.consulta}, ${proxima.fecha} a las ${proxima.hora}"
                }
            },
            alFallar = { binding.tvProxima.text = "Próxima cita: no se pudo cargar" }
        )

        // Preferencias de recordatorio (se guardan en SharedPreferences)
        binding.swRecordatorio24.isChecked = prefs.getBoolean("recordatorio_24h", true)
        binding.swRecordatorio1.isChecked = prefs.getBoolean("recordatorio_1h", true)

        binding.swRecordatorio24.setOnCheckedChangeListener { _, activo ->
            prefs.edit().putBoolean("recordatorio_24h", activo).apply()
            reprogramarRecordatorios()
        }
        binding.swRecordatorio1.setOnCheckedChangeListener { _, activo ->
            prefs.edit().putBoolean("recordatorio_1h", activo).apply()
            reprogramarRecordatorios()
        }
    }

    // Aplica de inmediato el cambio de preferencias a las citas del paciente
    private fun reprogramarRecordatorios() {
        CitasStorage.misCitas(
            alTerminar = { citas -> Recordatorios.programar(this, citas) },
            alFallar = { }
        )
    }

    override fun onStart() {
        super.onStart()
        Sesion.exigirSesion(this)
    }

    // Lee los datos de la cuenta desde Firestore (usuarios/{uid})
    private fun cargarPerfil() {
        binding.tvCorreo.text = "Correo: ${Sesion.auth.currentUser?.email ?: "—"}"
        Sesion.cargarUsuarioActual(
            alTerminar = { doc ->
                binding.tvNombre.text = doc.getString("nombre") ?: "Sin nombre"
                binding.tvRol.text = Sesion.nombreRol(doc.getString("rol"))
                binding.tvTelefono.text = "Teléfono: ${doc.getString("telefono") ?: "—"}"
                if (doc.getBoolean("esMenor") == true) {
                    binding.tvTutor.visibility = android.view.View.VISIBLE
                    binding.tvTutor.text =
                        "Cuenta manejada por: ${doc.getString("tutorNombre") ?: ""} (${doc.getString("tutorParentesco") ?: ""})"
                }
            },
            alFallar = { e ->
                binding.tvNombre.text = "No se pudo cargar"
                binding.tvTelefono.text = Sesion.mensajeDeError(e)
            }
        )
    }
}
