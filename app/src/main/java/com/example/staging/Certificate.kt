package com.example.staging

import android.content.Context
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.Typeface
import android.graphics.pdf.PdfDocument
import android.os.Bundle
import android.os.CancellationSignal
import android.os.ParcelFileDescriptor
import android.print.PageRange
import android.print.PrintAttributes
import android.print.PrintDocumentAdapter
import android.print.PrintDocumentInfo
import android.print.PrintManager
import androidx.compose.foundation.Image
import androidx.compose.foundation.layout.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import org.json.JSONObject
import java.io.FileOutputStream

/** What a certificate says: the website's rules, from the same `my_profile` data. */
internal data class Certificate(val name: String, val title: String, val detail: String, val level: String, val date: String)

private val Months = "January February March April May June July August September October November December".split(" ")

internal fun certificate(data: JSONObject, badge: JSONObject): Certificate? {
    val (year, month, day) = Regex("""^(\d{4})-(\d{2})-(\d{2})""").find(badge.field("earned_at"))?.destructured ?: return null
    // A date with a time is read in India time, like the website.
    val local = parseMoment(badge.field("earned_at"))?.let(::indiaDay) ?: "$year-$month-$day"
    val (y, m, d) = local.split('-')
    val profile = data.optJSONObject("profile") ?: JSONObject()
    var detail = badge.field("description")
    if (badge.field("category") == "award") {
        val key = badge.field("key").lowercase()
        val kind = if ("month" in key) "month" else if ("week" in key) "week" else null
        val latest = data.optJSONArray("awards")?.records()?.firstOrNull { it.field("kind") == kind }
        if (kind != null && latest != null) detail = (if (kind == "week") "Champion of the Week" else "Star of the Month") +
            " · ${shortDay(latest.field("from"))} – ${shortDay(latest.field("to"))}"
    }
    return Certificate(profile.field("full_name").trim().ifBlank { "Student" }, badge.field("name"), detail,
        profile.field("level"), "${d.toInt()} ${Months[m.toInt() - 1]} $y")
}

private const val Wide = 2000
private const val Tall = 1414

/** Draws the landscape certificate (A4 proportions) onto [canvas], which is [Wide] by [Tall]. */
internal fun drawCertificate(canvas: Canvas, c: Certificate) {
    val navy = 0xFF17202C.toInt()
    val gold = 0xFFB7791F.toInt()
    val grey = 0xFF475569.toInt()
    val paint = Paint(Paint.ANTI_ALIAS_FLAG)
    val cx = Wide / 2f
    canvas.drawColor(0xFFFFFBEF.toInt())
    paint.style = Paint.Style.STROKE
    paint.color = navy; paint.strokeWidth = 14f
    canvas.drawRect(50f, 50f, Wide - 50f, Tall - 50f, paint)
    paint.color = gold; paint.strokeWidth = 4f
    canvas.drawRect(80f, 80f, Wide - 80f, Tall - 80f, paint)
    paint.style = Paint.Style.FILL
    paint.textAlign = Paint.Align.CENTER

    fun line(text: String, y: Float, size: Float, color: Int, face: Typeface = Typeface.SERIF, x: Float = cx, widest: Float = Wide - 320f) {
        paint.color = color
        paint.typeface = face
        paint.textSize = size
        val width = paint.measureText(text)
        if (width > widest) paint.textSize = size * widest / width
        canvas.drawText(text, x, y, paint)
    }
    val bold = Typeface.create(Typeface.SERIF, Typeface.BOLD)
    line("TRENDZ ABACUS", 240f, 64f, navy, bold)
    line("CERTIFICATE OF ACHIEVEMENT", 340f, 40f, gold, bold)
    line("This certificate is proudly presented to", 450f, 38f, grey, Typeface.create(Typeface.SERIF, Typeface.ITALIC))
    line(c.name, 600f, 110f, navy, bold)
    paint.color = gold
    canvas.drawRect(cx - 520f, 635f, cx + 520f, 638f, paint)
    line("for earning", 730f, 38f, grey, Typeface.create(Typeface.SERIF, Typeface.ITALIC))
    line(c.title, 870f, 84f, navy, bold)
    // Detail wraps onto two lines at most.
    paint.textSize = 38f
    paint.typeface = Typeface.SERIF
    val words = c.detail.split(' ')
    var first = ""
    var used = 0
    while (used < words.size && paint.measureText("$first ${words[used]}") < Wide - 500f) first = "$first ${words[used++]}".trim()
    if (first.isNotEmpty()) line(first, 960f, 38f, grey)
    if (used < words.size) line(words.drop(used).joinToString(" "), 1012f, 38f, grey)
    listOf(Triple(420f, c.date, "Date"), Triple(cx, c.level.ifBlank { "—" }, "Level"), Triple(Wide - 420f, "", "Centre Head")).forEach { (x, value, label) ->
        if (value.isNotEmpty()) line(value, Tall - 250f, 36f, navy, bold, x, 440f)
        paint.color = 0xFF94A3B8.toInt()
        canvas.drawRect(x - 170f, Tall - 226f, x + 170f, Tall - 224f, paint)
        line(label, Tall - 185f, 28f, grey, Typeface.SERIF, x)
    }
}

