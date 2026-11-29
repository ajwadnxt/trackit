package com.ajwadnxt.trackit

import android.app.Application
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.unit.dp
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import androidx.lifecycle.viewmodel.compose.viewModel
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.*
import kotlinx.coroutines.launch
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId
import java.time.format.DateTimeFormatter

// ---------- helpers ----------
val palette = listOf(0xFF4A90E2, 0xFFCB6B80, 0xFF6AAE76, 0xFF4AA67E, 0xFFE0A040, 0xFF9B6BE0)
val kinds = listOf("Workout" to "min", "Food" to "kcal", "Expense" to "", "Hobby" to "min")

fun fmt(sec: Int) = "${sec / 3600}h %02dm".format((sec % 3600) / 60)
fun num(a: Double) = if (a % 1.0 == 0.0) a.toLong().toString() else "%.2f".format(a)
fun dayOf(ms: Long): LocalDate = Instant.ofEpochMilli(ms).atZone(ZoneId.systemDefault()).toLocalDate()
fun parseMin(s: String): Int? {
    val p = s.trim().split(":")
    val h = p[0].toIntOrNull() ?: return null
    return h * 60 + (p.getOrNull(1)?.toIntOrNull() ?: 0)
}
fun hm(m: Int) = "%02d:%02d".format(m / 60, m % 60)
fun mondayOf(d: LocalDate): LocalDate = d.minusDays((d.dayOfWeek.value - 1).toLong())

// ---------- state ----------
@OptIn(ExperimentalCoroutinesApi::class)
class VM(app: Application) : AndroidViewModel(app) {
    private val dao = AppDb.get(app).dao()
    private fun <T> Flow<T>.state(init: T) = stateIn(viewModelScope, SharingStarted.Eagerly, init)

    val spaces = dao.spaces().state(emptyList())
    val subjects = dao.allSubjects().state(emptyList())
    val topics = dao.allTopics().state(emptyList())
    val sessions = dao.allSessions().state(emptyList())
    val entries = dao.allEntries().state(emptyList())
    val selSpace = MutableStateFlow<Long?>(null)
    val selDate = MutableStateFlow(LocalDate.now())
    val slots = selDate.flatMapLatest { dao.slots(it.toString()) }.state(emptyList())
    val logKind = MutableStateFlow("Workout")

    // timer (stopwatch). Survives tab changes, not process death.
    var timerSubject by mutableStateOf<Long?>(null)
    var timerStart by mutableStateOf<Long?>(null)
    var timerAccum by mutableLongStateOf(0L)

    private fun io(b: suspend () -> Unit) { viewModelScope.launch { b() } }

    fun addSpace(n: String) = io { selSpace.value = dao.insertSpace(Space(name = n.trim())) }
    fun addSubject(n: String) { val sp = selSpace.value ?: return
        io { dao.insertSubject(Subject(spaceId = sp, name = n.trim(), color = palette[subjects.value.size % palette.size])) } }
    fun deleteSubject(id: Long) = io { dao.deleteTopicsOf(id); dao.deleteSessionsOf(id); dao.deleteSubject(id) }
    fun addTopic(subject: Long, parent: Long?, n: String) = io { dao.insertTopic(Topic(subjectId = subject, parentId = parent, name = n.trim())) }
    fun toggle(t: Topic) = io { dao.updateTopic(t.copy(done = !t.done)) }
    fun deleteTopic(id: Long) = io { dao.deleteTopic(id) }

    fun startTimer(id: Long) {
        if (timerSubject != null) return
        timerSubject = id; timerAccum = 0; timerStart = System.currentTimeMillis()
    }
    fun pause() { timerStart?.let { timerAccum += System.currentTimeMillis() - it }; timerStart = null }
    fun resume() { if (timerSubject != null && timerStart == null) timerStart = System.currentTimeMillis() }
    fun finish() {
        pause()
        val id = timerSubject; val s = (timerAccum / 1000).toInt()
        if (id != null && s >= 10) io { dao.insertSession(Session(subjectId = id, startMs = System.currentTimeMillis() - timerAccum, seconds = s)) }
        discard()
    }
    fun discard() { timerSubject = null; timerStart = null; timerAccum = 0 }

    fun addSlot(t: String, s: Int, e: Int) = io { dao.insertSlot(TimeSlot(title = t.trim(), date = selDate.value.toString(), startMin = s, endMin = e)) }
    fun deleteSlot(id: Long) = io { dao.deleteSlot(id) }
    fun addEntry(title: String, amt: Double, note: String) =
        io { dao.insertEntry(Entry(kind = logKind.value, title = title.trim(), amount = amt, note = note, ts = System.currentTimeMillis())) }
    fun deleteEntry(id: Long) = io { dao.deleteEntry(id) }
}

