package io.github.wiiznokes.gitnote.agenda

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
import androidx.core.app.NotificationManagerCompat
import androidx.core.content.ContextCompat
import androidx.work.CoroutineWorker
import androidx.work.ExistingPeriodicWorkPolicy
import androidx.work.OneTimeWorkRequestBuilder
import androidx.work.PeriodicWorkRequestBuilder
import androidx.work.WorkManager
import androidx.work.WorkerParameters
import io.github.wiiznokes.gitnote.MainActivity
import io.github.wiiznokes.gitnote.MyApp
import java.time.LocalDate
import java.util.concurrent.TimeUnit

private const val CHANNEL_ID = "agenda"
private const val PREFS = "agenda_notificacoes"
private const val KEY_ATIVADO = "ativado"
private const val KEY_AVISADOS = "avisados"
private const val WORK_PERIODICO = "agenda-verificar-avisos"
private const val WORK_INICIAL = "agenda-verificar-avisos-inicial"

object AgendaNotifier {
    fun ativado(context: Context): Boolean =
        context.getSharedPreferences(PREFS, Context.MODE_PRIVATE).getBoolean(KEY_ATIVADO, true)

    fun definirAtivado(context: Context, ativado: Boolean) {
        context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
            .edit().putBoolean(KEY_ATIVADO, ativado).apply()
        programar(context, ativado)
    }

    fun programar(context: Context, ativado: Boolean = ativado(context)) {
        val work = WorkManager.getInstance(context)
        if (!ativado) {
            work.cancelUniqueWork(WORK_PERIODICO)
            work.cancelUniqueWork(WORK_INICIAL)
            return
        }
        work.enqueueUniquePeriodicWork(
            WORK_PERIODICO,
            ExistingPeriodicWorkPolicy.UPDATE,
            PeriodicWorkRequestBuilder<AgendaWorker>(15, TimeUnit.MINUTES).build(),
        )
        work.enqueueUniqueWork(
            WORK_INICIAL,
            androidx.work.ExistingWorkPolicy.REPLACE,
            OneTimeWorkRequestBuilder<AgendaWorker>().build(),
        )
    }

    internal fun avisado(context: Context, chave: String): Boolean =
        context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
            .getStringSet(KEY_AVISADOS, emptySet()).orEmpty().contains(chave)

    internal fun marcarAvisado(context: Context, chave: String) {
        val preferencias = context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
        val itens = preferencias.getStringSet(KEY_AVISADOS, emptySet()).orEmpty().toMutableSet()
        itens += chave
        if (itens.size > 2000) {
            val manter = itens.sorted().takeLast(1500).toSet()
            preferencias.edit().putStringSet(KEY_AVISADOS, manter).apply()
        } else preferencias.edit().putStringSet(KEY_AVISADOS, itens).apply()
    }

