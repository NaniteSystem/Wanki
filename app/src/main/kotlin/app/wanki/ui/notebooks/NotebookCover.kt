package app.wanki.ui.notebooks

import android.util.Log
import androidx.annotation.DrawableRes
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.produceState
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.intl.LocaleList
import androidx.compose.ui.text.style.Hyphens
import androidx.compose.ui.text.style.LineBreak
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import app.wanki.R
import app.wanki.data.Cover
import app.wanki.data.CoverPattern
import app.wanki.data.NotebookEntity
import app.wanki.data.SubjectColor
import app.wanki.data.SubjectIcon
import app.wanki.graph
import app.wanki.ui.theme.OnSubject
import app.wanki.ui.theme.PhotoScrim
import app.wanki.ui.theme.fill
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlin.math.PI
import kotlin.math.sin

@DrawableRes
internal fun SubjectIcon.drawable(): Int? = when (this) {
    SubjectIcon.LETTER, SubjectIcon.INTEGRAL, SubjectIcon.PHI -> null
    SubjectIcon.FUNCTIONS -> R.drawable.ic_functions
    SubjectIcon.CALCULATE -> R.drawable.ic_calculate
    SubjectIcon.SCIENCE -> R.drawable.ic_science
    SubjectIcon.ATOM -> R.drawable.ic_bolt
    SubjectIcon.BIOTECH -> R.drawable.ic_biotech
    SubjectIcon.ECO -> R.drawable.ic_eco
    SubjectIcon.MEDICINE -> R.drawable.ic_medical_services
    SubjectIcon.HISTORY -> R.drawable.ic_history_edu
    SubjectIcon.PUBLIC -> R.drawable.ic_public
    SubjectIcon.LANGUAGE -> R.drawable.ic_translate
    SubjectIcon.BOOK -> R.drawable.ic_menu_book
    SubjectIcon.LAW -> R.drawable.ic_balance
    SubjectIcon.ECONOMICS -> R.drawable.ic_bar_chart
    SubjectIcon.STATE -> R.drawable.ic_account_balance
    SubjectIcon.PSYCHOLOGY -> R.drawable.ic_psychology
    SubjectIcon.CODE -> R.drawable.ic_code
    SubjectIcon.ARCHITECTURE -> R.drawable.ic_architecture
    SubjectIcon.ART -> R.drawable.ic_palette
    SubjectIcon.MUSIC -> R.drawable.ic_music_note
}

internal fun SubjectIcon.label(): String = when (this) {
    SubjectIcon.LETTER -> "Буква"
    SubjectIcon.INTEGRAL -> "Анализ"
    SubjectIcon.PHI -> "Философия"
    SubjectIcon.FUNCTIONS -> "Математика"
    SubjectIcon.CALCULATE -> "Вычисления"
    SubjectIcon.SCIENCE -> "Химия"
    SubjectIcon.ATOM -> "Физика"
    SubjectIcon.BIOTECH -> "Биология"
    SubjectIcon.ECO -> "Экология"
    SubjectIcon.MEDICINE -> "Медицина"
    SubjectIcon.HISTORY -> "История"
    SubjectIcon.PUBLIC -> "География"
    SubjectIcon.LANGUAGE -> "Языки"
    SubjectIcon.BOOK -> "Литература"
    SubjectIcon.LAW -> "Право"
    SubjectIcon.ECONOMICS -> "Экономика"
    SubjectIcon.STATE -> "Политология"
    SubjectIcon.PSYCHOLOGY -> "Психология"
    SubjectIcon.CODE -> "Программирование"
    SubjectIcon.ARCHITECTURE -> "Черчение"
    SubjectIcon.ART -> "Искусство"
    SubjectIcon.MUSIC -> "Музыка"
}

internal fun SubjectColor.label(): String = when (this) {
    SubjectColor.BLUE -> "Синий"
    SubjectColor.GREEN -> "Зелёный"
    SubjectColor.ORANGE -> "Оранжевый"
    SubjectColor.PURPLE -> "Фиолетовый"
    SubjectColor.RED -> "Красный"
    SubjectColor.TEAL -> "Бирюзовый"
    SubjectColor.PINK -> "Розовый"
    SubjectColor.AMBER -> "Янтарный"
    SubjectColor.INDIGO -> "Индиго"
    SubjectColor.BROWN -> "Коричневый"
    SubjectColor.GRAY -> "Серый"
}

/** The colour of a notebook: the chosen one, or one that follows from its id. */
internal val NotebookEntity.subjectColor: SubjectColor get() = SubjectColor.of(color, id)

