package io.github.wiiznokes.gitnote.avisospx

import java.time.LocalDateTime
import java.time.LocalTime

/**
 * Leitura da lista de avisos (push) que o Google Play Services guarda.
 *
 * Por que ela: em 19/12/2026 o push do SPX chegou ao aparelho as 09:06:04, mas o
 * Android o segurou na economia profunda (prioridade normal) e so o entregou ao
 * SPX as 10:06:48, quando a tela foi desbloqueada -- um minuto depois do prazo da
 * rota. A lista registra a chegada na hora, com o SPX vivo ou morto.
 *
 * Daqui so saem id e horario: o conteudo do push so o proprio SPX le.
 */
const val PACOTE_SPX = "com.shopee.spx.driver.brazil"

/** A lista real tem ~486 linhas; menos que isto e resposta de erro. */
private const val MINIMO_DE_LINHAS = 20

data class PushSpx(val id: String, val chegada: LocalDateTime)

sealed interface LeituraDePush {
    data class Pronta(val pushes: List<PushSpx>, val linhas: Int) : LeituraDePush
    data object SemPermissao : LeituraDePush
    data class Falha(val motivo: String) : LeituraDePush
}

private val RECEBIDO = Regex(
    """^\s*(\d\d)-(\d\d) (\d\d):(\d\d):(\d\d)(?:\.\d+)?\s.*\bReceived ${Regex.escape(PACOTE_SPX)} (\S+)""",
)

fun lerListaDePush(linhas: List<String>, agora: LocalDateTime): LeituraDePush {
    if (linhas.any { it.contains("Permission Denial") }) return LeituraDePush.SemPermissao
    if (linhas.size < MINIMO_DE_LINHAS) {
        return LeituraDePush.Falha(linhas.firstOrNull { it.isNotBlank() }?.take(160) ?: "lista vazia")
    }
    val pushes = linhas.mapNotNull { linha ->
        val (mes, dia, hora, minuto, segundo, id) = RECEBIDO.find(linha)?.destructured ?: return@mapNotNull null
        val chegada = runCatching {
            LocalDateTime.of(agora.year, mes.toInt(), dia.toInt(), hora.toInt(), minuto.toInt(), segundo.toInt())
        }.getOrNull() ?: return@mapNotNull null
        // A linha nao traz o ano: lida em janeiro, uma de dezembro cairia no futuro.
        PushSpx(id, if (chegada.isAfter(agora.plusDays(1))) chegada.minusYears(1) else chegada)
    }.distinctBy { it.id }
    return LeituraDePush.Pronta(pushes, linhas.size)
}

/** [inicio] igual a [fim] vale o dia inteiro; a janela pode atravessar a meia-noite. */
fun dentroDoHorario(agora: LocalTime, inicio: LocalTime, fim: LocalTime): Boolean = when {
    inicio == fim -> true
    inicio < fim -> agora >= inicio && agora < fim
    else -> agora >= inicio || agora < fim
}
