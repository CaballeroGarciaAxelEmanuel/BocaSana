package com.bocasana.app

import android.Manifest
import android.app.AlarmManager
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Build
import androidx.core.app.NotificationCompat
import androidx.core.content.ContextCompat

// Recordatorios de cita 24 horas y 1 hora antes, programados en el teléfono con AlarmManager.
// Se vuelven a programar cada vez que se cargan las citas del paciente.
object Recordatorios {

    const val CANAL = "canal_citas"
    private const val HORA_MS = 60L * 60L * 1000L

    fun crearCanal(context: Context) {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            val canal = NotificationChannel(
                CANAL, "Citas dentales", NotificationManager.IMPORTANCE_DEFAULT
            ).apply { description = "Avisos y recordatorios de tus citas en Boca Sana" }
            val manager = context.getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
            manager.createNotificationChannel(canal)
        }
    }

    private fun pendiente(context: Context, cita: Cita, horasAntes: Int): PendingIntent {
        val cuando = if (horasAntes == 24) "mañana" else "en 1 hora"
        val intent = Intent(context, RecordatorioReceiver::class.java).apply {
            putExtra("titulo", "Recordatorio de cita")
            putExtra("texto", "Tu cita de ${cita.consulta} es $cuando: ${cita.fecha} a las ${cita.hora}.")
            putExtra("id", (cita.id + horasAntes).hashCode())
        }
        return PendingIntent.getBroadcast(
            context, (cita.id + horasAntes).hashCode(), intent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )
    }

    // Programa (o quita) los avisos de cada cita según las preferencias de Perfil
    fun programar(context: Context, citas: List<Cita>) {
        val prefs = context.getSharedPreferences("bocasana", Context.MODE_PRIVATE)
        val activos = mapOf(
            24 to prefs.getBoolean("recordatorio_24h", true),
            1 to prefs.getBoolean("recordatorio_1h", true)
        )
        val alarmas = context.getSystemService(Context.ALARM_SERVICE) as AlarmManager
        val ahora = System.currentTimeMillis()

        for (cita in citas) {
            val inicio = CitasStorage.inicioMillis(cita)
            for ((horas, activo) in activos) {
                val pi = pendiente(context, cita, horas)
                val momento = if (inicio != null) inicio - horas * HORA_MS else 0L
                val programar = activo && cita.recordatorio &&
                        cita.estado != CitasStorage.ESTADO_CANCELADA && momento > ahora
                if (programar) {
                    // Inexacta pero sin permisos especiales: puede llegar unos minutos tarde
                    alarmas.setAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, momento, pi)
                } else {
                    alarmas.cancel(pi)
                }
            }
        }
    }
}

// Recibe la alarma y muestra la notificación
class RecordatorioReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU &&
            ContextCompat.checkSelfPermission(context, Manifest.permission.POST_NOTIFICATIONS)
            != PackageManager.PERMISSION_GRANTED
        ) return

        Recordatorios.crearCanal(context)
        val abrir = PendingIntent.getActivity(
            context, 0,
            Intent(context, LoginActivity::class.java).apply {
                flags = Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TASK
            },
            PendingIntent.FLAG_IMMUTABLE
        )
        val notificacion = NotificationCompat.Builder(context, Recordatorios.CANAL)
            .setSmallIcon(android.R.drawable.ic_dialog_info)
            .setContentTitle(intent.getStringExtra("titulo") ?: "Boca Sana")
            .setContentText(intent.getStringExtra("texto") ?: "")
            .setStyle(NotificationCompat.BigTextStyle().bigText(intent.getStringExtra("texto") ?: ""))
            .setPriority(NotificationCompat.PRIORITY_DEFAULT)
            .setContentIntent(abrir)
            .setAutoCancel(true)
            .build()
        val manager = context.getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
        manager.notify(intent.getIntExtra("id", 2), notificacion)
    }
}
