@file:Suppress("MagicNumber") // Offsets and record numbers of the format, named beside them.

package org.vetalguru.moneylog.client

import java.math.BigDecimal
import java.nio.ByteBuffer
import java.nio.ByteOrder
import org.vetalguru.moneylog.client.Tables.plain
import org.vetalguru.moneylog.client.Tables.put

/**
 * The `.xls` of Excel 97 to 2003, only as far as a table of text and numbers
 * needs it: [MS-CFB] is the box of streams, [MS-XLS] what is in "Workbook".
 */
internal object OldExcel {
    private val magic = byteArrayOf(0xD0.toByte(), 0xCF.toByte(), 0x11, 0xE0.toByte())

    fun isOne(file: ByteArray) = file.size > HEADER && magic.indices.all { file[it] == magic[it] }

    fun read(file: ByteArray): List<Table> = Box(file).stream("Workbook")?.let { Workbook(it).sheets() }.orEmpty()

    private const val HEADER = 512

    private fun ByteArray.le(): ByteBuffer = ByteBuffer.wrap(this).order(ByteOrder.LITTLE_ENDIAN)

    /** Streams cut into sectors; a table says which sector comes after which. */
    private class Box(file: ByteArray) {
        private val b = file.le()
        private val sector = 1 shl b.getShort(0x1E).toInt()
        private val small = 1 shl b.getShort(0x20).toInt()
        private val cutoff = b.getInt(0x38)

        private val next: IntArray = run {
            val tables = ArrayList<Int>()
            for (i in 0 until 109) b.getInt(0x4C + 4 * i).takeIf { it >= 0 }?.let(tables::add)
            var more = b.getInt(0x44)
            while (more >= 0 && tables.size < file.size / sector) {
                for (i in 0 until sector / 4 - 1) b.getInt(at(more) + 4 * i).takeIf { it >= 0 }?.let(tables::add)
                more = b.getInt(at(more) + sector - 4)
            }
            IntArray(tables.size * sector / 4) { b.getInt(at(tables[it / (sector / 4)]) + 4 * (it % (sector / 4))) }
        }

        private fun at(s: Int) = (s + 1) * sector

        private fun chain(first: Int, table: IntArray): List<Int> {
            val out = ArrayList<Int>()
            var s = first
            while (s in table.indices && out.size <= table.size) {
                out.add(s)
                s = table[s]
            }
            return out
        }

        private fun bytes(first: Int): ByteArray {
            val sectors = chain(first, next)
            val out = ByteArray(sectors.size * sector)
            sectors.forEachIndexed { i, s ->
                // The last sector of a file may be cut.
                for (j in 0 until minOf(sector, b.capacity() - at(s))) out[i * sector + j] = b.get(at(s) + j)
            }
            return out
        }

        private val directory by lazy { bytes(b.getInt(0x30)).le() }

        private fun entry(name: String): Int? = (0 until directory.capacity() step 128).find { e ->
            val length = directory.getShort(e + 0x40) / 2 - 1
            length == name.length && name.indices.all { directory.getChar(e + 2 * it) == name[it] }
        }

        fun stream(name: String): ByteArray? {
            val e = entry(name) ?: return null
            val first = directory.getInt(e + 0x74)
            val size = directory.getInt(e + 0x78)
            if (size !in 0..b.capacity()) return null
            if (size >= cutoff) return bytes(first).copyOf(size)
            // Small ones lie together in the stream of the root, the first entry.
            val all = bytes(directory.getInt(0x74))
            val table = bytes(b.getInt(0x3C)).le().let { t -> IntArray(t.capacity() / 4) { t.getInt(4 * it) } }
            val out = ByteArray(size)
            chain(first, table).forEachIndexed { i, s ->
                for (j in 0 until minOf(small, size - i * small)) out[i * small + j] = all[s * small + j]
            }
            return out
        }
    }

    /** Records one after another: a number, a length, the bytes. */
    private class Workbook(private val bytes: ByteArray) {
        private class Rec(val id: Int, val b: ByteBuffer)

