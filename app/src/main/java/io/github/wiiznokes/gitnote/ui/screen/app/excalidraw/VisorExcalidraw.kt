package io.github.wiiznokes.gitnote.ui.screen.app.excalidraw

import android.graphics.BitmapFactory
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.gestures.detectTransformGestures
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.Code
import androidx.compose.material.icons.filled.FitScreen
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.RoundRect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Fill
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.clipPath
import androidx.compose.ui.graphics.drawscope.rotateRad
import androidx.compose.ui.graphics.drawscope.scale
import androidx.compose.ui.graphics.drawscope.translate
import androidx.compose.ui.graphics.drawscope.withTransform
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.TextLayoutResult
import androidx.compose.ui.text.TextMeasurer
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.drawText
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.Typeface
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.text.style.LineHeightStyle
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import io.github.wiiznokes.gitnote.MyApp
import io.github.wiiznokes.gitnote.data.room.Note
import io.github.wiiznokes.gitnote.excalidraw.CameraExcalidraw
import io.github.wiiznokes.gitnote.excalidraw.CenaExcalidraw
import io.github.wiiznokes.gitnote.excalidraw.ElementoExcalidraw
import io.github.wiiznokes.gitnote.excalidraw.FormaDePonta
import io.github.wiiznokes.gitnote.excalidraw.ImagemResolvida
import io.github.wiiznokes.gitnote.excalidraw.Ponto
import io.github.wiiznokes.gitnote.excalidraw.Retangulo
import io.github.wiiznokes.gitnote.excalidraw.aplicarPinca
import io.github.wiiznokes.gitnote.excalidraw.caixaLocal
import io.github.wiiznokes.gitnote.excalidraw.centroDeRotacao
import io.github.wiiznokes.gitnote.excalidraw.corArgb
import io.github.wiiznokes.gitnote.excalidraw.curvaSuave
import io.github.wiiznokes.gitnote.excalidraw.degrauDeResolucao
import io.github.wiiznokes.gitnote.excalidraw.duploToque
import io.github.wiiznokes.gitnote.excalidraw.elementoNoPonto
import io.github.wiiznokes.gitnote.excalidraw.enquadrar
import io.github.wiiznokes.gitnote.excalidraw.extremidades
import io.github.wiiznokes.gitnote.excalidraw.faixaDeEscala
import io.github.wiiznokes.gitnote.excalidraw.formaDaPonta
import io.github.wiiznokes.gitnote.excalidraw.intervalosDoTraco
import io.github.wiiznokes.gitnote.excalidraw.lerCena
import io.github.wiiznokes.gitnote.excalidraw.limitesDaCena
import io.github.wiiznokes.gitnote.excalidraw.limitesDoElemento
import io.github.wiiznokes.gitnote.excalidraw.listarImagensDosAnexos
import io.github.wiiznokes.gitnote.excalidraw.raioDoCanto
import io.github.wiiznokes.gitnote.excalidraw.resolverImagensDaCena
import io.github.wiiznokes.gitnote.ui.component.markdown.VisorDeImagem
import io.github.wiiznokes.gitnote.ui.component.markdown.calcularAmostragemComTeto
import io.github.wiiznokes.gitnote.ui.component.markdown.decodificarAnexoParaVisor
import kotlin.math.abs
import kotlin.math.ceil
import kotlin.math.max
import kotlin.math.roundToInt
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.withContext

/**
 * Fonte manuscrita do Excalidraw (Excalifont, licença OFL). Opcional: sem o
 * arquivo em `assets/`, o texto sai na fonte do sistema, no mesmo lugar.
 */
private const val ARQUIVO_DA_FONTE_MANUSCRITA = "fonts/Excalifont-Regular.ttf"

/** Largura das miniaturas carregadas de uma vez ao abrir. */
private const val LARGURA_DA_MINIATURA = 128

/** Espera depois do último gesto antes de redecodificar imagens. */
private const val ESPERA_PARA_DETALHAR_MS = 120L

