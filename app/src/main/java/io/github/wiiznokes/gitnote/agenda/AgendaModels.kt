package io.github.wiiznokes.gitnote.agenda

import java.text.Normalizer
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId
import java.time.ZoneOffset

private val fusoAgenda = ZoneId.of("America/Sao_Paulo")

data class AgendaEvento(
    val id: Long,
    val calendarioId: Long,
    val titulo: String,
    val inicio: Long,
    val fim: Long,
    val diaInteiro: Boolean,
    val calendario: String,
    val conta: String,
    val cor: Int,
    val local: String = "",
    val descricao: String = "",
    val avisosMinutos: List<Int> = emptyList(),
    val classroomLink: String? = null,
    val lembrete: Boolean = false,
) {
    val classroom: Boolean get() = descricao.contains("[lifeso:classroom]", ignoreCase = true)
    val data: LocalDate get() = Instant.ofEpochMilli(inicio)
        .atZone(if (diaInteiro) ZoneOffset.UTC else fusoAgenda)
        .toLocalDate()
}

data class AvisoAgendaAndroid(
    val eventId: Long,
    val titulo: String,
    val inicio: Long,
    val diaInteiro: Boolean,
    val instanteAviso: Long,
    val minutos: Int,
    val calendarioId: Long,
)

fun calendarioOculto(nome: String): Boolean {
    val normalizado = Normalizer.normalize(nome, Normalizer.Form.NFD)
        .replace(Regex("\\p{Mn}+"), "")
        .trim()
        .lowercase()
    return normalizado == "familia"
}

fun rruleLembrete(repeticao: String, dias: Set<String> = emptySet()): String? = when (repeticao) {
    "uma_vez" -> null
    "todo_dia" -> "FREQ=DAILY"
    "mensal" -> "FREQ=MONTHLY"
    "dias_semana" -> {
        val ordem = listOf("MO", "TU", "WE", "TH", "FR", "SA", "SU")
        require(dias.isNotEmpty() && dias.all { it in ordem }) { "Escolha dias da semana válidos." }
        "FREQ=WEEKLY;BYDAY=${ordem.filter { it in dias }.joinToString(",")}"
    }
    else -> throw IllegalArgumentException("Escolha uma repetição válida.")
}

/** Expande uma regra RRULE simples sem recorrer ao provider, para lógica/testes puros. */
fun expandirRecorrencia(
    inicioMillis: Long,
    regra: String?,
    deMillis: Long,
    ateMillis: Long,
): List<Long> {
    val inicio = Instant.ofEpochMilli(inicioMillis).atZone(fusoAgenda)
    val de = Instant.ofEpochMilli(deMillis).atZone(fusoAgenda)
    val ate = Instant.ofEpochMilli(ateMillis).atZone(fusoAgenda)
    if (regra.isNullOrBlank()) return listOf(inicioMillis).filter { it in deMillis..ateMillis }
    val campos = regra.removePrefix("RRULE:").split(';').mapNotNull {
        val partes = it.split('=', limit = 2)
        if (partes.size == 2) partes[0].uppercase() to partes[1] else null
    }.toMap()
    val frequencia = campos["FREQ"]?.uppercase() ?: return emptyList()
    val byDay = campos["BYDAY"]?.split(',')?.toSet().orEmpty()
    val limite = campos["COUNT"]?.toIntOrNull()?.coerceAtLeast(1)
    val saida = mutableListOf<Long>()
    var atual = inicio
    var diasPercorridos = 0
    var ocorrencias = 0
    while (!atual.isAfter(ate) && diasPercorridos < 5000) {
        val coincide = when (frequencia) {
            "DAILY" -> true
            "WEEKLY" -> byDay.isEmpty() || byDay.contains(siglaDia(atual.dayOfWeek.value))
            "MONTHLY" -> atual.dayOfMonth == inicio.dayOfMonth
            else -> false
        }
        if (coincide) {
            if (limite == null || ocorrencias < limite) {
                if (!atual.isBefore(de)) saida += atual.toInstant().toEpochMilli()
            }
            ocorrencias += 1
            if (limite != null && ocorrencias >= limite) break
        }
        diasPercorridos += 1
        atual = when (frequencia) {
            "DAILY", "WEEKLY" -> atual.plusDays(1)
            "MONTHLY" -> atual.plusDays(1)
            else -> break
        }
        if (atual.toInstant().toEpochMilli() - inicioMillis > 366L * 24 * 60 * 60 * 1000) break
    }
    return saida.distinct().sorted()
}

private fun siglaDia(dia: Int): String = when (dia) {
    1 -> "MO"
    2 -> "TU"
    3 -> "WE"
    4 -> "TH"
    5 -> "FR"
    6 -> "SA"
    else -> "SU"
}

fun avisosDaJanela(
    eventos: List<AgendaEvento>,
    agora: Long,
    antecedenciaPadrao: Int = 10,
    janelaMillis: Long = 48L * 60 * 60 * 1000,
): List<AvisoAgendaAndroid> = eventos.flatMap { evento ->
    val minutos = evento.avisosMinutos.ifEmpty { listOf(antecedenciaPadrao) }
    minutos.distinct().mapNotNull { minuto ->
        val inicioAvisavel = if (evento.diaInteiro) {
            evento.data.atStartOfDay(fusoAgenda).toInstant().toEpochMilli()
        } else evento.inicio
        val instante = inicioAvisavel - minuto.coerceAtLeast(0) * 60_000L
        if (instante in agora..(agora + janelaMillis)) {
            AvisoAgendaAndroid(
                evento.id,
                evento.titulo,
                evento.inicio,
                evento.diaInteiro,
                instante,
                minuto,
                evento.calendarioId,
            )
        } else null
    }
}.sortedBy { it.instanteAviso }

fun chaveAvisoAndroid(aviso: AvisoAgendaAndroid): String =
    "${aviso.eventId}:${aviso.instanteAviso}"
