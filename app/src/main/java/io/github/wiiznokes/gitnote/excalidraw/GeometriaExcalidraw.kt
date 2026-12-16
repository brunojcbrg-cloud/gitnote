package io.github.wiiznokes.gitnote.excalidraw

import kotlin.math.cos
import kotlin.math.hypot
import kotlin.math.max
import kotlin.math.min
import kotlin.math.sin

/** Retângulo em coordenadas do desenho (ou da tela), bordas inclusivas. */
data class Retangulo(val esquerda: Float, val topo: Float, val direita: Float, val base: Float) {
    val largura: Float get() = direita - esquerda
    val altura: Float get() = base - topo

    fun intersecta(outro: Retangulo): Boolean =
        esquerda <= outro.direita && outro.esquerda <= direita &&
            topo <= outro.base && outro.topo <= base

    fun contem(x: Float, y: Float): Boolean = x in esquerda..direita && y in topo..base

    fun expandido(margem: Float): Retangulo =
        Retangulo(esquerda - margem, topo - margem, direita + margem, base + margem)
}

private fun ehLinear(e: ElementoExcalidraw) = e.tipo == "arrow" || e.tipo == "line" || e.tipo == "freedraw"

/** Caixa do elemento sem rotação, em coordenadas do desenho. */
fun caixaLocal(e: ElementoExcalidraw): Retangulo {
    if (ehLinear(e) && e.pontos.isNotEmpty()) {
        val xs = e.pontos.map { it.x }
        val ys = e.pontos.map { it.y }
        return Retangulo(e.x + xs.min(), e.y + ys.min(), e.x + xs.max(), e.y + ys.max())
    }
    // Largura/altura negativas aparecem em desenhos antigos: normaliza.
    return Retangulo(
        min(e.x, e.x + e.largura), min(e.y, e.y + e.altura),
        max(e.x, e.x + e.largura), max(e.y, e.y + e.altura),
    )
}

/** Centro em torno do qual o Excalidraw gira o elemento. */
fun centroDeRotacao(e: ElementoExcalidraw): Ponto {
    val caixa = caixaLocal(e)
    return Ponto((caixa.esquerda + caixa.direita) / 2f, (caixa.topo + caixa.base) / 2f)
}

/** Caixa que contém o elemento já girado, com folga para traço e pontas de seta. */
fun limitesDoElemento(e: ElementoExcalidraw): Retangulo {
    val caixa = caixaLocal(e)
    val folga = e.larguraTraco + if (e.tipo == "arrow") 30f else 0f
    if (e.angulo == 0f) return caixa.expandido(folga)
    val centro = centroDeRotacao(e)
    val c = cos(e.angulo)
    val s = sin(e.angulo)
    val cantos = listOf(
        Ponto(caixa.esquerda, caixa.topo), Ponto(caixa.direita, caixa.topo),
        Ponto(caixa.direita, caixa.base), Ponto(caixa.esquerda, caixa.base),
    ).map { p ->
        val dx = p.x - centro.x
        val dy = p.y - centro.y
        Ponto(centro.x + dx * c - dy * s, centro.y + dx * s + dy * c)
    }
    return Retangulo(
        cantos.minOf { it.x }, cantos.minOf { it.y },
        cantos.maxOf { it.x }, cantos.maxOf { it.y },
    ).expandido(folga)
}

/** Caixa de todos os elementos; nula numa cena vazia. */
fun limitesDaCena(elementos: List<ElementoExcalidraw>): Retangulo? {
    if (elementos.isEmpty()) return null
    var esq = Float.POSITIVE_INFINITY
    var topo = Float.POSITIVE_INFINITY
    var dir = Float.NEGATIVE_INFINITY
    var base = Float.NEGATIVE_INFINITY
    for (e in elementos) {
        val r = limitesDoElemento(e)
        esq = min(esq, r.esquerda)
        topo = min(topo, r.topo)
        dir = max(dir, r.direita)
        base = max(base, r.base)
    }
    return Retangulo(esq, topo, dir, base)
}

