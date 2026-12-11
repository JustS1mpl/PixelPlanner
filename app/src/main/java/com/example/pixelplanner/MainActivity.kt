package com.example.pixelplanner

import android.app.DatePickerDialog
import android.app.TimePickerDialog
import android.appwidget.AppWidgetManager
import android.content.ComponentName
import android.content.Context
import android.os.Build
import android.os.Bundle
import android.widget.Toast
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.foundation.*
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import java.time.LocalDate
import java.time.DayOfWeek
import java.time.LocalTime
import java.time.format.TextStyle
import java.util.Locale

private val DAYS: List<String>
    get() = DayOfWeek.values().map { d ->
        d.getDisplayName(TextStyle.SHORT, Locale.getDefault()).replaceFirstChar { it.uppercase() }
    }
private val DATE_PATTERNS = listOf("EEEE, d MMM", "EEE, MMM d", "d MMMM yyyy", "EEEE", "EEE dd/MM")
private fun datePreview(pattern: String) =
    android.text.format.DateFormat.format(pattern, System.currentTimeMillis()).toString()
private val SWATCHES = listOf(
    0xFF202124, 0xFFF8F9FA, 0xFF1A73E8, 0xFF8AB4F8, 0xFF188038, 0xFF81C995,
    0xFFD93025, 0xFFF28B82, 0xFFF9AB00, 0xFFFDE293, 0xFF9334E6, 0xFFD7AEFB
).map { it.toInt() }

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        setContent { AppTheme { App() } }
    }
}

@Composable
fun AppTheme(content: @Composable () -> Unit) {
    val ctx = LocalContext.current
    val dark = isSystemInDarkTheme()
    val cs = when {
        Build.VERSION.SDK_INT >= 31 -> if (dark) dynamicDarkColorScheme(ctx) else dynamicLightColorScheme(ctx)
        dark -> darkColorScheme()
        else -> lightColorScheme()
    }
    MaterialTheme(colorScheme = cs, content = content)
}

private fun pinWidget(ctx: Context) {
    val m = AppWidgetManager.getInstance(ctx)
    if (m.isRequestPinAppWidgetSupported) {
        m.requestPinAppWidget(ComponentName(ctx, PlannerWidget::class.java), null, null)
    } else {
        Toast.makeText(ctx, ctx.getString(R.string.pin_hint), Toast.LENGTH_LONG).show()
    }
}

private fun pickTime(ctx: Context, current: String, cb: (String) -> Unit) {
    val t = runCatching { LocalTime.parse(current) }.getOrDefault(LocalTime.of(8, 30))
    TimePickerDialog(ctx, { _, h, m -> cb("%02d:%02d".format(h, m)) }, t.hour, t.minute, true).show()
}

