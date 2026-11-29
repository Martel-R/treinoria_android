package br.com.raevan.treinoria.apresentacao.painel

import android.graphics.Bitmap
import android.graphics.ImageDecoder
import android.net.Uri
import android.os.Build
import android.provider.MediaStore
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.activity.result.launch
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.health.connect.client.PermissionController
import br.com.raevan.treinoria.dados.remoto.dto.ExercicioDto
import br.com.raevan.treinoria.dados.remoto.dto.FichaTreinoDto
import br.com.raevan.treinoria.dados.remoto.dto.HabitoDiarioDto
import br.com.raevan.treinoria.dados.remoto.dto.PerfilDto
import br.com.raevan.treinoria.dados.remoto.dto.SessaoTreinoDto
import br.com.raevan.treinoria.dados.repositorios.RepositorioTreinoria
import br.com.raevan.treinoria.dados.repositorios.StatusMuscularInfo
import br.com.raevan.treinoria.nucleo.atualizacao.DialogoAtualizacaoApp
import br.com.raevan.treinoria.nucleo.atualizacao.GerenciadorAtualizacaoApp
import br.com.raevan.treinoria.nucleo.atualizacao.InfoVersaoRemota
import br.com.raevan.treinoria.nucleo.componentes.DialogoVideoExercicioNativo
import br.com.raevan.treinoria.nucleo.componentes.MapaCorporalFadigaCard
import br.com.raevan.treinoria.nucleo.monetizacao.BadgePlanoAssinatura
import br.com.raevan.treinoria.nucleo.monetizacao.BannerAnuncioFreemium
import br.com.raevan.treinoria.nucleo.monetizacao.DialogoLimiteFreemium
import br.com.raevan.treinoria.nucleo.monetizacao.GerenciadorMonetizacao
import br.com.raevan.treinoria.nucleo.notificacoes.GerenciadorNotificacoes
import br.com.raevan.treinoria.nucleo.saude.GerenciadorHealthConnect
import br.com.raevan.treinoria.nucleo.saude.ResumoSaudeDiaria
import br.com.raevan.treinoria.nucleo.tema.*
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

