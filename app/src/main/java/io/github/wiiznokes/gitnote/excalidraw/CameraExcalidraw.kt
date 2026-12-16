package io.github.wiiznokes.gitnote.excalidraw

import kotlin.math.max
import kotlin.math.min

/** Maior aproximação permitida: 6 px de tela por unidade do desenho. */
const val ESCALA_MAXIMA = 6f

/** Afastar até metade do "enquadrar tudo" deixa ver as bordas sem perder o desenho. */
const val FRACAO_MINIMA_DO_ENQUADRAMENTO = 0.5f

/** Fator aplicado pelo duplo toque. */
const val ZOOM_DO_DUPLO_TOQUE = 2.5f

/**
 * Câmera do visor: `tela = desenho * escala + deslocamento`.
 *
 * Pura e imutável -- a tela guarda uma e troca a cada gesto.
 */
data class CameraExcalidraw(val escala: Float, val deslocamentoX: Float, val deslocamentoY: Float) {

    fun paraTela(p: Ponto): Ponto = Ponto(p.x * escala + deslocamentoX, p.y * escala + deslocamentoY)

    fun paraDesenho(x: Float, y: Float): Ponto =
        Ponto((x - deslocamentoX) / escala, (y - deslocamentoY) / escala)

    /** Parte do desenho que aparece numa tela de [largura] × [altura] px. */
    fun areaVisivel(largura: Float, altura: Float): Retangulo {
        val a = paraDesenho(0f, 0f)
        val b = paraDesenho(largura, altura)
        return Retangulo(a.x, a.y, b.x, b.y)
    }

    companion object {
        val NEUTRA = CameraExcalidraw(1f, 0f, 0f)
    }
}

/** Câmera que mostra [limites] inteiro, centralizado, com [margem] px em volta. */
fun enquadrar(limites: Retangulo, largura: Float, altura: Float, margem: Float): CameraExcalidraw {
    if (largura <= 0f || altura <= 0f) return CameraExcalidraw.NEUTRA
    val uteisX = max(largura - 2f * margem, 1f)
    val uteisY = max(altura - 2f * margem, 1f)
    val escala = min(
        uteisX / max(limites.largura, 1f),
        uteisY / max(limites.altura, 1f),
    ).coerceAtMost(ESCALA_MAXIMA)
    val centroX = (limites.esquerda + limites.direita) / 2f
    val centroY = (limites.topo + limites.base) / 2f
    return CameraExcalidraw(
        escala = escala,
        deslocamentoX = largura / 2f - centroX * escala,
        deslocamentoY = altura / 2f - centroY * escala,
    )
}

/** Faixa de escala permitida para um desenho cujo enquadramento é [escalaDeEnquadrar]. */
fun faixaDeEscala(escalaDeEnquadrar: Float): ClosedFloatingPointRange<Float> {
    val minima = min(escalaDeEnquadrar * FRACAO_MINIMA_DO_ENQUADRAMENTO, ESCALA_MAXIMA)
    return minima..ESCALA_MAXIMA
}

/**
 * Um passo de pinça + arrasto. O ponto do desenho sob o centroide continua sob
 * ele depois do zoom -- o arrasto é somado por cima.
 */
fun aplicarPinca(
    atual: CameraExcalidraw,
    centroideX: Float,
    centroideY: Float,
    arrastoX: Float,
    arrastoY: Float,
    fator: Float,
    faixa: ClosedFloatingPointRange<Float>,
): CameraExcalidraw {
    val novaEscala = (atual.escala * fator).coerceIn(faixa)
    val sob = atual.paraDesenho(centroideX, centroideY)
    return CameraExcalidraw(
        escala = novaEscala,
        deslocamentoX = centroideX - sob.x * novaEscala + arrastoX,
        deslocamentoY = centroideY - sob.y * novaEscala + arrastoY,
    )
}

/**
 * Duplo toque: aproxima [ZOOM_DO_DUPLO_TOQUE] vezes no ponto tocado; se já está
 * no máximo, volta para [enquadramento].
 */
fun duploToque(
    atual: CameraExcalidraw,
    toqueX: Float,
    toqueY: Float,
    faixa: ClosedFloatingPointRange<Float>,
    enquadramento: CameraExcalidraw,
): CameraExcalidraw {
    if (atual.escala >= faixa.endInclusive * 0.999f) return enquadramento
    return aplicarPinca(atual, toqueX, toqueY, 0f, 0f, ZOOM_DO_DUPLO_TOQUE, faixa)
}

/**
 * Largura (px) em que vale decodificar uma imagem que ocupa [larguraNaTela] px.
 * Degraus em potência de dois para não redecodificar a cada passo da pinça.
 */
fun degrauDeResolucao(larguraNaTela: Float, minimo: Int = 128, maximo: Int = 2048): Int {
    var degrau = minimo
    while (degrau < larguraNaTela && degrau < maximo) degrau *= 2
    return degrau.coerceAtMost(maximo)
}
