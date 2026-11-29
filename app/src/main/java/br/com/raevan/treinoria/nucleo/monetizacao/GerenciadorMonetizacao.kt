package br.com.raevan.treinoria.nucleo.monetizacao

import android.content.Context
import android.content.Intent
import android.content.SharedPreferences
import android.net.Uri
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.viewinterop.AndroidView
import com.google.android.gms.ads.AdListener
import com.google.android.gms.ads.AdRequest
import com.google.android.gms.ads.AdSize
import com.google.android.gms.ads.AdView
import com.google.android.gms.ads.LoadAdError
import br.com.raevan.treinoria.dados.remoto.dto.PerfilDto
import br.com.raevan.treinoria.nucleo.tema.*
import kotlinx.coroutines.delay
import java.time.LocalDate
import java.time.temporal.ChronoUnit

object GerenciadorMonetizacao {
    private const val PREFS_NAME = "treinoria_monetizacao_freemium"
    private const val KEY_DATA_ULTIMO_RESET = "data_ultimo_reset"
    private const val KEY_DATA_INICIO_TRIAL_7D = "data_inicio_trial_pro_7d"
    private const val KEY_USOS_CAMERA_HOJE = "usos_camera_ia_hoje"
    private const val KEY_BONUS_CAMERA_HOJE = "bonus_camera_ia_hoje"
    private const val KEY_USOS_NUTRICAO_HOJE = "usos_nutricao_ia_hoje"
    private const val KEY_BONUS_NUTRICAO_HOJE = "bonus_nutricao_ia_hoje"
    private const val KEY_BONUS_FICHAS_HOJE = "bonus_fichas_ia_hoje"
    private const val KEY_OVERRIDE_PRO_LOCAL = "override_pro_local"

    const val DIAS_TRIAL_GRATIS_PRO = 7
    const val LIMITE_BASE_CAMERA_FREE = 1
    const val LIMITE_BASE_NUTRICAO_FREE = 2
    const val LIMITE_BASE_FICHAS_FREE = 2
    const val BONUS_REWARDED_PADRAO = 2

    const val URL_CHECKOUT_PRO = "https://treinoria.raevan.com.br"

    private fun prefs(context: Context): SharedPreferences {
        val sp = context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
        garantirResetDiario(sp)
        return sp
    }

    private fun garantirResetDiario(sp: SharedPreferences) {
        val hoje = LocalDate.now().toString()
        val salvo = sp.getString(KEY_DATA_ULTIMO_RESET, null)
        val inicioTrial = sp.getString(KEY_DATA_INICIO_TRIAL_7D, null)
        if (salvo != hoje || inicioTrial == null) {
            val editor = sp.edit()
            if (inicioTrial == null) {
                // Todo usuário já recebe automaticamente 7 dias grátis do PRO com acesso total à IA!
                editor.putString(KEY_DATA_INICIO_TRIAL_7D, hoje)
            }
            if (salvo != hoje) {
                editor
                    .putString(KEY_DATA_ULTIMO_RESET, hoje)
                    .putInt(KEY_USOS_CAMERA_HOJE, 0)
                    .putInt(KEY_BONUS_CAMERA_HOJE, 0)
                    .putInt(KEY_USOS_NUTRICAO_HOJE, 0)
                    .putInt(KEY_BONUS_NUTRICAO_HOJE, 0)
                    .putInt(KEY_BONUS_FICHAS_HOJE, 0)
            }
            editor.apply()
        }
    }

    /**
     * Ativa ou renova os 7 dias grátis do TreinorIA PRO com acesso liberado a todos os recursos de IA.
     */
    fun definirOverrideProLocal(context: Context, ativo: Boolean) {
        prefs(context).edit().putBoolean(KEY_OVERRIDE_PRO_LOCAL, ativo).apply()
    }

    fun ativarSeteDiasGratisPro(context: Context) {
        val sp = prefs(context)
        sp.edit()
            .putString(KEY_DATA_INICIO_TRIAL_7D, LocalDate.now().toString())
            .apply()
    }

