package com.masroofy.app

import android.Manifest
import android.content.pm.PackageManager
import android.os.Build
import android.os.Bundle
import android.provider.Telephony
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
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
        val needed = buildList {
            add(Manifest.permission.READ_SMS)
            add(Manifest.permission.RECEIVE_SMS)
            if (Build.VERSION.SDK_INT >= 33) add(Manifest.permission.POST_NOTIFICATIONS)
        }.toTypedArray()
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

    @OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)
    @Composable
    private fun AppRoot() {
        var tab by remember { mutableIntStateOf(0) }
        var opening by remember { mutableStateOf(store.openingBalance().toString()) }
        var selected by remember { mutableStateOf(setOf<String>()) }
        var fromDate by remember { mutableStateOf<Long?>(null) }
        var toDate by remember { mutableStateOf<Long?>(null) }
        var openTx by remember { mutableStateOf<Transaction?>(null) }
        var notif by remember { mutableStateOf(store.notificationsEnabled()) }

        val transactions = remember(refresh) { store.all() }
        val rules = remember(refresh) { store.rules() }
        // Category of a transaction: the user's choice for that merchant, else a keyword guess. Income keeps its own label.
        val catOf: (Transaction) -> String = { tx -> Categorizer.effective(tx, rules) }
        val income = transactions.filter { it.direction == Direction.INCOME }.sumOf { it.amount }
        val expenses = transactions.filter { it.direction == Direction.EXPENSE }.sumOf { it.amount }
        val balance = store.openingBalance() + income - expenses

        // Home tab: income / expenses for the chosen period only (balance stays all-time).
        val inPeriod = transactions.filter { tx -> (fromDate == null || tx.date >= fromDate!!) && (toDate == null || tx.date <= toDate!!) }
        val pIncome = inPeriod.filter { it.direction == Direction.INCOME }.sumOf { it.amount }
        val pExpenses = inPeriod.filter { it.direction == Direction.EXPENSE }.sumOf { it.amount }
        val periodLabel = if (fromDate == null && toDate == null) "كل الفترة"
        else "من ${fromDate?.let { fmtDate(it) } ?: "البداية"} إلى ${toDate?.let { fmtDate(it) } ?: "النهاردة"}"

        val senders = remember(transactions) { transactions.map { it.sender }.distinct().sorted() }
        val filtered = transactions.filter { tx ->
            (selected.isEmpty() || tx.sender in selected) &&
                (fromDate == null || tx.date >= fromDate!!) &&
                (toDate == null || tx.date <= toDate!!)
        }
        val fReal = filtered
        val fIncome = fReal.filter { it.direction == Direction.INCOME }.sumOf { it.amount }
        val fExpenses = fReal.filter { it.direction == Direction.EXPENSE }.sumOf { it.amount }
        val byCategory = fReal.filter { it.direction == Direction.EXPENSE }
            .groupBy { catOf(it) }
            .map { it.key to it.value.sumOf { t -> t.amount } }
            .sortedByDescending { it.second }

        val byMerchant = fReal.filter { it.direction == Direction.EXPENSE }
            .groupBy { Categorizer.merchantOf(it.description) ?: "غير معروف" }
            .map { Triple(it.key, it.value.size, it.value.sumOf { t -> t.amount }) }
            .sortedByDescending { it.third }
            .take(10)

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
                                    Text(periodLabel, color = Muted, fontSize = 12.sp)
                                    Spacer(Modifier.height(6.dp))
                                    Row(Modifier.fillMaxWidth()) {
                                        Column(Modifier.weight(1f)) {
                                            Text("إجمالي الدخل", color = Muted, fontSize = 13.sp)
                                            Text(money(pIncome), fontSize = 18.sp, fontWeight = FontWeight.Bold)
                                        }
                                        Column(Modifier.weight(1f)) {
                                            Text("إجمالي المصروفات", color = Muted, fontSize = 13.sp)
                                            Text(money(pExpenses), fontSize = 18.sp, fontWeight = FontWeight.Bold)
                                        }
                                    }
                                    Spacer(Modifier.height(12.dp))
                                    HorizontalDivider(color = Color(0xFF2A2A2A))
                                    Spacer(Modifier.height(12.dp))
                                    Text("آخر عملية", color = Muted)
                                    val last = transactions.firstOrNull()
                                    if (last == null) Text("لسه مفيش عمليات")
                                    else TxRow(last, catOf(last)) { openTx = last }
                                }
                            }
                            item {
                                DateRangeCard(
                                    fromDate = fromDate,
                                    toDate = toDate,
                                    onFromDate = { fromDate = it },
                                    onToDate = { toDate = it }
                                )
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
                                AppCard {
                                    Row(verticalAlignment = Alignment.CenterVertically) {
                                        Column(Modifier.weight(1f)) {
                                            Text("تنبيهات العمليات", fontWeight = FontWeight.Bold)
                                            Text("إشعار فوري أول ما توصل رسالة خصم أو إيداع أو تحويل جديدة.", color = Muted, fontSize = 12.sp)
                                        }
                                        Switch(checked = notif, onCheckedChange = { notif = it; store.setNotificationsEnabled(it) })
                                    }
                                }
                            }
                            item {
                                Text("بنحسب بس رسائل الأهلي وCIB اللي فيها «تم خصم» أو «تم إيداع» أو «تم تحويل مبلغ». اضغط على أي عملية تشوف الرسالة الأصلية أو تتجاهلها.", color = Muted, fontSize = 12.sp)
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
                                                Text(money(c.second) + "  (" + (if (fExpenses > 0) (c.second / fExpenses * 100).toInt() else 0) + "%)", fontWeight = FontWeight.Bold)
                                            }
                                        }
                                    }
                                }
                            }
                            item {
                                AppCard {
                                    Text("صرفت فين؟", fontWeight = FontWeight.Bold)
                                    Text("أكتر الأماكن والأشخاص اللي اتصرف عليهم", color = Muted, fontSize = 12.sp)
                                    Spacer(Modifier.height(8.dp))
                                    if (byMerchant.isEmpty()) Text("مفيش مصروفات في الاختيار ده", color = Muted)
                                    byMerchant.forEach { (name, count, total) ->
                                        Row(Modifier.fillMaxWidth().padding(vertical = 5.dp), verticalAlignment = Alignment.CenterVertically) {
                                            Column(Modifier.weight(1f)) {
                                                Text(name)
                                                Text("$count عملية", color = Muted, fontSize = 12.sp)
                                            }
                                            Text(money(total), fontWeight = FontWeight.Bold)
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
                                TxRow(tx, catOf(tx)) { openTx = tx }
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
            val merchant = Categorizer.merchantOf(tx.description)
            val merchantKey = merchant?.lowercase()
            val current = catOf(tx)
            AlertDialog(
                onDismissRequest = { openTx = null },
                title = { Text(merchant ?: current) },
                text = {
                    Column(Modifier.verticalScroll(rememberScrollState())) {
                        Text("${money(tx.amount)} · ${tx.sender}", fontWeight = FontWeight.Bold)
                        Spacer(Modifier.height(8.dp))
                        if (tx.direction == Direction.EXPENSE) {
                            Text("التصنيف: $current", color = Muted, fontSize = 13.sp)
                            Text(
                                if (merchantKey != null) "غيّر التصنيف (هيتطبق على كل عمليات «$merchant»):"
                                else "الرسالة مش فيها اسم مكان، فمش هقدر أحفظ تصنيف ليها.",
                                color = Muted, fontSize = 12.sp
                            )
                            if (merchantKey != null) {
                                Spacer(Modifier.height(6.dp))
                                FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                                    Categorizer.ALL.forEach { c ->
                                        FilterChip(
                                            selected = c == current,
                                            onClick = { store.setRule(merchantKey, c); refresh++ },
                                            label = { Text(c) }
                                        )
                                    }
                                }
                            }
                            Spacer(Modifier.height(10.dp))
                        }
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
private fun TxRow(tx: Transaction, category: String, onClick: () -> Unit) {
    ListItem(
        modifier = Modifier.clickable(onClick = onClick),
        colors = ListItemDefaults.colors(containerColor = Color.Transparent),
        headlineContent = { Text(Categorizer.merchantOf(tx.description) ?: category) },
        supportingContent = { Text(category + " · " + SimpleDateFormat("dd/MM/yyyy HH:mm", Locale.US).format(Date(tx.date)) + " · " + tx.sender, color = Muted) },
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
