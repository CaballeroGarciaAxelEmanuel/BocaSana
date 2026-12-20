package com.bocasana.app

import android.Manifest
import android.content.ActivityNotFoundException
import android.content.Intent
import android.net.Uri
import android.content.pm.PackageManager
import android.os.Build
import android.os.Bundle
import android.util.Log
import android.view.Menu
import android.view.MenuItem
import android.widget.TextView
import androidx.activity.OnBackPressedCallback
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.contract.ActivityResultContracts
import androidx.appcompat.app.ActionBarDrawerToggle
import androidx.appcompat.app.AlertDialog
import androidx.appcompat.app.AppCompatActivity
import androidx.core.content.ContextCompat
import androidx.core.view.GravityCompat
import androidx.core.view.ViewCompat
import androidx.core.view.WindowInsetsCompat
import com.bocasana.app.databinding.ActivityMainBinding
import com.google.android.material.snackbar.Snackbar
import java.util.Calendar

class MainActivity : AppCompatActivity() {

    private lateinit var binding: ActivityMainBinding
    private lateinit var toggle: ActionBarDrawerToggle
    private val etiqueta = "CicloVida"

    // Datos del consultorio (cámbialos por los reales)
    private val telefonoConsultorio = "5555555555"
    // WhatsApp necesita el número con lada de país (52 = México)
    private val whatsappConsultorio = "52$telefonoConsultorio"
    private val ubicacionConsultorio = "geo:19.5045,-99.1467?q=19.5045,-99.1467(Consultorio Boca Sana)"

    private val consejos = listOf(
        "Cepíllate al menos dos veces al día durante 2 minutos.",
        "Usa hilo dental todos los días para limpiar entre los dientes.",
        "Cambia tu cepillo de dientes cada 3 meses.",
        "Reduce las bebidas azucaradas para cuidar tu esmalte.",
        "Visita a tu dentista para una revisión cada 6 meses.",
        "No olvides cepillar tu lengua para un aliento fresco.",
        "Toma agua después de comer si no puedes cepillarte."
    )

    // Permiso de notificaciones (Android 13+) para los recordatorios de cita
    private val pedirPermisoNotificaciones = registerForActivityResult(
        ActivityResultContracts.RequestPermission()
    ) { }