private const val MARGEM_DO_ENQUADRAMENTO_DP = 16

/** Desenho lido e com as imagens localizadas, pronto para pintar. */
private class DesenhoPronto(
    val cena: CenaExcalidraw,
    /** Alinhado com `cena.elementos`. */
    val limites: List<Retangulo>,
    val limitesDaCena: Retangulo,
    val imagens: Map<String, ImagemResolvida>,
    val imagensSemArquivo: Int,
    val totalDeImagens: Int,
)

private sealed interface EstadoDoVisor {
    data object Carregando : EstadoDoVisor

    data class Erro(val mensagem: String) : EstadoDoVisor

    class Pronto(val desenho: DesenhoPronto) : EstadoDoVisor
}

private suspend fun carregarDesenho(note: Note, recarregarDoBanco: Boolean): EstadoDoVisor {
    val conteudo = if (recarregarDoBanco) {
        withContext(Dispatchers.IO) {
            MyApp.appModule.repoDatabase.repoDatabaseDao.noteByRelativePath(note.relativePath)?.content
        } ?: note.content
    } else {
        note.content
    }
    val cena = withContext(Dispatchers.Default) { lerCena(conteudo) }
        ?: return EstadoDoVisor.Erro("Não consegui ler o desenho desta nota.")
    val limitesDaCena = limitesDaCena(cena.elementos)
        ?: return EstadoDoVisor.Erro("O desenho está vazio.")
    val imagens = withContext(Dispatchers.IO) {
        val raiz = MyApp.appModule.appPreferences.repoPathSafely()
        resolverImagensDaCena(cena, raiz, listarImagensDosAnexos(raiz), note.parentPath())
    }
    val idsDeImagem = cena.elementos.filter { it.tipo == "image" }.mapNotNull { it.idArquivo }.toSet()
    return EstadoDoVisor.Pronto(
        DesenhoPronto(
            cena = cena,
            limites = cena.elementos.map(::limitesDoElemento),
            limitesDaCena = limitesDaCena,
            imagens = imagens,
            imagensSemArquivo = idsDeImagem.count { it !in imagens },
            totalDeImagens = idsDeImagem.size,
        ),
    )
}

private fun decodificarImagem(fonte: ImagemResolvida, larguraMaxima: Int): ImageBitmap? = when (fonte) {
    is ImagemResolvida.Arquivo -> decodificarAnexoParaVisor(fonte.caminhoAbsoluto, larguraMaxima)
    is ImagemResolvida.Bytes -> {
        val limites = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        BitmapFactory.decodeByteArray(fonte.bytes, 0, fonte.bytes.size, limites)
        if (limites.outWidth <= 0) {
            null
        } else {
            val opcoes = BitmapFactory.Options().apply {
                inSampleSize = calcularAmostragemComTeto(limites.outWidth, larguraMaxima)
            }
            runCatching { BitmapFactory.decodeByteArray(fonte.bytes, 0, fonte.bytes.size, opcoes) }
                .getOrNull()
                ?.asImageBitmap()
        }
    }
}

