package com.masroofy.app

import android.Manifest
import android.content.pm.PackageManager
import android.os.Bundle
import android.provider.Telephony
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.content.ContextCompat
import java.text.NumberFormat
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

private val Green = Color(0xFF2ECC71)
private val Red = Color(0xFFE5484D)
private val Muted = Color(0xFF9AA0A6)
private val ChartColors = listOf(
    Color(0xFF8AB4F8), Color(0xFF00BFA5), Color(0xFFFFCA28), Color(0xFFE5484D),
    Color(0xFFB388FF), Color(0xFFFF8A65), Color(0xFF80CBC4)
)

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
            MaterialTheme(
                colorScheme = darkColorScheme(
                    primary = Color(0xFF8AB4F8),
                    background = Color.Black,
                    surface = Color.Black,
                    onBackground = Color.White,
                    onSurface = Color.White
                )
            ) {
                // The whole UI is Arabic, so lay it out right-to-left.
                CompositionLocalProvider(LocalLayoutDirection provides LayoutDirection.Rtl) { AppRoot() }
            }
        }
    }

    @OptIn(ExperimentalMaterial3Api::class)
    @Composable
    private fun AppRoot() {
        var tab by remember { mutableIntStateOf(0) }
        var opening by remember { mutableStateOf(store.openingBalance().toString()) }
        var selected by remember { mutableStateOf(setOf<String>()) }
        var fromDate by remember { mutableStateOf<Long?>(null) }
        var toDate by remember { mutableStateOf<Long?>(null) }
        var openTx by remember { mutableStateOf<Transaction?>(null) }

        val transactions = remember(refresh) { store.all() }
        // Transfers between your own accounts are shown but never counted as income/expense.
        val real = transactions.filter { it.category != SmsParser.TRANSFER }
        val income = real.filter { it.direction == Direction.INCOME }.sumOf { it.amount }
        val expenses = real.filter { it.direction == Direction.EXPENSE }.sumOf { it.amount }
        val balance = store.openingBalance() + income - expenses

        val senders = remember(transactions) { transactions.map { it.sender }.distinct().sorted() }
        val filtered = transactions.filter { tx ->
            (selected.isEmpty() || tx.sender in selected) &&
                (fromDate == null || tx.date >= fromDate!!) &&
                (toDate == null || tx.date <= toDate!!)
        }
        val fReal = filtered.filter { it.category != SmsParser.TRANSFER }
        val fIncome = fReal.filter { it.direction == Direction.INCOME }.sumOf { it.amount }
        val fExpenses = fReal.filter { it.direction == Direction.EXPENSE }.sumOf { it.amount }
        val byCategory = fReal.filter { it.direction == Direction.EXPENSE }
            .groupBy { it.category }
            .map { it.key to it.value.sumOf { t -> t.amount } }
            .sortedByDescending { it.second }

        Surface(Modifier.fillMaxSize(), color = MaterialTheme.colorScheme.background) {
            Column(Modifier.fillMaxSize().statusBarsPadding()) {
                Box(Modifier.weight(1f)) {
                    when (tab) {
                        0 -> LazyColumn(Modifier.fillMaxSize(), contentPadding = PaddingValues(20.dp), verticalArrangement = Arrangement.spacedBy(14.dp)) {
                            item {
                                Text("Masroofy", fontSize = 28.sp, fontWeight = FontWeight.Bold)
                                Text("إدارة فلوسك بشكل أبسط", color = Muted)
                            }
                            item {
                                AppCard {
                                    Text("الرصيد المتاح", color = Muted)
                                    Text(money(balance), fontSize = 32.sp, fontWeight = FontWeight.Bold, color = if (balance >= 0) Green else Red)
                                    Spacer(Modifier.height(12.dp))
                                    HorizontalDivider(color = Color(0xFF2A2A2A))
                                    Spacer(Modifier.height(12.dp))
                                    Row(Modifier.fillMaxWidth()) {
                                        Column(Modifier.weight(1f)) {
                                            Text("إجمالي الدخل", color = Muted, fontSize = 13.sp)
                                            Text(money(income), fontSize = 18.sp, fontWeight = FontWeight.Bold)
                                        }
                                        Column(Modifier.weight(1f)) {
                                            Text("إجمالي المصروفات", color = Muted, fontSize = 13.sp)
                                            Text(money(expenses), fontSize = 18.sp, fontWeight = FontWeight.Bold)
                                        }
                                    }
                                    Spacer(Modifier.height(12.dp))
                                    HorizontalDivider(color = Color(0xFF2A2A2A))
                                    Spacer(Modifier.height(12.dp))
                                    Text("آخر عملية", color = Muted)
                                    val last = transactions.firstOrNull()
                                    if (last == null) Text("لسه مفيش عمليات")
                                    else TxRow(last) { openTx = last }
                                }
                            }
                            item {
                                AppCard {
                                    Text("الرصيد الافتتاحي", fontWeight = FontWeight.Bold)
                                    Text("الرصيد بيتحسب من الرصيد الافتتاحي + الدخل − المصروفات.", color = Muted, fontSize = 12.sp)
                                    Spacer(Modifier.height(8.dp))
                                    OutlinedTextField(value = opening, onValueChange = { opening = it }, label = { Text("الرصيد بالجنيه") }, singleLine = true)
                                    Spacer(Modifier.height(8.dp))
                                    Button(onClick = { opening.toDoubleOrNull()?.let { store.setOpeningBalance(it); refresh++ } }) { Text("حفظ") }
                                }
                            }
                            item {
                                Text("التحويلات بين حساباتك مش بتتحسب دخل ولا مصروف. اضغط على أي عملية تشوف الرسالة الأصلية أو تتجاهلها.", color = Muted, fontSize = 12.sp)
                            }
                        }

                        1 -> LazyColumn(Modifier.fillMaxSize(), contentPadding = PaddingValues(20.dp), verticalArrangement = Arrangement.spacedBy(14.dp)) {
                            item { Text("المصروفات", fontSize = 24.sp, fontWeight = FontWeight.Bold) }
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
                                AppCard {
                                    Text("التقرير الناتج", color = Muted)
                                    Text(money(fExpenses), fontSize = 28.sp, fontWeight = FontWeight.Bold)
                                    Text("إجمالي الدخل: ${money(fIncome)}", color = Muted)
                                    Text("عدد العمليات: ${filtered.size}", color = Muted)
                                }
                            }
                            item {
                                AppCard {
                                    Text("المصروفات حسب التصنيف", fontWeight = FontWeight.Bold)
                                    if (byCategory.isEmpty()) {
                                        Text("مفيش مصروفات في الاختيار ده", color = Muted)
                                    } else {
                                        Spacer(Modifier.height(12.dp))
                                        DonutChart(
                                            slices = byCategory.mapIndexed { i, c -> c.second.toFloat() to ChartColors[i % ChartColors.size] },
                                            modifier = Modifier.fillMaxWidth().height(200.dp)
                                        )
                                        Spacer(Modifier.height(12.dp))
                                        byCategory.forEachIndexed { i, c ->
                                            Row(Modifier.fillMaxWidth().padding(vertical = 4.dp), verticalAlignment = Alignment.CenterVertically) {
                                                Box(Modifier.size(12.dp).background(ChartColors[i % ChartColors.size], RoundedCornerShape(3.dp)))
                                                Spacer(Modifier.width(8.dp))
                                                Text(c.first, Modifier.weight(1f))
                                                Text(money(c.second), fontWeight = FontWeight.Bold)
                                            }
                                        }
                                    }
                                }
                            }
                        }

                        else -> LazyColumn(Modifier.fillMaxSize(), contentPadding = PaddingValues(vertical = 20.dp)) {
                            item {
                                Text("العمليات", fontSize = 24.sp, fontWeight = FontWeight.Bold, modifier = Modifier.padding(horizontal = 20.dp))
                                Text("${filtered.size} عملية — اضغط على أي عملية تشوف الرسالة الأصلية", color = Muted, fontSize = 12.sp, modifier = Modifier.padding(horizontal = 20.dp, vertical = 4.dp))
                            }
                            items(filtered, key = { it.key }) { tx ->
                                TxRow(tx) { openTx = tx }
                                HorizontalDivider(color = Color(0xFF2A2A2A))
                            }
                        }
                    }
                }
                NavigationBar(containerColor = Color(0xFF0E0E0E)) {
                    listOf("🏠" to "الرئيسية", "📊" to "المصروفات", "🧾" to "العمليات").forEachIndexed { i, (icon, label) ->
                        NavigationBarItem(selected = tab == i, onClick = { tab = i }, icon = { Text(icon) }, label = { Text(label) })
                    }
                }
            }
        }

        openTx?.let { tx ->
            AlertDialog(
                onDismissRequest = { openTx = null },
                title = { Text(tx.category) },
                text = {
                    Column {
                        Text("${money(tx.amount)} · ${tx.sender}", fontWeight = FontWeight.Bold)
                        Spacer(Modifier.height(8.dp))
                        Text("الرسالة الأصلية:", color = Muted, fontSize = 12.sp)
                        Text(tx.description)
                    }
                },
                confirmButton = { TextButton(onClick = { openTx = null }) { Text("إغلاق") } },
                dismissButton = { TextButton(onClick = { store.ignore(tx.key); refresh++; openTx = null }) { Text("تجاهل العملية دي", color = Red) } }
            )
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
}

