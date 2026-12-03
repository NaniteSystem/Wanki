package app.wanki.export

import java.io.File
import kotlin.test.AfterTest
import kotlin.test.Test
import kotlin.test.assertContentEquals
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

class PdfOutlineTest {
    private val file: File = File.createTempFile("outline", ".pdf")

    @AfterTest
    fun delete() { file.delete() }

    /** A file as `PdfDocument` (Skia) writes it: [pages] pages in a page tree of two levels, the catalog and info objects first. */
    private fun write(pages: Int, catalogExtra: String = "", trailerExtra: String = ""): ByteArray {
        val out = StringBuilder("%PDF-1.4\n%Óëéá\n")
        val offsets = sortedMapOf<Int, Int>()
        fun obj(n: Int, body: String) {
            offsets[n] = out.length
            out.append("$n 0 obj\n$body\nendobj\n")
        }
        val first = 5
        obj(1, "<</Type /Catalog\n/Pages 2 0 R$catalogExtra>>")
        obj(2, "<</Type /Pages\n/Count $pages\n/Kids [3 0 R 4 0 R]>>")
        obj(3, "<</Type /Pages\n/Count 1\n/Parent 2 0 R\n/Kids [$first 0 R]>>")
        obj(4, "<</Type /Pages\n/Count ${pages - 1}\n/Parent 2 0 R\n/Kids [${(1 until pages).joinToString(" ") { "${first + it} 0 R" }}]>>")
        for (i in 0 until pages) obj(first + i, "<</Type /Page\n/MediaBox [0 0 595 842]\n/Resources <</Font <<>>>>\n/Parent ${if (i == 0) 3 else 4} 0 R>>")
        val size = first + pages
        val xref = out.length
        out.append("xref\n0 $size\n0000000000 65535 f \n")
        offsets.values.forEach { out.append("%010d 00000 n \n".format(it)) }
        out.append("trailer\n<</Size $size\n/Root 1 0 R$trailerExtra>>\nstartxref\n$xref\n%%EOF\n")
        return out.toString().toByteArray(Charsets.ISO_8859_1).also(file::writeBytes)
    }

    private fun text() = String(file.readBytes(), Charsets.ISO_8859_1)

    /** Object [n] as a reader finds it: through the last cross-reference section, then the one before. */
    private fun obj(n: Int): String {
        val t = text()
        var at = Regex("startxref\\s+(\\d+)").findAll(t).last().groupValues[1].toInt()
        while (true) {
            assertTrue(t.startsWith("xref\n", at))
            val end = t.indexOf("trailer", at)
            val lines = t.substring(at, end).trim().lines().drop(1).iterator()
            while (lines.hasNext()) {
                val (from, count) = lines.next().trim().split(' ').map { it.toInt() }
                repeat(count) { k ->
                    val (offset, _, kind) = lines.next().trim().split(' ')
                    if (from + k == n && kind == "n") {
                        val o = offset.toInt()
                        assertTrue(t.startsWith("$n 0 obj\n", o), "object $n at $o")
                        return t.substring(o + "$n 0 obj\n".length, t.indexOf("\nendobj", o))
                    }
                }
            }
            at = Regex("/Prev (\\d+)").find(t.substring(end, t.indexOf("startxref", end)))!!.groupValues[1].toInt()
        }
    }

    private fun ref(dict: String, key: String) = Regex("/$key (\\d+) 0 R").find(dict)?.groupValues?.get(1)?.toInt()
    private fun title(dict: String) = Regex("<FEFF([0-9A-F]*)>").find(dict)!!.groupValues[1].chunked(2).map { it.toInt(16).toByte() }.toByteArray().toString(Charsets.UTF_16BE)

    /** The outline under [n] as «title[children]», walked through the links both ways. */
    private fun walk(n: Int): String {
        val dict = obj(n)
        val parts = ArrayList<String>()
        var id = ref(dict, "First")
        var previous: Int? = null
        while (id != null) {
            val d = obj(id)
            assertEquals(n, ref(d, "Parent"))
            assertEquals(previous, ref(d, "Prev"))
            val under = walk(id)
            parts += title(d) + if (under.isEmpty()) "" else "[$under]"
            previous = id
            id = ref(d, "Next")
        }
        assertEquals(previous, ref(dict, "Last"))
        return parts.joinToString(" ")
    }

    private fun e(title: String, level: Int, page: Int = 0, y: Float? = null) = PdfOutline.Entry(title, level, page, y)

    @Test
    fun theOutlineIsATreeOfItsLevels() {
        val before = write(3)
        assertTrue(PdfOutline.append(file, listOf(e("Глава 1", 1), e("Предел", 2, 1, 700.5f), e("ε–δ", 3, 1), e("Ряды", 2, 2), e("第2章", 1, 2))))
        // what was there stays as it was; the new part goes after it
        assertContentEquals(before, file.readBytes().copyOf(before.size))
        val catalog = obj(1)
        assertTrue("/Pages 2 0 R" in catalog && "/PageMode /UseOutlines" in catalog)
        val outlines = ref(catalog, "Outlines")!!
        assertEquals("Глава 1[Предел[ε–δ] Ряды] 第2章", walk(outlines))
        assertTrue("/Count 5" in obj(outlines))
        val chapter = obj(ref(obj(outlines), "First")!!)
        assertTrue("/Count 3" in chapter)
        assertTrue("/Dest [5 0 R /XYZ null null null]" in chapter)
        assertTrue("/Dest [6 0 R /XYZ null 700.50 null]" in obj(ref(chapter, "First")!!))
        // every object number is within the size
        val size = Regex("/Size (\\d+)").findAll(text()).last().groupValues[1].toInt()
        assertEquals(outlines + 6, size)
    }

    @Test
    fun levelsMayBeSkippedOrStartDeep() {
        write(2)
        assertTrue(PdfOutline.append(file, listOf(e("a", 3), e("b", 1), e("c", 3), e("d", 2))))
        assertEquals("a b[c d]", walk(ref(obj(1), "Outlines")!!))
    }

    @Test
    fun aFileThatIsNotUnderstoodStaysAsItIs() {
        fun untouched(bytes: ByteArray, entries: List<PdfOutline.Entry> = listOf(e("a", 1))) {
            file.writeBytes(bytes)
            assertFalse(PdfOutline.append(file, entries))
            assertContentEquals(bytes, file.readBytes())
        }
        val good = write(2)
        untouched(good, emptyList())
        untouched(good, listOf(e("a", 1, page = 2)))
        untouched(good.copyOf(good.size - 20))
        untouched(ByteArray(0))
        untouched("not a PDF".toByteArray())
        untouched(write(2, catalogExtra = "\n/Outlines 9 0 R"))
        untouched(write(2, trailerExtra = "\n/Encrypt 9 0 R"))
        // once: the file has an outline then
        write(2)
        assertTrue(PdfOutline.append(file, listOf(e("a", 1))))
        untouched(file.readBytes())
    }

    @Test
    fun aPlaceOnAnEndlessPageIsOnItsSheet() {
        val sheets = PdfOutline.Sheets(first = 4, count = 3, worldHeight = 1414f, scale = 0.5f, points = 707)
        assertEquals(e("t", 1, 4, null), sheets.entry("t", 1, null))
        assertEquals(e("t", 1, 4, 707f), sheets.entry("t", 1, 0f))
        assertEquals(e("t", 2, 5, 607f), sheets.entry("t", 2, 1614f))
        // under the last sheet (the ink there was erased): the end of it
        assertEquals(e("t", 1, 6, 0f), sheets.entry("t", 1, 9000f))
    }
}
