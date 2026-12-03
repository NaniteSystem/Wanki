package app.wanki.export

import java.io.ByteArrayOutputStream
import java.io.File
import java.io.RandomAccessFile

/**
 * Bookmarks of a PDF (its outline). `PdfDocument` cannot write them, so they are appended to the finished file as an
 * incremental update: the new objects, the catalog again with a link to them, and a cross-reference section for these.
 * Only the plain structure `PdfDocument` writes is understood; any other file is left as it is.
 */
object PdfOutline {
    /** [page]: 0-based sheet; [y]: in points from the bottom of the sheet (null = its top). [level] from 1. */
    data class Entry(val title: String, val level: Int, val page: Int, val y: Float?)

    /** The sheets one page of a notebook was drawn on: [count] sheets from [first], each [worldHeight] units high at [scale] points per unit. */
    data class Sheets(val first: Int, val count: Int, val worldHeight: Float, val scale: Float, val points: Int) {
        /** The place [top] world units down the page. */
        fun entry(title: String, level: Int, top: Float?): Entry {
            if (top == null) return Entry(title, level, first, null)
            val i = (top / worldHeight).toInt().coerceIn(0, count - 1)
            return Entry(title, level, first + i, (points - (top - i * worldHeight) * scale).coerceIn(0f, points.toFloat()))
        }
    }

    /** Adds [entries] to [file]; false (and the file unchanged) when there is nothing to add or the file is not understood. */
    fun append(file: File, entries: List<Entry>): Boolean {
        if (entries.isEmpty()) return false
        RandomAccessFile(file, "rw").use { f ->
            val length = f.length()
            val update = try {
                update(Reader(f), entries)
            } catch (e: NotUnderstood) {
                return false
            }
            try {
                f.seek(length)
                f.write(update)
            } catch (e: Throwable) {
                f.setLength(length)
                throw e
            }
        }
        return true
    }

    private class NotUnderstood(what: String) : Exception(what)

    private fun fail(what: String): Nothing = throw NotUnderstood(what)

    private fun update(r: Reader, entries: List<Entry>): ByteArray {
        val root = r.ref(r.trailer, "Root") ?: fail("no catalog")
        val catalog = r.dict(root)
        if (key("Outlines").containsMatchIn(catalog)) fail("has an outline")
        val pages = r.pages(r.ref(catalog, "Pages") ?: fail("no pages"))
        if (entries.any { it.page !in pages.indices }) fail("page out of range")
        val outlines = r.size
        val nodes = tree(entries)
        fun number(i: Int) = outlines + 1 + i

        val out = ByteArrayOutputStream()
        val offsets = sortedMapOf<Int, Long>()
        fun write(s: String) = out.write(s.toByteArray(Charsets.ISO_8859_1))
        fun obj(n: Int, body: String) {
            offsets[n] = r.length + out.size()
            write("$n 0 obj\n$body\nendobj\n")
        }
        write("\n")
        val top = nodes.indices.filter { nodes[it].parent < 0 }
        obj(outlines, "<</Type /Outlines /First ${number(top.first())} 0 R /Last ${number(top.last())} 0 R /Count ${entries.size}>>")
        entries.forEachIndexed { i, e ->
            val n = nodes[i]
            val links = buildString {
                append(" /Parent ${if (n.parent < 0) outlines else number(n.parent)} 0 R")
                if (n.previous >= 0) append(" /Prev ${number(n.previous)} 0 R")
                if (n.next >= 0) append(" /Next ${number(n.next)} 0 R")
                if (n.children.isNotEmpty()) append(" /First ${number(n.children.first())} 0 R /Last ${number(n.children.last())} 0 R /Count ${n.under}")
            }
            obj(number(i), "<</Title ${text(e.title)}$links /Dest [${pages[e.page]} 0 R /XYZ null ${e.y?.let(::points) ?: "null"} null]>>")
        }
        obj(root, catalog.trimEnd().removeSuffix(">>") + "\n/Outlines $outlines 0 R\n/PageMode /UseOutlines>>")

        val xref = r.length + out.size()
        write("xref\n")
        // runs of consecutive object numbers
        val numbers = offsets.keys.toList()
        var i = 0
        while (i < numbers.size) {
            var j = i
            while (j + 1 < numbers.size && numbers[j + 1] == numbers[j] + 1) j++
            write("${numbers[i]} ${j - i + 1}\n")
            for (k in i..j) write("%010d 00000 n \n".format(java.util.Locale.ROOT, offsets.getValue(numbers[k])))
            i = j + 1
        }
        val trailer = Regex("/Size\\s+\\d+").replace(r.trailer, "/Size ${outlines + 1 + entries.size}").trimEnd().removeSuffix(">>")
        write("trailer\n$trailer\n/Prev ${r.xref}>>\nstartxref\n$xref\n%%EOF\n")
        return out.toByteArray()
    }

    private fun points(y: Float) = "%.2f".format(java.util.Locale.ROOT, y)

