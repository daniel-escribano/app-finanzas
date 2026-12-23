package finanzas.core

import org.w3c.dom.Element
import java.io.ByteArrayInputStream
import java.math.RoundingMode
import java.util.zip.ZipInputStream
import javax.xml.parsers.DocumentBuilderFactory

/* Lector mínimo de XLSX: solo el texto de las celdas de la primera hoja. */

fun isXlsx(bytes: ByteArray) = bytes.size > 3 && bytes[0] == 'P'.code.toByte() && bytes[1] == 'K'.code.toByte()

private fun elements(xml: ByteArray, tag: String): List<Element> {
    require(!String(xml, Charsets.ISO_8859_1).contains("<!DOCTYPE")) { "XLSX no válido" }
    val doc = DocumentBuilderFactory.newInstance().apply { isNamespaceAware = true }
        .newDocumentBuilder().parse(ByteArrayInputStream(xml))
    val list = doc.getElementsByTagNameNS("*", tag)
    return (0 until list.length).map { list.item(it) as Element }
}

private fun Element.children(tag: String): List<Element> {
    val list = getElementsByTagNameNS("*", tag)
    return (0 until list.length).map { list.item(it) as Element }
}

private fun column(reference: String) =
    reference.takeWhile { it.isLetter() }.fold(0) { n, c -> n * 26 + (c.uppercaseChar() - 'A' + 1) } - 1

fun readXlsx(bytes: ByteArray): List<List<String>> {
    val parts = mutableMapOf<String, ByteArray>()
    var total = 0
    ZipInputStream(ByteArrayInputStream(bytes)).use { zip ->
        while (true) {
            val entry = zip.nextEntry ?: break
            if (entry.name == "xl/sharedStrings.xml" || entry.name.startsWith("xl/worksheets/")) {
                val content = zip.readBytes()
                total += content.size
                require(total < 30_000_000) { "El fichero es demasiado grande" }
                parts[entry.name] = content
            }
        }
    }
    val sheet = parts.keys.filter { it.startsWith("xl/worksheets/") && it.endsWith(".xml") }.minOrNull()
    requireNotNull(sheet) { "El XLSX no tiene ninguna hoja" }
    val shared = parts["xl/sharedStrings.xml"]?.let { xml ->
        elements(xml, "si").map { si -> si.children("t").joinToString("") { it.textContent } }
    }.orEmpty()

    return elements(parts.getValue(sheet), "row").map { row ->
        val cells = mutableListOf<String>()
        row.children("c").forEach { cell ->
            val reference = cell.getAttribute("r")
            val index = if (reference.isEmpty()) cells.size else column(reference)
            while (cells.size < index) cells.add("")
            val raw = cell.children("v").firstOrNull()?.textContent.orEmpty()
            cells.add(
                when (cell.getAttribute("t")) {
                    "s" -> shared[raw.toInt()]
                    "inlineStr" -> cell.children("t").joinToString("") { it.textContent }
                    "str", "b", "e" -> raw
                    // Los números llegan con ruido binario (45.899999999999999).
                    else -> raw.toBigDecimalOrNull()?.setScale(2, RoundingMode.HALF_UP)?.toPlainString() ?: raw
                }
            )
        }
        cells
    }
}
