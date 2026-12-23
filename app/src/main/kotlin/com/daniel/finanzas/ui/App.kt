package com.daniel.finanzas.ui

import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.*
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.automirrored.filled.List
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.viewmodel.compose.viewModel
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import com.daniel.finanzas.MainViewModel
import finanzas.core.Movement
import java.time.LocalDate

private val tabs = listOf(
    "Inicio" to Icons.Default.Home,
    "Movimientos" to Icons.AutoMirrored.Filled.List,
    "Desglose" to Icons.Default.Info,
    "Anual" to Icons.Default.DateRange,
    "Viajes" to Icons.Default.Place,
)

/** La fecha de hoy, refrescada al volver a la app. */
@Composable
private fun rememberToday(): LocalDate {
    var today by remember { mutableStateOf(LocalDate.now()) }
    val owner = LocalLifecycleOwner.current
    DisposableEffect(owner) {
        val observer = LifecycleEventObserver { _, e -> if (e == Lifecycle.Event.ON_RESUME) today = LocalDate.now() }
        owner.lifecycle.addObserver(observer)
        onDispose { owner.lifecycle.removeObserver(observer) }
    }
    return today
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun App(vm: MainViewModel = viewModel()) {
    val colors = lightColorScheme(primary = Color(0xFF3F5F92), secondaryContainer = Color(0xFFD6E2FF))
    MaterialTheme(colorScheme = colors) {
        var tab by rememberSaveable { mutableIntStateOf(0) }
        var settings by rememberSaveable { mutableStateOf(false) }
        var editing by remember { mutableStateOf<Movement?>(null) }
        var adding by remember { mutableStateOf(false) }
        var draft by remember { mutableStateOf<Movement?>(null) }
        var reviewing by rememberSaveable { mutableStateOf(false) }
        var investing by rememberSaveable { mutableStateOf(false) }
        val today = rememberToday()

        if (vm.broken) {
            Broken(vm)
            return@MaterialTheme
        }
        if (adding || editing != null || draft != null) {
            MovementForm(vm, editing, today, draft) { adding = false; editing = null; draft = null }
            return@MaterialTheme
        }
        if (reviewing) {
            ReviewScreen(vm, onClose = { reviewing = false }, onAdd = { draft = it }, onEdit = { editing = it })
            return@MaterialTheme
        }
        if (investing) {
            Investments(vm) { investing = false }
            return@MaterialTheme
        }
        if (vm.proposals != null) {
            ImportScreen(vm)
            return@MaterialTheme
        }
        BackHandler(settings || tab != 0) { if (settings) settings = false else tab = 0 }
        val statement = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) {
            if (it != null) vm.loadStatement(it)
        }
        Scaffold(
            topBar = {
                TopAppBar(
                    title = { Text(if (settings) "Ajustes" else tabs[tab].first) },
                    navigationIcon = {
                        if (settings) IconButton({ settings = false }) {
                            Icon(Icons.AutoMirrored.Filled.ArrowBack, "Volver")
                        }
                    },
                    actions = {
                        if (!settings) IconButton({ settings = true }) { Icon(Icons.Default.Settings, "Ajustes") }
                    },
                )
            },
            bottomBar = {
                if (!settings) NavigationBar {
                    tabs.forEachIndexed { i, (name, icon) ->
                        NavigationBarItem(tab == i, { tab = i }, { Icon(icon, null) }, label = { Text(name, maxLines = 1, softWrap = false, style = MaterialTheme.typography.labelSmall) })
                    }
                }
            },
            floatingActionButton = {
                if (!settings && tab < 2) ExtendedFloatingActionButton(
                    text = { Text("Añadir") },
                    icon = { Icon(Icons.Default.Add, null) },
                    onClick = { adding = true },
                )
            },
        ) { padding ->
            Box(Modifier.padding(padding).padding(horizontal = 16.dp)) {
                if (settings) Settings(vm) else when (tab) {
                    0 -> Home(vm.data, today, { investing = true }) { statement.launch(arrayOf("*/*")) }
                    1 -> Movements(vm.data, today, { reviewing = true }) { editing = it }
                    2 -> Breakdown(vm.data, today)
                    3 -> Annual(vm.data)
                    else -> Trips(vm, today)
                }
            }
        }
    }
}

@Composable
private fun Broken(vm: MainViewModel) {
    var pending by remember { mutableStateOf<finanzas.core.Data?>(null) }
    val open = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri != null) pending = vm.read(uri)
    }
    Surface(Modifier.fillMaxSize()) {
        Column(Modifier.safeDrawingPadding().padding(24.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
            Text("No puedo leer tus datos", style = MaterialTheme.typography.titleLarge)
            Text("No he tocado el fichero. Importa una copia de seguridad para continuar.")
            Button({ open.launch(arrayOf("*/*")) }) { Text("Importar copia") }
        }
    }
    pending?.let { data -> Confirm("¿Restaurar esta copia?", { pending = null }) { vm.restore(data) } }
}
