package io.github.wiiznokes.gitnote.agenda

import java.time.LocalDateTime
import java.time.ZoneId
import java.time.ZoneOffset
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class AgendaLogicTest {
    private val zone = ZoneId.of("America/Sao_Paulo")

    private fun instant(text: String): Long = LocalDateTime.parse(text).atZone(zone).toInstant().toEpochMilli()

    @Test
    fun `oculta apenas calendario Familia sem diferenciar acento ou caixa`() {
        assertTrue(calendarioOculto("Família"))
        assertTrue(calendarioOculto("FAMILIA"))
        assertFalse(calendarioOculto("Família 2"))
        assertFalse(calendarioOculto("Trabalho"))
    }

    @Test
    fun `mapeia repeticoes para RRULE simples`() {
        assertEquals(null, rruleLembrete("uma_vez"))
        assertEquals("FREQ=DAILY", rruleLembrete("todo_dia"))
        assertEquals("FREQ=MONTHLY", rruleLembrete("mensal"))
        assertEquals("FREQ=WEEKLY;BYDAY=MO,WE,FR", rruleLembrete("dias_semana", setOf("FR", "MO", "WE")))
        assertTrue(runCatching { rruleLembrete("dias_semana") }.isFailure)
    }

    @Test
    fun `expande uma vez diaria semanal e mensal na janela`() {
        val inicio = instant("2026-12-07T09:00:00") // segunda-feira
        val de = inicio
        val ate = instant("2026-12-17T23:59:00")
        assertEquals(listOf(inicio), expandirRecorrencia(inicio, null, de, ate))
        assertEquals(11, expandirRecorrencia(inicio, "FREQ=DAILY", de, ate).size)
        assertEquals(
            listOf(inicio, instant("2026-12-09T09:00:00"), instant("2026-12-14T09:00:00"), instant("2026-12-16T09:00:00")),
            expandirRecorrencia(inicio, "FREQ=WEEKLY;BYDAY=MO,WE", de, ate),
        )
        assertEquals(listOf(inicio), expandirRecorrencia(inicio, "FREQ=MONTHLY", de, ate))
    }

    @Test
    fun `expande contagem finita e exclui ocorrencias fora do intervalo`() {
        val inicio = instant("2026-12-07T09:00:00")
        assertEquals(
            listOf(instant("2026-12-08T09:00:00"), instant("2026-12-09T09:00:00")),
            expandirRecorrencia(inicio, "FREQ=DAILY;COUNT=3", instant("2026-12-08T00:00:00"), instant("2026-12-10T00:00:00")),
        )
    }

    @Test
    fun `calcula aviso padrao personalizado limite da janela e chave deduplicada`() {
        val evento = AgendaEvento(
            id = 42,
            calendarioId = 7,
            titulo = "Entrega",
            inicio = instant("2026-12-08T10:00:00"),
            fim = instant("2026-12-08T10:30:00"),
            diaInteiro = false,
            calendario = "Pessoal",
            conta = "bruno@example.test",
            cor = 0,
        )
        val agora = instant("2026-12-08T09:00:00")
        val avisoPadrao = avisosDaJanela(listOf(evento), agora).single()
        assertEquals(10, avisoPadrao.minutos)
        assertEquals(instant("2026-12-08T09:50:00"), avisoPadrao.instanteAviso)
        assertEquals("42:${avisoPadrao.instanteAviso}", chaveAvisoAndroid(avisoPadrao))
        assertEquals(avisoPadrao, avisosDaJanela(listOf(evento), agora).single())
        assertTrue(avisosDaJanela(listOf(evento.copy(avisosMinutos = listOf(120))), agora).isEmpty())
        val personalizado = avisosDaJanela(listOf(evento.copy(avisosMinutos = listOf(5))), agora).single()
        assertEquals(5, personalizado.minutos)
    }

    @Test
    fun `interpreta evento de dia inteiro em UTC e avisa antes da meia noite local`() {
        val inicioUtc = java.time.LocalDate.parse("2026-12-08").atStartOfDay(ZoneOffset.UTC).toInstant().toEpochMilli()
        val evento = AgendaEvento(
            id = 9,
            calendarioId = 1,
            titulo = "Dia inteiro",
            inicio = inicioUtc,
            fim = inicioUtc + 24 * 60 * 60 * 1000L,
            diaInteiro = true,
            calendario = "Pessoal",
            conta = "bruno@example.test",
            cor = 0,
        )
        assertEquals(java.time.LocalDate.parse("2026-12-08"), evento.data)
        val aviso = avisosDaJanela(listOf(evento), instant("2026-12-07T23:00:00")).single()
        assertEquals(instant("2026-12-07T23:50:00"), aviso.instanteAviso)
    }
}