// ---------- UI ----------
class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContent {
            MaterialTheme(colorScheme = darkColorScheme(
                primary = Color(0xFF4C5FFF), background = Color(0xFF0A0B10),
                surface = Color(0xFF1A1C25), onSurface = Color.White, onBackground = Color.White)) {
                Surface(Modifier.fillMaxSize(), color = MaterialTheme.colorScheme.background) { App(viewModel()) }
            }
        }
    }
}

@Composable fun App(vm: VM) {
    var tab by remember { mutableIntStateOf(0) }
    val tabs = listOf("Study" to "📚", "Plan" to "🗓", "Log" to "📝", "Stats" to "📊")
    Scaffold(
        containerColor = MaterialTheme.colorScheme.background,
        bottomBar = {
            NavigationBar(containerColor = MaterialTheme.colorScheme.background) {
                tabs.forEachIndexed { i, (l, e) ->
                    NavigationBarItem(selected = tab == i, onClick = { tab = i }, icon = { Text(e) }, label = { Text(l) })
                }
            }
        }
    ) { pad ->
        Box(Modifier.padding(pad).fillMaxSize()) {
            when (tab) { 0 -> StudyTab(vm); 1 -> PlanTab(vm); 2 -> LogTab(vm); else -> StatsTab(vm) }
        }
    }
}

@Composable fun FormDialog(title: String, labels: List<String>, onOk: (List<String>) -> Unit, onDismiss: () -> Unit) {
    val vals = remember { mutableStateListOf(*Array(labels.size) { "" }) }
    AlertDialog(
        onDismissRequest = onDismiss, title = { Text(title) },
        text = { Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
            labels.forEachIndexed { i, l -> OutlinedTextField(vals[i], { vals[i] = it }, label = { Text(l) }, singleLine = true) }
        } },
        confirmButton = { TextButton({ if (vals[0].isNotBlank()) onOk(vals.toList()); onDismiss() }) { Text("Save") } },
        dismissButton = { TextButton(onDismiss) { Text("Cancel") } }
    )
}

// ----- Study -----
@Composable fun StudyTab(vm: VM) {
    val spaces by vm.spaces.collectAsState()
    val sel by vm.selSpace.collectAsState()
    val all by vm.subjects.collectAsState()
    val topics by vm.topics.collectAsState()
    val sessions by vm.sessions.collectAsState()
    var menu by remember { mutableStateOf(false) }
    var dlg by remember { mutableStateOf<String?>(null) }
    LaunchedEffect(spaces) { if (spaces.none { it.id == sel }) vm.selSpace.value = spaces.firstOrNull()?.id }

    LazyColumn(Modifier.fillMaxSize(), contentPadding = PaddingValues(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
        item {
            Box {
                Button(onClick = { if (spaces.isEmpty()) dlg = "space" else menu = true }) {
                    Text((spaces.firstOrNull { it.id == sel }?.name ?: "Create exam / project") + " ▾")
                }
                DropdownMenu(menu, { menu = false }) {
                    spaces.forEach { DropdownMenuItem(text = { Text(it.name) }, onClick = { vm.selSpace.value = it.id; menu = false }) }
                    DropdownMenuItem(text = { Text("+ New exam / project") }, onClick = { menu = false; dlg = "space" })
                }
            }
        }
        val tid = vm.timerSubject
        if (tid != null) item { TimerCard(vm, all.firstOrNull { it.id == tid }?.name ?: "") }
        items(all.filter { it.spaceId == sel }, key = { it.id }) { s ->
            SubjectCard(vm, s, topics.filter { it.subjectId == s.id }, sessions.filter { it.subjectId == s.id }.sumOf { it.seconds })
        }
        if (sel != null) item { Button(onClick = { dlg = "subject" }, Modifier.fillMaxWidth()) { Text("Add new subject") } }
    }
    if (dlg == "space") FormDialog("New exam / project", listOf("Name"), { vm.addSpace(it[0]) }, { dlg = null })
    if (dlg == "subject") FormDialog("New subject", listOf("Name"), { vm.addSubject(it[0]) }, { dlg = null })
}

@Composable fun TimerCard(vm: VM, name: String) {
    var now by remember { mutableLongStateOf(System.currentTimeMillis()) }
    LaunchedEffect(vm.timerStart) { while (vm.timerStart != null) { now = System.currentTimeMillis(); delay(500) } }
    val el = (vm.timerAccum + (vm.timerStart?.let { now - it } ?: 0L)) / 1000
    Card(colors = CardDefaults.cardColors(containerColor = Color(0xFF232A55))) {
        Column(Modifier.fillMaxWidth().padding(16.dp), horizontalAlignment = Alignment.CenterHorizontally) {
            Text(name)
            Text("%02d:%02d:%02d".format(el / 3600, (el % 3600) / 60, el % 60), style = MaterialTheme.typography.displayMedium)
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                if (vm.timerStart == null) Button(vm::resume) { Text("Resume") } else Button(vm::pause) { Text("Pause") }
                Button(vm::finish) { Text("Save") }
                TextButton(vm::discard) { Text("Discard") }
            }
        }
    }
}

