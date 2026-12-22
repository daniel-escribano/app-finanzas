package com.daniel.finanzas

import finanzas.core.Data
import java.io.File
import java.io.FileOutputStream

/** Guarda con fichero temporal y renombrado. Un fichero ilegible nunca se pisa. */
class Store(private val dir: File) {
    private val file = File(dir, "finanzas.json")

    var broken = false
        private set

    fun load(): Data {
        if (!file.exists()) return Data()
        return try {
            Codec.decode(file.readText()).also { broken = false }
        } catch (e: Exception) {
            broken = true
            Data()
        }
    }

    fun save(data: Data) {
        check(!broken) { "El fichero de datos está dañado" }
        write(data)
    }

    /** Sustituye todo (importación), dejando aparte lo que hubiera. */
    fun replace(data: Data) {
        if (file.exists()) file.copyTo(File(dir, "finanzas.anterior.json"), overwrite = true)
        write(data)
        broken = false
    }

    private fun write(data: Data) {
        val tmp = File(dir, "finanzas.tmp")
        FileOutputStream(tmp).use {
            it.write(Codec.encode(data).toByteArray())
            it.fd.sync()
        }
        check(tmp.renameTo(file)) { "No se pudo guardar" }
    }
}
