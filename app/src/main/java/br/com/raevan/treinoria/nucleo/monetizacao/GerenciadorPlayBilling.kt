package br.com.raevan.treinoria.nucleo.monetizacao

import android.app.Activity
import android.content.Context
import android.content.ContextWrapper
import android.util.Log
import com.android.billingclient.api.*
import com.google.android.gms.ads.AdError
import com.google.android.gms.ads.AdRequest
import com.google.android.gms.ads.FullScreenContentCallback
import com.google.android.gms.ads.LoadAdError
import com.google.android.gms.ads.MobileAds
import com.google.android.gms.ads.rewarded.RewardedAd
import com.google.android.gms.ads.rewarded.RewardedAdLoadCallback
import br.com.raevan.treinoria.dados.rede.ClienteSupabase
import br.com.raevan.treinoria.dados.sessao.GerenciadorSessao
import io.github.jan.supabase.postgrest.postgrest
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put

object GerenciadorPlayBilling : PurchasesUpdatedListener {
    private const val TAG = "GerenciadorPlayBilling"

    // IDs dos produtos de assinatura ativos no Google Play Console
    const val SUB_ID_PRO_MENSAL = "treinoria_pro_mensal"
    const val SUB_ID_PRO_ANUAL = "treinoria_pro_anual"

