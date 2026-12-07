package io.github.wiiznokes.gitnote.agenda

import android.Manifest
import android.content.ContentUris
import android.content.ContentValues
import android.content.Context
import android.content.pm.PackageManager
import android.database.Cursor
import android.provider.CalendarContract
import androidx.core.content.ContextCompat
import java.time.LocalDate
import java.time.ZoneId
import java.time.ZoneOffset

data class CalendarioAgenda(
    val id: Long,
    val nome: String,
    val conta: String,
    val cor: Int,
    val gravavel: Boolean,
)

class AgendaRepository(private val context: Context) {
    private val resolver get() = context.contentResolver
    private val fuso = ZoneId.of("America/Sao_Paulo")

    fun calendarios(): List<CalendarioAgenda> {
        exigirPermissao(Manifest.permission.READ_CALENDAR)
        val projecao = arrayOf(
            CalendarContract.Calendars._ID,
            CalendarContract.Calendars.CALENDAR_DISPLAY_NAME,
            CalendarContract.Calendars.ACCOUNT_NAME,
            CalendarContract.Calendars.CALENDAR_COLOR,
            CalendarContract.Calendars.CALENDAR_ACCESS_LEVEL,
            CalendarContract.Calendars.VISIBLE,
        )
        return resolver.query(
            CalendarContract.Calendars.CONTENT_URI,
            projecao,
            "${CalendarContract.Calendars.VISIBLE}=1",
            null,
            "${CalendarContract.Calendars.IS_PRIMARY} DESC, ${CalendarContract.Calendars.CALENDAR_DISPLAY_NAME} COLLATE NOCASE ASC",
        )?.use { cursor ->
            buildList {
                while (cursor.moveToNext()) {
                    val nome = cursor.text(CalendarContract.Calendars.CALENDAR_DISPLAY_NAME)
                    if (calendarioOculto(nome)) continue
                    add(
                        CalendarioAgenda(
                            cursor.long(CalendarContract.Calendars._ID),
                            nome,
                            cursor.text(CalendarContract.Calendars.ACCOUNT_NAME),
                            cursor.int(CalendarContract.Calendars.CALENDAR_COLOR),
                            cursor.int(CalendarContract.Calendars.CALENDAR_ACCESS_LEVEL) >=
                                CalendarContract.Calendars.CAL_ACCESS_CONTRIBUTOR,
                        ),
                    )
                }
            }
        }.orEmpty()
    }

    fun eventos(de: LocalDate, ate: LocalDate): List<AgendaEvento> {
        exigirPermissao(Manifest.permission.READ_CALENDAR)
        val calendars = calendarios().associateBy { it.id }
        if (calendars.isEmpty()) return emptyList()
        val inicio = minOf(
            de.atStartOfDay(fuso).toInstant().toEpochMilli(),
            de.atStartOfDay(ZoneOffset.UTC).toInstant().toEpochMilli(),
        )
        val fim = maxOf(
            ate.plusDays(1).atStartOfDay(fuso).toInstant().toEpochMilli(),
            ate.plusDays(1).atStartOfDay(ZoneOffset.UTC).toInstant().toEpochMilli(),
        )
        val inicioUri = ContentUris.appendId(CalendarContract.Instances.CONTENT_URI.buildUpon(), inicio)
        val intervaloUri = ContentUris.appendId(inicioUri, fim).build()
        val projecao = arrayOf(
            CalendarContract.Instances.EVENT_ID,
            CalendarContract.Instances.CALENDAR_ID,
            CalendarContract.Instances.TITLE,
            CalendarContract.Instances.BEGIN,
            CalendarContract.Instances.END,
            CalendarContract.Instances.ALL_DAY,
            CalendarContract.Instances.EVENT_LOCATION,
            CalendarContract.Instances.DESCRIPTION,
        )
        val bruto = resolver.query(
            intervaloUri,
            projecao,
            null,
            null,
            "${CalendarContract.Instances.BEGIN} ASC",
        )?.use { cursor ->
            buildList {
                while (cursor.moveToNext()) {
                    val calendarioId = cursor.long(CalendarContract.Instances.CALENDAR_ID)
                    val calendario = calendars[calendarioId] ?: continue
                    val eventId = cursor.long(CalendarContract.Instances.EVENT_ID)
                    val descricao = cursor.text(CalendarContract.Instances.DESCRIPTION)
                    val classLink = Regex("https://classroom\\.google\\.com/[^\\s<>]+", RegexOption.IGNORE_CASE)
                        .find(descricao)?.value?.trimEnd('.', ')', ']', ',')
                    add(
                        AgendaEvento(
                            id = eventId,
                            calendarioId = calendarioId,
                            titulo = cursor.text(CalendarContract.Instances.TITLE).ifBlank { "(sem título)" },
                            inicio = cursor.long(CalendarContract.Instances.BEGIN),
                            fim = cursor.long(CalendarContract.Instances.END),
                            diaInteiro = cursor.int(CalendarContract.Instances.ALL_DAY) == 1,
                            calendario = calendario.nome,
                            conta = calendario.conta,
                            cor = calendario.cor,
                            local = cursor.text(CalendarContract.Instances.EVENT_LOCATION),
                            descricao = descricao,
                            classroomLink = classLink,
                            lembrete = descricao.contains("[lifeso:lembrete]", ignoreCase = true),
                        ),
                    )
                }
            }
        }.orEmpty()
        return bruto.withAvisos()
    }

