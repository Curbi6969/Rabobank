package nl.beau.mijnbank

import android.app.Application
import android.net.Uri
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import java.util.UUID

data class UiState(
    val loading: Boolean = false,
    val error: String? = null,
    val banks: List<Bank> = emptyList(),
    val showBankPicker: Boolean = false,
    val linked: Boolean = false,
    val validUntil: String = "",
    val balances: List<Balance> = emptyList(),
    val transactions: List<Transaction> = emptyList(),
    val authUrl: String? = null
)

class BankViewModel(app: Application) : AndroidViewModel(app) {

    private val store = SessionStore(app)
    private var clientError: String? = null
    private val client: EnableBankingClient? = try {
        EnableBankingClient(app)
    } catch (e: Exception) {
        clientError = e.message
        null
    }

    private val _state = MutableStateFlow(UiState())
    val state: StateFlow<UiState> = _state

    init {
        if (client == null) {
            _state.update { it.copy(error = clientError) }
        } else if (store.sessionId != null) {
            _state.update { it.copy(linked = true, validUntil = store.validUntil.orEmpty()) }
            refresh()
        }
    }

    private fun launchWith(block: suspend (EnableBankingClient) -> Unit) {
        val c = client ?: run {
            _state.update { it.copy(error = clientError ?: "Client niet geladen") }
            return
        }
        viewModelScope.launch {
            _state.update { it.copy(loading = true, error = null) }
            try {
                block(c)
            } catch (e: ApiException) {
                val extra = if (e.code == 401 || e.code == 403) {
                    "\n\nMogelijk is je toestemming verlopen. Ontkoppel en koppel je bank opnieuw."
                } else {
                    ""
                }
                _state.update { it.copy(error = (e.message ?: "Onbekende fout") + extra) }
            } catch (e: Exception) {
                _state.update { it.copy(error = e.message ?: e.javaClass.simpleName) }
            } finally {
                _state.update { it.copy(loading = false) }
            }
        }
    }

    fun loadBanks() = launchWith { c ->
        val banks = c.getBanks()
        _state.update { it.copy(banks = banks, showBankPicker = true) }
    }

    fun cancelPicker() {
        _state.update { it.copy(showBankPicker = false) }
    }

    fun chooseBank(bank: Bank) = launchWith { c ->
        val state = UUID.randomUUID().toString()
        store.pendingState = state
        val url = c.startAuth(bank, state)
        _state.update { it.copy(authUrl = url, showBankPicker = false) }
    }

    fun authUrlOpened() {
        _state.update { it.copy(authUrl = null) }
    }

    fun handleCallback(uri: Uri) {
        val error = uri.getQueryParameter("error")
        if (error != null) {
            val desc = uri.getQueryParameter("error_description").orEmpty()
            _state.update { it.copy(error = "Bank gaf een fout: $error $desc") }
            return
        }
        val code = uri.getQueryParameter("code")
        val returnedState = uri.getQueryParameter("state")
        if (code.isNullOrEmpty()) {
            _state.update { it.copy(error = "Geen code ontvangen van de bank.") }
            return
        }
        if (returnedState != store.pendingState) {
            _state.update { it.copy(error = "State klopt niet. Probeer opnieuw te koppelen.") }
            return
        }
        launchWith { c ->
            val session = c.createSession(code)
            store.sessionId = session.sessionId
            store.accountUids = session.accountUids
            store.validUntil = session.validUntil
            store.pendingState = null
            _state.update { it.copy(linked = true, validUntil = session.validUntil) }
            loadData(c)
        }
    }

    fun refresh() = launchWith { c -> loadData(c) }

    private suspend fun loadData(c: EnableBankingClient) {
        val uids = store.accountUids
        if (uids.isEmpty()) {
            _state.update { it.copy(error = "Geen rekeningen in de sessie. Koppel opnieuw.") }
            return
        }
        val balances = uids.map { uid -> viewModelScope.async { c.getBalances(uid) } }
            .awaitAll()
            .flatten()
        val transactions = uids.map { uid -> viewModelScope.async { c.getTransactions(uid) } }
            .awaitAll()
            .flatten()
            .sortedByDescending { it.date }
        _state.update { it.copy(balances = balances, transactions = transactions) }
    }

    fun unlink() {
        store.clear()
        _state.value = UiState(error = clientError)
    }

    fun clearError() {
        _state.update { it.copy(error = null) }
    }
}
