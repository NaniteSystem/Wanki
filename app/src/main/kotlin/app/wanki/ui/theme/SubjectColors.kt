package app.wanki.ui.theme

import androidx.compose.ui.graphics.Color
import app.wanki.data.SubjectColor

/** Covers and section tabs keep their colour in every style and mode, like a real notebook's; [OnSubject] is readable on all of them. */
val SubjectColor.fill: Color
    get() = when (this) {
        SubjectColor.BLUE -> Color(0xFF1F5FBF)
        SubjectColor.GREEN -> Color(0xFF2E7D32)
        SubjectColor.ORANGE -> Color(0xFFA84300)
        SubjectColor.PURPLE -> Color(0xFF7A3EB1)
        SubjectColor.RED -> Color(0xFFB3261E)
        SubjectColor.TEAL -> Color(0xFF00706B)
        SubjectColor.PINK -> Color(0xFFAD2F6B)
        SubjectColor.AMBER -> Color(0xFF8A5A00)
        SubjectColor.INDIGO -> Color(0xFF3F4DB8)
        SubjectColor.BROWN -> Color(0xFF6D4C41)
        SubjectColor.GRAY -> Color(0xFF546070)
    }

/** Text and drawings on a subject colour. */
val OnSubject = Color.White

/** Laid over a photo so a title in [OnSubject] can be read on it. */
val PhotoScrim = Color(0xA6000000)