    fun criar(
        calendarioId: Long,
        titulo: String,
        inicio: Long,
        fim: Long,
        diaInteiro: Boolean,
        descricao: String,
        regra: String? = null,
        avisosMinutos: List<Int> = emptyList(),
    ): Long {
        exigirPermissao(Manifest.permission.WRITE_CALENDAR)
        val valores = ContentValues().apply {
            put(CalendarContract.Events.CALENDAR_ID, calendarioId)
            put(CalendarContract.Events.TITLE, titulo.trim())
            put(CalendarContract.Events.DTSTART, inicio)
            put(CalendarContract.Events.DTEND, fim)
            put(CalendarContract.Events.EVENT_TIMEZONE, if (diaInteiro) "UTC" else fuso.id)
            put(CalendarContract.Events.ALL_DAY, if (diaInteiro) 1 else 0)
            put(CalendarContract.Events.DESCRIPTION, descricao)
            put(CalendarContract.Events.HAS_ALARM, if (avisosMinutos.isNotEmpty()) 1 else 0)
            if (!regra.isNullOrBlank()) put(CalendarContract.Events.RRULE, regra.removePrefix("RRULE:"))
        }
        val uri = resolver.insert(CalendarContract.Events.CONTENT_URI, valores)
            ?: error("Não foi possível gravar o evento no calendário.")
        val eventId = ContentUris.parseId(uri)
        avisosMinutos.distinct().forEach { minuto ->
            resolver.insert(
                CalendarContract.Reminders.CONTENT_URI,
                ContentValues().apply {
                    put(CalendarContract.Reminders.EVENT_ID, eventId)
                    put(CalendarContract.Reminders.MINUTES, minuto.coerceAtLeast(0))
                    put(CalendarContract.Reminders.METHOD, CalendarContract.Reminders.METHOD_ALERT)
                },
            )
        }
        return eventId
    }

    fun calendarioGravavelPadrao(): CalendarioAgenda? =
        calendarios().firstOrNull { it.gravavel }

    private fun exigirPermissao(permissao: String) {
        check(ContextCompat.checkSelfPermission(context, permissao) == PackageManager.PERMISSION_GRANTED) {
            "Permissão de calendário não concedida."
        }
    }

    private fun List<AgendaEvento>.withAvisos(): List<AgendaEvento> {
        if (isEmpty()) return this
        val ids = map { it.id }.distinct()
        val selecao = "${CalendarContract.Reminders.EVENT_ID} IN (${ids.joinToString(",")})"
        val avisos = mutableMapOf<Long, MutableList<Int>>()
        resolver.query(
            CalendarContract.Reminders.CONTENT_URI,
            arrayOf(CalendarContract.Reminders.EVENT_ID, CalendarContract.Reminders.MINUTES),
            selecao,
            null,
            null,
        )?.use { cursor ->
            while (cursor.moveToNext()) {
                avisos.getOrPut(cursor.long(CalendarContract.Reminders.EVENT_ID)) { mutableListOf() }
                    .add(cursor.int(CalendarContract.Reminders.MINUTES))
            }
        }
        return map { it.copy(avisosMinutos = avisos[it.id].orEmpty().distinct().sorted()) }
    }

    private fun Cursor.index(nome: String): Int = getColumnIndex(nome)
    private fun Cursor.long(nome: String): Long = index(nome).takeIf { it >= 0 }?.let(::getLong) ?: 0L
    private fun Cursor.int(nome: String): Int = index(nome).takeIf { it >= 0 }?.let(::getInt) ?: 0
    private fun Cursor.text(nome: String): String = index(nome).takeIf { it >= 0 && !isNull(it) }?.let(::getString) ?: ""
}
