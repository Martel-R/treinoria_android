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
import br.com.raevan.treinoria.dados.remoto.dto.PerfilDto
import br.com.raevan.treinoria.nucleo.tema.*
import kotlinx.coroutines.delay
import java.time.LocalDate

object GerenciadorMonetizacao {
    private const val PREFS_NAME = "treinoria_monetizacao_freemium"
    private const val KEY_DATA_ULTIMO_RESET = "data_ultimo_reset"
    private const val KEY_USOS_CAMERA_HOJE = "usos_camera_ia_hoje"
    private const val KEY_BONUS_CAMERA_HOJE = "bonus_camera_ia_hoje"
    private const val KEY_USOS_NUTRICAO_HOJE = "usos_nutricao_ia_hoje"
    private const val KEY_BONUS_NUTRICAO_HOJE = "bonus_nutricao_ia_hoje"
    private const val KEY_BONUS_FICHAS_HOJE = "bonus_fichas_ia_hoje"
    private const val KEY_OVERRIDE_PRO_LOCAL = "override_pro_local"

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

    /**
     * Verifica se o usuário é PRO / Sem Anúncios:
     * - subscriptionStatus == "active"
     * - subscriptionPlan contém "pro", "vip", "premium", "personal"
     * - accountRole == "trainer" (ou "gym" / "admin")
     */
    fun ehUsuarioPro(perfil: PerfilDto?, context: Context? = null): Boolean {
        return ehUsuarioPro(
            subscriptionStatus = perfil?.subscriptionStatus,
            subscriptionPlan = perfil?.subscriptionPlan,
            accountRole = perfil?.accountRole,
            context = context
        )
    }

    fun ehUsuarioPro(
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
 * Badge compacto indicando o status do plano atual: "PRO 👑" vs "FREE (Com Anúncios)"
 */
@Composable
fun BadgePlanoAssinatura(
    isPro: Boolean,
    onClick: () -> Unit = {},
    modifier: Modifier = Modifier
) {
    Surface(
        shape = RoundedCornerShape(8.dp),
        color = if (isPro) AmbarDestaque.copy(alpha = 0.20f) else SuperficieElevada,
        modifier = modifier
            .border(
                width = 1.dp,
                color = if (isPro) AmbarDestaque.copy(alpha = 0.6f) else BordaCard,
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
                tint = if (isPro) AmbarDestaque else CianoNeon,
                modifier = Modifier.size(12.dp)
            )
            Text(
                text = if (isPro) "PRO 👑" else "FREE (Com Anúncios)",
                fontSize = 10.sp,
                fontWeight = FontWeight.Black,
                color = if (isPro) AmbarDestaque else TextoPrimario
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

    var indiceAnuncio by remember { mutableStateOf(0) }
    LaunchedEffect(Unit) {
        while (true) {
            delay(12_000)
            indiceAnuncio = (indiceAnuncio + 1) % ANUNCIOS_FALLBACK_NATIVOS.size
        }
    }
    val anuncioAtual = ANUNCIOS_FALLBACK_NATIVOS[indiceAnuncio]

    Surface(
        shape = RoundedCornerShape(14.dp),
        color = SuperficieCard,
        modifier = modifier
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
                                onClick = { assistindoAnuncio = true },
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

                // Card de Upgrade PRO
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
                            text = "👑 Seja TreinorIA PRO (Sem Anúncios)",
                            fontWeight = FontWeight.Black,
                            fontSize = 13.sp,
                            color = AmbarDestaque
                        )
                        Text(
                            text = "• Câmera Biomecânica 3D ilimitada\n• Scanner Nutricional IA ilimitado\n• Construtor de Fichas IA sem limite\n• Experiência 100% livre de anúncios",
                            fontSize = 11.sp,
                            color = TextoPrimario
                        )
                        Button(
                            onClick = {
                                GerenciadorMonetizacao.abrirCheckoutUpgradePro(contexto)
                                onAssinarPro()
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
                                text = "Fazer Upgrade para o TreinorIA PRO",
                                fontWeight = FontWeight.Black,
                                fontSize = 12.sp,
                                color = FundoAcademia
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