/** Android's own print screen, where "Save as PDF" also works. */
private fun print(context: Context, c: Certificate) {
    val printer = context.getSystemService(Context.PRINT_SERVICE) as? PrintManager ?: return
    val name = "${c.title} certificate"
    printer.print(name, object : PrintDocumentAdapter() {
        override fun onLayout(old: PrintAttributes?, new: PrintAttributes, signal: CancellationSignal, callback: LayoutResultCallback, extras: Bundle?) {
            if (signal.isCanceled) callback.onLayoutCancelled()
            else callback.onLayoutFinished(PrintDocumentInfo.Builder("certificate.pdf")
                .setContentType(PrintDocumentInfo.CONTENT_TYPE_DOCUMENT).setPageCount(1).build(), new != old)
        }

        override fun onWrite(pages: Array<out PageRange>, destination: ParcelFileDescriptor, signal: CancellationSignal, callback: WriteResultCallback) {
            val document = PdfDocument()
            try {
                // A4 landscape in points.
                val page = document.startPage(PdfDocument.PageInfo.Builder(842, 595, 1).create())
                page.canvas.scale(842f / Wide, 595f / Tall)
                drawCertificate(page.canvas, c)
                document.finishPage(page)
                FileOutputStream(destination.fileDescriptor).use(document::writeTo)
                callback.onWriteFinished(arrayOf(PageRange.ALL_PAGES))
            } catch (e: java.io.IOException) {
                callback.onWriteFailed(e.message)
            } finally {
                document.close()
            }
        }
    }, PrintAttributes.Builder().setMediaSize(PrintAttributes.MediaSize.ISO_A4.asLandscape()).build())
}

@Composable
internal fun CertificateDialog(c: Certificate, close: () -> Unit) {
    val context = LocalContext.current
    val picture = remember(c) {
        Bitmap.createBitmap(Wide / 2, Tall / 2, Bitmap.Config.ARGB_8888).also {
            val canvas = Canvas(it)
            canvas.scale(.5f, .5f)
            drawCertificate(canvas, c)
        }.asImageBitmap()
    }
    Dialog(close) {
        GamePanel {
            Image(picture, "Certificate for ${c.name}: ${c.title}, ${c.date}", Modifier.fillMaxWidth().aspectRatio(Wide / Tall.toFloat()),
                contentScale = ContentScale.Fit)
            GameButton({ print(context, c) }, Modifier.fillMaxWidth()) { Text("Print or save as PDF") }
            GameButton(close, Modifier.fillMaxWidth(), tone = Tone.Sand) { Text("Close") }
        }
    }
}
