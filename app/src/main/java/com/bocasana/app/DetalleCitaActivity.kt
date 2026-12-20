package com.bocasana.app

import android.Manifest
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Build
import android.os.Bundle
import android.view.View
import android.webkit.WebView
import android.webkit.WebViewClient
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.contract.ActivityResultContracts
import androidx.appcompat.app.AppCompatActivity
import androidx.core.app.NotificationCompat
import androidx.core.content.ContextCompat
import androidx.core.view.ViewCompat
import androidx.core.view.WindowInsetsCompat
import com.bocasana.app.databinding.ActivityDetalleCitaBinding
import com.google.android.material.snackbar.Snackbar
import android.content.ActivityNotFoundException
import android.net.Uri

class DetalleCitaActivity : AppCompatActivity() {

    private lateinit var binding: ActivityDetalleCitaBinding
    private val canalId = "canal_citas"
    private var textoNotificacion = ""

    // Cambia las coordenadas (19.5045 y -99.1467) por las del consultorio real
    private val urlMapa = "https://www.openstreetmap.org/export/embed.html" +
            "?bbox=-99.1507%2C19.502%2C-99.1427%2C19.507&layer=mapnik&marker=19.5045%2C-99.1467"

    private val pedirPermiso = registerForActivityResult(
        ActivityResultContracts.RequestPermission()
    ) { concedido ->
        if (concedido) {
            mostrarNotificacion()
        } else {
            Snackbar.make(
                binding.root,
                "Activa las notificaciones para recibir avisos de tus citas",
                Snackbar.LENGTH_LONG
            ).setAction("Entendido") { }.show()
        }
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        binding = ActivityDetalleCitaBinding.inflate(layoutInflater)
        setContentView(binding.root)
        ViewCompat.setOnApplyWindowInsetsListener(binding.main) { v, insets ->
            val systemBars = insets.getInsets(WindowInsetsCompat.Type.systemBars())
            v.setPadding(systemBars.left, systemBars.top, systemBars.right, systemBars.bottom)
            insets
        }

        val consulta = intent.getStringExtra("EXTRA_CONSULTA") ?: "N/A"
        val fecha = intent.getStringExtra("EXTRA_FECHA") ?: "N/A"
        val hora = intent.getStringExtra("EXTRA_HORA") ?: "N/A"
        val pago = intent.getStringExtra("EXTRA_PAGO") ?: "N/A"
        val molestia = intent.getIntExtra("EXTRA_MOLESTIA", -1)
        val recordatorio = intent.getBooleanExtra("EXTRA_RECORDATORIO", false)

        binding.tvConsulta.text = "Consulta: $consulta (${CitasStorage.duracionTexto(consulta)})"
        binding.tvFecha.text = "Fecha: $fecha"
        binding.tvHora.text = "Hora: $hora – ${CitasStorage.horaFin(hora, consulta)}"
        binding.tvPago.text = "Pago: $pago · Anticipo del 50% para confirmar"
        if (molestia >= 0) {
            binding.tvMolestia.text = "Nivel de molestia: $molestia / 10"
        } else {
            binding.tvMolestia.visibility = View.GONE
        }
        binding.tvRecordatorio.text =
            if (recordatorio) "Recordatorio: activado (24 h y 1 h antes)" else "Recordatorio: desactivado"

        configurarMapa()

        binding.btnVolver.setOnClickListener {
            val inicio = Intent(this, MainActivity::class.java)
            inicio.flags = Intent.FLAG_ACTIVITY_CLEAR_TOP or Intent.FLAG_ACTIVITY_SINGLE_TOP
            startActivity(inicio)
            finish()
        }
        configurarIntentsImplicitos(consulta, fecha, hora)
        textoNotificacion = "$consulta · $fecha a las $hora"
        crearCanal()
        verificarPermisoYNotificar()
    }

    private fun configurarIntentsImplicitos(consulta: String, fecha: String, hora: String) {
        // Llamar al consultorio: abre el marcador, no necesita permiso
        // Cambia el número por el del consultorio real
        binding.btnLlamar.setOnClickListener {
            abrirApp(Intent(Intent.ACTION_DIAL, Uri.parse("tel:5555555555")))
        }

        // Compartir la cita con otra app
        binding.btnCompartir.setOnClickListener {
            val texto = "Mi cita en Boca Sana: $consulta el $fecha a las $hora"
            val compartir = Intent(Intent.ACTION_SEND).apply {
                type = "text/plain"
                putExtra(Intent.EXTRA_TEXT, texto)
            }
            abrirApp(Intent.createChooser(compartir, "Compartir cita con"))
        }

        // Abrir la ubicación en la app de mapas
        binding.btnComoLlegar.setOnClickListener {
            val mapa = Intent(
                Intent.ACTION_VIEW,
                Uri.parse("geo:19.5045,-99.1467?q=19.5045,-99.1467(Consultorio Boca Sana)")
            )
            abrirApp(mapa)
        }
    }

    private fun abrirApp(intent: Intent) {
        try {
            startActivity(intent)
        } catch (e: ActivityNotFoundException) {
            Snackbar.make(
                binding.root,
                "No hay una app disponible para esta acción",
                Snackbar.LENGTH_LONG
            ).setAction("Entendido") { }.show()
        }
    }
    private fun configurarMapa() {
        binding.wvMapa.settings.javaScriptEnabled = true
        binding.wvMapa.webViewClient = object : WebViewClient() {
            override fun onPageFinished(view: WebView?, url: String?) {
                binding.pbMapa.visibility = View.GONE
            }
        }
        // Evita que la pantalla se desplace al mover el mapa con el dedo
        binding.wvMapa.setOnTouchListener { v, _ ->
            v.parent.requestDisallowInterceptTouchEvent(true)
            false
        }
        binding.wvMapa.loadUrl(urlMapa)
    }

    private fun crearCanal() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            val canal = NotificationChannel(
                canalId,
                "Citas dentales",
                NotificationManager.IMPORTANCE_DEFAULT
            ).apply {
                description = "Avisos de citas agendadas en Boca Sana"
            }
            val manager = getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
            manager.createNotificationChannel(canal)
        }
    }

    private fun verificarPermisoYNotificar() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU &&
            ContextCompat.checkSelfPermission(this, Manifest.permission.POST_NOTIFICATIONS)
            != PackageManager.PERMISSION_GRANTED
        ) {
            pedirPermiso.launch(Manifest.permission.POST_NOTIFICATIONS)
        } else {
            mostrarNotificacion()
        }
    }

    private fun mostrarNotificacion() {
        val intent = Intent(this, CitasActivity::class.java).apply {
            flags = Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TASK
        }
        val pendingIntent = PendingIntent.getActivity(
            this, 0, intent, PendingIntent.FLAG_IMMUTABLE
        )

        val notificacion = NotificationCompat.Builder(this, canalId)
            .setSmallIcon(android.R.drawable.ic_dialog_info)
            .setContentTitle("Cita agendada")
            .setContentText(textoNotificacion)
            .setPriority(NotificationCompat.PRIORITY_DEFAULT)
            .setContentIntent(pendingIntent)
            .setAutoCancel(true)
            .build()

        val manager = getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
        manager.notify(1, notificacion)
    }
}