@Composable fun SubjectCard(vm: VM, s: Subject, topics: List<Topic>, secs: Int) {
    var open by remember { mutableStateOf(false) }
    var dlg by remember { mutableStateOf<Long?>(null) } // 0 = root topic, else parent id
    val done = topics.count { it.done }
    val pct = if (topics.isEmpty()) 0f else done.toFloat() / topics.size
    Card(colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface)) {
        Column(Modifier.padding(16.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Column(Modifier.weight(1f)) {
                    Text(s.name, style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
                    Text("${fmt(secs)} · $done/${topics.size} topics")
                }
                FilledIconButton({ vm.startTimer(s.id) }, colors = IconButtonDefaults.filledIconButtonColors(containerColor = Color(s.color))) {
                    Icon(Icons.Default.PlayArrow, "Start timer")
                }
            }
            LinearProgressIndicator(progress = { pct }, Modifier.fillMaxWidth().padding(top = 8.dp), color = Color(s.color))
            TextButton({ open = !open }) { Text(if (open) "Hide details" else "See details") }
            if (open) {
                topics.filter { it.parentId == null }.forEach { t ->
                    TopicRow(vm, t, 0) { dlg = t.id }
                    topics.filter { it.parentId == t.id }.forEach { TopicRow(vm, it, 1, null) }
                }
                Row {
                    TextButton({ dlg = 0L }) { Text("+ Topic") }
                    Spacer(Modifier.weight(1f))
                    TextButton({ vm.deleteSubject(s.id) }) { Text("Delete subject") }
                }
            }
        }
    }
    dlg?.let { p -> FormDialog("New topic", listOf("Name"), { vm.addTopic(s.id, if (p == 0L) null else p, it[0]) }, { dlg = null }) }
}

@Composable fun TopicRow(vm: VM, t: Topic, level: Int, onAddChild: (() -> Unit)?) {
    Row(Modifier.fillMaxWidth().padding(start = (level * 20).dp), verticalAlignment = Alignment.CenterVertically) {
        Checkbox(t.done, { vm.toggle(t) })
        Text(t.name, Modifier.weight(1f), textDecoration = if (t.done) TextDecoration.LineThrough else null)
        if (onAddChild != null) TextButton(onAddChild) { Text("+ sub") }
        IconButton({ vm.deleteTopic(t.id) }) { Icon(Icons.Default.Delete, "Delete") }
    }
}

// ----- Plan (timetable) -----
@Composable fun PlanTab(vm: VM) {
    val d by vm.selDate.collectAsState()
    val slots by vm.slots.collectAsState()
    var add by remember { mutableStateOf(false) }
    val monday = mondayOf(d)
    Box(Modifier.fillMaxSize()) {
        Column(Modifier.padding(16.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                TextButton({ vm.selDate.value = d.minusDays(7) }) { Text("‹ week") }
                Text(d.format(DateTimeFormatter.ofPattern("EEE, MMM d")), Modifier.weight(1f), textAlign = TextAlign.Center,
                    style = MaterialTheme.typography.titleMedium)
                TextButton({ vm.selDate.value = d.plusDays(7) }) { Text("week ›") }
            }
            Row(Modifier.fillMaxWidth().padding(vertical = 8.dp), horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                (0..6).forEach { i ->
                    val day = monday.plusDays(i.toLong())
                    Column(
                        Modifier.weight(1f).clip(RoundedCornerShape(12.dp))
                            .background(if (day == d) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.surface)
                            .clickable { vm.selDate.value = day }.padding(vertical = 8.dp),
                        horizontalAlignment = Alignment.CenterHorizontally
                    ) { Text(day.dayOfWeek.name.first().toString()); Text("${day.dayOfMonth}", fontWeight = FontWeight.Bold) }
                }
            }
            LazyColumn(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                if (slots.isEmpty()) item { Text("Nothing planned. Tap + to add.") }
                items(slots, key = { it.id }) { s ->
                    Card(colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface)) {
                        Row(Modifier.padding(start = 16.dp), verticalAlignment = Alignment.CenterVertically) {
                            Column(Modifier.weight(1f).padding(vertical = 12.dp)) {
                                Text(s.title, fontWeight = FontWeight.Bold); Text("${hm(s.startMin)} – ${hm(s.endMin)}")
                            }
                            IconButton({ vm.deleteSlot(s.id) }) { Icon(Icons.Default.Delete, "Delete") }
                        }
                    }
                }
            }
        }
        FloatingActionButton({ add = true }, Modifier.align(Alignment.BottomEnd).padding(16.dp)) { Icon(Icons.Default.Add, "Add") }
    }
    if (add) FormDialog("New slot", listOf("Title", "Start (HH:MM)", "End (HH:MM)"), {
        val s = parseMin(it[1]); val e = parseMin(it[2])
        if (s != null && e != null) vm.addSlot(it[0], s, e)
    }, { add = false })
}