/**
 * Visor somente leitura de um desenho do Excalidraw: pinça, arrasto, duplo
 * toque e toque numa imagem para abri-la em tela cheia. Nada aqui grava a nota.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun VisorExcalidraw(
    note: Note,
    syncRevision: Long,
    onBack: () -> Unit,
    onVerComoTexto: () -> Unit,
) {
    BackHandler(onBack = onBack)
    val estado by produceState<EstadoDoVisor>(EstadoDoVisor.Carregando, note.relativePath, syncRevision) {
        value = carregarDesenho(note, recarregarDoBanco = syncRevision > 0L)
    }
    var pedidosDeEnquadrar by remember { mutableIntStateOf(0) }
    val titulo = remember(note.relativePath) {
        note.fullName().removeSuffix(".md").removeSuffix(".excalidraw")
    }

    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text(titulo, maxLines = 1, overflow = TextOverflow.Ellipsis) },
                navigationIcon = {
                    IconButton(onClick = onBack) {
                        Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "Voltar")
                    }
                },
                actions = {
                    IconButton(onClick = { pedidosDeEnquadrar++ }) {
                        Icon(Icons.Filled.FitScreen, contentDescription = "Enquadrar o desenho")
                    }
                    IconButton(onClick = onVerComoTexto) {
                        Icon(Icons.Filled.Code, contentDescription = "Ver como texto")
                    }
                },
            )
        },
    ) { margens ->
        Box(
            modifier = Modifier
                .padding(margens)
                .fillMaxSize(),
        ) {
            when (val atual = estado) {
                EstadoDoVisor.Carregando -> CircularProgressIndicator(Modifier.align(Alignment.Center))
                is EstadoDoVisor.Erro -> Text(
                    atual.mensagem,
                    modifier = Modifier
                        .align(Alignment.Center)
                        .padding(24.dp),
                )
                is EstadoDoVisor.Pronto -> TelaDoDesenho(atual.desenho, pedidosDeEnquadrar)
            }
        }
    }
}

@Composable
private fun rememberFonteManuscrita(): FontFamily? {
    val contexto = LocalContext.current
    return remember {
        runCatching {
            FontFamily(Typeface(android.graphics.Typeface.createFromAsset(contexto.assets, ARQUIVO_DA_FONTE_MANUSCRITA)))
        }.getOrNull()
    }
}

/** Famílias do Excalidraw → fonte disponível no aparelho. */
private fun familiaDaFonte(codigo: Int, manuscrita: FontFamily?): FontFamily = when (codigo) {
    // 1 Virgil, 5 Excalifont, 8 Comic Shanns: letra de mão.
    1, 5 -> manuscrita ?: FontFamily.Default
    8 -> manuscrita ?: FontFamily.Monospace
    3 -> FontFamily.Monospace
    else -> FontFamily.SansSerif
}

private fun alinhamentoDoTexto(valor: String): TextAlign = when (valor) {
    "center" -> TextAlign.Center
    "right" -> TextAlign.End
    else -> TextAlign.Start
}

/** Medidas em px do desenho: densidade 1 faz `sp` = unidade do Excalidraw. */
private val DENSIDADE_DO_DESENHO = Density(1f, 1f)

private fun medirTexto(medidor: TextMeasurer, e: ElementoExcalidraw, manuscrita: FontFamily?): TextLayoutResult {
    val largura = ceil(abs(e.largura)).toInt()
    return medidor.measure(
        text = AnnotatedString(e.texto),
        style = TextStyle(
            fontSize = e.tamanhoFonte.sp,
            fontFamily = familiaDaFonte(e.familiaFonte, manuscrita),
            lineHeight = (e.tamanhoFonte * e.alturaLinha).sp,
            textAlign = alinhamentoDoTexto(e.alinhamento),
            lineHeightStyle = LineHeightStyle(LineHeightStyle.Alignment.Center, LineHeightStyle.Trim.None),
        ),
        overflow = TextOverflow.Visible,
        softWrap = false,
        constraints = if (largura >= 1) Constraints.fixedWidth(largura) else Constraints(),
        density = DENSIDADE_DO_DESENHO,
        skipCache = true,
    )
}

