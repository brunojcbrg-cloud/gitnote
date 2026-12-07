package io.github.wiiznokes.gitnote.agenda

import android.Manifest
import android.app.AlarmManager
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import android.provider.Settings
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.Checkbox
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Slider
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.core.content.ContextCompat
import java.time.DayOfWeek
import java.time.Instant
import java.time.LocalDate
import java.time.LocalTime
import java.time.ZoneId
import java.time.ZoneOffset
import java.time.format.DateTimeFormatter
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

private val zonaAgenda = ZoneId.of("America/Sao_Paulo")
private val horaAgenda = DateTimeFormatter.ofPattern("HH:mm")
private val rotulosDias = listOf("Seg", "Ter", "Qua", "Qui", "Sex", "Sáb", "Dom")

private enum class ModoAgenda { MES, SEMANA, DIA }
private enum class TipoAgenda { EVENTO, LEMBRETE }

private data class EditorAgenda(
    val data: LocalDate,
    val hora: LocalTime,
    val diaInteiro: Boolean = false,
    val tipo: TipoAgenda = TipoAgenda.EVENTO,
)

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun AgendaScreen(
    onBack: () -> Unit,
    eventId: Long? = null,
    calendarId: Long? = null,
    eventStart: Long? = null,
    runtimeReadOnly: Boolean = false,
) {
    val context = LocalContext.current
    val repository = remember(context) { AgendaRepository(context) }
    val scope = rememberCoroutineScope()
    var modo by rememberSaveable { mutableStateOf(ModoAgenda.MES) }
    var ancora by remember { mutableStateOf(LocalDate.now(zonaAgenda)) }
    var eventos by remember { mutableStateOf(emptyList<AgendaEvento>()) }
    var carregando by remember { mutableStateOf(false) }
    var mensagem by remember { mutableStateOf<String?>(null) }
    var editor by remember { mutableStateOf<EditorAgenda?>(null) }
    var detalhe by remember { mutableStateOf<AgendaEvento?>(null) }
    var titulo by remember { mutableStateOf("") }
    var descricao by remember { mutableStateOf("") }
    var repeticao by remember { mutableStateOf("uma_vez") }
    var diasSemana by remember { mutableStateOf(setOf<String>()) }
    var antecedencia by remember { mutableStateOf(0f) }
    var diaInteiro by remember { mutableStateOf(false) }
    var mostrarExplicacao by remember { mutableStateOf(false) }
    var permissaoCalendario by remember {
        mutableStateOf(
            ContextCompat.checkSelfPermission(context, Manifest.permission.READ_CALENDAR) == PackageManager.PERMISSION_GRANTED &&
                ContextCompat.checkSelfPermission(context, Manifest.permission.WRITE_CALENDAR) == PackageManager.PERMISSION_GRANTED,
        )
    }
    val alarmeManager = remember(context) { context.getSystemService(AlarmManager::class.java) }
    var notificacaoPermitida by remember {
        mutableStateOf(Build.VERSION.SDK_INT < 33 || ContextCompat.checkSelfPermission(context, Manifest.permission.POST_NOTIFICATIONS) == PackageManager.PERMISSION_GRANTED)
    }
    var alarmeExatoPermitido by remember {
        mutableStateOf(Build.VERSION.SDK_INT < Build.VERSION_CODES.S || alarmeManager?.canScheduleExactAlarms() == true)
    }
    val telaAlarmeExato = rememberLauncherForActivityResult(
        ActivityResultContracts.StartActivityForResult(),
    ) {
        alarmeExatoPermitido = Build.VERSION.SDK_INT < Build.VERSION_CODES.S || alarmeManager?.canScheduleExactAlarms() == true
        AgendaNotifier.programar(context)
    }
    val permissoesCalendario = rememberLauncherForActivityResult(
        ActivityResultContracts.RequestMultiplePermissions(),
    ) { resultado ->
        permissaoCalendario = resultado[Manifest.permission.READ_CALENDAR] == true &&
            resultado[Manifest.permission.WRITE_CALENDAR] == true
        if (!permissaoCalendario) mensagem = "Permita acesso ao calendário para exibir e criar eventos."
    }
    val permissaoNotificacao = rememberLauncherForActivityResult(
        ActivityResultContracts.RequestPermission(),
    ) { permitida ->
        notificacaoPermitida = permitida
        if (permitida) {
            AgendaNotifier.programar(context)
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S && !alarmeExatoPermitido) {
                telaAlarmeExato.launch(Intent(Settings.ACTION_REQUEST_SCHEDULE_EXACT_ALARM).setData(Uri.parse("package:${context.packageName}")))
            }
        }
    }
    var mostrarAjudaAvisos by remember { mutableStateOf(false) }

    fun intervalo(): Pair<LocalDate, LocalDate> = when (modo) {
        ModoAgenda.DIA -> ancora to ancora
        ModoAgenda.SEMANA -> {
            val inicio = ancora.minusDays((ancora.dayOfWeek.value - DayOfWeek.MONDAY.value).toLong())
            inicio to inicio.plusDays(6)
        }
        ModoAgenda.MES -> {
            val primeiro = ancora.withDayOfMonth(1)
            val inicio = primeiro.minusDays((primeiro.dayOfWeek.value - 1).toLong())
            val fimMes = ancora.withDayOfMonth(ancora.lengthOfMonth())
            val fim = fimMes.plusDays((7 - fimMes.dayOfWeek.value).toLong())
            inicio to fim
        }
    }

    LaunchedEffect(eventId, eventStart) {
        if (eventId != null && eventStart != null) {
            ancora = Instant.ofEpochMilli(eventStart).atZone(ZoneOffset.UTC).toLocalDate()
            modo = ModoAgenda.DIA
        }
    }

    LaunchedEffect(permissaoCalendario, ancora, modo) {
        if (!permissaoCalendario) return@LaunchedEffect
        carregando = true
        try {
            val (de, ate) = intervalo()
            eventos = withContext(Dispatchers.IO) { repository.eventos(de, ate) }
        } catch (erro: Exception) {
            mensagem = erro.message ?: "Não foi possível ler a Agenda."
        } finally {
            carregando = false
        }
    }

    LaunchedEffect(eventId, eventos) {
        if (eventId != null) {
            val evento = eventos.firstOrNull { it.id == eventId && (calendarId == null || it.calendarioId == calendarId) }
            if (evento != null) detalhe = evento
        }
    }

    val datas: List<LocalDate> = when (modo) {
        ModoAgenda.DIA -> listOf(ancora)
        ModoAgenda.SEMANA -> intervalo().let { (de, ate) -> generateSequence(de) { if (it < ate) it.plusDays(1) else null }.toList() }
        ModoAgenda.MES -> intervalo().let { (de, ate) -> generateSequence(de) { if (it < ate) it.plusDays(1) else null }.toList() }
    }
    val labelPeriodo = when (modo) {
        ModoAgenda.MES -> ancora.format(DateTimeFormatter.ofPattern("MMMM yyyy"))
        ModoAgenda.SEMANA -> "${datas.first().format(DateTimeFormatter.ofPattern("d MMM"))} – ${datas.last().format(DateTimeFormatter.ofPattern("d MMM yyyy"))}"
        ModoAgenda.DIA -> ancora.format(DateTimeFormatter.ofPattern("EEEE, d MMMM yyyy"))
    }

    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text("Agenda") },
                navigationIcon = { TextButton(onClick = onBack) { Text("‹") } },
            )
        },
    ) { padding ->
        Column(
            modifier = Modifier.fillMaxSize().padding(padding).padding(horizontal = 12.dp),
        ) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                TextButton(onClick = { ancora = moverPeriodo(ancora, modo, -1) }) { Text("‹") }
                TextButton(onClick = { ancora = LocalDate.now(zonaAgenda) }) { Text("Hoje") }
                TextButton(onClick = { ancora = moverPeriodo(ancora, modo, 1) }) { Text("›") }
                Text(labelPeriodo, modifier = Modifier.weight(1f), fontWeight = FontWeight.SemiBold)
            }
            Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                ModoAgenda.entries.forEach { op ->
                    if (modo == op) Button(onClick = { modo = op }) {
                        Text(op.name.lowercase().replaceFirstChar(Char::uppercase))
                    } else OutlinedButton(onClick = { modo = op }) {
                        Text(op.name.lowercase().replaceFirstChar(Char::uppercase))
                    }
                }
                TextButton(onClick = {
                    if (permissaoCalendario) {
                        scope.launch {
                            val (de, ate) = intervalo()
                            eventos = withContext(Dispatchers.IO) { repository.eventos(de, ate) }
                        }
                    }
                }) { Text("↻") }
            }
            if (!permissaoCalendario) {
                Column(Modifier.fillMaxWidth().padding(vertical = 28.dp), horizontalAlignment = Alignment.CenterHorizontally) {
                    Text("A Agenda precisa de acesso aos calendários do aparelho para mostrar eventos de todas as contas.")
                    Spacer(Modifier.height(12.dp))
                    Button(onClick = { mostrarExplicacao = true }) { Text("Permitir acesso ao calendário") }
                }
            } else {
                if (carregando) Text("Carregando…", style = MaterialTheme.typography.bodySmall)
                when (modo) {
                    ModoAgenda.MES -> GradeMes(
                        ancora = ancora,
                        datas = datas,
                        eventos = eventos,
                        aoAbrirDia = { ancora = it; modo = ModoAgenda.DIA },
                        aoCriar = { editor = EditorAgenda(it, LocalTime.of(9, 0), diaInteiro = true) },
                        aoDetalhe = { detalhe = it },
                    )
                    ModoAgenda.SEMANA, ModoAgenda.DIA -> GradeTempo(
                        datas = datas,
                        eventos = eventos,
                        aoCriar = { data, hora -> editor = EditorAgenda(data, hora) },
                        aoDetalhe = { detalhe = it },
                    )
                }
                Spacer(Modifier.height(8.dp))
                Button(
                    onClick = { editor = EditorAgenda(ancora, LocalTime.of(9, 0)) },
                    enabled = !runtimeReadOnly,
                    modifier = Modifier.fillMaxWidth(),
                ) { Text("＋ Novo evento ou lembrete") }
                if (!runtimeReadOnly && (!alarmeExatoPermitido || !notificacaoPermitida)) {
                    TextButton(onClick = { mostrarAjudaAvisos = true }) {
                        Text("Ativar avisos da Agenda")
                    }
                }
            }
            mensagem?.let { Text(it, color = MaterialTheme.colorScheme.error, modifier = Modifier.padding(vertical = 8.dp)) }
        }
    }

    if (mostrarAjudaAvisos) {
        AlertDialog(
            onDismissRequest = { mostrarAjudaAvisos = false },
            title = { Text("Avisos da Agenda") },
            text = { Text("O Life SO usa notificações e alarmes exatos para avisar no horário escolhido. O Android pode pedir permissões ou abrir as configurações do sistema.") },
            confirmButton = {
                Button(onClick = {
                    mostrarAjudaAvisos = false
                    if (Build.VERSION.SDK_INT >= 33 && ContextCompat.checkSelfPermission(context, Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED) {
                        permissaoNotificacao.launch(Manifest.permission.POST_NOTIFICATIONS)
                    } else if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S && !alarmeExatoPermitido) {
                        telaAlarmeExato.launch(Intent(Settings.ACTION_REQUEST_SCHEDULE_EXACT_ALARM).setData(Uri.parse("package:${context.packageName}")))
                    }
                }) { Text("Continuar") }
            },
            dismissButton = { TextButton(onClick = { mostrarAjudaAvisos = false }) { Text("Agora não") } },
        )
    }

    if (mostrarExplicacao) {
        AlertDialog(
            onDismissRequest = { mostrarExplicacao = false },
            title = { Text("Acesso à Agenda") },
            text = { Text("O Life SO lê eventos de todas as contas do aparelho e grava eventos e lembretes no calendário escolhido pelo sistema. Os avisos precisam de permissão de notificações e alarmes exatos.") },
            confirmButton = {
                Button(onClick = {
                    mostrarExplicacao = false
                    permissoesCalendario.launch(arrayOf(Manifest.permission.READ_CALENDAR, Manifest.permission.WRITE_CALENDAR))
                }) { Text("Continuar") }
            },
            dismissButton = { TextButton(onClick = { mostrarExplicacao = false }) { Text("Agora não") } },
        )
    }

    editor?.let { estado ->
        AlertDialog(
            onDismissRequest = { editor = null },
            title = { Text(if (estado.tipo == TipoAgenda.LEMBRETE) "Novo lembrete" else "Novo evento") },
            text = {
                Column(Modifier.verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        if (estado.tipo == TipoAgenda.EVENTO) Button(onClick = { editor = estado.copy(tipo = TipoAgenda.EVENTO); diaInteiro = false }) { Text("Evento") }
                        else OutlinedButton(onClick = { editor = estado.copy(tipo = TipoAgenda.EVENTO); diaInteiro = false }) { Text("Evento") }
                        if (estado.tipo == TipoAgenda.LEMBRETE) Button(onClick = { editor = estado.copy(tipo = TipoAgenda.LEMBRETE); diaInteiro = false }) { Text("Lembrete") }
                        else OutlinedButton(onClick = { editor = estado.copy(tipo = TipoAgenda.LEMBRETE); diaInteiro = false }) { Text("Lembrete") }
                    }
                    OutlinedTextField(value = titulo, onValueChange = { titulo = it }, label = { Text("Título") }, singleLine = true)
                    Text("Data: ${estado.data}")
                    if (estado.tipo == TipoAgenda.EVENTO) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Checkbox(checked = diaInteiro, onCheckedChange = { diaInteiro = it })
                            Text("Dia inteiro")
                        }
                    }
                    if (!diaInteiro) {
                        OutlinedTextField(
                            value = estado.hora.format(horaAgenda),
                            onValueChange = { texto ->
                                runCatching { LocalTime.parse(texto, horaAgenda) }.getOrNull()?.let { editor = estado.copy(hora = it) }
                            },
                            label = { Text("Hora (HH:mm)") },
                            singleLine = true,
                        )
                    }
                    if (estado.tipo == TipoAgenda.LEMBRETE) {
                        Text("Repetir")
                        listOf("uma_vez" to "Uma vez", "todo_dia" to "Todo dia", "dias_semana" to "Dias da semana", "mensal" to "Mensal").forEach { (id, nome) ->
                            if (repeticao == id) Button(onClick = { repeticao = id }) { Text(nome) }
                            else OutlinedButton(onClick = { repeticao = id }) { Text(nome) }
                        }
                        if (repeticao == "dias_semana") {
                            Row(horizontalArrangement = Arrangement.spacedBy(2.dp)) {
                                listOf("MO", "TU", "WE", "TH", "FR", "SA", "SU").forEachIndexed { indice, codigo ->
                                    Column(horizontalAlignment = Alignment.CenterHorizontally) {
                                        Checkbox(checked = codigo in diasSemana, onCheckedChange = { ativo -> diasSemana = if (ativo) diasSemana + codigo else diasSemana - codigo })
                                        Text(rotulosDias[indice], style = MaterialTheme.typography.labelSmall)
                                    }
                                }
                            }
                        }
                        Text("Avisar ${antecedencia.toInt()} minutos antes")
                        Slider(value = antecedencia, onValueChange = { antecedencia = it }, valueRange = 0f..1440f, steps = 287)
                    }
                    OutlinedTextField(value = descricao, onValueChange = { descricao = it }, label = { Text("Descrição") })
                    if (estado.tipo == TipoAgenda.EVENTO) Text("Os calendários Família são ocultados automaticamente.", style = MaterialTheme.typography.bodySmall)
                }
            },
            confirmButton = {
                Button(
                    enabled = titulo.isNotBlank() && !runtimeReadOnly,
                    onClick = {
                        scope.launch {
                            try {
                                val calendario = withContext(Dispatchers.IO) { repository.calendarioGravavelPadrao() }
                                    ?: error("Nenhum calendário permite gravação.")
                                val tipoLembrete = estado.tipo == TipoAgenda.LEMBRETE
                                val rrule = if (tipoLembrete) rruleLembrete(repeticao, diasSemana) else null
                                val eventoDiaInteiro = diaInteiro && estado.tipo != TipoAgenda.LEMBRETE
                                val inicio = if (eventoDiaInteiro) {
                                    estado.data.atStartOfDay(ZoneOffset.UTC).toInstant().toEpochMilli()
                                } else estado.data.atTime(estado.hora).atZone(zonaAgenda).toInstant().toEpochMilli()
                                val fim = when {
                                    eventoDiaInteiro -> estado.data.plusDays(1).atStartOfDay(ZoneOffset.UTC).toInstant().toEpochMilli()
                                    tipoLembrete -> inicio + 15 * 60_000L
                                    else -> inicio + 60 * 60_000L
                                }
                                val descricaoFinal = buildString {
                                    append(descricao.trim())
                                    if (tipoLembrete) {
                                        if (isNotEmpty()) append("\n\n")
                                        append("[lifeso:lembrete]")
                                    }
                                }
                                val periodo = intervalo()
                                val eventosAtualizados = withContext(Dispatchers.IO) {
                                    repository.criar(
                                        calendario.id,
                                        titulo.trim(),
                                        if (diaInteiro && !tipoLembrete) estado.data.atStartOfDay(zonaAgenda).toInstant().toEpochMilli() else inicio,
                                        fim,
                                        eventoDiaInteiro,
                                        descricaoFinal,
                                        rrule,
                                        if (tipoLembrete) listOf(antecedencia.toInt()) else emptyList(),
                                    )
                                    AgendaNotifier.programar(context)
                                    repository.eventos(periodo.first, periodo.second)
                                }
                                eventos = eventosAtualizados
                                editor = null
                                titulo = ""
                                descricao = ""
                                diaInteiro = false
                            } catch (erro: Exception) {
                                mensagem = erro.message ?: "Não foi possível salvar o evento."
                            }
                        }
                    },
                ) { Text("Salvar") }
            },
            dismissButton = { TextButton(onClick = { editor = null }) { Text("Cancelar") } },
        )
    }

    detalhe?.let { evento ->
        AlertDialog(
            onDismissRequest = { detalhe = null },
            title = {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text(evento.titulo, modifier = Modifier.weight(1f))
                    if (evento.classroom) Text("Entrega", color = MaterialTheme.colorScheme.primary, fontWeight = FontWeight.Bold)
                    if (evento.lembrete) Text("🔔")
                }
            },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    val horario = if (evento.diaInteiro) "Dia inteiro" else Instant.ofEpochMilli(evento.inicio).atZone(zonaAgenda).format(DateTimeFormatter.ofPattern("d MMM yyyy · HH:mm"))
                    Text(horario)
                    Text("Calendário: ${evento.calendario} · Conta: ${evento.conta}")
                    if (evento.local.isNotBlank()) Text(evento.local)
                    if (evento.descricao.isNotBlank()) Text(evento.descricao)
                    if (evento.classroom && evento.classroomLink != null) {
                        TextButton(onClick = {
                            runCatching { context.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(evento.classroomLink))) }
                        }) { Text("Abrir no Classroom") }
                    }
                }
            },
            confirmButton = { TextButton(onClick = { detalhe = null }) { Text("Fechar") } },
        )
    }
}

