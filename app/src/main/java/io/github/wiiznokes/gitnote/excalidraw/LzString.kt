package io.github.wiiznokes.gitnote.excalidraw

/**
 * Porta de `LZString.decompressFromBase64` (pieroxy/lz-string 1.4.x), o formato
 * do bloco ` ```compressed-json ` que o plugin Excalidraw do Obsidian grava.
 *
 * Só a descompressão: o visor é somente leitura e nunca grava o desenho.
 * Entrada inválida devolve `null` em vez de lançar.
 */
object LzString {

    private const val ALFABETO_BASE64 =
        "ABCDEFGHIJKLMNOPQRSTUVWXYZabcdefghijklmnopqrstuvwxyz0123456789+/="

    private val VALOR_BASE64 = IntArray(128) { -1 }.also { tabela ->
        ALFABETO_BASE64.forEachIndexed { i, c -> tabela[c.code] = i }
    }

    fun descomprimirDeBase64(entrada: String): String? {
        if (entrada.isEmpty()) return ""
        val limpa = entrada.filterNot { it.isWhitespace() }
        return descomprimir(limpa.length, 32) { indice ->
            // No JS, `charAt` fora da faixa vira `undefined & x == 0`.
            if (indice >= limpa.length) {
                0
            } else {
                val codigo = limpa[indice].code
                if (codigo < 128) VALOR_BASE64[codigo].coerceAtLeast(0) else 0
            }
        }
    }

    private class Leitor(
        private val valorReinicio: Int,
        private val proximo: (Int) -> Int,
    ) {
        private var valor = proximo(0)
        private var posicao = valorReinicio
        var indice = 1
            private set

        fun ler(quantosBits: Int): Int {
            var bits = 0
            var potencia = 1
            repeat(quantosBits) {
                val bit = valor and posicao
                posicao = posicao shr 1
                if (posicao == 0) {
                    posicao = valorReinicio
                    valor = proximo(indice++)
                }
                if (bit > 0) bits = bits or potencia
                potencia = potencia shl 1
            }
            return bits
        }
    }

    private fun descomprimir(tamanho: Int, valorReinicio: Int, proximo: (Int) -> Int): String? {
        val dicionario = ArrayList<String>()
        // As três primeiras entradas são códigos de controle, nunca texto.
        repeat(3) { dicionario.add("") }
        var aumentarEm = 4
        var quantosBits = 3
        val leitor = Leitor(valorReinicio, proximo)
        val resultado = StringBuilder()

        val primeiro = when (leitor.ler(2)) {
            0 -> leitor.ler(8).toChar().toString()
            1 -> leitor.ler(16).toChar().toString()
            2 -> return ""
            else -> return null
        }
        dicionario.add(primeiro)
        var anterior = primeiro
        resultado.append(primeiro)

        while (true) {
            if (leitor.indice > tamanho) return ""
            var codigo = leitor.ler(quantosBits)
            when (codigo) {
                0, 1 -> {
                    val largura = if (codigo == 0) 8 else 16
                    dicionario.add(leitor.ler(largura).toChar().toString())
                    codigo = dicionario.size - 1
                    aumentarEm--
                }
                2 -> return resultado.toString()
            }
            if (aumentarEm == 0) {
                aumentarEm = 1 shl quantosBits
                quantosBits++
            }
            val entrada = when {
                codigo < dicionario.size && codigo >= 3 -> dicionario[codigo]
                codigo == dicionario.size -> anterior + anterior[0]
                else -> return null
            }
            resultado.append(entrada)
            dicionario.add(anterior + entrada[0])
            aumentarEm--
            anterior = entrada
            if (aumentarEm == 0) {
                aumentarEm = 1 shl quantosBits
                quantosBits++
            }
        }
    }
}