/** A subject's badge in the colour of the cover it lies on; decoration only (the title says what it is). */
@Composable
fun SubjectBadge(icon: SubjectIcon, title: String, size: Dp, modifier: Modifier = Modifier) {
    Box(modifier.size(size).clearAndSetSemantics {}, contentAlignment = Alignment.Center) {
        val drawable = icon.drawable()
        if (drawable != null) {
            Icon(painterResource(drawable), contentDescription = null, modifier = Modifier.fillMaxSize(), tint = OnSubject)
        } else {
            // a drawing made of a letter: it does not grow with the font scale
            val sp = with(LocalDensity.current) { (size * 0.8f).toSp() }
            Text(icon.glyph ?: SubjectIcon.letter(title), color = OnSubject, fontWeight = FontWeight.SemiBold, fontSize = sp, lineHeight = sp, maxLines = 1)
        }
    }
}

/** A notebook as it stands on the shelf: colour, drawing or photo, badge and title. */
@Composable
fun NotebookCover(title: String, color: SubjectColor, icon: SubjectIcon, cover: Cover, modifier: Modifier = Modifier) {
    val photo = (cover as? Cover.Photo)?.let { coverPhoto(it.media) }
    Box(modifier.clip(MaterialTheme.shapes.medium).background(color.fill)) {
        when (cover) {
            is Cover.Pattern -> Canvas(Modifier.matchParentSize()) { drawCover(cover.pattern) }
            is Cover.Photo -> photo?.let { Image(it, contentDescription = null, modifier = Modifier.matchParentSize(), contentScale = ContentScale.Crop) }
            Cover.Plain -> Unit
        }
        // the spine
        Box(Modifier.matchParentSize()) { Canvas(Modifier.fillMaxSize()) { drawRect(OnSubject.copy(alpha = 0.16f), size = size.copy(width = 10.dp.toPx())) } }
        // on a photo the badge has nothing plain to lie on
        if (photo == null) SubjectBadge(icon, title, 52.dp, Modifier.align(Alignment.TopStart).padding(start = 22.dp, top = 14.dp).size(52.dp))
        Text(
            title, color = OnSubject, maxLines = 3, overflow = TextOverflow.Ellipsis,
            // subjects have long names and covers are narrow: «Математиче-ский анализ»
            style = MaterialTheme.typography.titleMedium.copy(hyphens = Hyphens.Auto, lineBreak = LineBreak.Simple, localeList = LocaleList("ru")),
            modifier = Modifier.align(Alignment.BottomStart).fillMaxWidth()
                .then(if (photo != null) Modifier.background(PhotoScrim) else Modifier)
                .padding(start = 22.dp, end = 10.dp, top = 8.dp, bottom = 10.dp),
        )
    }
}

/** The cover picture from the media store; null while it loads or when it cannot be read (the colour shows). */
@Composable
private fun coverPhoto(media: String): ImageBitmap? {
    val graph = LocalContext.current.graph
    val bitmap by produceState<ImageBitmap?>(null, media) {
        value = try {
            withContext(Dispatchers.IO) { graph.media.bitmap(media, COVER_SIDE)?.asImageBitmap() }
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            Log.e("Wanki", "cover $media not read", e)
            null
        }
    }
    return bitmap
}

private const val COVER_SIDE = 480

private fun DrawScope.drawCover(pattern: CoverPattern) {
    val ink = OnSubject.copy(alpha = 0.14f)
    val step = 18.dp.toPx()
    val thin = 1.5.dp.toPx()
    when (pattern) {
        CoverPattern.LINES, CoverPattern.GRID -> {
            var y = step
            while (y < size.height) { drawLine(ink, Offset(0f, y), Offset(size.width, y), thin); y += step }
            if (pattern == CoverPattern.GRID) {
                var x = step
                while (x < size.width) { drawLine(ink, Offset(x, 0f), Offset(x, size.height), thin); x += step }
            }
        }
        CoverPattern.DOTS -> {
            var y = step
            while (y < size.height) {
                var x = step
                while (x < size.width) { drawCircle(ink, 2.5.dp.toPx(), Offset(x, y)); x += step }
                y += step
            }
        }
        CoverPattern.WAVES -> {
            var y = step
            while (y < size.height + step) {
                val path = Path().apply { moveTo(0f, y) }
                var x = 0f
                while (x <= size.width) {
                    path.lineTo(x, y + sin(x / (step * 2) * 2 * PI).toFloat() * step / 3)
                    x += 4f
                }
                drawPath(path, ink, style = Stroke(thin * 1.5f))
                y += step
            }
        }
        CoverPattern.STRIPES -> {
            var x = -size.height
            while (x < size.width) {
                drawLine(ink, Offset(x, size.height), Offset(x + size.height, 0f), step / 2)
                x += step * 1.6f
            }
        }
    }
}
