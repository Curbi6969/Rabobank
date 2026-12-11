package nl.beau.mijnbank

import android.content.Intent
import android.net.Uri
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.viewModels
import androidx.browser.customtabs.CustomTabsIntent
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.systemBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import java.math.BigDecimal
import java.text.NumberFormat
import java.util.Currency
import java.util.Locale

class MainActivity : ComponentActivity() {

    private val vm: BankViewModel by viewModels()

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        if (savedInstanceState == null) handleIntent(intent)

        setContent {
            MaterialTheme {
                val state by vm.state.collectAsState()

                LaunchedEffect(state.authUrl) {
                    state.authUrl?.let { url ->
                        CustomTabsIntent.Builder().build()
                            .launchUrl(this@MainActivity, Uri.parse(url))
                        vm.authUrlOpened()
                    }
                }

                AppScreen(state, vm)
            }
        }
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        handleIntent(intent)
    }

    private fun handleIntent(intent: Intent?) {
        val data = intent?.data ?: return
        if (data.scheme == "mijnbank" && data.host == "callback") {
            vm.handleCallback(data)
            intent.data = null
        }
    }
}

@Composable
fun AppScreen(state: UiState, vm: BankViewModel) {
    Surface(modifier = Modifier.fillMaxSize()) {
        Column(
            modifier = Modifier
                .fillMaxSize()
                .systemBarsPadding()
                .padding(16.dp)
        ) {
            Text("MijnBank", style = MaterialTheme.typography.headlineMedium)
            Spacer(Modifier.height(12.dp))

            state.error?.let { msg ->
                Text(msg, color = MaterialTheme.colorScheme.error)
                TextButton(onClick = vm::clearError) { Text("Sluiten") }
                Spacer(Modifier.height(8.dp))
            }

            when {
                state.loading -> CircularProgressIndicator()
                state.showBankPicker -> BankPicker(state.banks, vm::chooseBank, vm::cancelPicker)
                state.linked -> Overview(state, vm::refresh, vm::unlink)
                else -> Button(onClick = vm::loadBanks) { Text("Bank koppelen") }
            }
        }
    }
}

@Composable
fun BankPicker(banks: List<Bank>, onPick: (Bank) -> Unit, onCancel: () -> Unit) {
    var query by remember { mutableStateOf("") }
    Column {
        OutlinedTextField(
            value = query,
            onValueChange = { query = it },
            label = { Text("Zoek je bank") },
            singleLine = true,
            modifier = Modifier.fillMaxWidth()
        )
        TextButton(onClick = onCancel) { Text("Annuleren") }
        LazyColumn {
            items(banks.filter { it.name.contains(query, ignoreCase = true) }) { bank ->
                Text(
                    text = bank.name,
                    modifier = Modifier
                        .fillMaxWidth()
                        .clickable { onPick(bank) }
                        .padding(vertical = 14.dp)
                )
                HorizontalDivider()
            }
        }
    }
}

@Composable
fun Overview(state: UiState, onRefresh: () -> Unit, onUnlink: () -> Unit) {
    LazyColumn(modifier = Modifier.fillMaxSize()) {
        item {
            if (state.balances.isEmpty()) {
                Text("Geen saldo opgehaald.")
            }
            state.balances.forEach { b ->
                Text(
                    text = formatMoney(b.amount, b.currency, false),
                    style = MaterialTheme.typography.headlineSmall,
                    fontWeight = FontWeight.Bold
                )
                Text(
                    text = listOf(b.name, b.type).filter { it.isNotBlank() }.joinToString(" | "),
                    style = MaterialTheme.typography.bodySmall
                )
                Spacer(Modifier.height(8.dp))
            }
            if (state.validUntil.isNotBlank()) {
                Text(
                    text = "Toestemming geldig tot: ${state.validUntil.take(10)}",
                    style = MaterialTheme.typography.bodySmall
                )
            }
            Spacer(Modifier.height(8.dp))
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Button(onClick = onRefresh) { Text("Vernieuwen") }
                OutlinedButton(onClick = onUnlink) { Text("Ontkoppelen") }
            }
            Spacer(Modifier.height(16.dp))
            Text(
                text = "Transacties (${state.transactions.size})",
                style = MaterialTheme.typography.titleMedium
            )
            Spacer(Modifier.height(8.dp))
        }
        items(state.transactions) { t ->
            TransactionRow(t)
            HorizontalDivider()
        }
    }
}

@Composable
fun TransactionRow(t: Transaction) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(vertical = 10.dp)
    ) {
        Column(modifier = Modifier.weight(1f)) {
            Text(
                text = t.counterparty.ifBlank { "Onbekend" },
                fontWeight = FontWeight.SemiBold,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
            if (t.description.isNotBlank()) {
                Text(
                    text = t.description,
                    style = MaterialTheme.typography.bodySmall,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis
                )
            }
            Text(t.date, style = MaterialTheme.typography.bodySmall)
        }
        Spacer(Modifier.width(12.dp))
        Text(
            text = formatMoney(t.amount, t.currency, !t.isCredit),
            color = if (t.isCredit) Color(0xFF2E7D32) else MaterialTheme.colorScheme.onSurface,
            fontWeight = FontWeight.SemiBold
        )
    }
}

fun formatMoney(amount: String, currency: String, negative: Boolean): String {
    return try {
        val value = BigDecimal(amount).abs().let { if (negative) it.negate() else it }
        val format = NumberFormat.getCurrencyInstance(Locale("nl", "NL"))
        if (currency.isNotBlank()) format.currency = Currency.getInstance(currency)
        format.format(value)
    } catch (e: Exception) {
        (if (negative) "-" else "") + amount + " " + currency
    }
}
