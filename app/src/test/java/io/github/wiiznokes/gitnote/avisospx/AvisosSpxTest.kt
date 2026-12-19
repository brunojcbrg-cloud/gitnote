package io.github.wiiznokes.gitnote.avisospx

import android.app.AlarmManager
import android.app.Notification
import android.app.NotificationManager
import android.content.Context
import androidx.test.core.app.ApplicationProvider
import java.time.LocalDateTime
import java.time.LocalTime
import kotlin.test.AfterTest
import kotlin.test.BeforeTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertIs
import kotlin.test.assertNotNull
import kotlin.test.assertTrue
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config

private val AGORA: LocalDateTime = LocalDateTime.of(2026, 12, 19, 9, 14)
private const val LINHA_REAL =
    "12-19 09:06:04.760 net=1: Received com.shopee.spx.driver.brazil 0:1797681965022018%63551af4f9fd7ecd"
private val RUIDO = List(30) { "12-19 09:01:$it net=1: Received com.whatsapp 0:$it" }

class ListaDePushTest {
    @Test
    fun acha_o_push_preso_da_linha_real_do_moto() {
        val r = assertIs<LeituraDePush.Pronta>(lerListaDePush(RUIDO + LINHA_REAL, AGORA))
        assertEquals(
            listOf(PushSpx("0:1797681965022018%63551af4f9fd7ecd", LocalDateTime.of(2026, 12, 19, 9, 6, 4))),
            r.pushes,
        )
    }

    @Test
    fun ignora_entrega_atraso_e_o_app_da_shopee_de_compras() {
        val outras = listOf(
            "12-19 10:06:48.452 net=1: Acked com.shopee.spx.driver.brazil:0 0:1%a",
            "12-19 10:06:48.586 net=1: Successful broadcast to com.shopee.spx.driver.brazil (id=0:1%a)",
            "12-19 13:06:48.579 [MSG_DELAYED] id=0:1%a pkg=com.shopee.spx.driver.brazil pri=NORMAL",
            "12-19 09:06:04.760 net=1: Received com.shopee.br 0:2%b",
        )
        assertEquals(emptyList(), assertIs<LeituraDePush.Pronta>(lerListaDePush(RUIDO + outras, AGORA)).pushes)
    }

    @Test
    fun sem_permissao_e_lista_curta_nao_passam_por_lista_vazia() {
        assertEquals(
            LeituraDePush.SemPermissao,
            lerListaDePush(listOf("Permission Denial: can't dump ActivityManager"), AGORA),
        )
        assertIs<LeituraDePush.Falha>(lerListaDePush(emptyList(), AGORA))
        assertIs<LeituraDePush.Falha>(lerListaDePush(listOf("No services match"), AGORA))
    }

    @Test
    fun linha_de_dezembro_lida_em_janeiro_e_do_ano_anterior() {
        val r = assertIs<LeituraDePush.Pronta>(
            lerListaDePush(RUIDO + LINHA_REAL.replace("12-19", "12-31"), LocalDateTime.of(2027, 1, 1, 0, 5)),
        )
        assertEquals(2026, r.pushes.single().chegada.year)
    }

    @Test
    fun horario_atravessa_a_meia_noite_e_igual_vale_o_dia_todo() {
        val dez = LocalTime.of(22, 0)
        val oito = LocalTime.of(8, 0)
        assertTrue(dentroDoHorario(LocalTime.of(2, 40), dez, oito))
        assertTrue(!dentroDoHorario(LocalTime.of(9, 6), dez, oito))
        assertTrue(dentroDoHorario(LocalTime.of(9, 6), oito, dez))
        assertTrue(dentroDoHorario(LocalTime.of(9, 6), oito, oito))
    }
}

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], application = android.app.Application::class)
class AvisosSpxTest {
    private val c: Context = ApplicationProvider.getApplicationContext()
    private val nm get() = shadowOf(c.getSystemService(NotificationManager::class.java))
    private val alarme get() = nm.allNotifications.firstOrNull { it.flags and Notification.FLAG_INSISTENT != 0 }
    private fun lista(vararg ids: String) =
        LeituraDePush.Pronta(ids.map { PushSpx(it, AGORA.minusMinutes(8)) }, 486)

    @BeforeTest
    fun ligar() = c.getSharedPreferences("avisos_spx", Context.MODE_PRIVATE).edit()
        .clear().putBoolean("ativado", true).apply()

    @AfterTest
    fun limpar() = c.getSystemService(NotificationManager::class.java).cancelAll()

    @Test
    fun primeira_leitura_so_marca_e_push_novo_toca_uma_vez() {
        AvisosSpx.processar(c, lista("a"), AGORA)
        assertEquals(null, alarme)
        AvisosSpx.processar(c, lista("a", "b"), AGORA)
        val n = assertNotNull(alarme)
        assertEquals(Notification.CATEGORY_ALARM, n.category)
        assertNotNull(n.fullScreenIntent)
        AvisosSpx.silenciar(c)
        AvisosSpx.processar(c, lista("a", "b"), AGORA)
        assertEquals(null, alarme)
        assertEquals(2, AvisosSpx.estado(c).historico.size)
    }

    @Test
    fun fora_do_horario_fica_so_o_registro_silencioso() {
        AvisosSpx.definirHorario(c, LocalTime.of(22, 0), LocalTime.of(8, 0))
        AvisosSpx.processar(c, lista(), AGORA)
        AvisosSpx.processar(c, lista("b"), AGORA)
        assertEquals(null, alarme)
        assertEquals(1, nm.size())
    }

    @Test
    fun avisa_quando_para_de_enxergar_e_so_uma_vez() {
        repeat(2) { AvisosSpx.processar(c, LeituraDePush.SemPermissao, AGORA) }
        assertEquals(0, nm.size())
        repeat(3) { AvisosSpx.processar(c, LeituraDePush.SemPermissao, AGORA) }
        assertEquals(1, nm.size())
        AvisosSpx.processar(c, lista(), AGORA)
        assertEquals(0, nm.size())
    }

    @Test
    fun abrir_o_app_nao_adia_o_proximo_despertar() {
        val am = shadowOf(c.getSystemService(AlarmManager::class.java))
        AvisosSpx.garantirProgramado(c)
        val primeiro = AvisosSpx.estado(c).proxima
        AvisosSpx.garantirProgramado(c)
        assertEquals(primeiro, AvisosSpx.estado(c).proxima)
        assertEquals(1, am.scheduledAlarms.size)
    }
}
