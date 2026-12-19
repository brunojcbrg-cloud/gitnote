package io.github.wiiznokes.gitnote.avisospx

import android.app.AlarmManager
import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.SharedPreferences
import android.media.AudioAttributes
import android.media.AudioManager
import android.os.Build
import android.provider.Settings
import android.util.Log
import androidx.core.app.NotificationCompat
import androidx.core.content.edit
import java.time.LocalDateTime
import java.time.LocalTime
import java.time.format.DateTimeFormatter
import java.util.concurrent.TimeUnit
import kotlin.concurrent.thread

private const val TAG = "AvisosSpx"
private const val PREFS = "avisos_spx"
private const val ATIVADO = "ativado"
private const val TEM_BASE = "tem_base"
private const val VISTOS = "vistos"
private const val HISTORICO = "historico"
private const val ULTIMA = "ultima_verificacao"
private const val RESULTADO = "ultimo_resultado"
private const val FALHAS = "falhas_seguidas"
private const val PROXIMA = "proxima_verificacao"
private const val INICIO = "inicio_min"
private const val FIM = "fim_min"

private const val CANAL_ALARME = "spx_alarme"
private const val CANAL_REGISTRO = "spx_registro"
private const val CANAL_PROBLEMA = "spx_problema"
private const val NOTIF_ALARME = 9061
private const val NOTIF_REGISTRO = 9062
private const val NOTIF_PROBLEMA = 9063

private const val ACAO_VERIFICAR = "io.github.wiiznokes.gitnote.spx.VERIFICAR"
private const val ACAO_TESTAR = "io.github.wiiznokes.gitnote.spx.TESTAR"
private const val ACAO_SILENCIAR = "io.github.wiiznokes.gitnote.spx.SILENCIAR"
const val EXTRA_ABRIR_SPX = "abrir_spx"
const val EXTRA_TEXTO = "texto"

/** O Android limita alarmes na economia profunda a um a cada 9 minutos por app. */
private const val INTERVALO_MS = 10 * 60 * 1000L
private const val ALARME_DURA_MS = 10 * 60 * 1000L
private const val LEITURA_MAX_S = 8L
private const val FALHAS_PARA_AVISAR = 3
private const val MAX_GUARDADOS = 100

data class EstadoAvisosSpx(
    val ativado: Boolean,
    val ultima: Long,
    val proxima: Long,
    val resultado: String,
    val historico: List<String>,
    val inicio: LocalTime,
    val fim: LocalTime,
)

/**
 * Avisa quando chega qualquer push do SPX, com o SPX vivo ou morto.
 *
 * Nao ha servico rodando: um alarme do sistema acorda o app a cada 10 minutos, ele
 * le a lista e volta a dormir. E de proposito -- o BatteryCare da Motorola encerra
 * apps com servico permanente (foi o que matou o SPX), e aqui nao sobra nada para
 * ele encerrar.
 */
object AvisosSpx {
    private fun prefs(c: Context): SharedPreferences = c.getSharedPreferences(PREFS, Context.MODE_PRIVATE)

    fun estado(c: Context): EstadoAvisosSpx = prefs(c).run {
        EstadoAvisosSpx(
            ativado = getBoolean(ATIVADO, false),
            ultima = getLong(ULTIMA, 0),
            proxima = getLong(PROXIMA, 0),
            resultado = getString(RESULTADO, "").orEmpty(),
            historico = getString(HISTORICO, "").orEmpty().lines().filter { it.isNotBlank() },
            inicio = LocalTime.ofSecondOfDay(getInt(INICIO, 0) * 60L),
            fim = LocalTime.ofSecondOfDay(getInt(FIM, 0) * 60L),
        )
    }

    fun definirHorario(c: Context, inicio: LocalTime, fim: LocalTime) = prefs(c).edit {
        putInt(INICIO, inicio.toSecondOfDay() / 60)
        putInt(FIM, fim.toSecondOfDay() / 60)
    }