private fun pickDate(ctx: Context, current: String, cb: (String) -> Unit) {
    val d = runCatching { LocalDate.parse(current) }.getOrDefault(LocalDate.now())
    DatePickerDialog(ctx, { _, y, m, day -> cb("%04d-%02d-%02d".format(y, m + 1, day)) },
        d.year, d.monthValue - 1, d.dayOfMonth).show()
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun App() {
    val ctx = LocalContext.current
    var tab by remember { mutableIntStateOf(0) }
    var lessons by remember { mutableStateOf(Store.lessons(ctx)) }
    var tasks by remember { mutableStateOf(Store.tasks(ctx)) }
    var prefs by remember { mutableStateOf(Store.prefs(ctx)) }

    Scaffold(topBar = {
        TopAppBar(
            title = { Text(stringResource(R.string.app_name)) },
            actions = { TextButton(onClick = { pinWidget(ctx) }) { Text(stringResource(R.string.add_widget)) } }
        )
    }) { pad ->
        Column(Modifier.padding(pad)) {
            TabRow(selectedTabIndex = tab) {
                listOf(stringResource(R.string.tab_classes), stringResource(R.string.tab_tasks), stringResource(R.string.tab_look)).forEachIndexed { i, t ->
                    Tab(selected = tab == i, onClick = { tab = i }, text = { Text(t) })
                }
            }
            when (tab) {
                0 -> LessonsTab(lessons) { lessons = it; Store.saveLessons(ctx, it); PlannerWidget.refreshAll(ctx) }
                1 -> TasksTab(tasks) { tasks = it; Store.saveTasks(ctx, it); PlannerWidget.refreshAll(ctx) }
                else -> LookTab(prefs) { prefs = it; Store.savePrefs(ctx, it); PlannerWidget.refreshAll(ctx) }
            }
        }
    }
}

// ---------- Classes ----------
@Composable
fun LessonsTab(items: List<Lesson>, onChange: (List<Lesson>) -> Unit) {
    var editing by remember { mutableStateOf<Lesson?>(null) }
    Box(Modifier.fillMaxSize()) {
        LazyColumn(
            contentPadding = PaddingValues(16.dp, 16.dp, 16.dp, 96.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            if (items.isEmpty()) item { Text(stringResource(R.string.no_classes)) }
            items(items.sortedWith(compareBy({ it.day }, { it.start })), key = { it.id }) { l ->
                ElevatedCard(onClick = { editing = l }, modifier = Modifier.fillMaxWidth()) {
                    Column(Modifier.padding(16.dp)) {
                        Text("${DAYS[l.day - 1]} · ${l.start}–${l.end}",
                            style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.primary)
                        Text(l.title, style = MaterialTheme.typography.titleMedium)
                        if (l.room.isNotBlank()) Text(l.room, style = MaterialTheme.typography.bodySmall)
                    }
                }
            }
        }
        FloatingActionButton(
            onClick = { editing = Lesson(System.currentTimeMillis(), LocalDate.now().dayOfWeek.value, "08:30", "09:15", "", "") },
            modifier = Modifier.align(Alignment.BottomEnd).padding(16.dp)
        ) { Icon(Icons.Default.Add, contentDescription = stringResource(R.string.add_class)) }
    }
    editing?.let { e ->
        LessonDialog(e, isNew = items.none { it.id == e.id }, onDismiss = { editing = null },
            onSave = { onChange(items.filter { x -> x.id != it.id } + it); editing = null },
            onDelete = { onChange(items.filter { it.id != e.id }); editing = null })
    }
}

@Composable
fun LessonDialog(init: Lesson, isNew: Boolean, onDismiss: () -> Unit, onSave: (Lesson) -> Unit, onDelete: () -> Unit) {
    val ctx = LocalContext.current
    var day by remember { mutableIntStateOf(init.day) }
    var start by remember { mutableStateOf(init.start) }
    var end by remember { mutableStateOf(init.end) }
    var title by remember { mutableStateOf(init.title) }
    var room by remember { mutableStateOf(init.room) }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(if (isNew) stringResource(R.string.new_class) else stringResource(R.string.edit_class)) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Chips(DAYS, day - 1) { day = it + 1 }
                OutlinedTextField(title, { title = it }, label = { Text(stringResource(R.string.subject)) }, singleLine = true)
                OutlinedTextField(room, { room = it }, label = { Text(stringResource(R.string.room_opt)) }, singleLine = true)
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedButton(onClick = { pickTime(ctx, start) { start = it } }) { Text(stringResource(R.string.start_at, start)) }
                    OutlinedButton(onClick = { pickTime(ctx, end) { end = it } }) { Text(stringResource(R.string.end_at, end)) }
                }
            }
        },
        confirmButton = {
            TextButton(onClick = {
                if (title.isNotBlank()) onSave(init.copy(day = day, start = start, end = end, title = title.trim(), room = room.trim()))
            }) { Text(stringResource(R.string.save)) }
        },
        dismissButton = {
            Row {
                if (!isNew) TextButton(onClick = onDelete) { Text(stringResource(R.string.delete)) }
                TextButton(onClick = onDismiss) { Text(stringResource(R.string.cancel)) }
            }
        }
    )
}

