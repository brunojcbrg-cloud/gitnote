package io.github.wiiznokes.gitnote.avisospx

import android.app.TimePickerDialog
import android.content.Context
import android.text.format.DateUtils
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeContent
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material3.Button
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.unit.dp
import io.github.wiiznokes.gitnote.R
import java.time.LocalTime
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

private const val ESPERA_DO_TESTE_S = 15

private data class Tela(
    val estado: EstadoAvisosSpx,
    val impedimentos: List<String>,
    val semPermissao: Boolean,
)

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun AvisosSpxScreen(onBack: () -> Unit) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    var tela by remember { mutableStateOf<Tela?>(null) }
    var recado by remember { mutableStateOf("") }

    suspend fun recarregar(ler: Boolean) {
        tela = withContext(Dispatchers.IO) {
            val semPermissao = if (ler) AvisosSpx.verificar(context) is LeituraDePush.SemPermissao
            else tela?.semPermissao == true
            Tela(AvisosSpx.estado(context), AvisosSpx.impedimentos(context), semPermissao)
        }
    }

    LaunchedEffect(Unit) {
        recarregar(ler = true)
        while (true) { delay(5_000); recarregar(ler = false) }
    }

    Scaffold(
        contentWindowInsets = WindowInsets.safeContent,
        topBar = {
            TopAppBar(
                title = { Text("Avisos do SPX") },
                navigationIcon = {
                    IconButton(onClick = onBack) {
                        Icon(Icons.AutoMirrored.Filled.ArrowBack, stringResource(R.string.go_back))
                    }
                },
            )
        },
    ) { padding ->
        val atual = tela ?: return@Scaffold
        val estado = atual.estado
        Column(
            modifier = Modifier.fillMaxSize().padding(padding).verticalScroll(rememberScrollState()).padding(20.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp),
        ) {
            Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                Column(Modifier.weight(1f)) {
                    Text(if (estado.ativado) "Ligado" else "Desligado", style = MaterialTheme.typography.titleLarge)
                    Text(
                        "Toca como despertador quando chegar qualquer aviso do SPX, mesmo com ele fechado. " +
                            "Confere a cada 10 minutos.",
                        style = MaterialTheme.typography.bodyMedium,
                    )
                }
                Switch(
                    checked = estado.ativado,
                    enabled = !atual.semPermissao || estado.ativado,
                    onCheckedChange = { ligar ->
                        scope.launch {
                            withContext(Dispatchers.IO) { AvisosSpx.ativar(context, ligar) }
                            recarregar(ler = false)
                        }
                    },
                )
            }

            if (atual.semPermissao) FaltaPermissao(context.packageName)
            atual.impedimentos.forEach {
                Text("⚠ $it", color = MaterialTheme.colorScheme.error, style = MaterialTheme.typography.bodyMedium)
            }

            Text(
                "Última conferência: ${quando(context, estado.ultima)}\n" +
                    "Próxima: ${if (estado.ativado) quando(context, estado.proxima) else "—"}\n" +
                    "Resultado: ${estado.resultado.ifBlank { "—" }}",
                style = MaterialTheme.typography.bodyMedium,
            )

            Text("Horário do alarme", style = MaterialTheme.typography.titleMedium)
            val diaTodo = estado.inicio == estado.fim
            Text(
                if (diaTodo) "Toca a qualquer hora."
                else "Toca das ${estado.inicio} às ${estado.fim}. Fora disso, só deixa um aviso silencioso.",
                style = MaterialTheme.typography.bodyMedium,
            )
            fun mudar(inicio: LocalTime, fim: LocalTime) {
                AvisosSpx.definirHorario(context, inicio, fim)
                scope.launch { recarregar(ler = false) }
            }
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                OutlinedButton(onClick = {
                    escolherHora(context, estado.inicio) { mudar(it, estado.fim) }
                }) { Text("Início") }
                OutlinedButton(onClick = {
                    escolherHora(context, estado.fim) { mudar(estado.inicio, it) }
                }) { Text("Fim") }
                if (!diaTodo) {
                    OutlinedButton(onClick = { mudar(LocalTime.MIDNIGHT, LocalTime.MIDNIGHT) }) { Text("O dia todo") }
                }
            }

            Button(
                modifier = Modifier.fillMaxWidth(),
                onClick = {
                    AvisosSpx.testarEm(context, ESPERA_DO_TESTE_S)
                    recado = "O alarme toca em $ESPERA_DO_TESTE_S segundos. Apague a tela para testar bloqueado."
                },
            ) { Text("Testar alarme") }
            if (recado.isNotEmpty()) Text(recado, style = MaterialTheme.typography.bodySmall)
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                OutlinedButton(onClick = { AvisosSpx.silenciar(context) }) { Text("Silenciar") }
                OutlinedButton(onClick = { scope.launch { recarregar(ler = true) } }) { Text("Conferir agora") }
            }

            Text("Histórico", style = MaterialTheme.typography.titleMedium)
            if (estado.historico.isEmpty()) Text("Nenhum aviso do SPX visto ainda.")
            estado.historico.forEach { Text(it, style = MaterialTheme.typography.bodyMedium) }
        }
    }
}

@Composable
private fun FaltaPermissao(pacote: String) {
    Text(
        "Faltam duas permissões, dadas uma única vez pelo PC, com a depuração USB ligada. " +
            "Elas continuam valendo com o modo desenvolvedor desligado; só se perdem ao desinstalar o app.",
        color = MaterialTheme.colorScheme.error,
        style = MaterialTheme.typography.bodyMedium,
    )
    SelectionContainer {
        Text(
            "adb shell pm grant $pacote android.permission.DUMP\n" +
                "adb shell pm grant $pacote android.permission.PACKAGE_USAGE_STATS",
            fontFamily = FontFamily.Monospace,
            style = MaterialTheme.typography.bodySmall,
        )
    }
}

private fun quando(context: Context, instante: Long): String =
    if (instante == 0L) "—" else DateUtils.formatDateTime(
        context, instante, DateUtils.FORMAT_SHOW_TIME or DateUtils.FORMAT_SHOW_DATE or DateUtils.FORMAT_ABBREV_ALL,
    )

private fun escolherHora(context: Context, atual: LocalTime, aoEscolher: (LocalTime) -> Unit) =
    TimePickerDialog(context, { _, h, m -> aoEscolher(LocalTime.of(h, m)) }, atual.hour, atual.minute, true).show()