    private fun pedirNotificacionesSiFalta() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU &&
            ContextCompat.checkSelfPermission(this, Manifest.permission.POST_NOTIFICATIONS)
            != PackageManager.PERMISSION_GRANTED
        ) {
            pedirPermisoNotificaciones.launch(Manifest.permission.POST_NOTIFICATIONS)
        }
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        Log.d(etiqueta, "MainActivity: onCreate")
        enableEdgeToEdge()
        binding = ActivityMainBinding.inflate(layoutInflater)
        setContentView(binding.root)
        ViewCompat.setOnApplyWindowInsetsListener(binding.main) { v, insets ->
            val systemBars = insets.getInsets(WindowInsetsCompat.Type.systemBars())
            v.setPadding(systemBars.left, systemBars.top, systemBars.right, 0)
            insets
        }

        configurarToolbarYDrawer()
        configurarBarraInferior()
        configurarBotonAtras()

        binding.tvConsejo.text = consejoDelDia()
        Recordatorios.crearCanal(this)
        pedirNotificacionesSiFalta()
    }

    // ---------- Toolbar + Navigation Drawer (opciones secundarias) ----------

    private fun configurarToolbarYDrawer() {
        setSupportActionBar(binding.toolbar)
        toggle = ActionBarDrawerToggle(
            this, binding.drawerLayout, binding.toolbar,
            R.string.drawer_abrir, R.string.drawer_cerrar
        )
        binding.drawerLayout.addDrawerListener(toggle)
        toggle.syncState()

        binding.navView.setNavigationItemSelectedListener { item ->
            when (item.itemId) {
                R.id.dwComoLlegar -> abrirApp(Intent(Intent.ACTION_VIEW, Uri.parse(ubicacionConsultorio)))
                R.id.dwLlamar -> abrirApp(Intent(Intent.ACTION_DIAL, Uri.parse("tel:$telefonoConsultorio")))
                R.id.dwWhatsapp -> abrirApp(Intent(Intent.ACTION_VIEW, Uri.parse("https://wa.me/$whatsappConsultorio")))
                R.id.dwHorario -> mostrarHorario()
                R.id.dwCompartir -> compartirApp()
                R.id.dwAcerca -> mostrarAcercaDe()
                R.id.dwSalir -> confirmarSalida()
            }
            binding.drawerLayout.closeDrawer(GravityCompat.START)
            true
        }
    }

    // ---------- Bottom AppBar + FAB (destinos principales) ----------

    private fun configurarBarraInferior() {
        binding.bottomNav.setOnItemSelectedListener { item ->
            when (item.itemId) {
                R.id.bnCitas -> abrir(CitasActivity::class.java)
                R.id.bnExpediente -> abrir(ExpedienteActivity::class.java)
                R.id.bnPerfil -> abrir(PerfilActivity::class.java)
            }
            // Solo "Inicio" queda marcado: las demás abren otra pantalla
            item.itemId == R.id.bnInicio
        }
        binding.bottomNav.setOnItemReselectedListener { }

        binding.fab.setOnClickListener { abrir(AgendarCitaActivity::class.java) }
    }

    // Con el Drawer abierto, Atrás lo cierra
    private fun configurarBotonAtras() {
        onBackPressedDispatcher.addCallback(this, object : OnBackPressedCallback(true) {
            override fun handleOnBackPressed() {
                if (binding.drawerLayout.isDrawerOpen(GravityCompat.START)) {
                    binding.drawerLayout.closeDrawer(GravityCompat.START)
                } else {
                    isEnabled = false
                    onBackPressedDispatcher.onBackPressed()
                }
            }
        })
    }

    // ---------- Options Menu (acciones de esta pantalla) ----------

    override fun onCreateOptionsMenu(menu: Menu?): Boolean {
        menuInflater.inflate(R.menu.menu_dashboard, menu)
        return true
    }

    override fun onOptionsItemSelected(item: MenuItem): Boolean {
        if (toggle.onOptionsItemSelected(item)) return true
        return when (item.itemId) {
            R.id.opNotificaciones -> {
                abrir(NotificacionesActivity::class.java)
                true
            }
            R.id.opActualizar -> {
                mostrarProximaCita()
                Snackbar.make(binding.main, "Información actualizada", Snackbar.LENGTH_SHORT)
                    .setAnchorView(binding.fab)
                    .show()
                true
            }
            R.id.opAyuda -> {
                mostrarAyuda()
                true
            }
            else -> super.onOptionsItemSelected(item)
        }
    }

    // ---------- Acciones ----------

    private fun abrir(destino: Class<*>) {
        startActivity(Intent(this, destino))
    }

    private fun abrirApp(intent: Intent) {
        try {
            startActivity(intent)
        } catch (e: ActivityNotFoundException) {
            Snackbar.make(binding.main, "No hay una app disponible para esta acción", Snackbar.LENGTH_LONG)
                .setAnchorView(binding.fab)
                .show()
        }
    }

    private fun mostrarHorario() {
        AlertDialog.Builder(this)
            .setTitle("Horario de atención")
            .setMessage(
                "Lunes a viernes: 8:00 a 15:00\n" +
                        "Sábado: 8:00 a 13:00\n" +
                        "Domingo: cerrado"
            )
            .setPositiveButton("Entendido", null)
            .show()
    }

    private fun compartirApp() {
        val compartir = Intent(Intent.ACTION_SEND).apply {
            type = "text/plain"
            putExtra(
                Intent.EXTRA_TEXT,
                "Agenda tus citas dentales con Boca Sana: elige tu consulta y el horario disponible desde tu celular."
            )
        }
        abrirApp(Intent.createChooser(compartir, "Compartir Boca Sana con"))
    }

    private fun mostrarAcercaDe() {
        AlertDialog.Builder(this)
            .setTitle("Acerca de Boca Sana")
            .setMessage(
                "Versión 1.0\n\n" +
                        "Aplicación para agendar y consultar citas dentales.\n\n" +
                        "Desarrollada por Axel Emanuel Caballero García\n" +
                        "Desarrollo de Aplicaciones Móviles Nativas · ESCOM IPN"
            )
            .setPositiveButton("Cerrar", null)
            .show()
    }

    private fun mostrarAyuda() {
        AlertDialog.Builder(this)
            .setTitle("¿Cómo usar Boca Sana?")
            .setMessage(
                "• Barra inferior: Inicio, Citas, Expediente y Perfil.\n" +
                        "• Botón +: agenda una nueva cita.\n" +
                        "• Campana: tus notificaciones.\n" +
                        "• Menú ☰: llamar, WhatsApp, cómo llegar, horario, compartir la app y cerrar sesión."
            )
            .setPositiveButton("Entendido", null)
            .show()
    }

    private fun confirmarSalida() {
        AlertDialog.Builder(this)
            .setTitle("Cerrar sesión")
            .setMessage("¿Seguro que quieres cerrar tu sesión?")
            .setPositiveButton("Sí, salir") { _, _ -> irAlLogin() }
            .setNegativeButton("Cancelar", null)
            .show()
    }

    private fun irAlLogin() {
        // Cierra la sesión de Firebase y limpia la pila de pantallas
        Sesion.cerrarSesion(this)
    }

    // Lee del documento usuarios/{uid} el nombre del paciente
    private fun cargarDatosDelUsuario() {
        val tvHeader = binding.navView.getHeaderView(0).findViewById<TextView>(R.id.tvHeaderNombre)
        Sesion.cargarUsuarioActual(
            alTerminar = { doc ->
                val rol = doc.getString("rol")
                if (Sesion.esPersonal(rol)) {
                    // El personal usa el panel del consultorio
                    Sesion.abrirPantallaDeRol(this, rol)
                    return@cargarUsuarioActual
                }
                val nombre = doc.getString("nombre") ?: "Paciente"
                val primerNombre = nombre.trim().split(" ").first()
                binding.tvSaludo.text = "Hola, $primerNombre"
                tvHeader.text = if (doc.getBoolean("esMenor") == true) {
                    "Paciente: $nombre\nCuenta de: ${doc.getString("tutorNombre") ?: ""}"
                } else {
                    "Paciente: $nombre"
                }
            },
            alFallar = {
                binding.tvSaludo.text = "Hola"
            }
        )
    }

    // ---------- Contenido del Dashboard ----------

    private fun consejoDelDia(): String {
        val dia = Calendar.getInstance().get(Calendar.DAY_OF_YEAR)
        return consejos[dia % consejos.size]
    }

    // Lee de Firestore las citas del paciente y muestra la más próxima
    private fun mostrarProximaCita() {
        CitasStorage.misCitas(
            alTerminar = { citas ->
                pintarProximaCita(CitasStorage.proxima(citas))
                // Programa los avisos 24 h y 1 h antes de cada cita
                Recordatorios.programar(this, citas)
            },
            alFallar = {
                binding.tvConsulta.text = "Próxima cita"
                binding.tvFecha.text = "No se pudieron cargar tus citas"
                binding.tvHora.text = ""
                binding.tvDentista.text = ""
            }
        )
    }

    private fun pintarProximaCita(cita: Cita?) {
        if (cita == null) {
            binding.tvConsulta.text = "Sin citas próximas"
            binding.tvFecha.text = "Agenda tu próxima cita con el botón +"
            binding.tvHora.text = ""
            binding.tvDentista.text = ""
        } else {
            binding.tvConsulta.text = "${cita.consulta} · ${CitasStorage.duracionTexto(cita.consulta)}"
            binding.tvFecha.text = "Fecha: ${cita.fecha}"
            binding.tvHora.text = "Hora: ${cita.hora} – ${CitasStorage.horaFin(cita.hora, cita.consulta)}"
            binding.tvDentista.text = "Estado: ${CitasStorage.estadoTexto(cita.estado)}"
        }
    }

    // ---------- Ciclo de vida ----------

    override fun onStart() {
        super.onStart()
        Log.d(etiqueta, "MainActivity: onStart")
        // Pantalla protegida: sin sesión regresa al login
        if (!Sesion.exigirSesion(this)) return
        cargarDatosDelUsuario()
    }

    override fun onResume() {
        super.onResume()
        Log.d(etiqueta, "MainActivity: onResume")
        // Al volver de otra pantalla, la barra inferior marca "Inicio"
        binding.bottomNav.menu.findItem(R.id.bnInicio).isChecked = true
        mostrarProximaCita()
    }

    override fun onPause() {
        super.onPause()
        Log.d(etiqueta, "MainActivity: onPause")
    }

    override fun onStop() {
        super.onStop()
        Log.d(etiqueta, "MainActivity: onStop")
    }

    override fun onRestart() {
        super.onRestart()
        Log.d(etiqueta, "MainActivity: onRestart")
        Snackbar.make(binding.main, "Bienvenido de nuevo", Snackbar.LENGTH_SHORT)
            .setAnchorView(binding.fab)
            .show()
    }

    override fun onDestroy() {
        super.onDestroy()
        Log.d(etiqueta, "MainActivity: onDestroy")
    }
}