@Composable
private fun TelaDoDesenho(desenho: DesenhoPronto, pedidosDeEnquadrar: Int) {
    val manuscrita = rememberFonteManuscrita()
    val medidor = rememberTextMeasurer(cacheSize = 0)
    val textos = remember(desenho, manuscrita) { HashMap<String, TextLayoutResult>() }
    val miniaturas = remember(desenho) { mutableStateMapOf<String, ImageBitmap>() }
    val detalhes = remember(desenho) { mutableStateMapOf<String, Pair<Int, ImageBitmap>>() }
    var imagemAberta by remember { mutableStateOf<String?>(null) }
    val fundo = remember(desenho) { corArgb(desenho.cena.corDeFundo)?.let { Color(it) } ?: Color.White }

    // Miniaturas de todas as imagens: baratas (~50 KB cada) e evitam buracos ao arrastar.
    LaunchedEffect(desenho) {
        for ((id, fonte) in desenho.imagens) {
            val bitmap = withContext(Dispatchers.IO) { decodificarImagem(fonte, LARGURA_DA_MINIATURA) }
            if (bitmap != null) miniaturas[id] = bitmap
        }
    }

    BoxWithConstraints(
        modifier = Modifier
            .fillMaxSize()
            .background(fundo)
            .clipToBounds(),
    ) {
        val largura = constraints.maxWidth.toFloat()
        val altura = constraints.maxHeight.toFloat()
        val margem = with(LocalDensity.current) { MARGEM_DO_ENQUADRAMENTO_DP.dp.toPx() }
        val enquadramento = remember(desenho, largura, altura) {
            enquadrar(desenho.limitesDaCena, largura, altura, margem)
        }
        val faixa = remember(enquadramento) { faixaDeEscala(enquadramento.escala) }
        // Nula = ainda no enquadramento inicial; a sincronização não reenquadra.
        var camera by remember { mutableStateOf<CameraExcalidraw?>(null) }

        LaunchedEffect(pedidosDeEnquadrar) {
            if (pedidosDeEnquadrar > 0) camera = enquadramento
        }

        // Imagens visíveis em resolução de tela; as que saem da tela soltam a memória.
        LaunchedEffect(desenho, largura, altura) {
            snapshotFlow { camera ?: enquadramento }.collectLatest { cam ->
                delay(ESPERA_PARA_DETALHAR_MS)
                val visivel = cam.areaVisivel(largura, altura)
                val desejado = HashMap<String, Int>()
                desenho.cena.elementos.forEachIndexed { i, e ->
                    val id = e.idArquivo
                    if (e.tipo != "image" || id == null || id !in desenho.imagens) return@forEachIndexed
                    if (!desenho.limites[i].intersecta(visivel)) return@forEachIndexed
                    val fracao = e.recorte?.let { it.largura / it.larguraNatural }?.coerceIn(0.01f, 1f) ?: 1f
                    val degrau = degrauDeResolucao(abs(e.largura) * cam.escala / fracao)
                    if (degrau > LARGURA_DA_MINIATURA) desejado[id] = max(desejado[id] ?: 0, degrau)
                }
                detalhes.keys.filter { it !in desejado }.forEach { detalhes.remove(it) }
                for ((id, degrau) in desejado) {
                    if (detalhes[id]?.first == degrau) continue
                    val fonte = desenho.imagens[id] ?: continue
                    val bitmap = withContext(Dispatchers.IO) { decodificarImagem(fonte, degrau) } ?: continue
                    detalhes[id] = degrau to bitmap
                }
            }
        }

        val descricao = "Desenho do Excalidraw, somente leitura"
        Canvas(
            modifier = Modifier
                .fillMaxSize()
                .semantics { contentDescription = descricao }
                .pointerInput(faixa, enquadramento) {
                    detectTransformGestures { centroide, arrasto, fator, _ ->
                        camera = aplicarPinca(
                            camera ?: enquadramento,
                            centroide.x, centroide.y, arrasto.x, arrasto.y, fator, faixa,
                        )
                    }
                }
                .pointerInput(desenho, faixa, enquadramento) {
                    detectTapGestures(
                        onDoubleTap = { toque ->
                            camera = duploToque(camera ?: enquadramento, toque.x, toque.y, faixa, enquadramento)
                        },
                        onTap = { toque ->
                            val p = (camera ?: enquadramento).paraDesenho(toque.x, toque.y)
                            val alvo = elementoNoPonto(desenho.cena.elementos, p.x, p.y) {
                                it.tipo == "image" && desenho.imagens[it.idArquivo] is ImagemResolvida.Arquivo
                            }
                            imagemAberta = (desenho.imagens[alvo?.idArquivo] as? ImagemResolvida.Arquivo)?.caminhoAbsoluto
                        },
                    )
                },
        ) {
            val cam = camera ?: enquadramento
            val visivel = cam.areaVisivel(size.width, size.height)
            withTransform({
                translate(cam.deslocamentoX, cam.deslocamentoY)
                scale(cam.escala, cam.escala, pivot = Offset.Zero)
            }) {
                desenho.cena.elementos.forEachIndexed { i, e ->
                    if (!desenho.limites[i].intersecta(visivel)) return@forEachIndexed
                    val bitmap = e.idArquivo?.let { detalhes[it]?.second ?: miniaturas[it] }
                    desenharElemento(e, bitmap) {
                        textos.getOrPut(e.id) { medirTexto(medidor, e, manuscrita) }
                    }
                }
            }
        }

        if (desenho.imagensSemArquivo > 0) {
            Surface(
                modifier = Modifier
                    .align(Alignment.BottomCenter)
                    .padding(12.dp),
                shape = RoundedCornerShape(12.dp),
                color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.92f),
            ) {
                Text(
                    "${desenho.imagensSemArquivo} de ${desenho.totalDeImagens} imagens não estão no " +
                        "aparelho. Sincronize o vault depois de enviar os anexos pelo PC.",
                    style = MaterialTheme.typography.bodySmall,
                    modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp),
                )
            }
        }
    }

    imagemAberta?.let { caminho ->
        VisorDeImagem(caminho = caminho, aoFechar = { imagemAberta = null })
    }
}

