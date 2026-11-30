package com.masroofy.app

import androidx.compose.foundation.layout.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.dp
import java.text.SimpleDateFormat
import java.util.Calendar
import java.util.Date
import java.util.Locale
import java.util.TimeZone

val AppCardColor = Color(0xFF141414)

/** DatePicker returns UTC midnight; convert the picked day to local start/end of that day. */
private fun localDay(utcMs: Long, endOfDay: Boolean): Long {
    val u = Calendar.getInstance(TimeZone.getTimeZone("UTC")).apply { timeInMillis = utcMs }
    return Calendar.getInstance().apply {
        clear()
        if (endOfDay) {
            set(u.get(Calendar.YEAR), u.get(Calendar.MONTH), u.get(Calendar.DAY_OF_MONTH), 23, 59, 59)
            set(Calendar.MILLISECOND, 999)
        } else {
            set(u.get(Calendar.YEAR), u.get(Calendar.MONTH), u.get(Calendar.DAY_OF_MONTH), 0, 0, 0)
        }
    }.timeInMillis
}

private fun startOfToday(daysBack: Int, firstOfMonth: Boolean): Long = Calendar.getInstance().apply {
    if (firstOfMonth) set(Calendar.DAY_OF_MONTH, 1) else add(Calendar.DAY_OF_YEAR, -daysBack)
    set(Calendar.HOUR_OF_DAY, 0); set(Calendar.MINUTE, 0); set(Calendar.SECOND, 0); set(Calendar.MILLISECOND, 0)
}.timeInMillis

fun fmtDate(ms: Long): String = SimpleDateFormat("dd/MM/yyyy", Locale.getDefault()).format(Date(ms))

/** Quick presets + from/to date buttons. Used on both the Home and Expenses tabs. */
@OptIn(ExperimentalLayoutApi::class, ExperimentalMaterial3Api::class)
@Composable
fun DateRangeSection(
    fromDate: Long?,
    toDate: Long?,
    onFromDate: (Long?) -> Unit,
    onToDate: (Long?) -> Unit
) {
    var picking by remember { mutableStateOf<String?>(null) }
    FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        AssistChip(onClick = { onFromDate(startOfToday(0, true)); onToDate(null) }, label = { Text("الشهر ده") })
        AssistChip(onClick = { onFromDate(startOfToday(30, false)); onToDate(null) }, label = { Text("آخر 30 يوم") })
        AssistChip(onClick = { onFromDate(startOfToday(7, false)); onToDate(null) }, label = { Text("آخر 7 أيام") })
        AssistChip(onClick = { onFromDate(null); onToDate(null) }, label = { Text("كل الفترة") })
    }
    Spacer(Modifier.height(8.dp))
    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        OutlinedButton(onClick = { picking = "from" }, modifier = Modifier.weight(1f)) {
            Text(fromDate?.let { fmtDate(it) } ?: "من تاريخ")
        }
        OutlinedButton(onClick = { picking = "to" }, modifier = Modifier.weight(1f)) {
            Text(toDate?.let { fmtDate(it) } ?: "إلى تاريخ")
        }
    }
    if (picking != null) {
        val state = rememberDatePickerState()
        DatePickerDialog(
            onDismissRequest = { picking = null },
            confirmButton = {
                TextButton(onClick = {
                    state.selectedDateMillis?.let { ms ->
                        if (picking == "from") onFromDate(localDay(ms, false)) else onToDate(localDay(ms, true))
                    }
                    picking = null
                }) { Text("تم") }
            },
            dismissButton = { TextButton(onClick = { picking = null }) { Text("إلغاء") } }
        ) { DatePicker(state = state) }
    }
}

@Composable
fun DateRangeCard(fromDate: Long?, toDate: Long?, onFromDate: (Long?) -> Unit, onToDate: (Long?) -> Unit) {
    Card(Modifier.fillMaxWidth(), colors = CardDefaults.cardColors(containerColor = AppCardColor)) {
        Column(Modifier.padding(16.dp)) {
            Text("اختار المدة", style = MaterialTheme.typography.titleMedium)
            Text("الدخل والمصروفات تحت هتتحسب للمدة دي.", style = MaterialTheme.typography.bodySmall)
            Spacer(Modifier.height(8.dp))
            DateRangeSection(fromDate, toDate, onFromDate, onToDate)
        }
    }
}

/** Multi-select source filter (SMS senders found on the device) + date range. Empty selection = all sources. */
@OptIn(ExperimentalLayoutApi::class)
@Composable
fun SourceFilterCard(
    senders: List<String>,
    selected: Set<String>,
    onToggle: (String) -> Unit,
    onClearSources: () -> Unit,
    fromDate: Long?,
    toDate: Long?,
    onFromDate: (Long?) -> Unit,
    onToDate: (Long?) -> Unit
) {
    Card(Modifier.fillMaxWidth(), colors = CardDefaults.cardColors(containerColor = AppCardColor)) {
        Column(Modifier.padding(16.dp)) {
            Text("مصادر المعاملات", style = MaterialTheme.typography.titleMedium)
            Text("اختار مصدر أو أكتر، والتقرير هيجمع معاملاتهم مع بعض.", style = MaterialTheme.typography.bodySmall)
            Spacer(Modifier.height(8.dp))
            if (senders.isEmpty()) Text("مفيش مصادر لسه — هتظهر هنا لما الرسائل البنكية تتقرأ.")
            FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                senders.forEach { s ->
                    FilterChip(selected = s in selected, onClick = { onToggle(s) }, label = { Text(s) })
                }
            }
            TextButton(onClick = onClearSources, enabled = selected.isNotEmpty()) { Text("إلغاء تحديد الكل") }
            HorizontalDivider()
            Spacer(Modifier.height(8.dp))
            Text("الفترة الزمنية", style = MaterialTheme.typography.titleMedium)
            Spacer(Modifier.height(8.dp))
            DateRangeSection(fromDate, toDate, onFromDate, onToDate)
        }
    }
}