    /** Le a lista na hora de ligar; chamar fora da thread principal. */
    fun ativar(c: Context, ativar: Boolean) {
        // A primeira leitura depois de ligar so marca o que ja estava na lista:
        // sem isso, ligar a funcao tocaria por um push de uma hora atras.
        prefs(c).edit(commit = true) {
            putBoolean(ATIVADO, ativar)
            putBoolean(TEM_BASE, false)
            putInt(FALHAS, 0)
        }
        if (ativar) {
            programar(c)
            verificar(c)
        } else {
            c.getSystemService(AlarmManager::class.java).cancel(pendente(c, ACAO_VERIFICAR, 1))
            prefs(c).edit { putLong(PROXIMA, 0) }
            silenciar(c)
        }
    }

    /** Reagenda so se nao houver despertar valido: abrir o app nao pode adiar a proxima leitura. */
    fun garantirProgramado(c: Context) {
        val e = estado(c)
        val agora = System.currentTimeMillis()
        if (e.ativado && e.proxima !in agora..(agora + INTERVALO_MS)) programar(c)
    }

    fun programar(c: Context, em: Long = INTERVALO_MS) {
        val quando = System.currentTimeMillis() + em
        acordarEm(c, quando, pendente(c, ACAO_VERIFICAR, 1))
        prefs(c).edit { putLong(PROXIMA, quando) }
    }

    /** Da tempo de apagar a tela e ver o alarme chegar com o celular bloqueado. */
    fun testarEm(c: Context, segundos: Int) =
        acordarEm(c, System.currentTimeMillis() + segundos * 1000L, pendente(c, ACAO_TESTAR, 2))