@Composable
fun TelaPainelPrincipal(
    aoIniciarTreinoDaFicha: (FichaTreinoDto) -> Unit,
    aoAbrirPersonalHub: () -> Unit,
    aoAbrirScannerPreTreino: () -> Unit = {},
    aoFazerLogout: () -> Unit
) {
    val contexto = LocalContext.current
    val escopo = rememberCoroutineScope()

    var carregando by remember {
        mutableStateOf(RepositorioTreinoria.cachePerfil == null && RepositorioTreinoria.cacheFichas.isEmpty())
    }
    var perfil by remember { mutableStateOf<PerfilDto?>(RepositorioTreinoria.cachePerfil) }
    var avatarBitmap by remember { mutableStateOf<Bitmap?>(RepositorioTreinoria.cacheAvatarBitmap) }
    var fichas by remember { mutableStateOf<List<FichaTreinoDto>>(RepositorioTreinoria.cacheFichas) }
    var sessoes by remember { mutableStateOf<List<SessaoTreinoDto>>(RepositorioTreinoria.cacheSessoes) }
    var mapaFadigaMuscular by remember {
        mutableStateOf<Map<String, StatusMuscularInfo>>(RepositorioTreinoria.cacheMapaFadiga)
    }
    var dataReferenciaHoje by remember { mutableStateOf(RepositorioTreinoria.obterDataHojeIso()) }
    var habitoHoje by remember {
        mutableStateOf(
            RepositorioTreinoria.cacheHabitoHoje
                ?.takeIf { it.logDate.take(10) == RepositorioTreinoria.obterDataHojeIso() }
                ?: HabitoDiarioDto(logDate = RepositorioTreinoria.obterDataHojeIso())
        )
    }

    var exibirModalPerfil by remember { mutableStateOf(false) }
    var editNome by remember { mutableStateOf("") }
    var editObjetivo by remember { mutableStateOf("Hipertrofia") }
    var editPeso by remember { mutableStateOf("") }
    var editAltura by remember { mutableStateOf("") }
    var editMetaDias by remember { mutableStateOf("5") }
    var editDescansoSeg by remember { mutableStateOf("90") }
    var enviandoFotoPerfil by remember { mutableStateOf(false) }
    var salvandoPerfil by remember { mutableStateOf(false) }

    var resumoSaude by remember { mutableStateOf(ResumoSaudeDiaria()) }
    var sincronizandoSaude by remember { mutableStateOf(false) }

    var exercicioVideoEmbutido by remember { mutableStateOf<ExercicioDto?>(null) }

    val (versaoInstaladaCodigo, versaoInstaladaNome) = remember {
        GerenciadorAtualizacaoApp.obterVersaoInstalada(contexto)
    }
    var verificandoAtualizacao by remember { mutableStateOf(false) }
    var infoAtualizacaoManual by remember { mutableStateOf<InfoVersaoRemota?>(null) }
    var mensagemStatusAtualizacao by remember { mutableStateOf<String?>(null) }

    // Cronograma Inteligente de Pré-Treino calculado pelo horário médio da última semana!
    val cronogramaPreTreino = remember(sessoes) {
        GerenciadorNotificacoes.agendarLembreteDiarioPreTreino(contexto, sessoes)
    }

    val processarNovaFotoPerfil = { bmp: Bitmap ->
        avatarBitmap = bmp
        escopo.launch {
            enviandoFotoPerfil = true
            val novaUrl = RepositorioTreinoria.enviarESalvarFotoPerfil(bmp)
            if (!novaUrl.isNullOrBlank()) {
                perfil = perfil?.copy(avatarUrl = novaUrl)
            }
            enviandoFotoPerfil = false
        }
    }

    val cameraAvatarLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.TakePicturePreview()
    ) { bmp: Bitmap? ->
        if (bmp != null) processarNovaFotoPerfil(bmp)
    }

    val galeriaAvatarLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.GetContent()
    ) { uri: Uri? ->
        if (uri != null) {
            try {
                val bmp = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
                    ImageDecoder.decodeBitmap(ImageDecoder.createSource(contexto.contentResolver, uri))
                } else {
                    @Suppress("DEPRECATION")
                    MediaStore.Images.Media.getBitmap(contexto.contentResolver, uri)
                }
                processarNovaFotoPerfil(bmp.copy(Bitmap.Config.ARGB_8888, false))
            } catch (_: Throwable) {}
        }
    }

    val abrirModalPerfil = {
        val p = perfil
        editNome = p?.name ?: "Atleta"
        editObjetivo = p?.goal ?: "Hipertrofia"
        editPeso = p?.weightKg?.toString() ?: ""
        editAltura = p?.heightCm?.toInt()?.toString() ?: ""
        editMetaDias = (p?.weeklyGoal ?: 5).toString()
        editDescansoSeg = (p?.defaultRestSeconds ?: 90).toString()
        exibirModalPerfil = true
    }

    val atualizarResumoSaude = {
        escopo.launch {
            sincronizandoSaude = true
            resumoSaude = GerenciadorHealthConnect.lerResumoDiario(contexto)
            sincronizandoSaude = false
        }
    }

    val permissoesSaudeLauncher = rememberLauncherForActivityResult(
        contract = PermissionController.createRequestPermissionResultContract()
    ) { _ ->
        atualizarResumoSaude()
    }

    LaunchedEffect(Unit) {
        dataReferenciaHoje = RepositorioTreinoria.obterDataHojeIso()
        if (RepositorioTreinoria.cachePerfil != null && RepositorioTreinoria.cacheFichas.isNotEmpty()) {
            perfil = RepositorioTreinoria.cachePerfil
            avatarBitmap = RepositorioTreinoria.cacheAvatarBitmap
            fichas = RepositorioTreinoria.cacheFichas
            sessoes = RepositorioTreinoria.cacheSessoes
            mapaFadigaMuscular = RepositorioTreinoria.cacheMapaFadiga
            habitoHoje = RepositorioTreinoria.obterHabitoHoje(forcarAtualizacao = false)
            carregando = false
            resumoSaude = GerenciadorHealthConnect.lerResumoDiario(contexto)
        } else {
            carregando = true
            try {
                RepositorioTreinoria.garantirDadosIniciaisUsuario()
                val perfilCarregado = RepositorioTreinoria.carregarPerfil(forcarAtualizacao = false)
                perfil = perfilCarregado
                if (!perfilCarregado?.avatarUrl.isNullOrBlank()) {
                    val baixado = RepositorioTreinoria.baixarBitmapPorUrl(perfilCarregado?.avatarUrl)
                    if (baixado != null) avatarBitmap = baixado
                }
                fichas = RepositorioTreinoria.listarFichasTreino(forcarAtualizacao = false)
                sessoes = RepositorioTreinoria.listarSessoesRecentes(15, forcarAtualizacao = false)
                habitoHoje = RepositorioTreinoria.obterHabitoHoje(forcarAtualizacao = false)
                mapaFadigaMuscular = RepositorioTreinoria.calcularMapaFadigaMuscular(forcarAtualizacao = false)
                resumoSaude = GerenciadorHealthConnect.lerResumoDiario(contexto)
            } finally {
                carregando = false
            }
        }
    }

    LaunchedEffect(Unit) {
        while (true) {
            delay(30_000)
            val hojeAgora = RepositorioTreinoria.obterDataHojeIso()
            if (hojeAgora != dataReferenciaHoje || habitoHoje.logDate.take(10) != hojeAgora) {
                dataReferenciaHoje = hojeAgora
                habitoHoje = RepositorioTreinoria.obterHabitoHoje(forcarAtualizacao = true)
            }
        }
    }

    val salvarHabitoDoDia = { novaAgua: Int, novaCreatina: Boolean, novoPre: Boolean, novoPos: Boolean ->
        escopo.launch {
            habitoHoje = RepositorioTreinoria.atualizarHabitoHoje(
                waterMl = novaAgua.coerceAtLeast(0),
                creatineTaken = novaCreatina,
                preWorkoutTaken = novoPre,
                postWorkoutTaken = novoPos,
                waterGoalMl = habitoHoje.waterGoalMl.takeIf { it > 0 } ?: 3000
            )
        }
    }

    val treinoDoDia = remember(fichas, sessoes, dataReferenciaHoje) {
        RepositorioTreinoria.selecionarTreinoDoDia(fichas, sessoes)
    }
    val nomeDiaHoje = remember(dataReferenciaHoje) { RepositorioTreinoria.obterNomeDiaHoje() }
    val dataHojeBr = remember(dataReferenciaHoje) { RepositorioTreinoria.obterDataHojeFormatadaBr() }

    val volumeTotalAcumulado = remember(sessoes) {
        sessoes.sumOf { it.totalVolumeKg }.toInt()
    }

    val xpTotal = remember(sessoes, habitoHoje) {
        (sessoes.size * 150) + (if (habitoHoje.creatineTaken) 40 else 0) + ((habitoHoje.waterMl / 500) * 15)
    }

    val patenteAtleta = remember(xpTotal) {
        when {
            xpTotal >= 3000 -> "🏆 Lenda PRO"
            xpTotal >= 1500 -> "💎 Diamante"
            xpTotal >= 600 -> "🥇 Ouro"
            xpTotal >= 250 -> "🥈 Prata"
            else -> "🥉 Bronze"
        }
    }

    if (exibirModalPerfil) {
        AlertDialog(
            onDismissRequest = { if (!salvandoPerfil) exibirModalPerfil = false },
            title = {
                Text("📸 Perfil & Metas do Atleta", fontWeight = FontWeight.Black, fontSize = 18.sp)
            },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    Surface(
                        shape = RoundedCornerShape(14.dp),
                        color = FundoAcademia,
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Row(
                            modifier = Modifier.padding(12.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(12.dp)
                        ) {
                            Box(
                                modifier = Modifier
                                    .size(64.dp)
                                    .clip(CircleShape)
                                    .background(VerdeEsmeralda.copy(alpha = 0.2f))
                                    .border(2.dp, VerdeEsmeralda, CircleShape),
                                contentAlignment = Alignment.Center
                            ) {
                                if (avatarBitmap != null) {
                                    Image(
                                        bitmap = avatarBitmap!!.asImageBitmap(),
                                        contentDescription = "Foto de Perfil",
                                        contentScale = ContentScale.Crop,
                                        modifier = Modifier.fillMaxSize()
                                    )
                                } else {
                                    Icon(
                                        imageVector = Icons.Default.Person,
                                        contentDescription = null,
                                        tint = VerdeEsmeralda,
                                        modifier = Modifier.size(32.dp)
                                    )
                                }
                            }

                            Column(
                                modifier = Modifier.weight(1f),
                                verticalArrangement = Arrangement.spacedBy(6.dp)
                            ) {
                                Text(
                                    text = if (enviandoFotoPerfil) "Enviando foto..." else "Foto de Perfil",
                                    fontWeight = FontWeight.Black,
                                    fontSize = 13.sp,
                                    color = TextoPrimario
                                )
                                Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                                    FilledTonalButton(
                                        enabled = !enviandoFotoPerfil,
                                        onClick = { cameraAvatarLauncher.launch() },
                                        contentPadding = PaddingValues(horizontal = 10.dp, vertical = 4.dp),
                                        modifier = Modifier.weight(1f)
                                    ) {
                                        Icon(Icons.Default.PhotoCamera, contentDescription = null, modifier = Modifier.size(14.dp))
                                        Spacer(modifier = Modifier.width(4.dp))
                                        Text("Câmera", fontSize = 11.sp, fontWeight = FontWeight.Bold)
                                    }
                                    OutlinedButton(
                                        enabled = !enviandoFotoPerfil,
                                        onClick = { galeriaAvatarLauncher.launch("image/*") },
                                        contentPadding = PaddingValues(horizontal = 10.dp, vertical = 4.dp),
                                        modifier = Modifier.weight(1f)
                                    ) {
                                        Icon(Icons.Default.Image, contentDescription = null, modifier = Modifier.size(14.dp))
                                        Spacer(modifier = Modifier.width(4.dp))
                                        Text("Galeria", fontSize = 11.sp, fontWeight = FontWeight.Bold)
                                    }
                                }
                            }
                        }
                    }

                    OutlinedTextField(
                        value = editNome,
                        onValueChange = { editNome = it },
                        label = { Text("Nome") },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth()
                    )

                    OutlinedTextField(
                        value = editObjetivo,
                        onValueChange = { editObjetivo = it },
                        label = { Text("Objetivo (ex: Hipertrofia, Força Pura, Cutting)") },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth()
                    )

                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        OutlinedTextField(
                            value = editPeso,
                            onValueChange = { editPeso = it },
                            label = { Text("Peso (kg)") },
                            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                            singleLine = true,
                            modifier = Modifier.weight(1f)
                        )
                        OutlinedTextField(
                            value = editAltura,
                            onValueChange = { editAltura = it },
                            label = { Text("Altura (cm)") },
                            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                            singleLine = true,
                            modifier = Modifier.weight(1f)
                        )
                    }

                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        OutlinedTextField(
                            value = editMetaDias,
                            onValueChange = { editMetaDias = it },
                            label = { Text("Meta (dias/sem)") },
                            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                            singleLine = true,
                            modifier = Modifier.weight(1f)
                        )
                        OutlinedTextField(
                            value = editDescansoSeg,
                            onValueChange = { editDescansoSeg = it },
                            label = { Text("Descanso (s)") },
                            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                            singleLine = true,
                            modifier = Modifier.weight(1f)
                        )
                    }
                }
            },
            confirmButton = {
                Button(
                    enabled = !salvandoPerfil && !enviandoFotoPerfil,
                    onClick = {
                        salvandoPerfil = true
                        escopo.launch {
                            val atualizado = RepositorioTreinoria.atualizarPerfilAtleta(
                                nome = editNome,
                                objetivo = editObjetivo,
                                pesoKg = editPeso.replace(",", ".").toDoubleOrNull(),
                                alturaCm = editAltura.replace(",", ".").toDoubleOrNull(),
                                metaSemanalDias = editMetaDias.toIntOrNull() ?: 5,
                                descansoSegundos = editDescansoSeg.toIntOrNull() ?: 90,
                                avatarUrl = perfil?.avatarUrl
                            )
                            if (atualizado != null) perfil = atualizado
                            salvandoPerfil = false
                            exibirModalPerfil = false
                        }
                    },
                    colors = ButtonDefaults.buttonColors(containerColor = VerdeEsmeralda)
                ) {
                    Text(
                        if (salvandoPerfil) "Salvando..." else "Salvar Perfil",
                        fontWeight = FontWeight.Black
                    )
                }
            },
            dismissButton = {
                TextButton(onClick = { exibirModalPerfil = false }) { Text("Fechar") }
            }
        )
    }

    if (infoAtualizacaoManual != null) {
        DialogoAtualizacaoApp(
            infoRemota = infoAtualizacaoManual!!,
            versaoInstaladaNome = versaoInstaladaNome,
            versaoInstaladaCodigo = versaoInstaladaCodigo,
            aoFechar = { infoAtualizacaoManual = null }
        )
    }

    if (exercicioVideoEmbutido != null && !exercicioVideoEmbutido?.videoUrl.isNullOrBlank()) {
        val ex = exercicioVideoEmbutido!!
        DialogoVideoExercicioNativo(
            tituloExercicio = ex.name,
            grupoMuscular = ex.muscleGroup,
            videoUrl = ex.videoUrl!!,
            instrucoes = ex.instructions,
            aoFechar = { exercicioVideoEmbutido = null }
        )
    }

    var exibirDialogoFreemiumHome by remember { mutableStateOf(false) }
    var contadorRefreshCotas by remember { mutableStateOf(0) }
    val diasTrialPro = remember(perfil, contadorRefreshCotas) {
        GerenciadorMonetizacao.diasRestantesTrialPro(perfil, contexto)
    }
    val isPro = remember(perfil, contadorRefreshCotas) {
        GerenciadorMonetizacao.ehUsuarioPro(perfil, contexto)
    }
    val restantesCameraIa = remember(isPro, contadorRefreshCotas) {
        GerenciadorMonetizacao.obterRestantesCameraIa(contexto, isPro)
    }
    val restantesNutricaoIa = remember(isPro, contadorRefreshCotas) {
        GerenciadorMonetizacao.obterRestantesNutricaoIa(contexto, isPro)
    }

    if (exibirDialogoFreemiumHome) {
        DialogoLimiteFreemium(
            recursoNome = "TreinorIA PRO • 7 Dias Grátis c/ IA",
            descricaoLimite = if (diasTrialPro > 0) {
                "Seu período de 7 Dias Grátis do TreinorIA PRO está ATIVO ($diasTrialPro dia(s) restante(s))! Você tem acesso 100% liberado à Câmera Biomecânica 3D, Nutrição IA e Construtor de Treinos IA sem anúncios."
            } else {
                "Ative seus 7 Dias Grátis do TreinorIA PRO com acesso total à IA, ou assista a um vídeo premiado para liberar +2 usos gratuitos hoje!"
            },
            onAssistirAnuncioRewarded = {
                GerenciadorMonetizacao.liberarRecompensaCameraIa(contexto, 2)
                GerenciadorMonetizacao.liberarRecompensaNutricaoIa(contexto, 2)
                contadorRefreshCotas += 1
                exibirDialogoFreemiumHome = false
            },
            onAssinarPro = {
                exibirDialogoFreemiumHome = false
            },
            onFechar = { exibirDialogoFreemiumHome = false }
        )
    }

    LazyColumn(
        modifier = Modifier
            .fillMaxSize()
            .background(MaterialTheme.colorScheme.background)
            .padding(horizontal = 16.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp),
        contentPadding = PaddingValues(vertical = 16.dp)
    ) {
        // Cabeçalho do Atleta (Com Foto de Perfil Clicável!) + Verificar Atualização + Logout
        item {
            Surface(
                shape = RoundedCornerShape(20.dp),
                color = SuperficieCard,
                modifier = Modifier.fillMaxWidth()
            ) {
                Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            modifier = Modifier
                                .weight(1f)
                                .clickable { abrirModalPerfil() }
                        ) {
                            Box(
                                modifier = Modifier
                                    .size(54.dp)
                                    .clip(CircleShape)
                                    .background(VerdeEsmeralda.copy(alpha = 0.2f))
                                    .border(2.dp, VerdeEsmeralda, CircleShape),
                                contentAlignment = Alignment.Center
                            ) {
                                if (avatarBitmap != null) {
                                    Image(
                                        bitmap = avatarBitmap!!.asImageBitmap(),
                                        contentDescription = "Foto de Perfil",
                                        contentScale = ContentScale.Crop,
                                        modifier = Modifier.fillMaxSize()
                                    )
                                } else {
                                    Icon(
                                        imageVector = Icons.Default.AddAPhoto,
                                        contentDescription = "Trocar Foto de Perfil",
                                        tint = VerdeEsmeralda,
                                        modifier = Modifier.size(24.dp)
                                    )
                                }
                            }
                            Spacer(modifier = Modifier.width(12.dp))
                            Column {
                                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                                    Text(
                                        text = perfil?.name ?: "Atleta TreinorIA",
                                        fontWeight = FontWeight.Black,
                                        fontSize = 17.sp
                                    )
                                    Surface(
                                        shape = RoundedCornerShape(8.dp),
                                        color = if (perfil?.accountRole == "trainer") CianoNeon.copy(alpha = 0.2f) else VerdeEsmeralda.copy(alpha = 0.2f)
                                    ) {
                                        Text(
                                            text = if (perfil?.accountRole == "trainer") "PERSONAL" else patenteAtleta,
                                            color = if (perfil?.accountRole == "trainer") CianoNeon else VerdeEsmeraldaClaro,
                                            fontSize = 10.sp,
                                            fontWeight = FontWeight.Black,
                                            modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp)
                                        )
                                    }
                                }
                                Text(
                                    text = "${perfil?.goal ?: "Hipertrofia"} • $xpTotal XP • Toque p/ editar foto/perfil",
                                    fontSize = 11.sp,
                                    color = CianoNeon
                                )
                                Spacer(modifier = Modifier.height(4.dp))
                                Row(
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                                ) {
                                    BadgePlanoAssinatura(
                                        isPro = isPro,
                                        diasTrialRestantes = diasTrialPro,
                                        onClick = { exibirDialogoFreemiumHome = true }
                                    )
                                    if (!isPro) {
                                        Text(
                                            text = "🎥 ${restantesCameraIa}x • 🍽️ ${restantesNutricaoIa}x hoje",
                                            fontSize = 10.sp,
                                            fontWeight = FontWeight.Bold,
                                            color = AmbarDestaque
                                        )
                                    } else if (diasTrialPro > 0) {
                                        Text(
                                            text = "IA 100% Liberada ✨",
                                            fontSize = 10.sp,
                                            fontWeight = FontWeight.Bold,
                                            color = VerdeEsmeraldaClaro
                                        )
                                    }
                                }
                            }
                        }
                        IconButton(
                            onClick = {
                                RepositorioTreinoria.limparTodoCache()
                                aoFazerLogout()
                            }
                        ) {
                            Icon(Icons.Default.Logout, contentDescription = "Sair", tint = TextoSecundario)
                        }
                    }

                    FilledTonalButton(
                        enabled = !verificandoAtualizacao,
                        onClick = {
                            verificandoAtualizacao = true
                            mensagemStatusAtualizacao = null
                            escopo.launch {
                                val disponivel = GerenciadorAtualizacaoApp.verificarAtualizacaoDisponivel(contexto)
                                verificandoAtualizacao = false
                                if (disponivel != null) {
                                    infoAtualizacaoManual = disponivel
                                } else {
                                    val remota = GerenciadorAtualizacaoApp.consultarVersaoRemota()
                                    if (remota != null) {
                                        mensagemStatusAtualizacao = "✅ Seu app já está na versão mais recente (v$versaoInstaladaNome • Build #$versaoInstaladaCodigo)!"
                                    } else {
                                        mensagemStatusAtualizacao = "⚠️ Não foi possível consultar o servidor agora. Tente novamente em instantes."
                                    }
                                }
                            }
                        },
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        if (verificandoAtualizacao) {
                            CircularProgressIndicator(modifier = Modifier.size(16.dp), strokeWidth = 2.dp)
                            Spacer(modifier = Modifier.width(8.dp))
                            Text("Verificando nova versão...", fontSize = 12.sp, fontWeight = FontWeight.Bold)
                        } else {
                            Icon(Icons.Default.SystemUpdate, contentDescription = null, tint = CianoNeon, modifier = Modifier.size(18.dp))
                            Spacer(modifier = Modifier.width(8.dp))
                            Text(
                                "Verificar Atualização do App (v$versaoInstaladaNome)",
                                fontSize = 12.sp,
                                fontWeight = FontWeight.Bold,
                                color = CianoNeon
                            )
                        }
                    }

                    if (mensagemStatusAtualizacao != null) {
                        Text(
                            text = mensagemStatusAtualizacao!!,
                            fontSize = 11.sp,
                            color = VerdeEsmeraldaClaro,
                            fontWeight = FontWeight.Bold
                        )
                    }

                    BannerAnuncioFreemium(
                        isPro = isPro,
                        onUpgradeClick = { exibirDialogoFreemiumHome = true }
                    )
                }
            }
        }

        // =====================================================================
        // CARD DE LEMBRETE INTELIGENTE DE REFEIÇÃO PRÉ-TREINO (Baseado no Horário Médio da Última Semana!)
        // =====================================================================
        item {
            Surface(
                shape = RoundedCornerShape(18.dp),
                color = SuperficieCard,
                modifier = Modifier.fillMaxWidth()
            ) {
                Column(
                    modifier = Modifier.padding(14.dp),
                    verticalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.weight(1f)) {
                            Icon(
                                imageVector = Icons.Default.NotificationsActive,
                                contentDescription = null,
                                tint = AmbarDestaque,
                                modifier = Modifier.size(22.dp)
                            )
                            Spacer(modifier = Modifier.width(8.dp))
                            Column {
                                Text(
                                    text = "⏰ Lembrete de Refeição Pré-Treino (${cronogramaPreTreino.horarioLembreteComerFormatado})",
                                    fontWeight = FontWeight.Black,
                                    fontSize = 13.sp,
                                    color = AmbarDestaque
                                )
                                Text(
                                    text = "Horário médio dos seus treinos na última semana: ${cronogramaPreTreino.horarioMedioTreinoFormatado}",
                                    fontSize = 11.sp,
                                    color = TextoSecundario
                                )
                            }
                        }
                        TextButton(
                            onClick = {
                                GerenciadorNotificacoes.dispararNotificacaoRefeicaoPreTreino(
                                    context = contexto,
                                    horarioMedioTreino = cronogramaPreTreino.horarioMedioTreinoFormatado,
                                    horarioRefeicao = cronogramaPreTreino.horarioLembreteComerFormatado
                                )
                            }
                        ) {
                            Text("Testar Alerta 🔔", fontSize = 10.sp, color = CianoNeon, fontWeight = FontWeight.Bold)
                        }
                    }

                    Surface(
                        shape = RoundedCornerShape(12.dp),
                        color = FundoAcademia,
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Column(
                            modifier = Modifier.padding(10.dp),
                            verticalArrangement = Arrangement.spacedBy(4.dp)
                        ) {
                            Text(
                                text = "🍽️ Opções Acessíveis p/ Comer às ${cronogramaPreTreino.horarioLembreteComerFormatado} (1h15 antes):",
                                fontSize = 11.sp,
                                fontWeight = FontWeight.Black,
                                color = VerdeEsmeraldaClaro
                            )
                            cronogramaPreTreino.opcoesAcessiveis.take(3).forEach { op ->
                                Text(
                                    text = "• ${op.titulo} (${op.custoMedio}) → ${op.macrosResumo}",
                                    fontSize = 11.sp,
                                    color = TextoPrimario
                                )
                            }
                        }
                    }

                    Button(
                        onClick = aoAbrirScannerPreTreino,
                        shape = RoundedCornerShape(12.dp),
                        colors = ButtonDefaults.buttonColors(containerColor = VerdeEsmeralda),
                        modifier = Modifier.fillMaxWidth().height(46.dp)
                    ) {
                        Icon(Icons.Default.PhotoCamera, contentDescription = null, modifier = Modifier.size(17.dp))
                        Spacer(modifier = Modifier.width(8.dp))
                        Text(
                            text = "📸 Enviar Foto da Minha Refeição de Pré-Treino",
                            fontWeight = FontWeight.Black,
                            fontSize = 12.sp
                        )
                    }
                }
            }
        }

        // Card Oficial: ANDROID HEALTH CONNECT
        item {
            Surface(
                shape = RoundedCornerShape(18.dp),
                color = SuperficieCard,
                modifier = Modifier.fillMaxWidth()
            ) {
                Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Icon(
                                imageVector = Icons.Default.Watch,
                                contentDescription = null,
                                tint = VerdeEsmeralda,
                                modifier = Modifier.size(20.dp)
                            )
                            Spacer(modifier = Modifier.width(8.dp))
                            Column {
                                Text(
                                    text = "Health Connect • Google Fit & Relógios",
                                    fontWeight = FontWeight.Black,
                                    fontSize = 14.sp,
                                    color = TextoPrimario
                                )
                                Text(
                                    text = if (resumoSaude.permissoesConcedidas)
                                        "Conectado • Sincronizando Treinos, Passos, BPM e Sono"
                                    else
                                        "Sincronize com Google Fit, Samsung Health, Garmin e Mi Fitness",
                                    fontSize = 11.sp,
                                    color = if (resumoSaude.permissoesConcedidas) VerdeEsmeraldaClaro else TextoSecundario
                                )
                            }
                        }

                        if (resumoSaude.permissoesConcedidas) {
                            IconButton(
                                onClick = { atualizarResumoSaude() },
                                modifier = Modifier.size(32.dp)
                            ) {
                                if (sincronizandoSaude) {
                                    CircularProgressIndicator(modifier = Modifier.size(16.dp), strokeWidth = 2.dp)
                                } else {
                                    Icon(Icons.Default.Refresh, contentDescription = "Atualizar", tint = CianoNeon)
                                }
                            }
                        }
                    }

                    if (resumoSaude.permissoesConcedidas) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            Surface(
                                shape = RoundedCornerShape(12.dp),
                                color = SuperficieElevada,
                                modifier = Modifier.weight(1f)
                            ) {
                                Column(
                                    modifier = Modifier.padding(10.dp),
                                    horizontalAlignment = Alignment.CenterHorizontally
                                ) {
                                    Text("👣 Passos", fontSize = 10.sp, color = TextoSecundario)
                                    Text(
                                        text = "${resumoSaude.passosHoje}",
                                        fontWeight = FontWeight.Black,
                                        fontSize = 15.sp,
                                        color = VerdeEsmeralda
                                    )
                                }
                            }

                            Surface(
                                shape = RoundedCornerShape(12.dp),
                                color = SuperficieElevada,
                                modifier = Modifier.weight(1f)
                            ) {
                                Column(
                                    modifier = Modifier.padding(10.dp),
                                    horizontalAlignment = Alignment.CenterHorizontally
                                ) {
                                    Text("🔥 Ativas", fontSize = 10.sp, color = TextoSecundario)
                                    Text(
                                        text = "${resumoSaude.caloriasAtivasKcal} kcal",
                                        fontWeight = FontWeight.Black,
                                        fontSize = 15.sp,
                                        color = AmbarDestaque
                                    )
                                }
                            }

                            Surface(
                                shape = RoundedCornerShape(12.dp),
                                color = SuperficieElevada,
                                modifier = Modifier.weight(1f)
                            ) {
                                Column(
                                    modifier = Modifier.padding(10.dp),
                                    horizontalAlignment = Alignment.CenterHorizontally
                                ) {
                                    Text("❤️ Pulso", fontSize = 10.sp, color = TextoSecundario)
                                    Text(
                                        text = if (resumoSaude.ultimoBatimentoBpm != null) "${resumoSaude.ultimoBatimentoBpm} bpm" else "-- bpm",
                                        fontWeight = FontWeight.Black,
                                        fontSize = 15.sp,
                                        color = VermelhoAlerta
                                    )
                                }
                            }

                            Surface(
                                shape = RoundedCornerShape(12.dp),
                                color = SuperficieElevada,
                                modifier = Modifier.weight(1f)
                            ) {
                                Column(
                                    modifier = Modifier.padding(10.dp),
                                    horizontalAlignment = Alignment.CenterHorizontally
                                ) {
                                    Text("😴 Sono", fontSize = 10.sp, color = TextoSecundario)
                                    Text(
                                        text = if (resumoSaude.horasSonoUltimaNoite > 0) "${resumoSaude.horasSonoUltimaNoite}h" else "--",
                                        fontWeight = FontWeight.Black,
                                        fontSize = 15.sp,
                                        color = CianoNeon
                                    )
                                }
                            }
                        }
                    } else {
                        Button(
                            onClick = {
                                if (resumoSaude.disponivelNoAparelho) {
                                    try {
                                        permissoesSaudeLauncher.launch(GerenciadorHealthConnect.PERMISSOES_SAUDE)
                                    } catch (_: Throwable) {
                                        GerenciadorHealthConnect.abrirConfiguracoesOuPlayStoreHealthConnect(contexto)
                                    }
                                } else {
                                    GerenciadorHealthConnect.abrirConfiguracoesOuPlayStoreHealthConnect(contexto)
                                }
                            },
                            shape = RoundedCornerShape(12.dp),
                            colors = ButtonDefaults.buttonColors(containerColor = VerdeEsmeralda),
                            modifier = Modifier.fillMaxWidth().height(44.dp)
                        ) {
                            Icon(Icons.Default.Favorite, contentDescription = null, modifier = Modifier.size(16.dp))
                            Spacer(modifier = Modifier.width(8.dp))
                            Text(
                                text = if (resumoSaude.precisaInstalarAppHealthConnect)
                                    "Instalar / Ativar Health Connect"
                                else
                                    "Conectar Google Fit & Smartwatch (Health Connect)",
                                fontWeight = FontWeight.Black,
                                fontSize = 12.sp
                            )
                        }
                    }
                }
            }
        }

        if (perfil?.accountRole == "trainer") {
            item {
                Surface(
                    shape = RoundedCornerShape(16.dp),
                    color = CianoNeon.copy(alpha = 0.14f),
                    modifier = Modifier
                        .fillMaxWidth()
                        .clickable { aoAbrirPersonalHub() }
                ) {
                    Row(
                        modifier = Modifier.padding(14.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.weight(1f)) {
                            Icon(Icons.Default.Groups, contentDescription = null, tint = CianoNeon, modifier = Modifier.size(28.dp))
                            Spacer(modifier = Modifier.width(12.dp))
                            Column {
                                Text(
                                    "Central do Personal Trainer (Multi-Alunos)",
                                    fontWeight = FontWeight.Black,
                                    fontSize = 14.sp,
                                    color = CianoNeon
                                )
                                Text(
                                    "Gerencie seus alunos, monte fichas e envie via WhatsApp",
                                    fontSize = 11.sp,
                                    color = TextoPrimario
                                )
                            }
                        }
                        Icon(Icons.Default.ChevronRight, contentDescription = null, tint = CianoNeon)
                    }
                }
            }
        }

        // KPIs de Treino
        item {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                Surface(
                    shape = RoundedCornerShape(16.dp),
                    color = SuperficieCard,
                    modifier = Modifier.weight(1f)
                ) {
                    Column(modifier = Modifier.padding(12.dp)) {
                        Text("Treinos Feitos", fontSize = 11.sp, color = TextoSecundario)
                        Text(
                            "${sessoes.size}",
                            fontSize = 22.sp,
                            fontWeight = FontWeight.Black,
                            color = VerdeEsmeralda
                        )
                        Text("Meta: ${perfil?.weeklyGoal ?: 5}x/sem", fontSize = 10.sp, color = TextoSecundario)
                    }
                }
                Surface(
                    shape = RoundedCornerShape(16.dp),
                    color = SuperficieCard,
                    modifier = Modifier.weight(1f)
                ) {
                    Column(modifier = Modifier.padding(12.dp)) {
                        Text("Volume Total", fontSize = 11.sp, color = TextoSecundario)
                        Text(
                            "$volumeTotalAcumulado kg",
                            fontSize = 22.sp,
                            fontWeight = FontWeight.Black,
                            color = CianoNeon
                        )
                        Text("Tonelagem acumulada", fontSize = 10.sp, color = TextoSecundario)
                    }
                }
            }
        }

        // Card Exclusivo: TREINO DO DIA
        item {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    "🔥 Treino do Dia ($nomeDiaHoje)",
                    fontWeight = FontWeight.Black,
                    fontSize = 16.sp,
                    color = VerdeEsmeralda
                )
                if (carregando) {
                    CircularProgressIndicator(modifier = Modifier.size(18.dp), strokeWidth = 2.dp)
                } else {
                    TextButton(onClick = aoAbrirPersonalHub) {
                        Text("Desempenho & Fichas", fontSize = 12.sp, color = CianoNeon)
                    }
                }
            }
        }

        if (treinoDoDia != null) {
            item {
                Surface(
                    shape = RoundedCornerShape(20.dp),
                    color = SuperficieCard,
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Column(modifier = Modifier.padding(18.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                        Column(modifier = Modifier.fillMaxWidth()) {
                            Text(
                                treinoDoDia.name,
                                fontWeight = FontWeight.Black,
                                fontSize = 18.sp,
                                color = VerdeEsmeraldaClaro
                            )
                            if (!treinoDoDia.description.isNullOrBlank()) {
                                Text(treinoDoDia.description, fontSize = 12.sp, color = TextoSecundario)
                            }
                            if (!treinoDoDia.dayOfWeek.isNullOrBlank()) {
                                Text(
                                    "📅 Programado: ${treinoDoDia.dayOfWeek}",
                                    fontSize = 11.sp,
                                    color = CianoNeon,
                                    fontWeight = FontWeight.Bold
                                )
                            }
                        }

                        if (treinoDoDia.items.isNotEmpty()) {
                            HorizontalDivider(color = BordaCard.copy(alpha = 0.5f))
                            treinoDoDia.items.forEach { item ->
                                Row(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .clickable(enabled = !item.exercise?.videoUrl.isNullOrBlank()) {
                                            exercicioVideoEmbutido = item.exercise
                                        }
                                        .padding(vertical = 2.dp),
                                    horizontalArrangement = Arrangement.SpaceBetween,
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    Row(
                                        verticalAlignment = Alignment.CenterVertically,
                                        modifier = Modifier.weight(1f)
                                    ) {
                                        if (!item.exercise?.videoUrl.isNullOrBlank()) {
                                            Icon(
                                                imageVector = Icons.Default.PlayCircle,
                                                contentDescription = "Assistir vídeo no app",
                                                tint = VerdeEsmeralda,
                                                modifier = Modifier.size(16.dp)
                                            )
                                            Spacer(modifier = Modifier.width(6.dp))
                                        }
                                        Text(
                                            text = item.exercise?.name ?: "Exercício",
                                            fontSize = 13.sp,
                                            color = TextoPrimario
                                        )
                                    }
                                    val pesoTxt = if ((item.targetWeightKg ?: 0.0) > 0) " (${item.targetWeightKg!!.toInt()}kg)" else ""
                                    Text(
                                        text = "${item.targetSets}x ${item.targetReps}$pesoTxt",
                                        fontSize = 12.sp,
                                        color = CianoNeon,
                                        fontWeight = FontWeight.Bold
                                    )
                                }
                            }
                        }

                        Spacer(modifier = Modifier.height(4.dp))

                        Button(
                            onClick = { aoIniciarTreinoDaFicha(treinoDoDia) },
                            shape = RoundedCornerShape(14.dp),
                            colors = ButtonDefaults.buttonColors(containerColor = VerdeEsmeralda),
                            modifier = Modifier.fillMaxWidth().height(50.dp)
                        ) {
                            Icon(Icons.Default.PlayArrow, contentDescription = null)
                            Spacer(modifier = Modifier.width(6.dp))
                            Text("Iniciar Treino do Dia (com Check-in IA)", fontWeight = FontWeight.Black, fontSize = 14.sp)
                        }
                    }
                }
            }
        }

        // Widget Diário Completo de Hidratação + Creatina + Pré-Treino + Pós-Treino
        item {
            Surface(
                shape = RoundedCornerShape(18.dp),
                color = SuperficieCard,
                modifier = Modifier.fillMaxWidth()
            ) {
                Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.weight(1f)) {
                            Icon(Icons.Default.WaterDrop, contentDescription = null, tint = CianoNeon)
                            Spacer(modifier = Modifier.width(6.dp))
                            Column {
                                Text(
                                    "Hidratação & Suplementos Hoje ($dataHojeBr)",
                                    fontWeight = FontWeight.Black,
                                    fontSize = 14.sp
                                )
                                Text(
                                    "Zera automaticamente todo dia às 00:00",
                                    fontSize = 10.sp,
                                    color = TextoSecundario
                                )
                            }
                        }
                        Text(
                            "${habitoHoje.waterMl} / ${habitoHoje.waterGoalMl} ml",
                            color = CianoNeon,
                            fontWeight = FontWeight.Black,
                            fontSize = 13.sp
                        )
                    }

                    LinearProgressIndicator(
                        progress = {
                            (habitoHoje.waterMl.toFloat() / habitoHoje.waterGoalMl.coerceAtLeast(1).toFloat()).coerceIn(0f, 1f)
                        },
                        modifier = Modifier.fillMaxWidth().height(8.dp).clip(RoundedCornerShape(4.dp)),
                        color = CianoNeon
                    )

                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        OutlinedButton(
                            onClick = {
                                salvarHabitoDoDia(
                                    (habitoHoje.waterMl - 250).coerceAtLeast(0),
                                    habitoHoje.creatineTaken,
                                    habitoHoje.preWorkoutTaken,
                                    habitoHoje.postWorkoutTaken
                                )
                            },
                            contentPadding = PaddingValues(horizontal = 8.dp, vertical = 6.dp),
                            modifier = Modifier.weight(0.85f)
                        ) {
                            Text("−250ml", fontSize = 11.sp, fontWeight = FontWeight.Bold)
                        }
                        FilledTonalButton(
                            onClick = {
                                salvarHabitoDoDia(
                                    habitoHoje.waterMl + 250,
                                    habitoHoje.creatineTaken,
                                    habitoHoje.preWorkoutTaken,
                                    habitoHoje.postWorkoutTaken
                                )
                                escopo.launch { GerenciadorHealthConnect.gravarAguaIngerida(contexto, 250) }
                            },
                            contentPadding = PaddingValues(horizontal = 8.dp, vertical = 6.dp),
                            modifier = Modifier.weight(1f)
                        ) {
                            Text("+250ml 💧", fontSize = 11.sp, fontWeight = FontWeight.Bold)
                        }
                        FilledTonalButton(
                            onClick = {
                                salvarHabitoDoDia(
                                    habitoHoje.waterMl + 500,
                                    habitoHoje.creatineTaken,
                                    habitoHoje.preWorkoutTaken,
                                    habitoHoje.postWorkoutTaken
                                )
                                escopo.launch { GerenciadorHealthConnect.gravarAguaIngerida(contexto, 500) }
                            },
                            contentPadding = PaddingValues(horizontal = 8.dp, vertical = 6.dp),
                            modifier = Modifier.weight(1f)
                        ) {
                            Text("+500ml 💧", fontSize = 11.sp, fontWeight = FontWeight.Bold)
                        }
                        if (habitoHoje.waterMl > 0) {
                            TextButton(
                                onClick = {
                                    salvarHabitoDoDia(
                                        0,
                                        habitoHoje.creatineTaken,
                                        habitoHoje.preWorkoutTaken,
                                        habitoHoje.postWorkoutTaken
                                    )
                                },
                                contentPadding = PaddingValues(horizontal = 6.dp)
                            ) {
                                Text("Zerar", fontSize = 11.sp, color = VermelhoAlerta, fontWeight = FontWeight.Bold)
                            }
                        }
                    }

                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        FilterChip(
                            selected = habitoHoje.creatineTaken,
                            onClick = {
                                salvarHabitoDoDia(
                                    habitoHoje.waterMl,
                                    !habitoHoje.creatineTaken,
                                    habitoHoje.preWorkoutTaken,
                                    habitoHoje.postWorkoutTaken
                                )
                            },
                            label = {
                                Text(
                                    if (habitoHoje.creatineTaken) "Creatina ✅" else "⚡ Creatina",
                                    fontSize = 11.sp,
                                    fontWeight = FontWeight.Bold
                                )
                            },
                            modifier = Modifier.weight(1f)
                        )

                        FilterChip(
                            selected = habitoHoje.preWorkoutTaken,
                            onClick = {
                                salvarHabitoDoDia(
                                    habitoHoje.waterMl,
                                    habitoHoje.creatineTaken,
                                    !habitoHoje.preWorkoutTaken,
                                    habitoHoje.postWorkoutTaken
                                )
                            },
                            label = {
                                Text(
                                    if (habitoHoje.preWorkoutTaken) "Pré-Treino ✅" else "🍌 Pré-Treino",
                                    fontSize = 11.sp,
                                    fontWeight = FontWeight.Bold
                                )
                            },
                            modifier = Modifier.weight(1f)
                        )

                        FilterChip(
                            selected = habitoHoje.postWorkoutTaken,
                            onClick = {
                                salvarHabitoDoDia(
                                    habitoHoje.waterMl,
                                    habitoHoje.creatineTaken,
                                    habitoHoje.preWorkoutTaken,
                                    !habitoHoje.postWorkoutTaken
                                )
                            },
                            label = {
                                Text(
                                    if (habitoHoje.postWorkoutTaken) "Pós/Whey ✅" else "🥤 Pós/Whey",
                                    fontSize = 11.sp,
                                    fontWeight = FontWeight.Bold
                                )
                            },
                            modifier = Modifier.weight(1f)
                        )
                    }
                }
            }
        }

        // MAPA CORPORAL 2D DE FADIGA & RECUPERAÇÃO MUSCULAR
        item {
            MapaCorporalFadigaCard(mapaStatus = mapaFadigaMuscular)
        }

        // Histórico Recente de Sessões
        if (sessoes.isNotEmpty()) {
            item {
                Spacer(modifier = Modifier.height(4.dp))
                Text("Últimos Treinos Concluídos", fontWeight = FontWeight.Black, fontSize = 16.sp)
            }
            items(sessoes.take(5), key = { it.id }) { sessao ->
                Surface(
                    shape = RoundedCornerShape(14.dp),
                    color = SuperficieCard,
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Row(
                        modifier = Modifier.padding(14.dp),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text(sessao.title, fontWeight = FontWeight.Bold, fontSize = 14.sp)
                            Text(
                                "${sessao.durationMinutes ?: 45} min • ${sessao.feeling ?: "Ótimo 🔥"}",
                                fontSize = 11.sp,
                                color = TextoSecundario
                            )
                        }
                        Text(
                            "${sessao.totalVolumeKg.toInt()} kg",
                            fontWeight = FontWeight.Black,
                            fontSize = 15.sp,
                            color = VerdeEsmeralda
                        )
                    }
                }
            }
        }
    }
}
