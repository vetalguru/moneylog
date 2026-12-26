package org.vetalguru.moneylog.client

import java.io.ByteArrayInputStream
import java.io.IOException
import java.io.InputStream
import java.io.StringReader
import java.math.BigDecimal
import java.nio.ByteBuffer
import java.nio.charset.CharacterCodingException
import java.nio.charset.Charset
import java.util.zip.ZipInputStream
import javax.xml.parsers.SAXParserFactory
import org.xml.sax.Attributes
import org.xml.sax.InputSource
import org.xml.sax.SAXException
import org.xml.sax.helpers.DefaultHandler

/** What is wrong with a file that is no table. */
enum class NoTable { PDF, UNKNOWN }

class NoTableException(val reason: NoTable) : IOException("not a table: $reason")

/** Cells as text; a number has a dot and nothing else in it, a day is the number that Excel keeps. */
typealias Table = List<List<String>>

/** Reads the tables of a file that a bank gives: Excel of today and of old, CSV, and a web page that is called Excel. */
object Tables {
    /** Enough for ten years of statements; more is a trap. */
    private const val MOST_BYTES = 40_000_000

    /** All sheets of the file. Throws [NoTableException] when it has none. */
    fun read(file: ByteArray): List<Table> {
        if (file.startsWith("%PDF")) throw NoTableException(NoTable.PDF)
        val tables = try {
            when {
                file.startsWith("PK") -> Xlsx.read(file)
                OldExcel.isOne(file) -> OldExcel.read(file)
                else -> text(file).let { t -> if (t.trimStart().startsWith("<")) markup(t) else listOf(csv(t)) }
            }
        } catch (_: IOException) {
            emptyList()
        } catch (_: SAXException) {
            emptyList()
        } catch (_: IndexOutOfBoundsException) {
            // Cut short, or not what its first bytes promise.
            emptyList()
        }
        return tables.map { t -> t.filter { row -> row.any { it.isNotEmpty() } } }.filter { it.isNotEmpty() }
            .ifEmpty { throw NoTableException(NoTable.UNKNOWN) }
    }

    private fun ByteArray.startsWith(s: String) = size > s.length && s.indices.all { this[it] == s[it].code.toByte() }

    // --- Text ------------------------------------------------------------

    @Suppress("MagicNumber")
    private fun text(b: ByteArray): String = when {
        b.size > 1 && b[0] == 0xFF.toByte() && b[1] == 0xFE.toByte() -> String(b, Charsets.UTF_16LE)
        b.size > 1 && b[0] == 0xFE.toByte() && b[1] == 0xFF.toByte() -> String(b, Charsets.UTF_16BE)
        else -> try {
            Charsets.UTF_8.newDecoder().decode(ByteBuffer.wrap(b)).toString()
        } catch (_: CharacterCodingException) {
            String(b, Charset.forName("windows-1251"))
        }
    }.removePrefix("\uFEFF")

    private fun csv(text: String): Table {
        if ('\u0000' in text) return emptyList()
        // The separator is the one that makes the widest table.
        return charArrayOf(';', ',', '\t', '|').map { csv(text, it) }.maxBy { t -> t.count { it.size > 2 } * t.maxOf { it.size } }
    }

    private fun csv(text: String, separator: Char): Table {
        val rows = ArrayList<List<String>>()
        var row = ArrayList<String>()
        val cell = StringBuilder()
        var quoted = false
        var i = 0
        fun end() {
            row.add(cell.toString().trim())
            cell.clear()
        }
        while (i < text.length) {
            val c = text[i]
            when {
                quoted && c == '"' && text.getOrNull(i + 1) == '"' -> cell.append(c).also { i++ }
                c == '"' && (quoted || cell.isBlank()) -> quoted = !quoted
                quoted -> cell.append(c)
                c == separator -> end()
                c == '\n' -> {
                    end()
                    rows.add(row)
                    row = ArrayList()
                }
                c != '\r' -> cell.append(c)
            }
            i++
        }
        end()
        rows.add(row)
        return rows
    }

    // --- A web page, or the XML that Excel 2003 wrote ---------------------

    private val loose = setOf(RegexOption.IGNORE_CASE, RegexOption.DOT_MATCHES_ALL)
    private val rowTag = Regex("""<(?:\w+:)?(tr|row)\b[^>]*>(.*?)</(?:\w+:)?\1>""", loose)
    private val cellTag = Regex("""<(?:\w+:)?(td|th|cell)\b[^>]*?(?:/>|>(.*?)</(?:\w+:)?\1>)""", loose)
    private val tag = Regex("<[^>]*>")
    private val entity = Regex("&(#x?[0-9a-fA-F]+|\\w+);")
    private val named = mapOf("amp" to "&", "lt" to "<", "gt" to ">", "quot" to "\"", "apos" to "'", "nbsp" to "\u00A0")

    private fun markup(text: String): List<Table> = listOf(
        rowTag.findAll(text).map { r -> cellTag.findAll(r.groupValues[2]).map { plain(it.groupValues[2]) }.toList() }.toList(),
    )