    /**
     * Calcula quantos dias restam do Teste Grátis de 7 Dias do PRO (com acesso total à IA).
     * Retorna um valor entre 1 e 7 se estiver ativo, ou 0 se já tiver expirado.
     */
    fun diasRestantesTrialPro(
        perfil: PerfilDto? = null,
        context: Context? = null
    ): Int {
        val hoje = LocalDate.now()

        // 1. Verifica trialEndsAt remoto do perfil (se existir e estiver no futuro)
        val trialEndsIso = perfil?.trialEndsAt?.take(10)
        if (!trialEndsIso.isNullOrBlank()) {
            try {
                val dataFimRemota = LocalDate.parse(trialEndsIso)
                val diff = ChronoUnit.DAYS.between(hoje, dataFimRemota).toInt() + 1
                if (diff > 0) {
                    return diff.coerceAtMost(DIAS_TRIAL_GRATIS_PRO)
                }
            } catch (_: Throwable) {}
        }

        // 2. Verifica os 7 dias grátis locais no dispositivo
        if (context != null) {
            try {
                val sp = prefs(context)
                val inicioStr = sp.getString(KEY_DATA_INICIO_TRIAL_7D, null) ?: hoje.toString()
                val dataInicio = LocalDate.parse(inicioStr.take(10))
                val diasPassados = ChronoUnit.DAYS.between(dataInicio, hoje).toInt().coerceAtLeast(0)
                val restantes = DIAS_TRIAL_GRATIS_PRO - diasPassados
                if (restantes > 0) {
                    return restantes.coerceIn(1, DIAS_TRIAL_GRATIS_PRO)
                }
            } catch (_: Throwable) {
                return DIAS_TRIAL_GRATIS_PRO
            }
        }
        return 0
    }

    fun ehAssinanteProDefinitivo(
        subscriptionStatus: String?,
        subscriptionPlan: String?,
        accountRole: String?,
        context: Context? = null
    ): Boolean {
        if (context != null) {
            val overrideLocal = try {
                context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
                    .getBoolean(KEY_OVERRIDE_PRO_LOCAL, false)
            } catch (_: Throwable) {
                false
            }
            if (overrideLocal) return true
        }

        val status = (subscriptionStatus ?: "").trim().lowercase()
        val plano = (subscriptionPlan ?: "").trim().lowercase()
        val role = (accountRole ?: "").trim().lowercase()

        if (status == "active") return true
        if (role == "trainer" || role == "gym" || role == "admin") return true
        if (
            plano.contains("pro") ||
            plano.contains("vip") ||
            plano.contains("premium") ||
            plano.contains("personal")
        ) {
            return true
        }
        return false
    }

    /**
     * Verifica se o usuário tem acesso PRO / Sem Anúncios e IA Ilimitada:
     * - Assinatura PRO ativa / Personal Trainer
     * - OU está dentro dos 7 Dias Grátis do PRO (com acesso total à IA liberado!)
     */
    fun ehUsuarioPro(perfil: PerfilDto?, context: Context? = null): Boolean {
        if (
            ehAssinanteProDefinitivo(
                subscriptionStatus = perfil?.subscriptionStatus,
                subscriptionPlan = perfil?.subscriptionPlan,
                accountRole = perfil?.accountRole,
                context = context
            )
        ) {
            return true
        }
        return diasRestantesTrialPro(perfil = perfil, context = context) > 0
    }

    fun ehUsuarioPro(
        subscriptionStatus: String?,
        subscriptionPlan: String?,
        accountRole: String?,
        context: Context? = null
    ): Boolean {
        if (
            ehAssinanteProDefinitivo(
                subscriptionStatus = subscriptionStatus,
                subscriptionPlan = subscriptionPlan,
                accountRole = accountRole,
                context = context
            )
        ) {
            return true
        }
        return diasRestantesTrialPro(perfil = null, context = context) > 0
    }

    // =========================================================================
    // 1. CÂMERA BIOMECÂNICA 3D (COACH IA AO VIVO) — 1 SESSÃO GRATUITA / DIA
    // =========================================================================
    fun obterUsosCameraIaHoje(context: Context): Int {
        return prefs(context).getInt(KEY_USOS_CAMERA_HOJE, 0)
    }

    fun obterLimiteDiarioCameraIa(context: Context): Int {
        val bonus = prefs(context).getInt(KEY_BONUS_CAMERA_HOJE, 0)
        return LIMITE_BASE_CAMERA_FREE + bonus
    }