    // IDs de Blocos de Anúncios Google AdMob Oficiais de Produção (TreinorIA)
    const val ADMOB_APP_ID = "ca-app-pub-6971120051021822~9462236551"
    const val ADMOB_BANNER_UNIT_ID = "ca-app-pub-6971120051021822/2896828204"
    const val ADMOB_REWARDED_UNIT_ID = "ca-app-pub-6971120051021822/9157442236"

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)

    @Volatile
    private var appContext: Context? = null

    @Volatile
    private var billingClient: BillingClient? = null

    @Volatile
    private var detalhesProdutos: List<ProductDetails> = emptyList()

    @Volatile
    private var rewardedAdCarregado: RewardedAd? = null

    @Volatile
    private var carregandoRewarded: Boolean = false

    private var callbackAssinaturaConcluida: (() -> Unit)? = null

    fun inicializar(context: Context) {
        val ctx = context.applicationContext
        appContext = ctx

        try {
            MobileAds.initialize(ctx) {
                Log.d(TAG, "Google AdMob inicializado com sucesso.")
                preCarregarRewardedAd(ctx)
            }
        } catch (t: Throwable) {
            Log.e(TAG, "Falha ao inicializar Google AdMob", t)
        }

        try {
            val client = BillingClient.newBuilder(ctx)
                .setListener(this)
                .enablePendingPurchases(
                    PendingPurchasesParams.newBuilder()
                        .enableOneTimeProducts()
                        .build()
                )
                .build()
            billingClient = client
            conectarBillingClient()
        } catch (t: Throwable) {
            Log.e(TAG, "Falha ao inicializar Google Play BillingClient", t)
        }
    }

    private fun conectarBillingClient() {
        val client = billingClient ?: return
        if (client.isReady) {
            consultarProdutosAssinatura()
            verificarAssinaturasAtivas()
            return
        }
        client.startConnection(object : BillingClientStateListener {
            override fun onBillingSetupFinished(billingResult: BillingResult) {
                if (billingResult.responseCode == BillingClient.BillingResponseCode.OK) {
                    Log.d(TAG, "Google Play Billing conectado com sucesso.")
                    consultarProdutosAssinatura()
                    verificarAssinaturasAtivas()
                } else {
                    Log.w(TAG, "Billing setup retornou código: ${billingResult.responseCode}")
                }
            }

            override fun onBillingServiceDisconnected() {
                Log.w(TAG, "Google Play Billing desconectado.")
            }
        })
    }

    private fun consultarProdutosAssinatura() {
        val client = billingClient ?: return
        if (!client.isReady) return

        val listaProdutos = listOf(
            QueryProductDetailsParams.Product.newBuilder()
                .setProductId(SUB_ID_PRO_MENSAL)
                .setProductType(BillingClient.ProductType.SUBS)
                .build(),
            QueryProductDetailsParams.Product.newBuilder()
                .setProductId(SUB_ID_PRO_ANUAL)
                .setProductType(BillingClient.ProductType.SUBS)
                .build()
        )

        val params = QueryProductDetailsParams.newBuilder()
            .setProductList(listaProdutos)
            .build()

        client.queryProductDetailsAsync(params) { billingResult, productDetailsList ->
            if (billingResult.responseCode == BillingClient.BillingResponseCode.OK) {
                detalhesProdutos = productDetailsList
            }
        }
    }

    fun verificarAssinaturasAtivas() {
        val client = billingClient ?: return
        if (!client.isReady) return

        val params = QueryPurchasesParams.newBuilder()
            .setProductType(BillingClient.ProductType.SUBS)
            .build()

        client.queryPurchasesAsync(params) { billingResult, purchasesList ->
            if (billingResult.responseCode == BillingClient.BillingResponseCode.OK) {
                var temAssinaturaAtiva = false
                for (purchase in purchasesList) {
                    if (purchase.purchaseState == Purchase.PurchaseState.PURCHASED) {
                        temAssinaturaAtiva = true
                        processarCompraAprovada(purchase)
                    }
                }
                appContext?.let { GerenciadorMonetizacao.definirAssinaturaPlayAtiva(it, temAssinaturaAtiva) }
            }
        }
    }

    fun iniciarAssinaturaPro(
        context: Context,
        preferirAnual: Boolean = false,
        onSucesso: (() -> Unit)? = null
    ) {
        callbackAssinaturaConcluida = onSucesso
        val activity = context.encontrarActivity()
        val client = billingClient

        if (activity == null || client == null || !client.isReady) {
            conectarBillingClient()
            GerenciadorMonetizacao.abrirCheckoutUpgradePro(context)
            return
        }

        val idAlvo = if (preferirAnual) SUB_ID_PRO_ANUAL else SUB_ID_PRO_MENSAL
        val produto = detalhesProdutos.firstOrNull { it.productId == idAlvo }
            ?: detalhesProdutos.firstOrNull()

        // Prioriza a oferta com 7 dias de teste grátis (trial-7-dias) quando disponível para o usuário
        val ofertas = produto?.subscriptionOfferDetails.orEmpty()
        val ofertaEscolhida = ofertas.firstOrNull { it.offerId == "trial-7-dias" }
            ?: ofertas.firstOrNull()
        val offerToken = ofertaEscolhida?.offerToken

        if (produto != null && !offerToken.isNullOrBlank()) {
            val productDetailsParamsList = listOf(
                BillingFlowParams.ProductDetailsParams.newBuilder()
                    .setProductDetails(produto)
                    .setOfferToken(offerToken)
                    .build()
            )
            val billingFlowParams = BillingFlowParams.newBuilder()
                .setProductDetailsParamsList(productDetailsParamsList)
                .build()

            val result = client.launchBillingFlow(activity, billingFlowParams)
            if (result.responseCode != BillingClient.BillingResponseCode.OK) {
                GerenciadorMonetizacao.abrirCheckoutUpgradePro(context)
            }
        } else {
            consultarProdutosAssinatura()
            GerenciadorMonetizacao.abrirCheckoutUpgradePro(context)
        }
    }

    override fun onPurchasesUpdated(
        billingResult: BillingResult,
        purchases: MutableList<Purchase>?
    ) {
        if (billingResult.responseCode == BillingClient.BillingResponseCode.OK && purchases != null) {
            for (purchase in purchases) {
                if (purchase.purchaseState == Purchase.PurchaseState.PURCHASED) {
                    processarCompraAprovada(purchase)
                }
            }
        }
    }

    private fun processarCompraAprovada(purchase: Purchase) {
        val ctx = appContext
        if (ctx != null) {
            GerenciadorMonetizacao.definirAssinaturaPlayAtiva(ctx, true)
        }

        val client = billingClient
        if (client != null && !purchase.isAcknowledged) {
            val ackParams = AcknowledgePurchaseParams.newBuilder()
                .setPurchaseToken(purchase.purchaseToken)
                .build()
            client.acknowledgePurchase(ackParams) { res ->
                Log.d(TAG, "Assinatura confirmada no Google Play: ${res.responseCode}")
            }
        }

        scope.launch {
            try {
                val userId = try {
                    GerenciadorSessao.obterInstancia().loadSession()?.user?.id
                } catch (_: Throwable) {
                    null
                }
                if (!userId.isNullOrBlank()) {
                    val planoId = purchase.products.firstOrNull() ?: SUB_ID_PRO_MENSAL
                    ClienteSupabase.client.postgrest["profiles"].update(
                        buildJsonObject {
                            put("subscription_status", "active")
                            put("subscription_plan", planoId)
                        }
                    ) {
                        filter {
                            eq("id", userId)
                        }
                    }
                }
            } catch (t: Throwable) {
                Log.w(TAG, "Não foi possível sincronizar assinatura no Supabase agora", t)
            }
        }

        callbackAssinaturaConcluida?.invoke()
    }

    fun preCarregarRewardedAd(context: Context) {
        if (carregandoRewarded || rewardedAdCarregado != null) return
        carregandoRewarded = true
        try {
            val adRequest = AdRequest.Builder().build()
            RewardedAd.load(
                context.applicationContext,
                ADMOB_REWARDED_UNIT_ID,
                adRequest,
                object : RewardedAdLoadCallback() {
                    override fun onAdFailedToLoad(adError: LoadAdError) {
                        rewardedAdCarregado = null
                        carregandoRewarded = false
                    }

                    override fun onAdLoaded(ad: RewardedAd) {
                        rewardedAdCarregado = ad
                        carregandoRewarded = false
                    }
                }
            )
        } catch (_: Throwable) {
            rewardedAdCarregado = null
            carregandoRewarded = false
        }
    }

    /**
     * Exibe o RewardedAd oficial de produção do Google AdMob (ca-app-pub-6971120051021822/9157442236).
     * Se ainda não estiver em cache, carrega imediatamente e abre na tela.
     */
    fun carregarEExibirRewardedAd(
        context: Context,
        onRecompensaConcedida: () -> Unit,
        onFalhaCarregamento: (String) -> Unit
    ) {
        val activity = context.encontrarActivity()
        if (activity == null) {
            onFalhaCarregamento("Não foi possível abrir o player de anúncio neste contexto.")
            return
        }

        val mostrarAd: (RewardedAd) -> Unit = { ad ->
            ad.fullScreenContentCallback = object : FullScreenContentCallback() {
                override fun onAdDismissedFullScreenContent() {
                    rewardedAdCarregado = null
                    preCarregarRewardedAd(activity)
                }

                override fun onAdFailedToShowFullScreenContent(adError: AdError) {
                    rewardedAdCarregado = null
                    preCarregarRewardedAd(activity)
                    onFalhaCarregamento("Anúncio indisponível no momento. Tente novamente em instantes.")
                }
            }
            rewardedAdCarregado = null
            ad.show(activity) {
                onRecompensaConcedida()
            }
        }

        val existente = rewardedAdCarregado
        if (existente != null) {
            mostrarAd(existente)
            return
        }

        try {
            RewardedAd.load(
                activity.applicationContext,
                ADMOB_REWARDED_UNIT_ID,
                AdRequest.Builder().build(),
                object : RewardedAdLoadCallback() {
                    override fun onAdFailedToLoad(adError: LoadAdError) {
                        onFalhaCarregamento("Nenhum anúncio disponível na rede AdMob neste momento (${adError.code}).")
                    }

                    override fun onAdLoaded(ad: RewardedAd) {
                        mostrarAd(ad)
                    }
                }
            )
        } catch (_: Throwable) {
            onFalhaCarregamento("Falha de conexão com o Google AdMob.")
        }
    }

    private fun Context.encontrarActivity(): Activity? {
        var ctx: Context? = this
        while (ctx is ContextWrapper) {
            if (ctx is Activity) return ctx
            ctx = ctx.baseContext
        }
        return null
    }
}
