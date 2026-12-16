package io.github.wiiznokes.gitnote.excalidraw

import java.io.File
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertIs
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue
import org.junit.Assume.assumeTrue
import org.junit.Rule
import org.junit.rules.TemporaryFolder

/**
 * Leitura do desenho do Excalidraw. As fixtures saíram do `lz-string` do Node
 * (o mesmo que o plugin do Obsidian usa), então a porta Kotlin é comparada com
 * a referência, não com ela mesma.
 */
class CenaExcalidrawTest {

    @get:Rule
    val pasta = TemporaryFolder()

    private fun recurso(nome: String): String =
        requireNotNull(javaClass.classLoader?.getResource("excalidraw/$nome")) { nome }
            .readText(Charsets.UTF_8)

    @Test
    fun `lz-string - bate com a referencia do Node num texto longo com acento e emoji`() {
        val original = recurso("longo.txt")
        val comprimido = recurso("longo.lz64.txt")
        assertEquals(original, LzString.descomprimirDeBase64(comprimido))
    }

    @Test
    fun `lz-string - vazio e lixo nao lancam`() {
        assertEquals("", LzString.descomprimirDeBase64(""))
        // Qualquer saída serve, desde que não exploda.
        LzString.descomprimirDeBase64("@@@@ isto não é base64 ####")
    }

    @Test
    fun `deteccao - frontmatter do plugin ou nome excalidraw md`() {
        val nota = recurso("sintetico.excalidraw.md")
        assertTrue(ehDesenhoExcalidraw("qualquer/Revisao.md", nota))
        assertTrue(ehDesenhoExcalidraw("Drawing 2026.excalidraw.md", "sem frontmatter"))
        assertFalse(ehDesenhoExcalidraw("nota.md", "---\ntags: [x]\n---\nexcalidraw-plugin: parsed"))
        assertFalse(ehDesenhoExcalidraw("nota.md", "# Título\nexcalidraw-plugin: parsed"))
        assertTrue(ehDesenhoExcalidraw("nota.md", "﻿---\r\nexcalidraw-plugin: raw\r\n---\r\n"))
    }

    @Test
    fun `cena sintetica - elementos vivos, ordem e campos`() {
        val cena = assertNotNull(lerCena(recurso("sintetico.excalidraw.md")))
        // Apagado e tipo desconhecido ficam de fora; a ordem de desenho se mantém.
        assertEquals(listOf("img1", "img2", "txt1", "arr1", "ret1"), cena.elementos.map { it.id })
        assertEquals("#fdf6e3", cena.corDeFundo)

        val texto = cena.elementos.first { it.id == "txt1" }
        assertEquals("medula\nespinhal", texto.texto)
        assertEquals(5, texto.familiaFonte)
        assertEquals("center", texto.alinhamento)

        val seta = cena.elementos.first { it.id == "arr1" }
        assertEquals(2, seta.arredondamento)
        assertEquals(3, seta.pontos.size)
        assertEquals("arrow", seta.pontaFinal)
        assertNull(seta.pontaInicial)

        val recortada = cena.elementos.first { it.id == "img2" }
        assertEquals(Ponto(-1f, 1f), recortada.escalaImagem)
        assertEquals(400f, assertNotNull(recortada.recorte).larguraNatural)

        val retangulo = cena.elementos.first { it.id == "ret1" }
        assertEquals("hachure", retangulo.preenchimento)
        assertEquals("dashed", retangulo.estiloTraco)
        assertEquals(3, retangulo.arredondamento)
    }

    @Test
    fun `arquivos embutidos - wikilink com apelido e caminho, sem remoto nem LaTeX`() {
        val nota = recurso("sintetico.excalidraw.md")
        assertEquals(
            mapOf("aaaa1111" to "lâmina p002.leve.webp", "bbbb2222" to "sub/pasta/outra.png"),
            extrairArquivosEmbutidos(nota),
        )
        val cena = assertNotNull(lerCena(nota))
        assertIs<FonteDeImagem.NoVault>(cena.imagens["aaaa1111"])
        // `files` do JSON vira imagem embutida quando a nota não cita o arquivo.
        val embutida = assertIs<FonteDeImagem.Embutida>(cena.imagens["cccc3333"])
        assertEquals("image/png", embutida.mime)
        assertTrue(embutida.bytes.size > 8)
    }