// ---------- Tasks ----------
@Composable
fun TasksTab(items: List<Task>, onChange: (List<Task>) -> Unit) {
    var editing by remember { mutableStateOf<Task?>(null) }
    Box(Modifier.fillMaxSize()) {
        LazyColumn(
            contentPadding = PaddingValues(16.dp, 16.dp, 16.dp, 96.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            if (items.isEmpty()) item { Text(stringResource(R.string.no_tasks)) }
            items(items.sortedWith(compareBy({ it.date }, { it.time })), key = { it.id }) { t ->
                ElevatedCard(onClick = { editing = t }, modifier = Modifier.fillMaxWidth()) {
                    Column(Modifier.padding(16.dp)) {
                        Text(t.date + if (t.time.isNotBlank()) " · ${t.time}" else "",
                            style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.primary)
                        Text(t.title, style = MaterialTheme.typography.titleMedium)
                    }
                }
            }
        }
        FloatingActionButton(
            onClick = { editing = Task(System.currentTimeMillis(), "", LocalDate.now().toString(), "") },
            modifier = Modifier.align(Alignment.BottomEnd).padding(16.dp)
        ) { Icon(Icons.Default.Add, contentDescription = stringResource(R.string.add_task)) }
    }
    editing?.let { e ->
        TaskDialog(e, isNew = items.none { it.id == e.id }, onDismiss = { editing = null },
            onSave = { onChange(items.filter { x -> x.id != it.id } + it); editing = null },
            onDelete = { onChange(items.filter { it.id != e.id }); editing = null })
    }
}

@Composable
fun TaskDialog(init: Task, isNew: Boolean, onDismiss: () -> Unit, onSave: (Task) -> Unit, onDelete: () -> Unit) {
    val ctx = LocalContext.current
    var title by remember { mutableStateOf(init.title) }
    var date by remember { mutableStateOf(init.date) }
    var time by remember { mutableStateOf(init.time) }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(if (isNew) stringResource(R.string.new_task) else stringResource(R.string.edit_task)) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                OutlinedTextField(title, { title = it }, label = { Text(stringResource(R.string.task_title)) }, singleLine = true)
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
                    OutlinedButton(onClick = { pickDate(ctx, date) { date = it } }) { Text(date) }
                    OutlinedButton(onClick = { pickTime(ctx, time.ifBlank { "09:00" }) { time = it } }) {
                        Text(time.ifBlank { stringResource(R.string.add_time) })
                    }
                    if (time.isNotBlank()) TextButton(onClick = { time = "" }) { Text("✕") }
                }
            }
        },
        confirmButton = {
            TextButton(onClick = { if (title.isNotBlank()) onSave(init.copy(title = title.trim(), date = date, time = time)) }) { Text(stringResource(R.string.save)) }
        },
        dismissButton = {
            Row {
                if (!isNew) TextButton(onClick = onDelete) { Text(stringResource(R.string.done_delete)) }
                TextButton(onClick = onDismiss) { Text(stringResource(R.string.cancel)) }
            }
        }
    )
}

