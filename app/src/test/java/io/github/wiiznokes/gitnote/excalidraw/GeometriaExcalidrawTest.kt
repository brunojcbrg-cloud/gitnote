package io.github.wiiznokes.gitnote.excalidraw

import kotlin.math.PI
import kotlin.math.abs
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertIs
import kotlin.test.assertNull
import kotlin.test.assertTrue

class GeometriaExcalidrawTest {

    private fun perto(esperado: Float, obtido: Float, tolerancia: Float = 0.01f) =
        assertTrue(abs(esperado - obtido) <= tolerancia, "esperado $esperado, obtido $obtido")

    private fun elemento(
        tipo: String = "rectangle",
        x: Float = 0f,
        y: Float = 0f,
        largura: Float = 100f,
        altura: Float = 50f,
        angulo: Float = 0f,
        pontos: List<Ponto> = emptyList(),
    ) = ElementoExcalidraw(
        id = "e", tipo = tipo, x = x, y = y, largura = largura, altura = altura,
        angulo = angulo, larguraTraco = 0f, pontos = pontos,
    )

    @Test
    fun `limites - retangulo girado 90 graus troca largura e altura em volta do centro`() {
        val r = limitesDoElemento(elemento(angulo = (PI / 2).toFloat()))
        perto(25f, r.esquerda)
        perto(-25f, r.topo)
        perto(75f, r.direita)
        perto(75f, r.base)
    }

    @Test
    fun `limites - seta usa os pontos relativos, com folga para a ponta`() {
        val seta = elemento(
            tipo = "arrow", x = 10f, y = 10f,
            pontos = listOf(Ponto(0f, 0f), Ponto(-20f, 40f)),
        )
        val caixa = caixaLocal(seta)
        assertEquals(Retangulo(-10f, 10f, 10f, 50f), caixa)
        assertTrue(limitesDoElemento(seta).esquerda < caixa.esquerda)
    }

    @Test
    fun `cena vazia nao tem limites`() {
        assertNull(limitesDaCena(emptyList()))
    }

    @Test
    fun `curva suave passa pelos pontos`() {
        val pontos = listOf(Ponto(0f, 0f), Ponto(10f, 10f), Ponto(20f, 0f))
        val trechos = curvaSuave(pontos)
        assertEquals(2, trechos.size)
        assertEquals(Ponto(10f, 10f), trechos[0].fim)
        assertEquals(Ponto(20f, 0f), trechos[1].fim)
    }

    @Test
    fun `ponta de seta - nunca passa da metade do ultimo trecho`() {
        val forma = assertIs<FormaDePonta.Hastes>(
            formaDaPonta("arrow", Ponto(10f, 0f), Ponto(0f, 0f), 2f),
        )
        // Trecho de 10: a ponta tem no máximo 5 de comprimento ao longo do eixo.
        forma.segmentos.forEach { (ponta, haste) ->
            assertEquals(Ponto(10f, 0f), ponta)
            assertTrue(haste.x >= 5f - 0.01f, "haste em ${haste.x}")
        }
        assertIs<FormaDePonta.Poligono>(formaDaPonta("triangle", Ponto(100f, 0f), Ponto(0f, 0f), 2f))
        assertIs<FormaDePonta.Circulo>(formaDaPonta("dot", Ponto(100f, 0f), Ponto(0f, 0f), 2f))
        assertNull(formaDaPonta("arrow", Ponto(1f, 1f), Ponto(1f, 1f), 2f))
    }

    @Test
    fun `cores do excalidraw`() {
        assertEquals(0xFF1E1E1E.toInt(), corArgb("#1e1e1e"))
        assertEquals(0xFFFFFFFF.toInt(), corArgb("#fff"))
        assertEquals(0x80FF0000.toInt(), corArgb("#ff000080"))
        assertNull(corArgb("transparent"))
        assertNull(corArgb("#zzzzzz"))
    }

    @Test
    fun `raio do canto adaptativo trava em 32`() {
        perto(25f, raioDoCanto(3, 100f))
        perto(32f, raioDoCanto(3, 500f))
        perto(125f, raioDoCanto(2, 500f))
        perto(0f, raioDoCanto(null, 500f))
    }
}

class CameraExcalidrawTest {

    @Test
    fun `enquadrar centraliza e cabe na tela`() {
        val limites = Retangulo(-1000f, -2000f, 21000f, 30000f)
        val camera = enquadrar(limites, 1080f, 2000f, 24f)
        val a = camera.paraTela(Ponto(limites.esquerda, limites.topo))
        val b = camera.paraTela(Ponto(limites.direita, limites.base))
        assertTrue(a.x >= 23.9f && a.y >= 23.9f, "canto $a")
        assertTrue(b.x <= 1056.1f && b.y <= 1976.1f, "canto $b")
        assertTrue(abs((a.x + b.x) / 2f - 540f) < 0.5f)
    }

    @Test
    fun `pinca mantem o ponto sob os dedos`() {
        val faixa = faixaDeEscala(0.05f)
        val antes = CameraExcalidraw(0.5f, 100f, 200f)
        val sob = antes.paraDesenho(300f, 400f)
        val depois = aplicarPinca(antes, 300f, 400f, 0f, 0f, 2f, faixa)
        val tela = depois.paraTela(sob)
        assertTrue(abs(tela.x - 300f) < 0.01f && abs(tela.y - 400f) < 0.01f)
        assertEquals(1f, depois.escala)
    }

    @Test
    fun `escala respeita a faixa`() {
        val faixa = faixaDeEscala(0.04f)
        val longe = aplicarPinca(CameraExcalidraw(0.04f, 0f, 0f), 0f, 0f, 0f, 0f, 0.01f, faixa)
        assertEquals(0.02f, longe.escala)
        val perto = aplicarPinca(CameraExcalidraw(5f, 0f, 0f), 0f, 0f, 0f, 0f, 10f, faixa)
        assertEquals(ESCALA_MAXIMA, perto.escala)
    }

    @Test
    fun `duplo toque no maximo volta ao enquadramento`() {
        val faixa = faixaDeEscala(0.05f)
        val enquadrada = CameraExcalidraw(0.05f, 1f, 2f)
        assertEquals(enquadrada, duploToque(CameraExcalidraw(ESCALA_MAXIMA, 0f, 0f), 0f, 0f, faixa, enquadrada))
        assertEquals(0.125f, duploToque(enquadrada, 0f, 0f, faixa, enquadrada).escala, 0.0001f)
    }

    @Test
    fun `degraus de resolucao em potencia de dois`() {
        assertEquals(128, degrauDeResolucao(10f))
        assertEquals(512, degrauDeResolucao(300f))
        assertEquals(2048, degrauDeResolucao(9000f))
    }
}

class FonteManuscritaTest {

    /** O visor carrega `assets/fonts/Excalifont-Regular.ttf`; sem ele, cai na fonte do sistema. */
    @Test
    fun `excalifont esta nos assets com a licenca OFL ao lado`() {
        val pasta = java.io.File("src/main/assets/fonts")
        val fonte = java.io.File(pasta, "Excalifont-Regular.ttf")
        assertTrue(fonte.isFile, "faltou ${fonte.absolutePath}")
        val cabecalho = fonte.readBytes().take(4)
        // TrueType: 00 01 00 00.
        assertEquals(listOf<Byte>(0, 1, 0, 0), cabecalho)
        val licenca = java.io.File(pasta, "Excalifont-OFL.txt").readText()
        assertTrue(licenca.contains("SIL OPEN FONT LICENSE Version 1.1"))
    }
}