    fun obterRestantesCameraIa(context: Context, isPro: Boolean): Int {
        if (isPro) return 999
        val limite = obterLimiteDiarioCameraIa(context)
        val usados = obterUsosCameraIaHoje(context)
        return (limite - usados).coerceAtLeast(0)
    }

    fun podeUsarCameraIa(context: Context, isPro: Boolean): Boolean {
        if (isPro) return true
        return obterUsosCameraIaHoje(context) < obterLimiteDiarioCameraIa(context)
    }

    fun registrarUsoCameraIa(context: Context) {
        val sp = prefs(context)
        val atual = sp.getInt(KEY_USOS_CAMERA_HOJE, 0)
        sp.edit().putInt(KEY_USOS_CAMERA_HOJE, atual + 1).apply()
    }

    fun liberarRecompensaCameraIa(context: Context, usosExtras: Int = BONUS_REWARDED_PADRAO) {
        val sp = prefs(context)
        val atual = sp.getInt(KEY_BONUS_CAMERA_HOJE, 0)
        sp.edit().putInt(KEY_BONUS_CAMERA_HOJE, atual + usosExtras.coerceAtLeast(1)).apply()
    }

    // =========================================================================
    // 2. NUTRIÇÃO IA (ANÁLISE DE REFEIÇÃO POR IA) — 2 ANÁLISES GRATUITAS / DIA
    // =========================================================================
    fun obterUsosNutricaoIaHoje(context: Context): Int {
        return prefs(context).getInt(KEY_USOS_NUTRICAO_HOJE, 0)
    }

    fun obterLimiteDiarioNutricaoIa(context: Context): Int {
        val bonus = prefs(context).getInt(KEY_BONUS_NUTRICAO_HOJE, 0)
        return LIMITE_BASE_NUTRICAO_FREE + bonus
    }

    fun obterRestantesNutricaoIa(context: Context, isPro: Boolean): Int {
        if (isPro) return 999
        val limite = obterLimiteDiarioNutricaoIa(context)
        val usados = obterUsosNutricaoIaHoje(context)
        return (limite - usados).coerceAtLeast(0)
    }

    fun podeUsarNutricaoIa(context: Context, isPro: Boolean): Boolean {
        if (isPro) return true
        return obterUsosNutricaoIaHoje(context) < obterLimiteDiarioNutricaoIa(context)
    }

    fun registrarUsoNutricaoIa(context: Context) {
        val sp = prefs(context)
        val atual = sp.getInt(KEY_USOS_NUTRICAO_HOJE, 0)
        sp.edit().putInt(KEY_USOS_NUTRICAO_HOJE, atual + 1).apply()
    }

    fun liberarRecompensaNutricaoIa(context: Context, usosExtras: Int = BONUS_REWARDED_PADRAO) {
        val sp = prefs(context)
        val atual = sp.getInt(KEY_BONUS_NUTRICAO_HOJE, 0)
        sp.edit().putInt(KEY_BONUS_NUTRICAO_HOJE, atual + usosExtras.coerceAtLeast(1)).apply()
    }

    // =========================================================================
    // 3. CONSTRUTOR DE TREINOS IA — ATÉ 2 FICHAS ATIVAS NO PLANO FREE
    // =========================================================================
    fun obterLimiteFichasFree(context: Context): Int {
        val bonus = prefs(context).getInt(KEY_BONUS_FICHAS_HOJE, 0)
        return LIMITE_BASE_FICHAS_FREE + bonus
    }

    fun podeUsarConstrutorFichasIa(context: Context, isPro: Boolean, qtdFichasAtivas: Int): Boolean {
        if (isPro) return true
        return qtdFichasAtivas < obterLimiteFichasFree(context)
    }

    fun liberarRecompensaConstrutorIa(context: Context, fichasExtras: Int = BONUS_REWARDED_PADRAO) {
        val sp = prefs(context)
        val atual = sp.getInt(KEY_BONUS_FICHAS_HOJE, 0)
        sp.edit().putInt(KEY_BONUS_FICHAS_HOJE, atual + fichasExtras.coerceAtLeast(1)).apply()
    }