private val COR_DE_IMAGEM_AUSENTE = Color(0xFFE6E6E6)
private val COR_DA_MOLDURA = Color(0xFFBBBBBB)

private fun DrawScope.desenharElemento(
    e: ElementoExcalidraw,
    bitmap: ImageBitmap?,
    medir: () -> TextLayoutResult,
) {
    val alfa = (e.opacidade / 100f).coerceIn(0f, 1f)
    if (alfa <= 0f) return
    val traco = corArgb(e.corTraco)?.let { Color(it) }
    val preenchimento = corArgb(e.corFundo)?.let { Color(it) }
    val caneta = Stroke(
        width = e.larguraTraco,
        cap = StrokeCap.Round,
        join = StrokeJoin.Round,
        pathEffect = intervalosDoTraco(e.estiloTraco, e.larguraTraco)?.let { PathEffect.dashPathEffect(it) },
    )
    val centro = centroDeRotacao(e)

    rotateRad(e.angulo, pivot = Offset(centro.x, centro.y)) {
        when (e.tipo) {
            "rectangle", "frame", "magicframe", "embeddable", "iframe" -> {
                val caixa = caixaLocal(e)
                val raio = raioDoCanto(e.arredondamento, minOf(caixa.largura, caixa.altura))
                val caminho = Path().apply {
                    addRoundRect(
                        RoundRect(
                            Rect(caixa.esquerda, caixa.topo, caixa.direita, caixa.base),
                            CornerRadius(raio),
                        ),
                    )
                }
                val ehMoldura = e.tipo == "frame" || e.tipo == "magicframe"
                if (!ehMoldura) preencherForma(caminho, caixa, preenchimento, e, alfa)
                val corDaBorda = if (ehMoldura) COR_DA_MOLDURA else traco
                if (corDaBorda != null) drawPath(caminho, corDaBorda, alpha = alfa, style = caneta)
            }
            "ellipse" -> {
                val caixa = caixaLocal(e)
                val caminho = Path().apply {
                    addOval(Rect(caixa.esquerda, caixa.topo, caixa.direita, caixa.base))
                }
                preencherForma(caminho, caixa, preenchimento, e, alfa)
                if (traco != null) drawPath(caminho, traco, alpha = alfa, style = caneta)
            }
            "diamond" -> {
                val caixa = caixaLocal(e)
                val meioX = (caixa.esquerda + caixa.direita) / 2f
                val meioY = (caixa.topo + caixa.base) / 2f
                val caminho = Path().apply {
                    moveTo(meioX, caixa.topo)
                    lineTo(caixa.direita, meioY)
                    lineTo(meioX, caixa.base)
                    lineTo(caixa.esquerda, meioY)
                    close()
                }
                preencherForma(caminho, caixa, preenchimento, e, alfa)
                if (traco != null) drawPath(caminho, traco, alpha = alfa, style = caneta)
            }
            "line", "arrow" -> desenharLinha(e, traco, preenchimento, caneta, alfa)
            "freedraw" -> {
                if (traco == null || e.pontos.isEmpty()) return@rotateRad
                val absolutos = e.pontos.map { Ponto(e.x + it.x, e.y + it.y) }
                // O traço livre do Excalidraw é um contorno com pressão; uma linha
                // grossa e redonda chega perto sem a biblioteca.
                val espessura = e.larguraTraco * 2.5f
                if (absolutos.size == 1) {
                    drawCircle(traco, espessura / 2f, Offset(absolutos[0].x, absolutos[0].y), alpha = alfa)
                } else {
                    val caminho = Path().apply {
                        moveTo(absolutos[0].x, absolutos[0].y)
                        for (t in curvaSuave(absolutos)) {
                            cubicTo(t.controle1.x, t.controle1.y, t.controle2.x, t.controle2.y, t.fim.x, t.fim.y)
                        }
                    }
                    drawPath(
                        caminho, traco, alpha = alfa,
                        style = Stroke(espessura, cap = StrokeCap.Round, join = StrokeJoin.Round),
                    )
                }
            }
            "text" -> {
                if (e.texto.isEmpty()) return@rotateRad
                drawText(medir(), color = traco ?: Color.Black, topLeft = Offset(e.x, e.y), alpha = alfa)
            }
            "image" -> desenharImagem(e, bitmap, alfa)
        }
    }
}

