package br.com.raevan.treinoria.nucleo.monetizacao

import android.content.Context
import android.content.Intent
import android.content.SharedPreferences
import android.net.Uri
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
import java.time.LocalDate
import java.time.temporal.ChronoUnit

object GerenciadorMonetizacao {
    private const val PREFS_NAME = "treinoria_monetizacao_prod"
    private const val KEY_DATA_ULTIMO_RESET = "data_ultimo_reset"
    private const val KEY_USOS_CAMERA_HOJE = "usos_camera_ia_hoje"
    private const val KEY_BONUS_CAMERA_HOJE = "bonus_camera_ia_hoje"
    private const val KEY_USOS_NUTRICAO_HOJE = "usos_nutricao_ia_hoje"
    private const val KEY_BONUS_NUTRICAO_HOJE = "bonus_nutricao_ia_hoje"
    private const val KEY_BONUS_FICHAS_HOJE = "bonus_fichas_ia_hoje"
    private const val KEY_ASSINATURA_PLAY_ATIVA = "assinatura_google_play_ativa"

    const val DIAS_TRIAL_GRATIS_PRO = 7
    const val LIMITE_BASE_CAMERA_FREE = 1
    const val LIMITE_BASE_NUTRICAO_FREE = 2
    const val LIMITE_BASE_FICHAS_FREE = 2
    const val BONUS_REWARDED_PADRAO = 2

    const val URL_CHECKOUT_PRO = "https://play.google.com/store/apps/details?id=br.com.raevan.treinoria"

    private fun prefs(context: Context): SharedPreferences {
        val sp = context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
        garantirResetDiario(sp)
        return sp
    }

    private fun garantirResetDiario(sp: SharedPreferences) {
        val hoje = LocalDate.now().toString()
        val salvo = sp.getString(KEY_DATA_ULTIMO_RESET, null)
        if (salvo != hoje) {
            sp.edit()
                .putString(KEY_DATA_ULTIMO_RESET, hoje)
                .putInt(KEY_USOS_CAMERA_HOJE, 0)
                .putInt(KEY_BONUS_CAMERA_HOJE, 0)
                .putInt(KEY_USOS_NUTRICAO_HOJE, 0)
                .putInt(KEY_BONUS_NUTRICAO_HOJE, 0)
                .putInt(KEY_BONUS_FICHAS_HOJE, 0)
                .apply()
        }
    }

    fun definirAssinaturaPlayAtiva(context: Context, ativa: Boolean) {
        prefs(context).edit().putBoolean(KEY_ASSINATURA_PLAY_ATIVA, ativa).apply()
    }

    /**
     * Retorna os dias restantes de trial apenas se houver um trial ativo registrado no servidor (Supabase).
     */
    fun diasRestantesTrialPro(
        perfil: PerfilDto? = null,
        @Suppress("UNUSED_PARAMETER") context: Context? = null
    ): Int {
        val hoje = LocalDate.now()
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
        return 0
    }

    fun ehAssinanteProDefinitivo(
        subscriptionStatus: String?,
        subscriptionPlan: String?,
        accountRole: String?,
        context: Context? = null
    ): Boolean {
        if (context != null) {
            val playAtiva = try {
                context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
                    .getBoolean(KEY_ASSINATURA_PLAY_ATIVA, false)
            } catch (_: Throwable) {
                false
            }
            if (playAtiva) return true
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
        return false
    }

    // 1. CÂMERA BIOMECÂNICA 3D (1 SESSÃO GRATUITA / DIA NO PLANO FREE)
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

    // 2. NUTRIÇÃO IA (2 ANÁLISES GRATUITAS / DIA NO PLANO FREE)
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

    // 3. CONSTRUTOR DE TREINOS IA (ATÉ 2 FICHAS ATIVAS NO PLANO FREE)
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

    fun abrirCheckoutUpgradePro(context: Context) {
        try {
            val intent = Intent(Intent.ACTION_VIEW, Uri.parse(URL_CHECKOUT_PRO)).apply {
                addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            }
            context.startActivity(intent)
        } catch (_: Throwable) {}
    }
}

@Composable
fun BadgePlanoAssinatura(
    isPro: Boolean,
    diasTrialRestantes: Int = 0,
    onClick: () -> Unit = {},
    modifier: Modifier = Modifier
) {
    val corDestaque = if (isPro) AmbarDestaque else CianoNeon
    val textoBadge = when {
        isPro && diasTrialRestantes > 0 -> "PRO (${diasTrialRestantes}d) 👑"
        isPro -> "PRO 👑"
        else -> "FREE • Seja PRO"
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
                color = if (isPro) corDestaque else TextoPrimario,
                maxLines = 1,
                softWrap = false,
                overflow = TextOverflow.Ellipsis
            )
        }
    }
}