    @Test
    fun `json sem compressao tambem abre`() {
        val nota = "---\nexcalidraw-plugin: parsed\n---\n## Drawing\n```json\n" +
            "{\"type\":\"excalidraw\",\"elements\":[{\"id\":\"a\",\"type\":\"ellipse\",\"x\":1,\"y\":2,\"width\":3,\"height\":4}]," +
            "\"appState\":{},\"files\":{}}\n```\n%%"
        val cena = assertNotNull(lerCena(nota))
        assertEquals("ellipse", cena.elementos.single().tipo)
        assertEquals("#ffffff", cena.corDeFundo)
    }

    @Test
    fun `nota sem desenho devolve nulo`() {
        assertNull(lerCena("---\nexcalidraw-plugin: parsed\n---\n# vazio"))
        assertNull(lerCena("## Drawing\n```compressed-json\n\n```"))
    }

    @Test
    fun `imagens - acha nas subpastas dos anexos e nao escapa da raiz`() {
        val raiz = pasta.root
        File(raiz, "06_Conhecimento/_anexos/_leves").mkdirs()
        File(raiz, "06_Conhecimento/_anexos/_leves/lâmina p002.leve.webp").writeBytes(byteArrayOf(1))
        File(raiz, "Desenhos/sub/pasta").mkdirs()
        File(raiz, "Desenhos/sub/pasta/outra.png").writeBytes(byteArrayOf(1))
        File(pasta.root.parentFile, "fora.png").writeBytes(byteArrayOf(1))

        val anexos = listarImagensDosAnexos(raiz.path)
        assertEquals(listOf("06_Conhecimento/_anexos/_leves/lâmina p002.leve.webp"), anexos)

        val cena = assertNotNull(lerCena(recurso("sintetico.excalidraw.md")))
        val resolvidas = resolverImagensDaCena(cena, raiz.path, anexos, "Desenhos")
        val leve = assertIs<ImagemResolvida.Arquivo>(resolvidas["aaaa1111"])
        assertTrue(leve.caminhoAbsoluto.replace('\\', '/').endsWith("_leves/lâmina p002.leve.webp"))
        val relativa = assertIs<ImagemResolvida.Arquivo>(resolvidas["bbbb2222"])
        assertTrue(relativa.caminhoAbsoluto.replace('\\', '/').endsWith("Desenhos/sub/pasta/outra.png"))
        assertIs<ImagemResolvida.Bytes>(resolvidas["cccc3333"])

        assertNull(resolverAlvoDaImagem(raiz.path, anexos, "", "../fora.png"))
    }

    /**
     * Desenho real do Bruno, só quando o caminho é passado por variável de
     * ambiente -- o conteúdo de estudo não vai para o repositório.
     */
    @Test
    fun `desenho real opcional`() {
        val caminho = System.getenv("EXCALIDRAW_REAL")
        assumeTrue("EXCALIDRAW_REAL não definido", !caminho.isNullOrBlank())
        val conteudo = File(caminho!!).readText(Charsets.UTF_8)
        assertTrue(ehDesenhoExcalidraw(caminho, conteudo))
        val cena = assertNotNull(lerCena(conteudo))
        val porTipo = cena.elementos.groupingBy { it.tipo }.eachCount()
        println("desenho real: $porTipo, imagens=${cena.imagens.size}")
        System.getenv("EXCALIDRAW_REAL_ESPERADO")?.let { esperado ->
            // formato: image=70,text=106,arrow=105
            esperado.split(',').forEach { par ->
                val (tipo, qtd) = par.split('=')
                assertEquals(qtd.trim().toInt(), porTipo[tipo.trim()] ?: 0, tipo)
            }
        }
        val semImagem = cena.elementos.filter { it.tipo == "image" && it.idArquivo !in cena.imagens }
        assertTrue(semImagem.isEmpty(), "imagens sem arquivo: ${semImagem.map { it.id }}")
    }
}