// ----- Log (workouts, food, expenses, hobbies) -----
@Composable fun LogTab(vm: VM) {
    val kind by vm.logKind.collectAsState()
    val all by vm.entries.collectAsState()
    var add by remember { mutableStateOf(false) }
    val unit = kinds.first { it.first == kind }.second
    val list = all.filter { it.kind == kind }
    val today = LocalDate.now()
    val todayTotal = list.filter { dayOf(it.ts) == today }.sumOf { it.amount }
    Box(Modifier.fillMaxSize()) {
        Column(Modifier.padding(16.dp)) {
            Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                kinds.forEach { (k, _) -> FilterChip(kind == k, { vm.logKind.value = k }, label = { Text(k) }) }
            }
            Text("Today: ${num(todayTotal)} $unit", Modifier.padding(vertical = 12.dp), style = MaterialTheme.typography.titleMedium)
            LazyColumn(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                items(list, key = { it.id }) { e ->
                    Card(colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface)) {
                        Row(Modifier.padding(start = 16.dp), verticalAlignment = Alignment.CenterVertically) {
                            Column(Modifier.weight(1f).padding(vertical = 12.dp)) {
                                Text(e.title, fontWeight = FontWeight.Bold)
                                Text("${dayOf(e.ts)}" + if (e.note.isNotBlank()) " · ${e.note}" else "")
                            }
                            Text("${num(e.amount)} $unit")
                            IconButton({ vm.deleteEntry(e.id) }) { Icon(Icons.Default.Delete, "Delete") }
                        }
                    }
                }
            }
        }
        FloatingActionButton({ add = true }, Modifier.align(Alignment.BottomEnd).padding(16.dp)) { Icon(Icons.Default.Add, "Add") }
    }
    if (add) FormDialog("New $kind entry", listOf("Title", "Amount ($unit)", "Note"), {
        vm.addEntry(it[0], it[1].toDoubleOrNull() ?: 0.0, it[2])
    }, { add = false })
}

// ----- Stats -----
@Composable fun StatsTab(vm: VM) {
    val sessions by vm.sessions.collectAsState()
    val subjects by vm.subjects.collectAsState()
    val entries by vm.entries.collectAsState()
    val today = LocalDate.now(); val monday = mondayOf(today)
    val week = (0..6).map { i -> val d = monday.plusDays(i.toLong()); sessions.filter { dayOf(it.startMs) == d }.sumOf { it.seconds } }
    val max = (week.maxOrNull() ?: 0).coerceAtLeast(1)
    val weekSessions = sessions.filter { !dayOf(it.startMs).isBefore(monday) }
    Column(Modifier.verticalScroll(rememberScrollState()).padding(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
        Text("This week", style = MaterialTheme.typography.titleLarge)
        Text("Total ${fmt(week.sum())} · ${weekSessions.size} sessions · all time ${fmt(sessions.sumOf { it.seconds })}")
        Row(Modifier.fillMaxWidth().height(160.dp), verticalAlignment = Alignment.Bottom) {
            week.forEachIndexed { i, s ->
                Column(Modifier.weight(1f), horizontalAlignment = Alignment.CenterHorizontally) {
                    Text(if (s > 0) "${s / 3600}:%02d".format((s % 3600) / 60) else "", style = MaterialTheme.typography.labelSmall)
                    Box(Modifier.width(20.dp).height((100f * s / max).dp).background(MaterialTheme.colorScheme.primary))
                    Text("MTWTFSS"[i].toString())
                }
            }
        }
        Text("By subject", style = MaterialTheme.typography.titleMedium)
        subjects.forEach { s ->
            val t = weekSessions.filter { it.subjectId == s.id }.sumOf { it.seconds }
            if (t > 0) Row { Text(s.name, Modifier.weight(1f), color = Color(s.color)); Text(fmt(t)) }
        }
        Text("Life log this week", style = MaterialTheme.typography.titleMedium)
        kinds.forEach { (k, u) ->
            val t = entries.filter { it.kind == k && !dayOf(it.ts).isBefore(monday) }.sumOf { it.amount }
            Row { Text(k, Modifier.weight(1f)); Text("${num(t)} $u") }
        }
    }
}