private fun money(value: Double): String =
    NumberFormat.getNumberInstance(Locale.US).apply { maximumFractionDigits = 2 }.format(value) + " EGP"

@Composable
private fun AppCard(content: @Composable ColumnScope.() -> Unit) {
    Card(Modifier.fillMaxWidth(), shape = RoundedCornerShape(22.dp), colors = CardDefaults.cardColors(containerColor = AppCardColor)) {
        Column(Modifier.padding(18.dp), content = content)
    }
}

@Composable
private fun TxRow(tx: Transaction, onClick: () -> Unit) {
    ListItem(
        modifier = Modifier.clickable(onClick = onClick),
        colors = ListItemDefaults.colors(containerColor = Color.Transparent),
        headlineContent = { Text(tx.category) },
        supportingContent = { Text(SimpleDateFormat("dd/MM/yyyy HH:mm", Locale.US).format(Date(tx.date)) + " · " + tx.sender, color = Muted) },
        trailingContent = {
            val income = tx.direction == Direction.INCOME
            Text((if (income) "+" else "−") + money(tx.amount), color = if (income) Green else Red, fontWeight = FontWeight.Bold)
        }
    )
}

@Composable
private fun DonutChart(slices: List<Pair<Float, Color>>, modifier: Modifier = Modifier) {
    Canvas(modifier) {
        val total = slices.sumOf { it.first.toDouble() }.toFloat()
        if (total <= 0f) return@Canvas
        val stroke = size.minDimension * 0.22f
        val inset = stroke / 2f
        val diameter = size.minDimension - stroke
        val left = (size.width - diameter) / 2f
        var start = -90f
        slices.forEach { (value, color) ->
            val sweep = value / total * 360f
            drawArc(
                color = color,
                startAngle = start,
                sweepAngle = maxOf(sweep - 1.5f, 0.5f),
                useCenter = false,
                topLeft = Offset(left, inset),
                size = Size(diameter, diameter),
                style = Stroke(width = stroke)
            )
            start += sweep
        }
    }
}
