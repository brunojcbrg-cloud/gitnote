package io.github.wiiznokes.gitnote.excalidraw

import io.github.wiiznokes.gitnote.ui.component.markdown.PASTA_ANEXOS
import io.github.wiiznokes.gitnote.ui.component.markdown.ehImagem
import io.github.wiiznokes.gitnote.ui.component.markdown.listarAnexos
import io.github.wiiznokes.gitnote.ui.component.markdown.resolverAnexo
import java.io.File

/** Onde o visor vai buscar os bytes de cada imagem do desenho. */
sealed interface ImagemResolvida {
    data class Arquivo(val caminhoAbsoluto: String) : ImagemResolvida

    class Bytes(val bytes: ByteArray) : ImagemResolvida
}

/**
 * Imagens da pasta de anexos **e das subpastas**: o Life SO do PC grava as
 * versões leves do Excalidraw em `_anexos/_leves/`, que o [listarAnexos] das
 * notas (só o primeiro nível) não enxerga.
 */
fun listarImagensDosAnexos(raiz: String): List<String> {
    if (raiz.isBlank()) return emptyList()
    val raizFs = File(raiz)
    val pasta = File(raizFs, PASTA_ANEXOS)
    if (!pasta.isDirectory) return listarAnexos(raiz)
    return pasta.walkTopDown()
        .onEnter { !it.name.startsWith(".") }
        .filter { it.isFile && ehImagem(it.name) }
        .map { it.toRelativeString(raizFs).replace('\\', '/') }
        .sorted()
        .toList()
}

/** `true` se [arquivo] está mesmo dentro de [raiz] (sem escapar por `..` ou atalho). */
private fun dentroDaRaiz(raiz: File, arquivo: File): Boolean {
    val raizCanonica = runCatching { raiz.canonicalFile }.getOrNull() ?: return false
    val canonico = runCatching { arquivo.canonicalFile }.getOrNull() ?: return false
    return canonico.path.startsWith(raizCanonica.path + File.separator)
}

/**
 * Resolve um alvo de `## Embedded Files` como o Obsidian: primeiro pelo nome
 * entre os anexos, depois relativo à pasta da nota, depois relativo à raiz.
 */
fun resolverAlvoDaImagem(
    raiz: String,
    anexos: List<String>,
    pastaDaNota: String,
    alvo: String,
): String? {
    if (raiz.isBlank()) return null
    resolverAnexo(anexos, alvo)?.let { return File(raiz, it).path }
    val raizFs = File(raiz)
    val limpo = alvo.replace('\\', '/').removePrefix("./").removePrefix("/")
    val candidatos = buildList {
        if (pastaDaNota.isNotEmpty()) add(File(File(raizFs, pastaDaNota), limpo))
        add(File(raizFs, limpo))
    }
    return candidatos.firstOrNull { it.isFile && ehImagem(it.name) && dentroDaRaiz(raizFs, it) }?.path
}

/** `fileId` → origem resolvida. Imagem que não se acha simplesmente não entra. */
fun resolverImagensDaCena(
    cena: CenaExcalidraw,
    raiz: String,
    anexos: List<String>,
    pastaDaNota: String,
): Map<String, ImagemResolvida> {
    val resultado = HashMap<String, ImagemResolvida>()
    for ((id, fonte) in cena.imagens) {
        when (fonte) {
            is FonteDeImagem.Embutida -> resultado[id] = ImagemResolvida.Bytes(fonte.bytes)
            is FonteDeImagem.NoVault -> resolverAlvoDaImagem(raiz, anexos, pastaDaNota, fonte.alvo)
                ?.let { resultado[id] = ImagemResolvida.Arquivo(it) }
        }
    }
    return resultado
}