        private val records: List<Rec> = run {
            val b = bytes.le()
            val out = ArrayList<Rec>()
            var at = 0
            while (at + 4 <= bytes.size) {
                val size = b.getShort(at + 2).toInt() and 0xFFFF
                if (at + 4 + size > bytes.size) break
                out.add(Rec(b.getShort(at).toInt() and 0xFFFF, bytes.copyOfRange(at + 4, at + 4 + size).le()))
                at += 4 + size
            }
            out
        }

        fun sheets(): List<Table> {
            val out = ArrayList<Table>()
            var rows = sortedMapOf<Int, ArrayList<String>>()
            val shared = shared()
            var formula: Pair<Int, Int>? = null
            fun set(row: Int, column: Int, text: String) = rows.getOrPut(row) { ArrayList() }.put(column, text)
            for (r in records) {
                val b = r.b
                fun u(at: Int) = b.getShort(at).toInt() and 0xFFFF
                when (r.id) {
                    BOF -> rows = sortedMapOf()
                    EOF -> if (rows.isNotEmpty()) out.add(rows.values.toList())
                    LABEL_SST -> set(u(0), u(2), shared.getOrElse(b.getInt(6)) { "" })
                    LABEL -> set(u(0), u(2), Text(listOf(b), 8).string(u(6)))
                    NUMBER -> set(u(0), u(2), number(b.getDouble(6)))
                    RK -> set(u(0), u(2), rk(b.getInt(6)))
                    MUL_RK -> for (i in 0 until (b.capacity() - 6) / 6) set(u(0), u(2) + i, rk(b.getInt(4 + 6 * i + 2)))
                    FORMULA -> if (u(12) == 0xFFFF) formula = u(0) to u(2) else set(u(0), u(2), number(b.getDouble(6)))
                    STRING -> formula?.let { (row, column) -> set(row, column, Text(listOf(b), 2).string(u(0))) }
                }
            }
            return out
        }

        private fun number(d: Double) = if (d.isNaN() || d.isInfinite()) "" else BigDecimal(d.toString()).plain()

        /** A number in four bytes: a whole one or the head of a double, maybe in hundredths. */
        private fun rk(v: Int): String {
            val d = if (v and 2 != 0) BigDecimal(v shr 2) else BigDecimal(Double.fromBits((v.toLong() and 0xFFFFFFFC) shl 32).toString())
            return (if (v and 1 != 0) d.movePointLeft(2) else d).plain()
        }

        private fun shared(): List<String> {
            val first = records.indexOfFirst { it.id == SST }
            if (first < 0) return emptyList()
            val parts = listOf(records[first].b) + records.drop(first + 1).takeWhile { it.id == CONTINUE }.map { it.b }
            val text = Text(parts, 8)
            return List(parts[0].getInt(4).coerceIn(0, bytes.size)) { text.string(text.short()) }
        }

        private companion object {
            const val BOF = 0x0809
            const val EOF = 0x000A
            const val SST = 0x00FC
            const val CONTINUE = 0x003C
            const val LABEL_SST = 0x00FD
            const val LABEL = 0x0204
            const val NUMBER = 0x0203
            const val RK = 0x027E
            const val MUL_RK = 0x00BD
            const val FORMULA = 0x0006
            const val STRING = 0x0207
        }
    }

    /** Strings that may go on in the next record, where the width of the letters is said anew. */
    private class Text(private val parts: List<ByteBuffer>, private var at: Int) {
        private var part = 0

        private fun byte(): Int {
            while (at >= parts[part].capacity()) {
                part++
                at = 0
            }
            return parts[part].get(at++).toInt() and 0xFF
        }

        fun short() = byte() or (byte() shl 8)

        fun string(length: Int): String {
            val flags = byte()
            val runs = if (flags and 8 != 0) short() else 0
            val extra = if (flags and 4 != 0) short() or (short() shl 16) else 0
            var wide = flags and 1 != 0
            val out = StringBuilder()
            repeat(length) {
                if (at >= parts[part].capacity()) wide = byte() and 1 != 0
                out.append((if (wide) short() else byte()).toChar())
            }
            repeat(4 * runs + extra) { byte() }
            return out.toString()
        }
    }
}