    /** A text string: UTF-16 with its mark, in hex. */
    private fun text(s: String): String = s.toByteArray(Charsets.UTF_16BE).joinToString("", "<FEFF", ">") { "%02X".format(it) }

    private class Node(val parent: Int) {
        val children = ArrayList<Int>()
        var previous = -1
        var next = -1
        /** Everything under it (all shown open). */
        var under = 0
    }

    /** Each entry hangs under the nearest one before it of a smaller level. */
    private fun tree(entries: List<Entry>): List<Node> {
        val nodes = ArrayList<Node>()
        val path = ArrayList<Int>()
        val roots = ArrayList<Int>()
        entries.forEachIndexed { i, e ->
            while (path.isNotEmpty() && entries[path.last()].level >= e.level) path.removeAt(path.lastIndex)
            val node = Node(path.lastOrNull() ?: -1)
            val siblings = if (node.parent < 0) roots else nodes[node.parent].children
            siblings.lastOrNull()?.let { node.previous = it; nodes[it].next = i }
            siblings += i
            nodes += node
            path.forEach { nodes[it].under++ }
            path += i
        }
        return nodes
    }

    private fun key(name: String) = Regex("/$name(?![A-Za-z0-9])")

    /** A file with one classic cross-reference table. */
    private class Reader(private val f: RandomAccessFile) {
        val length: Long = f.length()
        val xref: Long
        /** The trailer dictionary, `<<` to `>>`. */
        val trailer: String
        val size: Int
        private val offsets = HashMap<Int, Long>()

        init {
            val tail = read((length - TAIL).coerceAtLeast(0), TAIL)
            xref = Regex("startxref\\s+(\\d+)\\s+%%EOF\\s*$").find(tail)?.groupValues?.get(1)?.toLongOrNull() ?: fail("no startxref")
            if (xref !in 0 until length || length - xref > XREF_MAX) fail("cross-references out of place")
            val table = read(xref, (length - xref).toInt())
            if (!table.startsWith("xref")) fail("no plain cross-reference table")
            val end = table.indexOf("trailer")
            if (end < 0) fail("no trailer")
            val close = table.indexOf("startxref", end)
            trailer = table.substring(end + "trailer".length, close).trim()
            if (!trailer.startsWith("<<") || !trailer.endsWith(">>")) fail("trailer")
            if (key("Prev").containsMatchIn(trailer) || key("Encrypt").containsMatchIn(trailer)) fail("updated or encrypted")
            size = Regex("/Size\\s+(\\d+)").find(trailer)?.groupValues?.get(1)?.toIntOrNull() ?: fail("no size")
            val tokens = table.substring("xref".length, end).split(Regex("\\s+")).filter { it.isNotEmpty() }.iterator()
            try {
                while (tokens.hasNext()) {
                    val first = tokens.next().toInt()
                    repeat(tokens.next().toInt()) { i ->
                        val offset = tokens.next().toLong()
                        tokens.next()
                        if (tokens.next() == "n") offsets[first + i] = offset
                    }
                }
            } catch (e: NumberFormatException) {
                fail("cross-references")
            } catch (e: NoSuchElementException) {
                fail("cross-references")
            }
        }

        private fun read(at: Long, n: Int): String {
            f.seek(at)
            val bytes = ByteArray(minOf(n.toLong(), length - at).toInt())
            f.readFully(bytes)
            return String(bytes, Charsets.ISO_8859_1)
        }

        /** Object [n], a dictionary. */
        fun dict(n: Int): String {
            val at = offsets[n] ?: fail("no object $n")
            var chunk = 4096
            while (true) {
                val s = read(at, chunk)
                val end = s.indexOf("endobj")
                if (end < 0) {
                    if (chunk > OBJECT_MAX || at + chunk >= length) fail("object $n")
                    chunk *= 4
                    continue
                }
                val head = Regex("^$n 0 obj\\s*").find(s) ?: fail("object $n out of place")
                val body = s.substring(head.range.last + 1, end).trim()
                if (!body.startsWith("<<") || !body.endsWith(">>")) fail("object $n is not a dictionary")
                return body
            }
        }

        fun ref(dict: String, name: String): Int? = Regex("/$name\\s+(\\d+)\\s+0\\s+R").find(dict)?.groupValues?.get(1)?.toIntOrNull()

        /** The object numbers of the pages under page tree node [root], in order. */
        fun pages(root: Int): List<Int> {
            val result = ArrayList<Int>()
            val seen = HashSet<Int>()
            fun walk(n: Int) {
                if (!seen.add(n)) fail("page tree")
                val d = dict(n)
                val kids = Regex("/Kids\\s*\\[([^\\]]*)]").find(d)
                if (kids == null) result += n
                else Regex("(\\d+)\\s+0\\s+R").findAll(kids.groupValues[1]).forEach { walk(it.groupValues[1].toInt()) }
            }
            walk(root)
            return result
        }
    }

    private const val TAIL = 1024
    private const val XREF_MAX = 32L shl 20
    private const val OBJECT_MAX = 4 shl 20
}
