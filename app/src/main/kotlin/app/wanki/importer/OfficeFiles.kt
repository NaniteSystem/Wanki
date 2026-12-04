package app.wanki.importer

/**
 * Word and PowerPoint files, which the app cannot turn into pages offline: they are recognised so the import can say
 * «Сохраните как PDF и импортируйте» instead of «Не удалось открыть картинку». Pure.
 */
object OfficeFiles {
    const val MESSAGE = "Word и PowerPoint не открываются напрямую: сохраните файл как PDF и импортируйте его"

    /** MIME types offered in the import picker, so such files can be picked (and get the message). */
    val MIME_TYPES = arrayOf(
        "application/msword",
        "application/vnd.openxmlformats-officedocument.wordprocessingml.document",
        "application/vnd.ms-powerpoint",
        "application/vnd.openxmlformats-officedocument.presentationml.presentation",
        "application/vnd.oasis.opendocument.text",
        "application/vnd.oasis.opendocument.presentation",
    )

    private val EXTENSIONS = setOf("doc", "docx", "docm", "dot", "dotx", "ppt", "pptx", "pptm", "pps", "ppsx", "pot", "potx", "odt", "odp", "rtf", "pages", "key")

    /**
     * Whether a file is a Word, PowerPoint (or OpenDocument text or slides) file: by its MIME type, its name, or its first
     * bytes ([head]: an OLE2 compound file is the old .doc/.ppt). A ZIP (.docx/.pptx) is only told by its type or name.
     */
    fun isOffice(mime: String?, name: String?, head: ByteArray?): Boolean {
        if (mime != null && (mime in MIME_TYPES || mime == "application/rtf" || mime == "text/rtf")) return true
        val ext = name?.substringAfterLast('.', "")?.lowercase()
        if (ext != null && ext in EXTENSIONS) return true
        return head != null && head.size >= OLE2.size && OLE2.indices.all { head[it] == OLE2[it] }
    }

    private val OLE2 = byteArrayOf(0xD0.toByte(), 0xCF.toByte(), 0x11, 0xE0.toByte(), 0xA1.toByte(), 0xB1.toByte(), 0x1A, 0xE1.toByte())
}