/** Fundo sólido ou hachurado, recortado pela forma. */
private fun DrawScope.preencherForma(
    caminho: Path,
    caixa: Retangulo,
    cor: Color?,
    e: ElementoExcalidraw,
    alfa: Float,
) {
    if (cor == null) return
    if (e.preenchimento == "solid") {
        drawPath(caminho, cor, alpha = alfa, style = Fill)
        return
    }
    val espessura = max(e.larguraTraco / 2f, 0.5f)
    val vao = max(e.larguraTraco * 4f, 6f)
    clipPath(caminho) {
        var d = -caixa.altura
        while (d < caixa.largura) {
            drawLine(
                cor,
                Offset(caixa.esquerda + d, caixa.base),
                Offset(caixa.esquerda + d + caixa.altura, caixa.topo),
                strokeWidth = espessura,
                alpha = alfa,
            )
            if (e.preenchimento == "cross-hatch") {
                drawLine(
                    cor,
                    Offset(caixa.esquerda + d, caixa.topo),
                    Offset(caixa.esquerda + d + caixa.altura, caixa.base),
                    strokeWidth = espessura,
                    alpha = alfa,
                )
            }
            d += vao
        }
    }
}

private fun DrawScope.desenharLinha(
    e: ElementoExcalidraw,
    traco: Color?,
    preenchimento: Color?,
    caneta: Stroke,
    alfa: Float,
) {
    if (e.pontos.size < 2) return
    val absolutos = e.pontos.map { Ponto(e.x + it.x, e.y + it.y) }
    val curva = e.arredondamento != null && !e.cotovelo && absolutos.size > 2
    val caminho = Path().apply {
        moveTo(absolutos[0].x, absolutos[0].y)
        if (curva) {
            for (t in curvaSuave(absolutos)) {
                cubicTo(t.controle1.x, t.controle1.y, t.controle2.x, t.controle2.y, t.fim.x, t.fim.y)
            }
        } else {
            for (p in absolutos.drop(1)) lineTo(p.x, p.y)
        }
    }
    val fechada = e.tipo == "line" && absolutos.first() == absolutos.last()
    if (fechada && preenchimento != null) {
        preencherForma(caminho, caixaLocal(e), preenchimento, e, alfa)
    }
    if (traco == null) return
    drawPath(caminho, traco, alpha = alfa, style = caneta)

    if (e.tipo != "arrow") return
    val canetaDaPonta = Stroke(width = e.larguraTraco, cap = StrokeCap.Round, join = StrokeJoin.Round)
    for ((tipo, final) in listOf(e.pontaInicial to false, e.pontaFinal to true)) {
        if (tipo == null) continue
        val (ponta, anterior) = extremidades(absolutos, final) ?: continue
        when (val forma = formaDaPonta(tipo, ponta, anterior, e.larguraTraco)) {
            is FormaDePonta.Hastes -> forma.segmentos.forEach { (a, b) ->
                drawLine(traco, Offset(a.x, a.y), Offset(b.x, b.y), e.larguraTraco, StrokeCap.Round, alpha = alfa)
            }
            is FormaDePonta.Poligono -> {
                val poligono = Path().apply {
                    moveTo(forma.vertices[0].x, forma.vertices[0].y)
                    forma.vertices.drop(1).forEach { lineTo(it.x, it.y) }
                    close()
                }
                drawPath(poligono, traco, alpha = alfa, style = if (forma.cheio) Fill else canetaDaPonta)
            }
            is FormaDePonta.Circulo -> drawCircle(
                traco, forma.raio, Offset(forma.centro.x, forma.centro.y), alpha = alfa,
                style = if (forma.cheio) Fill else canetaDaPonta,
            )
            null -> Unit
        }
    }
}