    // =========================================================================
    // ABERTURA DE CHECKOUT / UPGRADE TREINORIA PRO
    // =========================================================================
    fun abrirCheckoutUpgradePro(context: Context) {
        try {
            val intent = Intent(Intent.ACTION_VIEW, Uri.parse(URL_CHECKOUT_PRO)).apply {
                addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            }
            context.startActivity(intent)
        } catch (_: Throwable) {}
    }
}

private data class AnuncioPatrocinadoItem(
    val titulo: String,
    val subtitulo: String,
    val cta: String
)

private val ANUNCIOS_FALLBACK_NATIVOS = listOf(
    AnuncioPatrocinadoItem(
        titulo = "TreinorIA PRO 👑 • Sem Anúncios & IA Ilimitada",
        subtitulo = "Câmera Biomecânica 3D, Scanner Nutricional IA e Fichas ilimitadas todos os dias.",
        cta = "Assinar PRO"
    ),
    AnuncioPatrocinadoItem(
        titulo = "Whey + Creatina Pura • Parceiro Oficial TreinorIA",
        subtitulo = "Bata sua meta diária de proteína com desconto exclusivo para atletas do app.",
        cta = "Ver Oferta"
    ),
    AnuncioPatrocinadoItem(
        titulo = "Desbloqueie o Coach Biomecânico 3D Ilimitado",
        subtitulo = "Contagem automática de repetições por visão computacional sem limites diários.",
        cta = "Seja PRO"
    )
)

/**
 * Badge compacto indicando o status do plano atual:
 * - "PRO 👑" (assinante PRO ativo)
 * - "PRO • 7 DIAS GRÁTIS (Xd) 👑" (teste grátis de 7 dias com IA liberada)
 * - "FREE • 7d PRO Grátis" (plano gratuito)
 */
@Composable
fun BadgePlanoAssinatura(
    isPro: Boolean,
    diasTrialRestantes: Int = 0,
    onClick: () -> Unit = {},
    modifier: Modifier = Modifier
) {
    val emTrial7d = isPro && diasTrialRestantes > 0
    val corDestaque = when {
        emTrial7d -> VerdeEsmeralda
        isPro -> AmbarDestaque
        else -> CianoNeon
    }
    val textoBadge = when {
        emTrial7d -> "PRO • 7 DIAS GRÁTIS (${diasTrialRestantes}d) 👑"
        isPro -> "PRO 👑"
        else -> "FREE • Testar 7d PRO"
    }

    Surface(
        shape = RoundedCornerShape(8.dp),
        color = if (isPro) corDestaque.copy(alpha = 0.18f) else SuperficieElevada,
        modifier = modifier
            .border(
                width = 1.dp,
                color = if (isPro) corDestaque.copy(alpha = 0.6f) else BordaCard,
                shape = RoundedCornerShape(8.dp)
            )
            .clickable { onClick() }
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 8.dp, vertical = 3.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(4.dp)
        ) {
            Icon(
                imageVector = if (isPro) Icons.Default.WorkspacePremium else Icons.Default.Bolt,
                contentDescription = null,
                tint = corDestaque,
                modifier = Modifier.size(12.dp)
            )
            Text(
                text = textoBadge,
                fontSize = 10.sp,
                fontWeight = FontWeight.Black,
                color = if (isPro) corDestaque else TextoPrimario
            )
        }
    }
}

/**
 * Banner compacto no rodapé/topo para usuários Free com tag "PATROCINADO • AD" +
 * oferta de teste/assinatura TreinorIA PRO e fallback visual nativo (nunca crashea sem rede).
 */