/** Ponto do desenho → referencial do elemento sem rotação (para acerto de toque). */
fun desfazerRotacao(e: ElementoExcalidraw, x: Float, y: Float): Ponto {
    if (e.angulo == 0f) return Ponto(x, y)
    val centro = centroDeRotacao(e)
    val c = cos(-e.angulo)
    val s = sin(-e.angulo)
    val dx = x - centro.x
    val dy = y - centro.y
    return Ponto(centro.x + dx * c - dy * s, centro.y + dx * s + dy * c)
}

/** Trecho cúbico de Bézier: controles e ponto final (o inicial é o fim do anterior). */
data class TrechoCubico(val controle1: Ponto, val controle2: Ponto, val fim: Ponto)

/**
 * Curva suave pelos pontos (Catmull-Rom uniforme convertida em Béziers), que é
 * o que a seta/linha "arredondada" do Excalidraw parece na tela.
 */
fun curvaSuave(pontos: List<Ponto>): List<TrechoCubico> {
    if (pontos.size < 2) return emptyList()
    val trechos = ArrayList<TrechoCubico>(pontos.size - 1)
    for (i in 0 until pontos.size - 1) {
        val p0 = pontos[max(i - 1, 0)]
        val p1 = pontos[i]
        val p2 = pontos[i + 1]
        val p3 = pontos[min(i + 2, pontos.size - 1)]
        trechos += TrechoCubico(
            controle1 = Ponto(p1.x + (p2.x - p0.x) / 6f, p1.y + (p2.y - p0.y) / 6f),
            controle2 = Ponto(p2.x - (p3.x - p1.x) / 6f, p2.y - (p3.y - p1.y) / 6f),
            fim = p2,
        )
    }
    return trechos
}

/** Desenho de uma ponta de seta, já em coordenadas do elemento. */
sealed interface FormaDePonta {
    /** Duas hastes saindo da ponta (`arrow`) ou uma barra (`bar`). */
    data class Hastes(val segmentos: List<Pair<Ponto, Ponto>>) : FormaDePonta

    data class Poligono(val vertices: List<Ponto>, val cheio: Boolean) : FormaDePonta

    data class Circulo(val centro: Ponto, val raio: Float, val cheio: Boolean) : FormaDePonta
}

private fun girar(p: Ponto, centro: Ponto, angulo: Float): Ponto {
    val c = cos(angulo)
    val s = sin(angulo)
    val dx = p.x - centro.x
    val dy = p.y - centro.y
    return Ponto(centro.x + dx * c - dy * s, centro.y + dx * s + dy * c)
}

/**
 * Geometria da ponta, nos tamanhos do Excalidraw (`getArrowheadSize` e
 * `getArrowheadAngle`): a ponta nunca passa de metade do último trecho.
 *
 * [ponta] é a extremidade da seta e [anterior] o ponto de onde ela vem.
 */
