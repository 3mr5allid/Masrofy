package com.masroofy.app

import android.Manifest
import android.content.pm.PackageManager
import android.os.Bundle
import android.provider.Telephony
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import androidx.core.content.ContextCompat
import java.text.NumberFormat
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

class MainActivity : ComponentActivity() {
    private lateinit var store: TransactionStore
    private var refresh by mutableIntStateOf(0)
    private val permissionLauncher = registerForActivityResult(ActivityResultContracts.RequestMultiplePermissions()) { result ->
        if (result[Manifest.permission.READ_SMS] == true) importInbox()
        refresh++
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        store = TransactionStore(this)
        val needed = arrayOf(Manifest.permission.READ_SMS, Manifest.permission.RECEIVE_SMS)
        if (needed.any { ContextCompat.checkSelfPermission(this, it) != PackageManager.PERMISSION_GRANTED }) {
            permissionLauncher.launch(needed)
        } else importInbox()
        setContent {
            MaterialTheme {
                var opening by remember { mutableStateOf(store.openingBalance().toString()) }
                var selected by remember { mutableStateOf(setOf<String>()) }
                var fromDate by remember { mutableStateOf<Long?>(null) }
                var toDate by remember { mutableStateOf<Long?>(null) }
                val transactions = remember(refresh) { store.all() }
                val income = transactions.filter { it.direction == Direction.INCOME }.sumOf { it.amount }
                val expenses = transactions.filter { it.direction == Direction.EXPENSE }.sumOf { it.amount }
                val balance = store.openingBalance() + income - expenses

                // Sources = senders of the SMS messages that were parsed as transactions.
                val senders = remember(transactions) { transactions.map { it.sender }.distinct().sorted() }
                val filtered = transactions.filter { tx ->
                    (selected.isEmpty() || tx.sender in selected) &&
                        (fromDate == null || tx.date >= fromDate!!) &&
                        (toDate == null || tx.date <= toDate!!)
                }
                val fIncome = filtered.filter { it.direction == Direction.INCOME }.sumOf { it.amount }
                val fExpenses = filtered.filter { it.direction == Direction.EXPENSE }.sumOf { it.amount }

                LazyColumn(Modifier.fillMaxSize(), contentPadding = PaddingValues(20.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                    item {
                        Text("Masroofy", style = MaterialTheme.typography.headlineLarge)
                        Text("إدارة فلوسك بشكل أبسط", style = MaterialTheme.typography.bodyMedium)
                    }
                    item {
                        Card(Modifier.fillMaxWidth()) {
                            Column(Modifier.padding(18.dp)) {
                                Text("الرصيد المحسوب", style = MaterialTheme.typography.titleMedium)
                                Text(money(balance), style = MaterialTheme.typography.headlineMedium)
                                Spacer(Modifier.height(8.dp))
                                Text("دخل: ${money(income)}")
                                Text("مصروفات: ${money(expenses)}")
                            }
                        }
                    }
                    item {
                        OutlinedTextField(value = opening, onValueChange = { opening = it }, label = { Text("الرصيد الافتتاحي بالجنيه") }, singleLine = true)
                        Button(onClick = { opening.toDoubleOrNull()?.let { store.setOpeningBalance(it); refresh++ } }) { Text("حفظ الرصيد الافتتاحي") }
                    }
                    item {
                        SourceFilterCard(
                            senders = senders,
                            selected = selected,
                            onToggle = { s -> selected = if (s in selected) selected - s else selected + s },
                            onClearSources = { selected = emptySet() },
                            fromDate = fromDate,
                            toDate = toDate,
                            onFromDate = { fromDate = it },
                            onToDate = { toDate = it }
                        )
                    }
                    item {
                        Card(Modifier.fillMaxWidth()) {
                            Column(Modifier.padding(18.dp)) {
                                Text("التقرير الناتج", style = MaterialTheme.typography.titleMedium)
                                Text("إجمالي المصروفات: ${money(fExpenses)}", style = MaterialTheme.typography.titleLarge)
                                Text("إجمالي الدخل: ${money(fIncome)}")
                                Text("عدد العمليات: ${filtered.size}")
                            }
                        }
                    }
                    item { Text("آخر العمليات", style = MaterialTheme.typography.titleLarge) }
                    items(filtered, key = { it.key }) { tx ->
                        ListItem(
                            headlineContent = { Text(tx.category) },
                            supportingContent = { Text(SimpleDateFormat("dd/MM/yyyy HH:mm", Locale.getDefault()).format(Date(tx.date)) + " · " + tx.sender) },
                            trailingContent = { Text((if (tx.direction == Direction.INCOME) "+" else "−") + money(tx.amount)) }
                        )
                        HorizontalDivider()
                    }
                    item {
                        Text("تُحفظ البيانات محليًا على الجهاز. راجع العمليات لأن تنسيقات رسائل البنوك تختلف.", style = MaterialTheme.typography.bodySmall)
                    }
                }
            }
        }
    }

    private fun importInbox() {
        if (ContextCompat.checkSelfPermission(this, Manifest.permission.READ_SMS) != PackageManager.PERMISSION_GRANTED) return
        val store = TransactionStore(this)
        contentResolver.query(Telephony.Sms.Inbox.CONTENT_URI, arrayOf("address", "body", "date"), null, null, "date DESC")?.use { cursor ->
            val address = cursor.getColumnIndex("address"); val body = cursor.getColumnIndex("body"); val date = cursor.getColumnIndex("date")
            while (cursor.moveToNext()) {
                val tx = SmsParser.parse(cursor.getString(address).orEmpty(), cursor.getString(body).orEmpty(), cursor.getLong(date))
                if (tx != null) store.addIfNew(tx)
            }
        }
        store.close()
        refresh++
    }

    private fun money(value: Double): String = NumberFormat.getNumberInstance(Locale("ar", "EG")).format(value) + " ج.م"
}