    private fun plain(html: String): String = entity.replace(tag.replace(html, " ")) { m ->
        val e = m.groupValues[1]
        when {
            e.startsWith("#x") -> e.drop(2).toIntOrNull(HEX)?.toChar()?.toString()
            e.startsWith("#") -> e.drop(1).toIntOrNull()?.toChar()?.toString()
            else -> named[e]
        } ?: m.value
    }.trim()

    private const val HEX = 16
    private const val PART = 65_536

    // --- Excel since 2007 -------------------------------------------------

    private object Xlsx {
        fun read(file: ByteArray): List<Table> {
            val sheets = sortedMapOf<String, ByteArray>(compareBy({ it.length }, { it }))
            var strings = emptyList<String>()
            ZipInputStream(ByteArrayInputStream(file)).use { zip ->
                while (true) {
                    val name = (zip.nextEntry ?: break).name.lowercase()
                    if (name.endsWith("xl/sharedstrings.xml")) strings = Strings().also { parse(zip.most(), it) }.all
                    if ("xl/worksheets/" in name && name.endsWith(".xml")) sheets[name] = zip.most()
                }
            }
            return sheets.values.map { b -> Cells(strings).also { parse(b, it) }.rows }
        }

        private fun InputStream.most(): ByteArray {
            val out = java.io.ByteArrayOutputStream()
            val part = ByteArray(PART)
            while (true) {
                val n = read(part)
                if (n < 0) return out.toByteArray()
                out.write(part, 0, n)
                if (out.size() > MOST_BYTES) throw NoTableException(NoTable.UNKNOWN)
            }
        }

        private fun parse(xml: ByteArray, to: Reader) {
            val reader = SAXParserFactory.newInstance().newSAXParser().xmlReader
            reader.contentHandler = to
            // Nothing outside of the file is ever read.
            reader.setEntityResolver { _, _ -> InputSource(StringReader("")) }
            reader.parse(InputSource(ByteArrayInputStream(xml)))
        }
    }

    private abstract class Reader : DefaultHandler() {
        protected val text = StringBuilder()
        abstract fun open(tag: String, a: Attributes)
        abstract fun close(tag: String)
        final override fun characters(ch: CharArray, start: Int, length: Int) {
            text.append(ch, start, length)
        }
        final override fun startElement(uri: String?, localName: String?, qName: String, a: Attributes) = open(qName.substringAfter(':'), a)
        final override fun endElement(uri: String?, localName: String?, qName: String) = close(qName.substringAfter(':'))
    }

    /** `<si>` is one string, in one or several `<t>`; how it is read aloud (`<rPh>`) is no part of it. */
    private class Strings : Reader() {
        val all = ArrayList<String>()
        private val whole = StringBuilder()
        private var aloud = false
        override fun open(tag: String, a: Attributes) {
            when (tag) {
                "si" -> whole.clear()
                "t" -> text.clear()
                "rPh" -> aloud = true
            }
        }
        override fun close(tag: String) {
            when (tag) {
                "si" -> all.add(whole.toString())
                "t" -> if (!aloud) whole.append(text)
                "rPh" -> aloud = false
            }
        }
    }

    private class Cells(private val strings: List<String>) : Reader() {
        val rows = ArrayList<List<String>>()
        private var row = ArrayList<String>()
        private var column = 0
        private var type = ""
        private var value = ""
        override fun open(tag: String, a: Attributes) {
            when (tag) {
                "row" -> {
                    row = ArrayList()
                    column = 0
                }
                "c" -> {
                    a.getValue("r")?.let { column = column(it) }
                    type = a.getValue("t").orEmpty()
                    value = ""
                }
                "v", "t" -> text.clear()
            }
        }
        override fun close(tag: String) {
            when (tag) {
                "v", "t" -> value += text
                "c" -> {
                    row.put(column, shown())
                    column++
                }
                "row" -> rows.add(row)
            }
        }

        // "AB12" is the 28th.
        private fun column(ref: String): Int {
            val letters = ref.uppercase().takeWhile { it in 'A'..'Z' }
            return letters.fold(0) { n, c -> n * LETTERS + (c - 'A' + 1) } - 1
        }

        private fun shown() = when (type) {
            "s" -> value.toIntOrNull()?.let(strings::getOrNull).orEmpty()
            "", "n" -> value.toBigDecimalOrNull()?.plain() ?: value
            else -> value
        }
    }

    private const val LETTERS = 26

    /** No table of a bank is wider: a cell far away would only eat the memory. */
    private const val MOST_COLUMNS = 200

    internal fun ArrayList<String>.put(column: Int, text: String) {
        if (column !in 0 until MOST_COLUMNS) return
        while (size <= column) add("")
        this[column] = text.trim()
    }

    internal fun BigDecimal.plain(): String = if (signum() == 0) "0" else stripTrailingZeros().toPlainString()
}
