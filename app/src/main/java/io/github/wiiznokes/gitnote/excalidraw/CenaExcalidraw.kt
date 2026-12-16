package io.github.wiiznokes.gitnote.excalidraw

import java.util.Base64
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.booleanOrNull
import kotlinx.serialization.json.floatOrNull
import kotlinx.serialization.json.intOrNull
import kotlinx.serialization.json.jsonArray

/**
 * Desenho do Excalidraw lido de uma nota do Obsidian (`*.excalidraw.md` ou nota
 * com `excalidraw-plugin:` no frontmatter), só para visualizar.
 *
 * Esta metade é pura -- não toca em Android -- para ser testada na JVM.
 */

data class Ponto(val x: Float, val y: Float)

/** Recorte de imagem (`crop`), em px da imagem natural. */
data class Recorte(
    val x: Float,
    val y: Float,
    val largura: Float,
    val altura: Float,
    val larguraNatural: Float,
    val alturaNatural: Float,
)

data class ElementoExcalidraw(
    val id: String,
    val tipo: String,
    val x: Float,
    val y: Float,
    val largura: Float,
    val altura: Float,
    /** Em radianos, em torno do centro do elemento. */
    val angulo: Float = 0f,
    val corTraco: String = "#1e1e1e",
    val corFundo: String = "transparent",
    val preenchimento: String = "solid",
    val larguraTraco: Float = 2f,
    val estiloTraco: String = "solid",
    /** 0 a 100, como no Excalidraw. */
    val opacidade: Float = 100f,
    /** `roundness.type`: 1 legado, 2 proporcional, 3 adaptativo; nulo = cantos vivos. */
    val arredondamento: Int? = null,
    /** Relativos a [x], [y]. Só em `arrow`, `line` e `freedraw`. */
    val pontos: List<Ponto> = emptyList(),
    val pontaInicial: String? = null,
    val pontaFinal: String? = null,
    val cotovelo: Boolean = false,
    val texto: String = "",
    val tamanhoFonte: Float = 20f,
    val familiaFonte: Int = 1,
    val alinhamento: String = "left",
    val alinhamentoVertical: String = "top",
    val alturaLinha: Float = 1.25f,
    val idArquivo: String? = null,
    val escalaImagem: Ponto = Ponto(1f, 1f),
    val recorte: Recorte? = null,
    val link: String? = null,
    val nome: String? = null,
)

/** De onde vem o arquivo de uma imagem do desenho. */
sealed interface FonteDeImagem {
    /** Alvo citado em `## Embedded Files`, a resolver no repositório. */
    data class NoVault(val alvo: String) : FonteDeImagem

    /** `dataURL` guardado no próprio JSON (`files`). */
    class Embutida(val mime: String, val bytes: ByteArray) : FonteDeImagem
}

data class CenaExcalidraw(
    /** Elementos vivos, na ordem de desenho (de baixo para cima). */
    val elementos: List<ElementoExcalidraw>,
    val corDeFundo: String,
    /** `fileId` → origem da imagem. */
    val imagens: Map<String, FonteDeImagem>,
)

/** Tipos que o visor sabe desenhar; o resto é ignorado sem erro. */
val TIPOS_CONHECIDOS = setOf(
    "rectangle", "ellipse", "diamond", "line", "arrow", "freedraw", "text", "image",
    "frame", "magicframe", "embeddable", "iframe",
)

private val JSON = Json { ignoreUnknownKeys = true; isLenient = true }

/** Frontmatter YAML no topo, sem os delimitadores; nulo quando não há. */
internal fun frontmatter(conteudo: String): String? {
    val texto = conteudo.removePrefix("﻿")
    if (!texto.startsWith("---")) return null
    val primeiraQuebra = texto.indexOf('\n')
    if (primeiraQuebra < 0 || texto.substring(0, primeiraQuebra).trimEnd() != "---") return null
    val fim = Regex("(?m)^---[ \\t]*\\r?$").find(texto, primeiraQuebra + 1) ?: return null
    return texto.substring(primeiraQuebra + 1, fim.range.first)
}

private val CHAVE_DO_PLUGIN = Regex("(?m)^excalidraw-plugin\\s*:")