private fun DrawScope.desenharImagem(e: ElementoExcalidraw, bitmap: ImageBitmap?, alfa: Float) {
    val caixa = caixaLocal(e)
    if (bitmap == null) {
        drawRect(
            COR_DE_IMAGEM_AUSENTE,
            topLeft = Offset(caixa.esquerda, caixa.topo),
            size = Size(caixa.largura, caixa.altura),
            alpha = alfa,
        )
        return
    }
    // O bitmap pode ter vindo sub-amostrado: o recorte é em px da imagem natural.
    val (origem, tamanho) = e.recorte?.let { r ->
        val fator = bitmap.width / r.larguraNatural.coerceAtLeast(1f)
        IntOffset((r.x * fator).roundToInt(), (r.y * fator).roundToInt()) to
            IntSize(
                (r.largura * fator).roundToInt().coerceIn(1, bitmap.width),
                (r.altura * fator).roundToInt().coerceIn(1, bitmap.height),
            )
    } ?: (IntOffset.Zero to IntSize(bitmap.width, bitmap.height))
    val origemSegura = IntOffset(
        origem.x.coerceIn(0, bitmap.width - tamanho.width),
        origem.y.coerceIn(0, bitmap.height - tamanho.height),
    )
    val centro = Offset((caixa.esquerda + caixa.direita) / 2f, (caixa.topo + caixa.base) / 2f)
    scale(e.escalaImagem.x, e.escalaImagem.y, pivot = centro) {
        // Desenha em origem 0 e escala o destino: evita arredondar posição e
        // tamanho para inteiros na escala do desenho, que faria a imagem tremer.
        translate(caixa.esquerda, caixa.topo) {
            scale(caixa.largura / tamanho.width, caixa.altura / tamanho.height, pivot = Offset.Zero) {
                drawImage(
                    bitmap,
                    srcOffset = origemSegura,
                    srcSize = tamanho,
                    dstOffset = IntOffset.Zero,
                    dstSize = tamanho,
                    alpha = alfa,
                )
            }
        }
    }
}