fun formaDaPonta(tipo: String, ponta: Ponto, anterior: Ponto, larguraTraco: Float): FormaDePonta? {
    val comprimento = hypot(ponta.x - anterior.x, ponta.y - anterior.y)
    if (comprimento < 0.01f) return null
    val tamanhoBase = when (tipo) {
        "arrow" -> 25f
        "diamond", "diamond_outline" -> 12f
        "crowfoot_one", "crowfoot_many", "crowfoot_one_or_many" -> 20f
        else -> 15f
    }
    val fracao = if (tipo.startsWith("diamond")) 0.25f else 0.5f
    val tamanho = min(tamanhoBase, comprimento * fracao)
    val nx = (ponta.x - anterior.x) / comprimento
    val ny = (ponta.y - anterior.y) / comprimento
    val traseira = Ponto(ponta.x - nx * tamanho, ponta.y - ny * tamanho)
    val angulo = Math.toRadians(
        when (tipo) {
            "bar" -> 90.0
            "arrow" -> 20.0
            else -> 25.0
        },
    ).toFloat()

    return when (tipo) {
        "arrow" -> FormaDePonta.Hastes(
            listOf(
                ponta to girar(traseira, ponta, angulo),
                ponta to girar(traseira, ponta, -angulo),
            ),
        )
        "bar" -> FormaDePonta.Hastes(
            listOf(girar(traseira, ponta, angulo) to girar(traseira, ponta, -angulo)),
        )
        "triangle", "triangle_outline" -> FormaDePonta.Poligono(
            listOf(ponta, girar(traseira, ponta, angulo), girar(traseira, ponta, -angulo)),
            cheio = tipo == "triangle",
        )
        "diamond", "diamond_outline" -> {
            val fundo = Ponto(ponta.x - nx * tamanho * 2f, ponta.y - ny * tamanho * 2f)
            FormaDePonta.Poligono(
                listOf(ponta, girar(traseira, ponta, angulo), fundo, girar(traseira, ponta, -angulo)),
                cheio = tipo == "diamond",
            )
        }
        "dot", "circle", "circle_outline" -> {
            val raio = max((tamanho + larguraTraco - 2f) / 2f, 1f)
            FormaDePonta.Circulo(
                Ponto(ponta.x - nx * raio, ponta.y - ny * raio),
                raio,
                cheio = tipo != "circle_outline",
            )
        }
        // Pés de galinha e tipos novos: hastes abertas, que ao menos indicam o sentido.
        else -> FormaDePonta.Hastes(
            listOf(
                ponta to girar(traseira, ponta, angulo),
                ponta to girar(traseira, ponta, -angulo),
            ),
        )
    }
}

/** Raio do canto de um retângulo, como `getCornerRadius` do Excalidraw. */
fun raioDoCanto(arredondamento: Int?, menorLado: Float): Float = when (arredondamento) {
    null -> 0f
    3 -> if (menorLado <= 128f) menorLado * 0.25f else 32f
    else -> menorLado * 0.25f
}

/** Intervalos de traço tracejado/pontilhado, como no Excalidraw. */
fun intervalosDoTraco(estilo: String, larguraTraco: Float): FloatArray? = when (estilo) {
    "dashed" -> floatArrayOf(8f, 8f + larguraTraco)
    "dotted" -> floatArrayOf(1.5f, 6f + larguraTraco)
    else -> null
}

/**
 * Cor do Excalidraw (`#rgb`, `#rrggbb`, `#rrggbbaa`, `transparent`) em ARGB.
 * Nulo para transparente ou cor que não se entende.
 */
fun corArgb(cor: String): Int? {
    val c = cor.trim().lowercase()
    if (c.isEmpty() || c == "transparent" || c == "none") return null
    if (!c.startsWith("#")) {
        return when (c) {
            "black" -> 0xFF000000.toInt()
            "white" -> 0xFFFFFFFF.toInt()
            else -> null
        }
    }
    val hex = c.substring(1)
    return when (hex.length) {
        3 -> hex.map { "$it$it" }.joinToString("").toLongOrNull(16)?.let { (0xFF000000 or it).toInt() }
        6 -> hex.toLongOrNull(16)?.let { (0xFF000000 or it).toInt() }
        8 -> hex.toLongOrNull(16)?.let {
            val rgb = it shr 8
            val alfa = it and 0xFF
            ((alfa shl 24) or rgb).toInt()
        }
        else -> null
    }
}

/** Direção da ponta final de uma linha: último ponto e o que vem antes dele. */
fun extremidades(pontos: List<Ponto>, final: Boolean): Pair<Ponto, Ponto>? {
    if (pontos.size < 2) return null
    return if (final) {
        pontos[pontos.size - 1] to pontos[pontos.size - 2]
    } else {
        pontos[0] to pontos[1]
    }
}

/** Elemento mais de cima que contém o ponto (já considerando a rotação). */
fun elementoNoPonto(
    elementos: List<ElementoExcalidraw>,
    x: Float,
    y: Float,
    aceita: (ElementoExcalidraw) -> Boolean,
): ElementoExcalidraw? = elementos.asReversed().firstOrNull { e ->
    if (!aceita(e)) return@firstOrNull false
    val p = desfazerRotacao(e, x, y)
    caixaLocal(e).contem(p.x, p.y)
}
