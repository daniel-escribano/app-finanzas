package com.daniel.finanzas

import android.app.Application
import android.net.Uri
import android.widget.Toast
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.lifecycle.AndroidViewModel
import finanzas.core.*

class MainViewModel(app: Application) : AndroidViewModel(app) {
    private val store = Store(app.filesDir)
    var data by mutableStateOf(store.load())
        private set
    var broken by mutableStateOf(store.broken)
        private set

    /** El CSV solo vive en memoria: no se guarda (lleva IBAN y comercios). */
    var bank by mutableStateOf<BankFile?>(null)
        private set

    fun loadBank(uri: Uri) {
        try {
            val input = getApplication<Application>().contentResolver.openInputStream(uri)
            val file = parseTradeRepublic(checkNotNull(input).use { it.readBytes().decodeToString() })
            bank = file
            val merged = (data.trades + file.trades).associateBy { it.id }.values.toList()
            if (merged.size != data.trades.size) {
                toast("${merged.size - data.trades.size} operaciones de inversión añadidas")
                update(data.copy(trades = merged))
            }
        } catch (e: Exception) {
            toast(e.message ?: "No se pudo leer el CSV")
        }
    }

    var proposals by mutableStateOf<List<Proposal>?>(null)
    var statementRows by mutableStateOf<List<StatementRow>>(emptyList())
        private set
    var useOpening by mutableStateOf(true)

    /** Se recalcula según las nóminas marcadas, que fijan cuándo empieza el plan. */
    fun opening(): Opening? {
        val broker = bank ?: return null
        val chosen = proposals.orEmpty().filter { it.include }.map { it.movement }
        val start = data.copy(movements = data.movements + chosen).startOf(data.config.start)
        return openingAt(start, statementRows, broker)
    }
    var statementErrors by mutableStateOf<List<Int>>(emptyList())
        private set

    fun loadStatement(uri: Uri) {
        try {
            val input = getApplication<Application>().contentResolver.openInputStream(uri)
            val bytes = checkNotNull(input).use { it.readBytes() }
            val file = if (isXlsx(bytes)) statementFrom(readXlsx(bytes)) else {
                var text = bytes.decodeToString()
                if ('\uFFFD' in text) text = String(bytes, Charsets.ISO_8859_1)
                parseStatement(text)
            }
            statementErrors = file.unreadable
            statementRows = file.rows
            useOpening = true
            proposals = data.proposeImport(file.rows, bank?.rows.orEmpty(), file.holder)
        } catch (e: Exception) {
            toast(e.message ?: "No se pudo leer el fichero")
        }
    }

    fun importProposals() {
        val chosen = proposals.orEmpty().filter { it.include }.map { it.movement }
        val total = if (useOpening) opening()?.total else null
        val config = if (total == null) data.config else data.config.copy(initialBalance = total)
        update(data.copy(config = config, movements = data.movements + chosen))
        proposals = null
        toast("${chosen.size} movimientos importados")
    }

    private fun toast(text: String) = Toast.makeText(getApplication(), text, Toast.LENGTH_LONG).show()

    private fun update(new: Data) {
        try {
            store.save(new)
            data = new
        } catch (e: Exception) {
            toast("No se pudo guardar: ${e.message}")
        }
    }

    fun saveMovement(m: Movement) = update(data.copy(movements = data.movements.filter { it.id != m.id } + m))
    fun deleteMovement(id: String) = update(data.copy(movements = data.movements.filter { it.id != id }))
    fun saveConfig(c: Config) = update(data.copy(config = c))

    /** index -1 = nueva. Al renombrar se actualizan los gastos. */
    fun saveCategory(index: Int, category: Category) {
        val list = data.config.categories.toMutableList()
        val old = list.getOrNull(index)?.name
        if (old == null) list.add(category) else list[index] = category
        val movements = data.movements.map {
            if (old != null && it.kind == Kind.EXPENSE && it.category == old) it.copy(category = category.name) else it
        }
        update(data.copy(config = data.config.copy(categories = list), movements = movements))
    }

    fun deleteCategory(index: Int) =
        saveConfig(data.config.copy(categories = data.config.categories.filterIndexed { i, _ -> i != index }))

    fun saveProject(oldName: String?, project: Project) {
        val projects = if (oldName == null) data.projects + project
        else data.projects.map { if (it.name == oldName) project else it }
        val movements = data.movements.map {
            if (oldName != null && it.project == oldName) it.copy(project = project.name) else it
        }
        update(data.copy(projects = projects, movements = movements))
    }

    fun deleteProject(name: String) = update(
        data.copy(
            projects = data.projects.filter { it.name != name },
            movements = data.movements.map { if (it.project == name) it.copy(project = "") else it },
        )
    )

    fun export(uri: Uri) {
        try {
            val out = getApplication<Application>().contentResolver.openOutputStream(uri, "wt")
            checkNotNull(out).use { it.write(Codec.encode(data).toByteArray()) }
            toast("Copia guardada")
        } catch (e: Exception) {
            toast("No se pudo exportar: ${e.message}")
        }
    }

    fun read(uri: Uri): Data? = try {
        val input = getApplication<Application>().contentResolver.openInputStream(uri)
        Codec.decode(checkNotNull(input).use { it.readBytes().decodeToString() })
    } catch (e: Exception) {
        toast("Ese fichero no es una copia válida")
        null
    }

    fun restore(new: Data) {
        try {
            store.replace(new)
            data = new
            broken = false
            toast("Copia restaurada")
        } catch (e: Exception) {
            toast("No se pudo restaurar: ${e.message}")
        }
    }
}