/** A nota é um desenho do plugin Excalidraw? Barato: só olha nome e frontmatter. */
fun ehDesenhoExcalidraw(caminho: String, conteudo: String): Boolean {
    if (caminho.endsWith(".excalidraw.md", ignoreCase = true)) return true
    val fm = frontmatter(conteudo) ?: return false
    return CHAVE_DO_PLUGIN.containsMatchIn(fm)
}

private val BLOCO_DO_DESENHO = Regex("```(compressed-json|json)[ \\t]*\\r?\\n([\\s\\S]*?)```")

/**
 * JSON bruto da cena, já descomprimido. Procura depois de `## Drawing` (onde o
 * plugin grava); sem esse título, aceita o primeiro bloco do arquivo.
 */
fun extrairJsonDaCena(conteudo: String): String? {
    val inicio = Regex("(?m)^##\\s+Drawing\\s*$").find(conteudo)?.range?.last ?: 0
    val bloco = BLOCO_DO_DESENHO.find(conteudo, inicio)
        ?: BLOCO_DO_DESENHO.find(conteudo)
        ?: return null
    val corpo = bloco.groupValues[2]
    return if (bloco.groupValues[1] == "compressed-json") {
        LzString.descomprimirDeBase64(corpo)?.takeIf { it.isNotBlank() }
    } else {
        corpo.trim().takeIf { it.isNotEmpty() }
    }
}

private val LINHA_DE_ARQUIVO = Regex("^([A-Za-z0-9_-]+):\\s*(.+?)\\s*$")
private val WIKILINK = Regex("^!?\\[\\[([^\\]|#]+)(?:#[^\\]|]*)?(?:\\|[^\\]]*)?]]")
private val LINK_MARKDOWN = Regex("^!?\\[[^\\]]*]\\(<?([^)>]+)>?\\)")

/**
 * `## Embedded Files`: `fileId: [[nome.png|100%]]`. Endereço remoto e fórmula
 * LaTeX ficam de fora -- o app não busca imagem fora do repositório (decisão I.7).
 */
fun extrairArquivosEmbutidos(conteudo: String): Map<String, String> {
    val titulo = Regex("(?m)^##\\s+Embedded Files\\s*$").find(conteudo) ?: return emptyMap()
    val resultado = LinkedHashMap<String, String>()
    for (linha in conteudo.substring(titulo.range.last + 1).lineSequence()) {
        val limpa = linha.trim()
        if (limpa.startsWith("#") || limpa.startsWith("%%") || limpa.startsWith("```")) break
        val casou = LINHA_DE_ARQUIVO.find(limpa) ?: continue
        val valor = casou.groupValues[2]
        val alvo = WIKILINK.find(valor)?.groupValues?.get(1)
            ?: LINK_MARKDOWN.find(valor)?.groupValues?.get(1)
            ?: continue
        val limpo = alvo.trim()
        if (limpo.isEmpty() || limpo.contains("://")) continue
        resultado[casou.groupValues[1]] = limpo
    }
    return resultado
}

private fun JsonObject.texto(chave: String): String? =
    (this[chave] as? JsonPrimitive)?.takeIf { it.isString }?.content

private fun JsonObject.numero(chave: String): Float? =
    (this[chave] as? JsonPrimitive)?.floatOrNull?.takeIf { it.isFinite() }

private fun JsonObject.inteiro(chave: String): Int? = (this[chave] as? JsonPrimitive)?.intOrNull

private fun JsonObject.logico(chave: String): Boolean? = (this[chave] as? JsonPrimitive)?.booleanOrNull

private fun JsonElement?.comoObjeto(): JsonObject? = this as? JsonObject

private fun pontosDe(valor: JsonElement?): List<Ponto> {
    val lista = valor as? JsonArray ?: return emptyList()
    return lista.mapNotNull { item ->
        val par = item as? JsonArray ?: return@mapNotNull null
        val x = (par.getOrNull(0) as? JsonPrimitive)?.floatOrNull ?: return@mapNotNull null
        val y = (par.getOrNull(1) as? JsonPrimitive)?.floatOrNull ?: return@mapNotNull null
        Ponto(x, y)
    }
}

