package br.com.raevan.treinoria.dados.rede

import android.content.Context
import br.com.raevan.treinoria.dados.sessao.GerenciadorSessao
import io.github.jan.supabase.SupabaseClient
import io.github.jan.supabase.annotations.SupabaseInternal
import io.github.jan.supabase.createSupabaseClient
import io.github.jan.supabase.postgrest.Postgrest
import io.github.jan.supabase.serializer.KotlinXSerializer
import io.github.jan.supabase.storage.Storage
import io.ktor.client.plugins.UserAgent
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.serialization.ExperimentalSerializationApi
import kotlinx.serialization.json.Json
import org.json.JSONObject
import java.net.HttpURLConnection
import java.net.URL
import kotlin.time.Duration.Companion.seconds

data class ResultadoAuthTabelaUsuarios(
    val ok: Boolean,
    val userId: String = "",
    val email: String = "",
    val nome: String = "",
    val accountRole: String = "athlete",
    val accessToken: String = "",
    val erro: String? = null
)

object ClienteSupabase {
    const val SUPABASE_URL = "https://api-supabase.martel.page"
    const val SUPABASE_ANON_KEY = "eyJhbGciOiJIUzI1NiIsInR5cCI6IkpXVCJ9.eyJpc3MiOiJzdXBhYmFzZS1kZW1vIiwicm9sZSI6ImFub24iLCJleHAiOjE5ODM4MTI5OTZ9.CRXP1A7WOeoJeXxjNni43kdQwgnWNReilDMblYTn_I0"
    const val WEB_BASE_URL = "https://treinoria.raevan.com.br"
    const val USER_AGENT_PADRAO = "Mozilla/5.0 (Linux; Android 14; TreinorIA/1.0) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/124.0.0.0 Mobile Safari/537.36"

    @OptIn(ExperimentalSerializationApi::class)
    val jsonPadrao = Json {
        ignoreUnknownKeys = true
        coerceInputValues = true
        isLenient = true
        encodeDefaults = true
        explicitNulls = false
    }

    @Volatile
    private var clienteInstancia: SupabaseClient? = null

    @OptIn(SupabaseInternal::class)
    fun inicializar(context: Context) {
        if (clienteInstancia == null) {
            synchronized(this) {
                if (clienteInstancia == null) {
                    GerenciadorSessao.inicializar(context.applicationContext)
                    clienteInstancia = criarPadrao()
                }
            }
        }
    }

    val client: SupabaseClient
        get() = clienteInstancia ?: synchronized(this) {
            clienteInstancia ?: criarPadrao().also { clienteInstancia = it }
        }

    @OptIn(SupabaseInternal::class)
    private fun criarPadrao(): SupabaseClient {
        return createSupabaseClient(
            supabaseUrl = SUPABASE_URL,
            supabaseKey = SUPABASE_ANON_KEY
        ) {
            requestTimeout = 20.seconds
            defaultSerializer = KotlinXSerializer(jsonPadrao)
            accessToken = {
                try {
                    GerenciadorSessao.obterInstancia().obterAccessTokenSalvo()
                } catch (_: Exception) {
                    null
                }
            }
            httpConfig {
                install(UserAgent) {
                    agent = USER_AGENT_PADRAO
                }
            }
            install(Postgrest) {
                defaultSchema = "gym"
            }
            install(Storage)
        }
    }

    private fun chamarRpcTabelaUsuarios(nomeRpc: String, payload: JSONObject): ResultadoAuthTabelaUsuarios {
        var conn: HttpURLConnection? = null
        return try {
            val url = URL("$SUPABASE_URL/rest/v1/rpc/$nomeRpc")
            conn = (url.openConnection() as HttpURLConnection).apply {
                requestMethod = "POST"
                connectTimeout = 15000
                readTimeout = 15000
                doOutput = true
                setRequestProperty("apikey", SUPABASE_ANON_KEY)
                setRequestProperty("Authorization", "Bearer $SUPABASE_ANON_KEY")
                setRequestProperty("Accept-Profile", "gym")
                setRequestProperty("Content-Profile", "gym")
                setRequestProperty("Content-Type", "application/json; charset=UTF-8")
                setRequestProperty("User-Agent", USER_AGENT_PADRAO)
            }
            conn.outputStream.use { os ->
                os.write(payload.toString().toByteArray(Charsets.UTF_8))
            }

            val code = conn.responseCode
            val stream = if (code in 200..299) conn.inputStream else conn.errorStream
            val body = stream?.bufferedReader(Charsets.UTF_8)?.use { it.readText() } ?: "{}"
            val json = JSONObject(body)

            if (code in 200..299 && json.optBoolean("ok", false)) {
                val userObj = json.optJSONObject("user") ?: JSONObject()
                val uid = userObj.optString("id", "")
                val email = userObj.optString("email", "")
                val nome = userObj.optString("name", "Atleta")
                val role = userObj.optString("account_role", "athlete")
                val token = json.optString("access_token", "")
                ResultadoAuthTabelaUsuarios(
                    ok = uid.isNotBlank() && token.isNotBlank(),
                    userId = uid,
                    email = email,
                    nome = nome,
                    accountRole = role,
                    accessToken = token,
                    erro = if (uid.isBlank() || token.isBlank()) "Sessão inválida retornada pelo servidor." else null
                )
            } else {
                val msgErro = json.optString("error", "").ifBlank {
                    json.optString("message", "E-mail ou senha incorretos.")
                }
                ResultadoAuthTabelaUsuarios(ok = false, erro = msgErro)
            }
        } catch (e: Exception) {
            ResultadoAuthTabelaUsuarios(
                ok = false,
                erro = "Falha de conexão com o servidor: ${e.localizedMessage ?: "verifique sua internet"}"
            )
        } finally {
            conn?.disconnect()
        }
    }

    suspend fun autenticarNaTabelaUsuarios(email: String, senha: String): ResultadoAuthTabelaUsuarios =
        withContext(Dispatchers.IO) {
            val payload = JSONObject().apply {
                put("p_email", email.trim().lowercase())
                put("p_password", senha)
            }
            chamarRpcTabelaUsuarios("authenticate_gym_user", payload)
        }

    suspend fun cadastrarNaTabelaUsuarios(
        email: String,
        senha: String,
        nome: String,
        perfilConta: String,
        cpf: String,
        whatsapp: String,
        cidade: String,
        uf: String,
        cref: String
    ): ResultadoAuthTabelaUsuarios = withContext(Dispatchers.IO) {
        val payload = JSONObject().apply {
            put("p_email", email.trim().lowercase())
            put("p_password", senha)
            put("p_name", nome.trim())
            put("p_account_role", perfilConta.trim().ifBlank { "athlete" })
            put("p_cpf", cpf.replace(Regex("\\D"), ""))
            put("p_whatsapp_phone", whatsapp.replace(Regex("\\D"), ""))
            put("p_city", cidade.trim().ifBlank { "Macapá" })
            put("p_state", uf.trim().ifBlank { "AP" }.uppercase())
            if (perfilConta == "trainer" && cref.isNotBlank()) {
                put("p_cref_register", cref.trim())
            }
        }
        chamarRpcTabelaUsuarios("register_gym_user", payload)
    }

    suspend fun renovarSessaoNaTabelaUsuarios(userId: String): ResultadoAuthTabelaUsuarios =
        withContext(Dispatchers.IO) {
            val payload = JSONObject().apply {
                put("p_user_id", userId.trim())
            }
            chamarRpcTabelaUsuarios("get_gym_user_by_id", payload)
        }
}