    private fun acordarEm(c: Context, quando: Long, p: PendingIntent) {
        c.getSystemService(AlarmManager::class.java)
            .setExactAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, quando, p)
    }

    private fun pendente(c: Context, acao: String, codigo: Int): PendingIntent = PendingIntent.getBroadcast(
        c, codigo, Intent(c, AvisosSpxReceiver::class.java).setAction(acao),
        PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
    )

    @Synchronized
    fun verificar(c: Context): LeituraDePush {
        val leitura = executarLeitura()
        processar(c, leitura, LocalDateTime.now())
        return leitura
    }

    internal fun processar(c: Context, leitura: LeituraDePush, agora: LocalDateTime) {
        val p = prefs(c)
        p.edit { putLong(ULTIMA, System.currentTimeMillis()) }
        if (leitura !is LeituraDePush.Pronta) {
            val motivo = if (leitura is LeituraDePush.Falha) leitura.motivo else "faltam as permissões dadas pelo PC"
            val falhas = p.getInt(FALHAS, 0) + 1
            p.edit { putInt(FALHAS, falhas); putString(RESULTADO, "Não consegui ler: $motivo") }
            if (p.getBoolean(ATIVADO, false) && falhas == FALHAS_PARA_AVISAR) notificarProblema(c, motivo)
            return
        }
        val vistos = p.getString(VISTOS, "").orEmpty().lines().filter { it.isNotBlank() }
        val novos = leitura.pushes.filter { it.id !in vistos }
        val temBase = p.getBoolean(TEM_BASE, false)
        val linhas = novos.map { "${it.chegada.format(DIA_HORA)} · visto às ${agora.format(HORA)}" }
        p.edit(commit = true) {
            putInt(FALHAS, 0)
            putBoolean(TEM_BASE, true)
            putString(VISTOS, (vistos + novos.map { it.id }).takeLast(MAX_GUARDADOS).joinToString("\n"))
            putString(HISTORICO, (linhas.reversed() + estado(c).historico).take(MAX_GUARDADOS).joinToString("\n"))
            putString(RESULTADO, "Leitura certa")
        }
        c.getSystemService(NotificationManager::class.java).cancel(NOTIF_PROBLEMA)
        if (novos.isEmpty() || !temBase || !p.getBoolean(ATIVADO, false)) return

        val texto = "Chegou às ${novos.maxOf { it.chegada }.format(HORA)}. Abra o SPX para ver o que é."
        notificarRegistro(c, texto)
        val e = estado(c)
        if (dentroDoHorario(agora.toLocalTime(), e.inicio, e.fim)) tocar(c, texto)
    }

    /** Os textos da lista nao saem daqui: o resto do log cita outros apps e nao e guardado. */
    private fun executarLeitura(): LeituraDePush = try {
        val processo = ProcessBuilder(
            "/system/bin/dumpsys", "activity", "service", "com.google.android.gms/.gcm.GcmService",
        ).redirectErrorStream(true).start()
        // readLines so volta quando o processo fecha a saida; sem vigia, um
        // dumpsys preso seguraria o receiver ate o Android matar o app.
        val vigia = thread(isDaemon = true) {
            if (!processo.waitFor(LEITURA_MAX_S, TimeUnit.SECONDS)) processo.destroyForcibly()
        }
        val linhas = processo.inputStream.bufferedReader().use { it.readLines() }
        vigia.join(1000)
        lerListaDePush(linhas, LocalDateTime.now())
    } catch (e: Exception) {
        Log.w(TAG, "leitura falhou", e)
        LeituraDePush.Falha(e.message ?: e.javaClass.simpleName)
    }

    // ------------------------------------------------------------ avisos

    fun tocar(c: Context, texto: String) {
        criarCanais(c)
        val abrirTela = { abrirSpx: Boolean, codigo: Int ->
            PendingIntent.getActivity(
                c, codigo,
                Intent(c, AlarmeSpxActivity::class.java)
                    .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP)
                    .putExtra(EXTRA_ABRIR_SPX, abrirSpx).putExtra(EXTRA_TEXTO, texto),
                PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
            )
        }
        val n = NotificationCompat.Builder(c, CANAL_ALARME)
            .setSmallIcon(android.R.drawable.ic_lock_idle_alarm)
            .setContentTitle("Chegou algo do SPX")
            .setContentText(texto)
            .setCategory(NotificationCompat.CATEGORY_ALARM)
            .setPriority(NotificationCompat.PRIORITY_MAX)
            .setVisibility(NotificationCompat.VISIBILITY_PUBLIC)
            .setOngoing(true)
            .setTimeoutAfter(ALARME_DURA_MS)
            .setContentIntent(abrirTela(false, 3))
            .setFullScreenIntent(abrirTela(false, 3), true)
            .addAction(0, "Abrir SPX", abrirTela(true, 4))
            .addAction(0, "Silenciar", pendente(c, ACAO_SILENCIAR, 5))
            .build()
        // Quem repete o som e o proprio Android: continua tocando mesmo que o
        // processo do Life SO seja encerrado no meio do alarme.
        n.flags = n.flags or Notification.FLAG_INSISTENT
        c.getSystemService(NotificationManager::class.java).notify(NOTIF_ALARME, n)
    }

    fun silenciar(c: Context) = c.getSystemService(NotificationManager::class.java).cancel(NOTIF_ALARME)

    /** Fica na barra depois que o alarme desiste, para a chegada nao sumir sem rastro. */
    private fun notificarRegistro(c: Context, texto: String) {
        criarCanais(c)
        c.getSystemService(NotificationManager::class.java).notify(
            NOTIF_REGISTRO,
            NotificationCompat.Builder(c, CANAL_REGISTRO)
                .setSmallIcon(android.R.drawable.ic_popup_reminder)
                .setContentTitle("SPX: aviso recebido").setContentText(texto).setAutoCancel(true)
                .setContentIntent(abrirSpx(c)).build(),
        )
    }

    private fun notificarProblema(c: Context, motivo: String) {
        criarCanais(c)
        c.getSystemService(NotificationManager::class.java).notify(
            NOTIF_PROBLEMA,
            NotificationCompat.Builder(c, CANAL_PROBLEMA)
                .setSmallIcon(android.R.drawable.ic_dialog_alert)
                .setContentTitle("Não estou vigiando o SPX")
                .setContentText(motivo).setStyle(NotificationCompat.BigTextStyle().bigText(motivo)).build(),
        )
    }

    private fun abrirSpx(c: Context): PendingIntent? = c.packageManager.getLaunchIntentForPackage(PACOTE_SPX)?.let {
        PendingIntent.getActivity(c, 6, it, PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE)
    }

    private fun criarCanais(c: Context) {
        val alarme = NotificationChannel(CANAL_ALARME, "SPX: alarme", NotificationManager.IMPORTANCE_HIGH).apply {
            setSound(
                Settings.System.DEFAULT_ALARM_ALERT_URI,
                AudioAttributes.Builder().setUsage(AudioAttributes.USAGE_ALARM)
                    .setContentType(AudioAttributes.CONTENT_TYPE_SONIFICATION).build(),
            )
            enableVibration(true)
            vibrationPattern = longArrayOf(0, 800, 400, 800, 400)
            lockscreenVisibility = Notification.VISIBILITY_PUBLIC
        }
        c.getSystemService(NotificationManager::class.java).createNotificationChannels(
            listOf(
                alarme,
                NotificationChannel(CANAL_REGISTRO, "SPX: avisos recebidos", NotificationManager.IMPORTANCE_LOW),
                NotificationChannel(CANAL_PROBLEMA, "SPX: vigia com problema", NotificationManager.IMPORTANCE_HIGH),
            ),
        )
    }

    /** O que impediria o alarme de aparecer ou tocar, em frases para a tela. */
    fun impedimentos(c: Context): List<String> = buildList {
        val nm = c.getSystemService(NotificationManager::class.java)
        criarCanais(c)
        if (c.packageManager.getLaunchIntentForPackage(PACOTE_SPX) == null) add("O SPX não está instalado neste celular.")
        if (!nm.areNotificationsEnabled()) add("As notificações do Life SO estão desligadas.")
        if (nm.getNotificationChannel(CANAL_ALARME)?.importance?.let { it < NotificationManager.IMPORTANCE_HIGH } == true) {
            add("A categoria \"SPX: alarme\" foi reduzida nas notificações do Life SO.")
        }
        if (Build.VERSION.SDK_INT >= 34 && !nm.canUseFullScreenIntent()) add("Falta permitir notificações em tela cheia.")
        if (c.getSystemService(AudioManager::class.java).getStreamVolume(AudioManager.STREAM_ALARM) == 0) {
            add("O volume de alarme está no zero.")
        }
    }

    private val HORA: DateTimeFormatter = DateTimeFormatter.ofPattern("HH:mm")
    private val DIA_HORA: DateTimeFormatter = DateTimeFormatter.ofPattern("dd/MM HH:mm:ss")

    internal fun receber(c: Context, acao: String?) {
        when (acao) {
            ACAO_VERIFICAR -> if (estado(c).ativado) verificar(c)
            ACAO_TESTAR -> tocar(c, "Isto é um teste do alarme.")
            ACAO_SILENCIAR -> silenciar(c)
            else -> if (estado(c).ativado) programar(c, 60_000L)
        }
    }

    internal fun ehVerificacao(acao: String?) = acao == ACAO_VERIFICAR
}

/** Despertar periodico, botoes da notificacao e religar depois de reiniciar ou atualizar. */
class AvisosSpxReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        val c = context.applicationContext
        // Agenda o proximo ANTES de ler: se a leitura travar ou o app morrer no
        // meio, a corrente de despertares nao se quebra.
        if (AvisosSpx.ehVerificacao(intent.action) && AvisosSpx.estado(c).ativado) AvisosSpx.programar(c)
        val resultado = goAsync()
        thread {
            try {
                AvisosSpx.receber(c, intent.action)
            } catch (e: Exception) {
                Log.e(TAG, "falha ao tratar ${intent.action}", e)
            } finally {
                resultado.finish()
            }
        }
    }
}