internal fun elementoDe(objeto: JsonObject): ElementoExcalidraw? {
    if (objeto.logico("isDeleted") == true) return null
    val tipo = objeto.texto("type") ?: return null
    if (tipo !in TIPOS_CONHECIDOS) return null
    val escala = (objeto["scale"] as? JsonArray)?.let {
        Ponto(
            (it.getOrNull(0) as? JsonPrimitive)?.floatOrNull ?: 1f,
            (it.getOrNull(1) as? JsonPrimitive)?.floatOrNull ?: 1f,
        )
    } ?: Ponto(1f, 1f)
    val recorte = objeto["crop"].comoObjeto()?.let { c ->
        val largura = c.numero("width") ?: return@let null
        val altura = c.numero("height") ?: return@let null
        Recorte(
            x = c.numero("x") ?: 0f,
            y = c.numero("y") ?: 0f,
            largura = largura,
            altura = altura,
            larguraNatural = c.numero("naturalWidth") ?: largura,
            alturaNatural = c.numero("naturalHeight") ?: altura,
        )
    }
    return ElementoExcalidraw(
        id = objeto.texto("id") ?: "",
        tipo = tipo,
        x = objeto.numero("x") ?: 0f,
        y = objeto.numero("y") ?: 0f,
        largura = objeto.numero("width") ?: 0f,
        altura = objeto.numero("height") ?: 0f,
        angulo = objeto.numero("angle") ?: 0f,
        corTraco = objeto.texto("strokeColor") ?: "#1e1e1e",
        corFundo = objeto.texto("backgroundColor") ?: "transparent",
        preenchimento = objeto.texto("fillStyle") ?: "solid",
        larguraTraco = objeto.numero("strokeWidth") ?: 2f,
        estiloTraco = objeto.texto("strokeStyle") ?: "solid",
        opacidade = objeto.numero("opacity") ?: 100f,
        arredondamento = objeto["roundness"].comoObjeto()?.inteiro("type"),
        pontos = pontosDe(objeto["points"]),
        pontaInicial = objeto.texto("startArrowhead"),
        pontaFinal = objeto.texto("endArrowhead"),
        cotovelo = objeto.logico("elbowed") == true,
        texto = objeto.texto("text") ?: "",
        tamanhoFonte = objeto.numero("fontSize") ?: 20f,
        familiaFonte = objeto.inteiro("fontFamily") ?: 1,
        alinhamento = objeto.texto("textAlign") ?: "left",
        alinhamentoVertical = objeto.texto("verticalAlign") ?: "top",
        alturaLinha = objeto.numero("lineHeight") ?: 1.25f,
        idArquivo = objeto.texto("fileId"),
        escalaImagem = escala,
        recorte = recorte,
        link = objeto.texto("link"),
        nome = objeto.texto("name"),
    )
}

private val DATA_URL = Regex("^data:([^;,]+);base64,(.*)$", RegexOption.DOT_MATCHES_ALL)

private fun imagensDoJson(files: JsonElement?): Map<String, FonteDeImagem> {
    val objeto = files.comoObjeto() ?: return emptyMap()
    val resultado = LinkedHashMap<String, FonteDeImagem>()
    for ((id, valor) in objeto) {
        val dataUrl = valor.comoObjeto()?.texto("dataURL") ?: continue
        val casou = DATA_URL.find(dataUrl) ?: continue
        val bytes = runCatching { Base64.getMimeDecoder().decode(casou.groupValues[2]) }.getOrNull()
            ?: continue
        resultado[id] = FonteDeImagem.Embutida(casou.groupValues[1], bytes)
    }
    return resultado
}

/** Lê a cena da nota inteira. Nulo quando não há desenho legível. */
fun lerCena(conteudo: String): CenaExcalidraw? {
    val bruto = extrairJsonDaCena(conteudo) ?: return null
    val raiz = runCatching { JSON.parseToJsonElement(bruto) }.getOrNull().comoObjeto() ?: return null
    val elementos = runCatching { raiz["elements"]?.jsonArray }.getOrNull()
        ?.mapNotNull { (it as? JsonObject)?.let(::elementoDe) }
        ?: emptyList()
    val estado = raiz["appState"].comoObjeto()
    val fundo = estado?.texto("viewBackgroundColor") ?: "#ffffff"

    val imagens = LinkedHashMap<String, FonteDeImagem>()
    imagens.putAll(imagensDoJson(raiz["files"]))
    // A seção da nota manda: é ela que o plugin atualiza quando o anexo muda.
    for ((id, alvo) in extrairArquivosEmbutidos(conteudo)) {
        imagens[id] = FonteDeImagem.NoVault(alvo)
    }
    return CenaExcalidraw(elementos = elementos, corDeFundo = fundo, imagens = imagens)
}