    internal fun agendar(context: Context, aviso: AvisoAgendaAndroid) {
        if (avisado(context, chaveAvisoAndroid(aviso))) return
        val gestor = context.getSystemService(AlarmManager::class.java) ?: return
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S && !gestor.canScheduleExactAlarms()) return
        val intent = Intent(context, AgendaAlarmReceiver::class.java).apply {
            data = android.net.Uri.parse("lifeso-agenda://aviso/${chaveAvisoAndroid(aviso)}")
            putExtra("event_id", aviso.eventId)
            putExtra("titulo", aviso.titulo)
            putExtra("inicio", aviso.inicio)
            putExtra("dia_inteiro", aviso.diaInteiro)
            putExtra("instante", aviso.instanteAviso)
            putExtra("calendario_id", aviso.calendarioId)
        }
        val pending = PendingIntent.getBroadcast(
            context,
            chaveAvisoAndroid(aviso).hashCode(),
            intent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
        )
        gestor.setExactAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, aviso.instanteAviso, pending)
    }

    internal fun mostrar(context: Context, aviso: AvisoAgendaAndroid) {
        if (!ativado(context) || avisado(context, chaveAvisoAndroid(aviso))) return
        if (Build.VERSION.SDK_INT >= 33 && ContextCompat.checkSelfPermission(
                context,
                Manifest.permission.POST_NOTIFICATIONS,
            ) != PackageManager.PERMISSION_GRANTED
        ) return
        criarCanal(context)
        marcarAvisado(context, chaveAvisoAndroid(aviso))
        val abrirAgenda = Intent(context, MainActivity::class.java).apply {
            flags = Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP
            data = android.net.Uri.parse("lifeso-agenda://abrir/${chaveAvisoAndroid(aviso)}")
            putExtra("abrir_agenda", true)
            putExtra("agenda_evento_id", aviso.eventId)
            putExtra("agenda_calendario_id", aviso.calendarioId)
            putExtra("agenda_evento_inicio", aviso.inicio)
        }
        val abrir = PendingIntent.getActivity(
            context,
            aviso.eventId.toInt(),
            abrirAgenda,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
        )
        val horario = if (aviso.diaInteiro) "Dia inteiro" else java.time.Instant
            .ofEpochMilli(aviso.inicio)
            .atZone(java.time.ZoneId.of("America/Sao_Paulo"))
            .toLocalTime()
            .toString()
        val notificacao = NotificationCompat.Builder(context, CHANNEL_ID)
            .setSmallIcon(android.R.drawable.ic_popup_reminder)
            .setContentTitle(aviso.titulo)
            .setContentText("$horario · Agenda")
            .setStyle(NotificationCompat.BigTextStyle().bigText("$horario · Agenda"))
            .setAutoCancel(true)
            .setContentIntent(abrir)
            .build()
        NotificationManagerCompat.from(context).notify(chaveAvisoAndroid(aviso), 0, notificacao)
    }

    private fun criarCanal(context: Context) {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.O) return
        val canal = NotificationChannel(CHANNEL_ID, "Agenda", NotificationManager.IMPORTANCE_DEFAULT)
        context.getSystemService(NotificationManager::class.java)?.createNotificationChannel(canal)
    }
}

class AgendaWorker(context: Context, params: WorkerParameters) : CoroutineWorker(context, params) {
    override suspend fun doWork(): Result {
        if (!AgendaNotifier.ativado(applicationContext)) return Result.success()
        if (ContextCompat.checkSelfPermission(applicationContext, Manifest.permission.READ_CALENDAR) != PackageManager.PERMISSION_GRANTED) {
            return Result.success()
        }
        val habilitado = MyApp.appModule.appPreferences.notificarAgenda.get()
        if (!habilitado) return Result.success()
        return try {
            val hoje = LocalDate.now(java.time.ZoneId.of("America/Sao_Paulo"))
            val eventos = AgendaRepository(applicationContext).eventos(hoje, hoje.plusDays(30))
            val agora = System.currentTimeMillis()
            avisosDaJanela(eventos, agora).forEach { AgendaNotifier.agendar(applicationContext, it) }
            Result.success()
        } catch (_: SecurityException) {
            Result.success()
        } catch (_: Exception) {
            Result.retry()
        }
    }
}

class AgendaAlarmReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        val eventId = intent.getLongExtra("event_id", -1L)
        if (eventId < 0) return
        val aviso = AvisoAgendaAndroid(
            eventId = eventId,
            titulo = intent.getStringExtra("titulo").orEmpty(),
            inicio = intent.getLongExtra("inicio", 0L),
            diaInteiro = intent.getBooleanExtra("dia_inteiro", false),
            instanteAviso = intent.getLongExtra("instante", 0L),
            minutos = 0,
            calendarioId = intent.getLongExtra("calendario_id", -1L),
        )
        AgendaNotifier.mostrar(context, aviso)
    }
}

class AgendaBootReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        if (intent.action == Intent.ACTION_BOOT_COMPLETED && AgendaNotifier.ativado(context)) {
            AgendaNotifier.programar(context)
        }
    }
}
