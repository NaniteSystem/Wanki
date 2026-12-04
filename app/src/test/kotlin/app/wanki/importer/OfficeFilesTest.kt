package app.wanki.importer

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class OfficeFilesTest {
    @Test
    fun wordAndPowerPointAreToldByTypeNameOrFirstBytes() {
        assertTrue(OfficeFiles.isOffice("application/vnd.openxmlformats-officedocument.wordprocessingml.document", null, null))
        assertTrue(OfficeFiles.isOffice("application/octet-stream", "Лекция 3.PPTX", null))
        assertTrue(OfficeFiles.isOffice(null, null, byteArrayOf(0xD0.toByte(), 0xCF.toByte(), 0x11, 0xE0.toByte(), 0xA1.toByte(), 0xB1.toByte(), 0x1A, 0xE1.toByte())))
        assertFalse(OfficeFiles.isOffice("application/pdf", "notes.pdf", "%PDF-1.7".toByteArray()))
        assertFalse(OfficeFiles.isOffice("image/jpeg", "scan.jpg", byteArrayOf(0xFF.toByte(), 0xD8.toByte(), 0xFF.toByte())))
        assertFalse(OfficeFiles.isOffice(null, null, null))
        assertTrue(OfficeFiles.MESSAGE.contains("PDF"))
    }
}