@Composable
private fun ColumnScope.GradeMes(
    ancora: LocalDate,
    datas: List<LocalDate>,
    eventos: List<AgendaEvento>,
    aoAbrirDia: (LocalDate) -> Unit,
    aoCriar: (LocalDate) -> Unit,
    aoDetalhe: (AgendaEvento) -> Unit,
) {
    Column(Modifier.weight(1f).verticalScroll(rememberScrollState())) {
        Row {
            rotulosDias.forEach { Text(it, modifier = Modifier.weight(1f).padding(4.dp), fontWeight = FontWeight.SemiBold) }
        }
        datas.chunked(7).forEach { semana ->
            Row(Modifier.fillMaxWidth()) {
                semana.forEach { data ->
                    val doMes = data.month == ancora.month
                    val doDia = eventos.filter { it.data == data }
                    Column(
                        modifier = Modifier.weight(1f).height(94.dp).padding(2.dp)
                            .background(if (doMes) MaterialTheme.colorScheme.surfaceVariant else MaterialTheme.colorScheme.surface)
                            .padding(3.dp),
                    ) {
                        Text(
                            data.dayOfMonth.toString(),
                            modifier = Modifier.clickable { aoAbrirDia(data) }.padding(horizontal = 4.dp),
                            color = if (doMes) MaterialTheme.colorScheme.onSurface else MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                        Column(
                            modifier = Modifier.fillMaxSize().clickable { aoCriar(data) },
                            verticalArrangement = Arrangement.spacedBy(1.dp),
                        ) {
                            doDia.take(3).forEach { evento ->
                                Text(
                                    text = (if (evento.classroom) "Entrega · " else if (evento.lembrete) "🔔 " else "") + evento.titulo,
                                    modifier = Modifier.fillMaxWidth().clickable { aoDetalhe(evento) },
                                    maxLines = 1,
                                    style = MaterialTheme.typography.labelSmall,
                                    color = Color(evento.cor),
                                )
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun ColumnScope.GradeTempo(
    datas: List<LocalDate>,
    eventos: List<AgendaEvento>,
    aoCriar: (LocalDate, LocalTime) -> Unit,
    aoDetalhe: (AgendaEvento) -> Unit,
) {
    Column(Modifier.weight(1f).verticalScroll(rememberScrollState())) {
        datas.forEach { data ->
            Text("${rotulosDias[data.dayOfWeek.value - 1]} · $data", fontWeight = FontWeight.SemiBold, modifier = Modifier.padding(vertical = 8.dp))
            eventos.filter { it.data == data && it.diaInteiro }.forEach { evento ->
                Text(
                    text = (if (evento.classroom) "Entrega · " else if (evento.lembrete) "🔔 " else "") + evento.titulo,
                    modifier = Modifier.fillMaxWidth().clickable { aoDetalhe(evento) }.padding(8.dp)
                        .background(MaterialTheme.colorScheme.surfaceVariant),
                    color = Color(evento.cor),
                    maxLines = 1,
                )
            }
            (0..23).forEach { hora ->
                val correspondentes = eventos.filter {
                    it.data == data && !it.diaInteiro && Instant.ofEpochMilli(it.inicio).atZone(zonaAgenda).hour == hora
                }
                Row(
                    modifier = Modifier.fillMaxWidth().height(48.dp).clickable {
                        aoCriar(data, LocalTime.of(hora, 0))
                    }.padding(horizontal = 4.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Text("${hora.toString().padStart(2, '0')}:00", modifier = Modifier.width(54.dp), style = MaterialTheme.typography.labelSmall)
                    Column(Modifier.weight(1f)) {
                        correspondentes.forEach { evento ->
                            Text(
                                text = (if (evento.classroom) "Entrega · " else if (evento.lembrete) "🔔 " else "") + evento.titulo,
                                modifier = Modifier.fillMaxWidth().clickable { aoDetalhe(evento) }.padding(vertical = 2.dp),
                                color = Color(evento.cor),
                                maxLines = 1,
                            )
                        }
                    }
                    Spacer(Modifier.size(1.dp))
                }
            }
        }
    }
}

private fun moverPeriodo(data: LocalDate, modo: ModoAgenda, direcao: Long): LocalDate = when (modo) {
    ModoAgenda.MES -> data.plusMonths(direcao)
    ModoAgenda.SEMANA -> data.plusWeeks(direcao)
    ModoAgenda.DIA -> data.plusDays(direcao)
}