@Composable
fun BannerAnuncioFreemium(
    isPro: Boolean,
    onUpgradeClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    if (isPro) return

    var admobBannerCarregado by remember { mutableStateOf(false) }
    var indiceAnuncio by remember { mutableStateOf(0) }
    LaunchedEffect(Unit) {
        while (true) {
            delay(12_000)
            indiceAnuncio = (indiceAnuncio + 1) % ANUNCIOS_FALLBACK_NATIVOS.size
        }
    }
    val anuncioAtual = ANUNCIOS_FALLBACK_NATIVOS[indiceAnuncio]

    Column(
        modifier = modifier.fillMaxWidth(),
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        // AdView oficial do Google AdMob (ca-app-pub-6971120051021822/2896828204)
        AndroidView(
            modifier = Modifier
                .fillMaxWidth()
                .height(if (admobBannerCarregado) 52.dp else 1.dp),
            factory = { ctx ->
                AdView(ctx).apply {
                    setAdSize(AdSize.BANNER)
                    adUnitId = GerenciadorPlayBilling.ADMOB_BANNER_UNIT_ID
                    adListener = object : AdListener() {
                        override fun onAdLoaded() {
                            admobBannerCarregado = true
                        }

                        override fun onAdFailedToLoad(error: LoadAdError) {
                            admobBannerCarregado = false
                        }
                    }
                    try {
                        loadAd(AdRequest.Builder().build())
                    } catch (_: Throwable) {
                        admobBannerCarregado = false
                    }
                }
            }
        )

        if (!admobBannerCarregado) {
            Surface(
                shape = RoundedCornerShape(14.dp),
                color = SuperficieCard,
                modifier = Modifier
                    .fillMaxWidth()
                    .border(1.dp, AmbarDestaque.copy(alpha = 0.40f), RoundedCornerShape(14.dp))
                    .clickable { onUpgradeClick() }
            ) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 12.dp, vertical = 8.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Column(
                        modifier = Modifier.weight(1f),
                        verticalArrangement = Arrangement.spacedBy(2.dp)
                    ) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(6.dp)
                        ) {
                            Surface(
                                shape = RoundedCornerShape(4.dp),
                                color = AmbarDestaque.copy(alpha = 0.22f)
                            ) {
                                Text(
                                    text = "PATROCINADO • AD",
                                    fontSize = 8.sp,
                                    fontWeight = FontWeight.Black,
                                    color = AmbarDestaque,
                                    modifier = Modifier.padding(horizontal = 5.dp, vertical = 1.dp)
                                )
                            }
                            Text(
                                text = "Google AdMob / TreinorIA Ads",
                                fontSize = 9.sp,
                                color = TextoSecundario,
                                maxLines = 1
                            )
                        }
                        Text(
                            text = anuncioAtual.titulo,
                            fontWeight = FontWeight.Black,
                            fontSize = 12.sp,
                            color = TextoPrimario,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                        Text(
                            text = anuncioAtual.subtitulo,
                            fontSize = 10.sp,
                            color = TextoSecundario,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }

                    Spacer(modifier = Modifier.width(8.dp))

                    Button(
                        onClick = onUpgradeClick,
                        shape = RoundedCornerShape(10.dp),
                        colors = ButtonDefaults.buttonColors(containerColor = AmbarDestaque),
                        contentPadding = PaddingValues(horizontal = 10.dp, vertical = 6.dp),
                        modifier = Modifier.height(32.dp)
                    ) {
                        Text(
                            text = anuncioAtual.cta,
                            fontSize = 10.sp,
                            fontWeight = FontWeight.Black,
                            color = FundoAcademia
                        )
                    }
                }
            }
        }
    }
}

/**
 * Modal de Limite Diário do Plano Gratuito (Freemium) com:
 * - Contador de Anúncio Premiado (Rewarded Ad) com barra de progresso e liberação imediata de +2 usos gratuitos
 * - Botão de Upgrade para o TreinorIA PRO (remove anúncios e libera IA ilimitada)
 */
