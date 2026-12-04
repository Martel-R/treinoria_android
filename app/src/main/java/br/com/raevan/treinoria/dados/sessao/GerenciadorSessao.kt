package br.com.raevan.treinoria.dados.sessao

import android.content.Context
import android.content.SharedPreferences
import org.json.JSONObject

class GerenciadorSessao private constructor(context: Context) {

    private val prefs: SharedPreferences = context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)

    init {
        migrarSessaoLegadaSeNecessario()
    }

    private fun migrarSessaoLegadaSeNecessario() {
        val uidAtual = prefs.getString(KEY_USER_ID, null)
        val tokenAtual = prefs.getString(KEY_ACCESS_TOKEN, null)
        if (!uidAtual.isNullOrBlank() && !tokenAtual.isNullOrBlank()) return

        val jsonLegado = prefs.getString(KEY_SESSION, null) ?: return
        try {
            val obj = JSONObject(jsonLegado)
            val token = obj.optString("access_token", "").ifBlank {
                obj.optString("accessToken", "")
            }
            val userObj = obj.optJSONObject("user")
            val uid = userObj?.optString("id", "") ?: ""
            val email = userObj?.optString("email", "") ?: ""
            if (uid.isNotBlank() && token.isNotBlank()) {
                prefs.edit()
                    .putString(KEY_USER_ID, uid)
                    .putString(KEY_ACCESS_TOKEN, token)
                    .apply()
                if (email.isNotBlank()) {
                    salvarUltimoEmail(email)
                }
            }
        } catch (_: Exception) {}
    }

    fun salvarSessaoTabelaUsuarios(
        userId: String,
        accessToken: String,
        email: String,
        nome: String,
        role: String
    ) {
        prefs.edit()
            .putString(KEY_USER_ID, userId.trim())
            .putString(KEY_ACCESS_TOKEN, accessToken.trim())
            .putString(KEY_ULTIMO_EMAIL, email.trim().lowercase())
            .putString(KEY_USER_NAME, nome.trim().ifBlank { "Atleta" })
            .putString(KEY_ACCOUNT_ROLE, role.trim().ifBlank { "athlete" })
            .putString(KEY_SESSION, "gym_users_active")
            .apply()
    }

    fun obterUserIdSalvo(): String? {
        migrarSessaoLegadaSeNecessario()
        return prefs.getString(KEY_USER_ID, null)?.takeIf { it.isNotBlank() }
    }

    fun obterAccessTokenSalvo(): String? {
        migrarSessaoLegadaSeNecessario()
        return prefs.getString(KEY_ACCESS_TOKEN, null)?.takeIf { it.isNotBlank() }
    }

    suspend fun deleteSession() {
        limparSessao()
    }

    fun limparSessao() {
        prefs.edit()
            .remove(KEY_SESSION)
            .remove(KEY_USER_ID)
            .remove(KEY_ACCESS_TOKEN)
            .remove(KEY_USER_NAME)
            .remove(KEY_ACCOUNT_ROLE)
            .apply()
    }

    fun temSessaoSalva(): Boolean {
        return !obterUserIdSalvo().isNullOrBlank() && !obterAccessTokenSalvo().isNullOrBlank()
    }

    fun salvarUltimoEmail(email: String) {
        prefs.edit().putString(KEY_ULTIMO_EMAIL, email.trim()).apply()
    }

    fun obterUltimoEmail(): String {
        return prefs.getString(KEY_ULTIMO_EMAIL, "") ?: ""
    }

    fun salvarPerfilLocal(userId: String, nome: String, role: String) {
        prefs.edit()
            .putString(KEY_USER_ID, userId)
            .putString(KEY_USER_NAME, nome)
            .putString(KEY_ACCOUNT_ROLE, role)
            .apply()
    }

    fun obterRoleSalva(): String {
        return prefs.getString(KEY_ACCOUNT_ROLE, "athlete") ?: "athlete"
    }

    fun obterNomeSalvo(): String {
        return prefs.getString(KEY_USER_NAME, "Atleta") ?: "Atleta"
    }

    companion object {
        private const val PREFS_NAME = "treinoria_sessao_prefs"
        private const val KEY_SESSION = "supabase_user_session"
        private const val KEY_ACCESS_TOKEN = "gym_users_access_token"
        private const val KEY_ULTIMO_EMAIL = "ultimo_email_logado"
        private const val KEY_USER_ID = "user_id"
        private const val KEY_USER_NAME = "user_name"
        private const val KEY_ACCOUNT_ROLE = "account_role"

        @Volatile
        private var INSTANCIA: GerenciadorSessao? = null

        fun inicializar(context: Context): GerenciadorSessao {
            return INSTANCIA ?: synchronized(this) {
                INSTANCIA ?: GerenciadorSessao(context.applicationContext).also { INSTANCIA = it }
            }
        }

        fun obterInstancia(): GerenciadorSessao {
            return INSTANCIA ?: throw IllegalStateException("GerenciadorSessao não foi inicializado!")
        }
    }
}