/**
 * Banner oficial Google AdMob (ca-app-pub-6971120051021822/2896828204) + CTA de Assinatura PRO na Google Play.
 */
@Composable
fun BannerAnuncioFreemium(
    isPro: Boolean,
    onUpgradeClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    if (isPro) return

    var admobBannerCarregado by remember { mutableStateOf(false) }

    Column(
        modifier = modifier.fillMaxWidth(),
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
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
                        Text(
                            text = "TreinorIA PRO 👑 • 7 Dias Grátis na Google Play",
                            fontWeight = FontWeight.Black,
                            fontSize = 12.sp,
                            color = AmbarDestaque,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                        Text(
                            text = "Câmera Biomecânica 3D, Nutrição IA e Fichas ilimitadas sem anúncios.",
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
                            text = "Assinar PRO",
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
 * Modal de Produção de Limite Diário do Plano Gratuito (Freemium):
 * - Exibe Anúncio Premiado Oficial do Google AdMob (ca-app-pub-6971120051021822/9157442236)
 * - Assinatura Oficial Google Play Billing (treinoria_pro_mensal R$ 29,90/mês ou treinoria_pro_anual R$ 239,90/ano com 7 dias grátis oficiais da Google Play)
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
    var carregandoAdMob by remember { mutableStateOf(false) }
    var mensagemErroAdMob by remember { mutableStateOf<String?>(null) }

    AlertDialog(
        onDismissRequest = {
            if (!carregandoAdMob) onFechar()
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
                    imageVector = Icons.Default.WorkspacePremium,
                    contentDescription = null,
                    tint = AmbarDestaque,
                    modifier = Modifier.size(28.dp)
                )
            }
        },
        title = {
            Text(
                text = "⚡ Limite Diário Free: $recursoNome",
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

                // Card do Anúncio Premiado Oficial (Google AdMob RewardedAd)
                Surface(
                    shape = RoundedCornerShape(14.dp),
                    color = FundoAcademia,
                    modifier = Modifier
                        .fillMaxWidth()
                        .border(
                            width = 1.dp,
                            color = CianoNeon.copy(alpha = 0.5f),
                            shape = RoundedCornerShape(14.dp)
                        )
                ) {
                    Column(
                        modifier = Modifier.padding(12.dp),
                        verticalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Surface(
                            shape = RoundedCornerShape(4.dp),
                            color = CianoNeon.copy(alpha = 0.2f)
                        ) {
                            Text(
                                text = "GOOGLE ADMOB • ANÚNCIO PREMIADO",
                                fontSize = 9.sp,
                                fontWeight = FontWeight.Black,
                                color = CianoNeon,
                                modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp)
                            )
                        }

                        Text(
                            text = "Assista a um vídeo publicitário para desbloquear +2 usos gratuitos de $recursoNome hoje:",
                            fontSize = 12.sp,
                            color = TextoSecundario
                        )

                        if (mensagemErroAdMob != null) {
                            Text(
                                text = mensagemErroAdMob!!,
                                fontSize = 11.sp,
                                color = MaterialTheme.colorScheme.error
                            )
                        }

                        Button(
                            enabled = !carregandoAdMob,
                            onClick = {
                                carregandoAdMob = true
                                mensagemErroAdMob = null
                                GerenciadorPlayBilling.carregarEExibirRewardedAd(
                                    context = contexto,
                                    onRecompensaConcedida = {
                                        carregandoAdMob = false
                                        onAssistirAnuncioRewarded()
                                    },
                                    onFalhaCarregamento = { erro ->
                                        carregandoAdMob = false
                                        mensagemErroAdMob = erro
                                    }
                                )
                            },
                            shape = RoundedCornerShape(10.dp),
                            colors = ButtonDefaults.buttonColors(containerColor = CianoNeon),
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            if (carregandoAdMob) {
                                CircularProgressIndicator(
                                    modifier = Modifier.size(16.dp),
                                    strokeWidth = 2.dp,
                                    color = FundoAcademia
                                )
                                Spacer(modifier = Modifier.width(8.dp))
                                Text(
                                    text = "Carregando Anúncio AdMob...",
                                    fontWeight = FontWeight.Black,
                                    fontSize = 12.sp,
                                    color = FundoAcademia
                                )
                            } else {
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
                        }
                    }
                }

                // Card de Assinatura Oficial Google Play Billing (Mensal e Anual com 7 Dias Grátis na Google Play)
                Surface(
                    shape = RoundedCornerShape(14.dp),
                    color = AmbarDestaque.copy(alpha = 0.12f),
                    modifier = Modifier
                        .fillMaxWidth()
                        .border(1.dp, AmbarDestaque.copy(alpha = 0.45f), RoundedCornerShape(14.dp))
                ) {
                    Column(
                        modifier = Modifier.padding(12.dp),
                        verticalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Text(
                            text = "👑 Assinar TreinorIA PRO (7 Dias Grátis na Google Play)",
                            fontWeight = FontWeight.Black,
                            fontSize = 13.sp,
                            color = AmbarDestaque
                        )
                        Text(
                            text = "• Câmera Biomecânica 3D ilimitada\n• Scanner e Nutrição IA ilimitados\n• Construtor de Fichas IA sem limite\n• 100% Sem Anúncios (Cancele quando quiser na Google Play)",
                            fontSize = 11.sp,
                            color = TextoPrimario
                        )
                        Button(
                            onClick = {
                                GerenciadorPlayBilling.iniciarAssinaturaPro(
                                    context = contexto,
                                    preferirAnual = false
                                ) {
                                    onAssinarPro()
                                }
                            },
                            shape = RoundedCornerShape(10.dp),
                            colors = ButtonDefaults.buttonColors(containerColor = AmbarDestaque),
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Icon(
                                imageVector = Icons.Default.WorkspacePremium,
                                contentDescription = null,
                                tint = FundoAcademia,
                                modifier = Modifier.size(17.dp)
                            )
                            Spacer(modifier = Modifier.width(6.dp))
                            Text(
                                text = "PRO Mensal • R$ 29,90/mês (7d Grátis)",
                                fontWeight = FontWeight.Black,
                                fontSize = 12.sp,
                                color = FundoAcademia
                            )
                        }
                        OutlinedButton(
                            onClick = {
                                GerenciadorPlayBilling.iniciarAssinaturaPro(
                                    context = contexto,
                                    preferirAnual = true
                                ) {
                                    onAssinarPro()
                                }
                            },
                            shape = RoundedCornerShape(10.dp),
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Icon(
                                imageVector = Icons.Default.LocalFireDepartment,
                                contentDescription = null,
                                tint = VerdeEsmeraldaClaro,
                                modifier = Modifier.size(17.dp)
                            )
                            Spacer(modifier = Modifier.width(6.dp))
                            Text(
                                text = "PRO Anual • R$ 239,90/ano (-33% • 7d Grátis)",
                                fontWeight = FontWeight.Black,
                                fontSize = 11.sp,
                                color = VerdeEsmeraldaClaro
                            )
                        }
                    }
                }
            }
        },
        confirmButton = {},
        dismissButton = {
            if (!carregandoAdMob) {
                TextButton(onClick = onFechar) {
                    Text("Fechar", color = TextoSecundario)
                }
            }
        }
    )
}