// ---------- Look ----------
@Composable
fun LookTab(p: Prefs, onChange: (Prefs) -> Unit) {
    Column(
        Modifier.verticalScroll(rememberScrollState()).padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        Text(stringResource(R.string.colours), style = MaterialTheme.typography.titleMedium)
        Chips(listOf(stringResource(R.string.theme_you), stringResource(R.string.theme_light), stringResource(R.string.theme_dark), stringResource(R.string.theme_custom)), p.theme) { onChange(p.copy(theme = it)) }
        if (p.theme == 3) {
            ColorPicker(stringResource(R.string.c_bg), p.bg) { onChange(p.copy(bg = it)) }
            ColorPicker(stringResource(R.string.c_text), p.text) { onChange(p.copy(text = it)) }
            ColorPicker(stringResource(R.string.c_accent), p.accent) { onChange(p.copy(accent = it)) }
        }
        SliderRow(stringResource(R.string.opacity), p.opacity, 10..100) { onChange(p.copy(opacity = it)) }

        HorizontalDivider()
        Text(stringResource(R.string.sec_clock), style = MaterialTheme.typography.titleMedium)
        SliderRow(stringResource(R.string.clock_size), p.timeSize, 32..96) { onChange(p.copy(timeSize = it)) }
        SwitchRow(stringResource(R.string.bold_clock), p.timeBold) { onChange(p.copy(timeBold = it)) }
        SwitchRow(stringResource(R.string.h24), p.use24h) { onChange(p.copy(use24h = it)) }
        SwitchRow(stringResource(R.string.show_date), p.showDate) { onChange(p.copy(showDate = it)) }
        SliderRow(stringResource(R.string.date_size), p.dateSize, 10..28) { onChange(p.copy(dateSize = it)) }
        Chips(DATE_PATTERNS.map { datePreview(it) }, DATE_PATTERNS.indexOf(p.dateFormat)) {
            onChange(p.copy(dateFormat = DATE_PATTERNS[it]))
        }

        HorizontalDivider()
        Text(stringResource(R.string.sec_list), style = MaterialTheme.typography.titleMedium)
        SwitchRow(stringResource(R.string.show_classes), p.showLessons) { onChange(p.copy(showLessons = it)) }
        SwitchRow(stringResource(R.string.show_tasks), p.showTasks) { onChange(p.copy(showTasks = it)) }
        SwitchRow(stringResource(R.string.show_room), p.showRoom) { onChange(p.copy(showRoom = it)) }
        SwitchRow(stringResource(R.string.show_end), p.showEnd) { onChange(p.copy(showEnd = it)) }
        SliderRow(stringResource(R.string.list_size), p.itemSize, 10..22) { onChange(p.copy(itemSize = it)) }
        SliderRow(stringResource(R.string.max_classes), p.maxLessons, 1..8) { onChange(p.copy(maxLessons = it)) }
        SliderRow(stringResource(R.string.max_tasks), p.maxTasks, 1..8) { onChange(p.copy(maxTasks = it)) }

        Text(
            stringResource(R.string.tip),
            style = MaterialTheme.typography.bodySmall
        )
    }
}

@Composable
fun Chips(options: List<String>, selected: Int, onPick: (Int) -> Unit) {
    Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        options.forEachIndexed { i, o -> FilterChip(selected = selected == i, onClick = { onPick(i) }, label = { Text(o) }) }
    }
}

@Composable
fun SwitchRow(label: String, checked: Boolean, onChange: (Boolean) -> Unit) {
    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
        Text(label, Modifier.weight(1f))
        Switch(checked = checked, onCheckedChange = onChange)
    }
}

@Composable
fun SliderRow(label: String, value: Int, range: IntRange, onDone: (Int) -> Unit) {
    var v by remember(value) { mutableFloatStateOf(value.toFloat()) }
    Column {
        Text("$label: ${v.toInt()}")
        Slider(
            value = v, onValueChange = { v = it },
            valueRange = range.first.toFloat()..range.last.toFloat(),
            onValueChangeFinished = { onDone(v.toInt()) }
        )
    }
}

@Composable
fun ColorPicker(label: String, color: Int, onPick: (Int) -> Unit) {
    var hex by remember(color) { mutableStateOf("%06X".format(color and 0xFFFFFF)) }
    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
        Text(label)
        Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            SWATCHES.forEach { c ->
                Box(
                    Modifier.size(36.dp).clip(CircleShape).background(Color(c))
                        .border(1.dp, MaterialTheme.colorScheme.outline, CircleShape)
                        .clickable { onPick(c) }
                )
            }
        }
        OutlinedTextField(
            value = hex,
            onValueChange = {
                hex = it.uppercase().filter { ch -> ch in "0123456789ABCDEF" }.take(6)
                if (hex.length == 6) onPick(0xFF000000.toInt() or hex.toInt(16))
            },
            label = { Text(stringResource(R.string.hex_label)) }, singleLine = true
        )
    }
}
