package com.daniel.finanzas

import finanzas.core.*
import org.json.JSONArray
import org.json.JSONObject
import java.time.LocalDate
import java.time.YearMonth

/** Formato del fichero local y de las copias. decode lanza si algo no cuadra. */
object Codec {
    private const val VERSION = 1

    fun encode(data: Data): String {
        val c = data.config
        val config = JSONObject()
            .put("payDay", c.payDay).put("income", c.income).put("saving", c.saving)
            .put("initialBalance", c.initialBalance).put("start", c.start.toString())
            .put("firstIncome", c.firstIncome)
            .put("categories", JSONArray(c.categories.map { JSONObject().put("name", it.name).put("budget", it.budget) }))
        val movements = data.movements.map {
            JSONObject().put("id", it.id).put("date", it.date.toString()).put("kind", it.kind.name)
                .put("category", it.category).put("amount", it.amount).put("method", it.method)
                .put("note", it.note).put("project", it.project)
                .put("cycle", it.cycle?.toString() ?: "")
        }
        val projects = data.projects.map {
            JSONObject().put("name", it.name).put("budget", it.budget).put("state", it.state).put("note", it.note)
        }
        return JSONObject().put("version", VERSION).put("config", config)
            .put("movements", JSONArray(movements)).put("projects", JSONArray(projects)).toString(1)
    }

    fun decode(text: String): Data {
        val root = JSONObject(text)
        require(root.getInt("version") == VERSION) { "Versión de copia desconocida" }
        val c = root.getJSONObject("config")
        val payDay = c.getInt("payDay")
        require(payDay in 1..28) { "Día de cobro no válido" }
        val config = Config(
            payDay = payDay,
            income = c.getLong("income"),
            saving = c.getLong("saving"),
            initialBalance = c.getLong("initialBalance"),
            start = YearMonth.parse(c.getString("start")),
            firstIncome = c.getLong("firstIncome"),
            categories = c.getJSONArray("categories").objects().map { Category(it.getString("name"), it.getLong("budget")) },
        )
        val movements = root.getJSONArray("movements").objects().map {
            Movement(
                id = it.getString("id"),
                date = LocalDate.parse(it.getString("date")),
                kind = Kind.valueOf(it.getString("kind")),
                category = it.getString("category"),
                amount = it.getLong("amount"),
                method = it.getString("method"),
                note = it.getString("note"),
                project = it.getString("project"),
                cycle = it.getString("cycle").ifEmpty { null }?.let(YearMonth::parse),
            )
        }
        val projects = root.getJSONArray("projects").objects().map {
            Project(it.getString("name"), it.getLong("budget"), it.getString("state"), it.getString("note"))
        }
        return Data(config, movements, projects)
    }

    private fun JSONArray.objects() = (0 until length()).map { getJSONObject(it) }
}
