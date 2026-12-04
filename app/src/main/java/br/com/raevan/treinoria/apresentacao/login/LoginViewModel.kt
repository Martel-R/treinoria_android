package br.com.raevan.treinoria.apresentacao.login

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import br.com.raevan.treinoria.dados.rede.ClienteSupabase
import br.com.raevan.treinoria.dados.repositorios.RepositorioTreinoria
import br.com.raevan.treinoria.dados.sessao.GerenciadorSessao
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch

class LoginViewModel : ViewModel() {

    private val _carregando = MutableStateFlow(false)
    val carregando: StateFlow<Boolean> = _carregando.asStateFlow()

    private val _mensagemErro = MutableStateFlow<String?>(null)
    val mensagemErro: StateFlow<String?> = _mensagemErro.asStateFlow()

    private val _usuarioAutenticado = MutableStateFlow(false)
    val usuarioAutenticado: StateFlow<Boolean> = _usuarioAutenticado.asStateFlow()

    init {
        verificarSessao()
    }

    fun verificarSessao() {
        val gerenciador = try { GerenciadorSessao.obterInstancia() } catch (_: Exception) { null }
        val temSessaoSalva = gerenciador?.temSessaoSalva() == true
        _usuarioAutenticado.value = temSessaoSalva

        val uidSalvo = gerenciador?.obterUserIdSalvo()
        if (!uidSalvo.isNullOrBlank()) {
            viewModelScope.launch {
                try {
                    val renovado = ClienteSupabase.renovarSessaoNaTabelaUsuarios(uidSalvo)
                    if (renovado.ok) {
                        gerenciador.salvarSessaoTabelaUsuarios(
                            userId = renovado.userId,
                            accessToken = renovado.accessToken,
                            email = renovado.email,
                            nome = renovado.nome,
                            role = renovado.accountRole
                        )
                    }
                } catch (_: Exception) {}
            }
        }
    }

    fun fazerLogin(emailDigitado: String, senhaDigitada: String) {
        if (emailDigitado.isBlank() || senhaDigitada.isBlank()) {
            _mensagemErro.value = "Informe seu e-mail e sua senha."
            return
        }

        viewModelScope.launch {
            _carregando.value = true
            _mensagemErro.value = null
            try {
                val res = ClienteSupabase.autenticarNaTabelaUsuarios(
                    email = emailDigitado.trim(),
                    senha = senhaDigitada
                )
                if (!res.ok) {
                    _mensagemErro.value = res.erro ?: "E-mail ou senha incorretos. Verifique seus dados."
                    return@launch
                }

                try {
                    val gerenciador = GerenciadorSessao.obterInstancia()
                    val uidAnterior = gerenciador.obterUserIdSalvo()
                    if (uidAnterior != null && uidAnterior != res.userId) {
                        RepositorioTreinoria.limparTodoCache()
                    }
                    gerenciador.salvarSessaoTabelaUsuarios(
                        userId = res.userId,
                        accessToken = res.accessToken,
                        email = res.email,
                        nome = res.nome,
                        role = res.accountRole
                    )
                    RepositorioTreinoria.carregarPerfil(forcarAtualizacao = true)
                } catch (_: Exception) {}

                _usuarioAutenticado.value = true
            } catch (e: Exception) {
                _mensagemErro.value = "E-mail ou senha incorretos. Verifique seus dados."
            } finally {
                _carregando.value = false
            }
        }
    }

    fun cadastrarConta(
        nome: String,
        cpf: String,
        whatsapp: String,
        cidade: String,
        uf: String,
        emailDigitado: String,
        senhaDigitada: String,
        confirmarSenhaDigitada: String,
        perfilConta: String, // "athlete" ou "trainer"
        cref: String
    ) {
        val cpfDigitos = cpf.replace(Regex("\\D"), "")
        if (nome.isBlank() || emailDigitado.isBlank() || senhaDigitada.isBlank()) {
            _mensagemErro.value = "Preencha nome completo, e-mail e senha."
            return
        }
        if (cpfDigitos.length != 11) {
            _mensagemErro.value = "Informe um CPF válido com 11 dígitos."
            return
        }
        if (senhaDigitada.length < 6) {
            _mensagemErro.value = "A senha deve ter pelo menos 6 caracteres."
            return
        }
        if (senhaDigitada != confirmarSenhaDigitada) {
            _mensagemErro.value = "As senhas digitadas não conferem."
            return
        }

        viewModelScope.launch {
            _carregando.value = true
            _mensagemErro.value = null
            try {
                val res = ClienteSupabase.cadastrarNaTabelaUsuarios(
                    email = emailDigitado.trim(),
                    senha = senhaDigitada,
                    nome = nome.trim(),
                    perfilConta = perfilConta,
                    cpf = cpfDigitos,
                    whatsapp = whatsapp,
                    cidade = cidade,
                    uf = uf,
                    cref = cref
                )
                if (!res.ok) {
                    _mensagemErro.value = res.erro ?: "Não foi possível criar sua conta. Verifique se o e-mail já possui cadastro."
                    return@launch
                }

                try {
                    RepositorioTreinoria.limparTodoCache()
                    GerenciadorSessao.obterInstancia().salvarSessaoTabelaUsuarios(
                        userId = res.userId,
                        accessToken = res.accessToken,
                        email = res.email,
                        nome = res.nome,
                        role = res.accountRole
                    )
                    RepositorioTreinoria.garantirDadosIniciaisUsuario()
                    RepositorioTreinoria.carregarPerfil(forcarAtualizacao = true)
                } catch (_: Exception) {}

                _usuarioAutenticado.value = true
            } catch (e: Exception) {
                _mensagemErro.value = e.message ?: "Não foi possível criar sua conta. Verifique se o e-mail ou CPF já possuem cadastro."
            } finally {
                _carregando.value = false
            }
        }
    }

    fun fazerLogout() {
        _usuarioAutenticado.value = false
        _mensagemErro.value = null
        try {
            GerenciadorSessao.obterInstancia().limparSessao()
            RepositorioTreinoria.limparTodoCache()
        } catch (_: Exception) {}
    }

    fun limparErro() {
        _mensagemErro.value = null
    }
}