@Composable
fun DialogoLimiteFreemium(
    recursoNome: String,
    descricaoLimite: String,
    onAssistirAnuncioRewarded: () -> Unit,
    onAssinarPro: () -> Unit,
    onFechar: () -> Unit
) {
    val contexto = LocalContext.current
    val duracaoTotalSegundos = 5
    var assistindoAnuncio by remember { mutableStateOf(false) }
    var segundosRestantes by remember { mutableStateOf(duracaoTotalSegundos) }
    var recompensaPronta by remember { mutableStateOf(false) }

    LaunchedEffect(assistindoAnuncio) {
        if (assistindoAnuncio && !recompensaPronta) {
            segundosRestantes = duracaoTotalSegundos
            while (segundosRestantes > 0) {
                delay(1_000)
                segundosRestantes -= 1
            }
            recompensaPronta = true
        }
    }

    AlertDialog(
        onDismissRequest = {
            if (!assistindoAnuncio || recompensaPronta) {
                onFechar()
            }
        },
        icon = {
            Box(
                modifier = Modifier
                    .size(48.dp)
                    .clip(CircleShape)
                    .background(AmbarDestaque.copy(alpha = 0.18f)),
                contentAlignment = Alignment.Center
            ) {
                Icon(
                    imageVector = if (recompensaPronta) Icons.Default.CardGiftcard else Icons.Default.WorkspacePremium,
                    contentDescription = null,
                    tint = if (recompensaPronta) VerdeEsmeralda else AmbarDestaque,
                    modifier = Modifier.size(28.dp)
                )
            }
        },
        title = {
            Text(
                text = if (recompensaPronta) {
                    "🎁 Recompensa Desbloqueada!"
                } else if (assistindoAnuncio) {
                    "📺 Anúncio Premiado (${segundosRestantes}s)"
                } else {
                    "⚡ Limite Diário Free: $recursoNome"
                },
                fontWeight = FontWeight.Black,
                fontSize = 17.sp
            )
        },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                Text(
                    text = descricaoLimite,
                    fontSize = 13.sp,
                    color = TextoPrimario
                )

                // Card do Anúncio Premiado (Rewarded Ad)
                Surface(
                    shape = RoundedCornerShape(14.dp),
                    color = FundoAcademia,
                    modifier = Modifier
                        .fillMaxWidth()
                        .border(
                            width = 1.dp,
                            color = if (recompensaPronta) VerdeEsmeralda else CianoNeon.copy(alpha = 0.5f),
                            shape = RoundedCornerShape(14.dp)
                        )
                ) {
                    Column(
                        modifier = Modifier.padding(12.dp),
                        verticalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Surface(
                                shape = RoundedCornerShape(4.dp),
                                color = CianoNeon.copy(alpha = 0.2f)
                            ) {
                                Text(
                                    text = "REWARDED AD • BÔNUS GRÁTIS",
                                    fontSize = 9.sp,
                                    fontWeight = FontWeight.Black,
                                    color = CianoNeon,
                                    modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp)
                                )
                            }
                            if (assistindoAnuncio && !recompensaPronta) {
                                Text(
                                    text = "Aguarde ${segundosRestantes}s...",
                                    fontSize = 11.sp,
                                    fontWeight = FontWeight.Bold,
                                    color = AmbarDestaque
                                )
                            }
                        }

                        if (!assistindoAnuncio && !recompensaPronta) {
                            Text(
                                text = "Assista a um vídeo curto patrocinado para liberar +2 usos gratuitos de $recursoNome hoje!",
                                fontSize = 12.sp,
                                color = TextoSecundario
                            )
                            Button(
                                onClick = {
                                    val exibiuAdMob = GerenciadorPlayBilling.exibirRewardedAdSeDisponivel(contexto) {
                                        recompensaPronta = true
                                        onAssistirAnuncioRewarded()
                                    }
                                    if (!exibiuAdMob) {
                                        assistindoAnuncio = true
                                    }
                                },
                                shape = RoundedCornerShape(10.dp),
                                colors = ButtonDefaults.buttonColors(containerColor = CianoNeon),
                                modifier = Modifier.fillMaxWidth()
                            ) {
                                Icon(
                                    imageVector = Icons.Default.PlayCircleFilled,
                                    contentDescription = null,
                                    tint = FundoAcademia,
                                    modifier = Modifier.size(18.dp)
                                )
                                Spacer(modifier = Modifier.width(6.dp))
                                Text(
                                    text = "Assistir Anúncio Premiado (+2 Usos)",
                                    fontWeight = FontWeight.Black,
                                    fontSize = 12.sp,
                                    color = FundoAcademia
                                )
                            }
                        } else if (assistindoAnuncio && !recompensaPronta) {
                            Text(
                                text = "🏋️ TreinorIA PRO: Biomecânica 3D em Tempo Real, Scanner Nutricional Gemini Vision e Prescrição de Treinos Sem Limites!",
                                fontSize = 12.sp,
                                fontWeight = FontWeight.Bold,
                                color = TextoPrimario
                            )
                            val progresso = (duracaoTotalSegundos - segundosRestantes).toFloat() / duracaoTotalSegundos.toFloat()
                            LinearProgressIndicator(
                                progress = { progresso.coerceIn(0f, 1f) },
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .height(8.dp)
                                    .clip(RoundedCornerShape(4.dp)),
                                color = CianoNeon,
                                trackColor = SuperficieElevada
                            )
                        } else {
                            Text(
                                text = "✅ Vídeo concluído! Seus +2 usos extras de hoje estão prontos.",
                                fontSize = 12.sp,
                                fontWeight = FontWeight.Bold,
                                color = VerdeEsmeraldaClaro
                            )
                            Button(
                                onClick = {
                                    onAssistirAnuncioRewarded()
                                },
                                shape = RoundedCornerShape(10.dp),
                                colors = ButtonDefaults.buttonColors(containerColor = VerdeEsmeralda),
                                modifier = Modifier.fillMaxWidth()
                            ) {
                                Icon(
                                    imageVector = Icons.Default.CheckCircle,
                                    contentDescription = null,
                                    tint = FundoAcademia,
                                    modifier = Modifier.size(18.dp)
                                )
                                Spacer(modifier = Modifier.width(6.dp))
                                Text(
                                    text = "Recompensa Liberada! +2 Usos Gratuitos",
                                    fontWeight = FontWeight.Black,
                                    fontSize = 12.sp,
                                    color = FundoAcademia
                                )
                            }
                        }
                    }
                }

                // Card de Upgrade PRO + 7 Dias Grátis com Acesso Total à IA
                Surface(
                    shape = RoundedCornerShape(14.dp),
                    color = AmbarDestaque.copy(alpha = 0.12f),
                    modifier = Modifier
                        .fillMaxWidth()
                        .border(1.dp, AmbarDestaque.copy(alpha = 0.45f), RoundedCornerShape(14.dp))
                ) {
                    Column(
                        modifier = Modifier.padding(12.dp),
                        verticalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        Text(
                            text = "👑 TreinorIA PRO • 7 Dias Grátis com IA Liberada",
                            fontWeight = FontWeight.Black,
                            fontSize = 13.sp,
                            color = AmbarDestaque
                        )
                        Text(
                            text = "• 7 dias grátis com acesso total à IA\n• Câmera Biomecânica 3D ilimitada\n• Scanner Nutricional IA ilimitado\n• Construtor de Fichas IA sem limite & Zero Anúncios",
                            fontSize = 11.sp,
                            color = TextoPrimario
                        )
                        Button(
                            onClick = {
                                GerenciadorMonetizacao.ativarSeteDiasGratisPro(contexto)
                                onAssistirAnuncioRewarded()
                            },
                            shape = RoundedCornerShape(10.dp),
                            colors = ButtonDefaults.buttonColors(containerColor = VerdeEsmeralda),
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Icon(
                                imageVector = Icons.Default.AutoAwesome,
                                contentDescription = null,
                                tint = FundoAcademia,
                                modifier = Modifier.size(17.dp)
                            )
                            Spacer(modifier = Modifier.width(6.dp))
                            Text(
                                text = "🎁 Ativar 7 Dias Grátis do PRO (IA Liberada)",
                                fontWeight = FontWeight.Black,
                                fontSize = 12.sp,
                                color = FundoAcademia
                            )
                        }
                        OutlinedButton(
                            onClick = {
                                GerenciadorPlayBilling.iniciarAssinaturaPro(contexto) {
                                    onAssistirAnuncioRewarded()
                                }
                                onAssinarPro()
                            },
                            shape = RoundedCornerShape(10.dp),
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Icon(
                                imageVector = Icons.Default.WorkspacePremium,
                                contentDescription = null,
                                tint = AmbarDestaque,
                                modifier = Modifier.size(17.dp)
                            )
                            Spacer(modifier = Modifier.width(6.dp))
                            Text(
                                text = "Assinar TreinorIA PRO Definitivo",
                                fontWeight = FontWeight.Black,
                                fontSize = 12.sp,
                                color = AmbarDestaque
                            )
                        }
                    }
                }
            }
        },
        confirmButton = {},
        dismissButton = {
            if (!assistindoAnuncio || recompensaPronta) {
                TextButton(onClick = onFechar) {
                    Text("Fechar", color = TextoSecundario)
                }
            }
        }
    )
}
