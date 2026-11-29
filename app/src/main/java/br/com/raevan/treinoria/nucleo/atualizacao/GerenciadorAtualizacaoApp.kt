package br.com.raevan.treinoria.nucleo.atualizacao

import android.app.Activity
import android.content.Context
import android.content.ContextWrapper
import android.util.Log
import androidx.core.content.pm.PackageInfoCompat
import com.google.android.play.core.appupdate.AppUpdateManagerFactory
import com.google.android.play.core.appupdate.AppUpdateOptions
import com.google.android.play.core.install.model.AppUpdateType
import com.google.android.play.core.install.model.InstallStatus
import com.google.android.play.core.install.model.UpdateAvailability

/**
 * Gerenciador oficial de atualizações automáticas via Google Play In-App Updates API (Nativo do Android).
 */
object GerenciadorAtualizacaoApp {
    private const val TAG = "GerenciadorAtualizacao"
    private const val REQ_CODE_IN_APP_UPDATE = 2026

    fun obterVersaoInstalada(context: Context): Pair<Int, String> {
        return try {
            val pkgInfo = context.packageManager.getPackageInfo(context.packageName, 0)
            val code = PackageInfoCompat.getLongVersionCode(pkgInfo).toInt()
            val name = pkgInfo.versionName ?: "2.14.0"
            code to name
        } catch (_: Throwable) {
            26 to "2.14.0"
        }
    }

    /**
     * Verifica automaticamente junto à Google Play Store se há nova versão disponível
     * ou atualização em andamento e aciona o fluxo oficial do Android.
     */
    fun verificarAtualizacaoAutomaticaGooglePlay(context: Context) {
        val activity = context.encontrarActivity() ?: return
        try {
            val appUpdateManager = AppUpdateManagerFactory.create(activity.applicationContext)
            appUpdateManager.appUpdateInfo.addOnSuccessListener { info ->
                try {
                    if (info.installStatus() == InstallStatus.DOWNLOADED) {
                        appUpdateManager.completeUpdate()
                        return@addOnSuccessListener
                    }

                    val updateAvailable = info.updateAvailability() == UpdateAvailability.UPDATE_AVAILABLE
                    val inProgress = info.updateAvailability() == UpdateAvailability.DEVELOPER_TRIGGERED_UPDATE_IN_PROGRESS

                    if (updateAvailable || inProgress) {
                        val tipoUpdate = when {
                            info.isUpdateTypeAllowed(AppUpdateType.IMMEDIATE) -> AppUpdateType.IMMEDIATE
                            info.isUpdateTypeAllowed(AppUpdateType.FLEXIBLE) -> AppUpdateType.FLEXIBLE
                            else -> null
                        }
                        if (tipoUpdate != null) {
                            appUpdateManager.startUpdateFlowForResult(
                                info,
                                activity,
                                AppUpdateOptions.newBuilder(tipoUpdate).build(),
                                REQ_CODE_IN_APP_UPDATE
                            )
                        }
                    }
                } catch (t: Throwable) {
                    Log.w(TAG, "Não foi possível iniciar fluxo de atualização da Google Play", t)
                }
            }
        } catch (t: Throwable) {
            Log.w(TAG, "Verificação automática Google Play indisponível neste dispositivo", t)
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
