package no.mummi.samling.ui.share

import android.content.res.Resources
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.Rect
import android.graphics.RectF
import android.graphics.Typeface
import android.graphics.pdf.PdfDocument
import android.text.Layout
import android.text.StaticLayout
import android.text.TextPaint
import android.text.TextUtils
import java.io.File
import java.text.DateFormat
import java.text.NumberFormat
import java.util.Date
import no.mummi.samling.R
import no.mummi.samling.data.BasePrice
import no.mummi.samling.data.Catalog
import no.mummi.samling.data.Category
import no.mummi.samling.data.CollectionItem
import no.mummi.samling.data.PhotoStore
import no.mummi.samling.data.SetParts
import no.mummi.samling.data.kindIn
import no.mummi.samling.data.yearsText
import no.mummi.samling.ui.label

/** One mug (or other piece) on the sheet. */
data class SheetEntry(
    val name: String,
    /** "Mug · 1990–1993" */
    val details: String?,
    val nameFi: String?,
    val catalogId: String?,
    val ownPhoto: String?,
    val lowNok: Int?,
    val highNok: Int?,
    /** The price is today's new price in shops (the item is still sold new), not a used price. */
    val retail: Boolean = false,
)

/**
 * The wishlist as a printable A4 PDF for family and friends: a picture of every wished mug with name, years,
 * Finnish name (for Tori) and a rough used price, then, if wanted, what the collector already has so no one
 * buys a mug twice. Drawn with Android's own PdfDocument; nothing leaves the phone until the user shares the file.
 */
class WishSheet(private val res: Resources, private val catalog: Catalog, private val photos: PhotoStore, private val assets: android.content.res.AssetManager) {

    /** Builds the entries: wishes first, and the collection (set contents included) when [includeOwned]. */
    fun entries(wishes: List<CollectionItem>, owned: List<CollectionItem>, bases: List<BasePrice>, includeOwned: Boolean): Pair<List<SheetEntry>, List<SheetEntry>> {
        val priceOf = bases.associateBy { it.catalogId + "|" + it.category }
        fun details(category: Category, catalogId: String?, year: Int?): String =
            listOfNotNull(res.getString(category.label), catalog.find(catalogId)?.yearsText() ?: year?.toString()).joinToString(" · ")

        val wishEntries = wishes.sortedBy { it.name.lowercase() }.map { w ->
            val p = priceOf[w.catalogId + "|" + w.category.name]
            SheetEntry(
                name = w.name, details = details(w.category, w.catalogId, w.year),
                nameFi = catalog.find(w.catalogId)?.nameFi?.takeIf { !it.equals(w.name, ignoreCase = true) },
                catalogId = w.catalogId, ownPhoto = null, lowNok = p?.lowNok, highNok = p?.highNok,
                retail = p?.basis == no.mummi.samling.ai.PriceBasis.Retail.name,
            )
        }
        if (!includeOwned) return wishEntries to emptyList()

        val ownedEntries = buildList {
            owned.forEach { i ->
                if (i.category == Category.Sett) {
                    // a set counts as the pieces in it: those are the mugs no one should buy again
                    SetParts.decode(i.setContents).forEach { part ->
                        val kind = part.kindIn(catalog) ?: Category.Annet
                        add(SheetEntry(part.name, details(kind, part.catalogId, null), null, part.catalogId, null, null, null) to kind)
                    }
                } else {
                    add(SheetEntry(i.name, details(i.category, i.catalogId, i.year), null, i.catalogId, i.motifPhotoPath, null, null) to i.category)
                }
            }
        }
            .distinctBy { (e, kind) -> (e.catalogId ?: e.name.lowercase()) + "|" + kind.name }
            .sortedWith(compareBy({ it.second.ordinal }, { it.first.name.lowercase() }))
            .map { it.first }
        return wishEntries to ownedEntries
    }

    /** Dates and numbers follow the app's language (the sheet's resources), not the phone's. */
    private val locale: java.util.Locale = res.configuration.locales[0]

    fun write(out: File, title: String, wishes: List<SheetEntry>, owned: List<SheetEntry>) {
        val doc = PdfDocument()
        val pager = Pager(doc)
        val nf = NumberFormat.getIntegerInstance(locale)

        // Title block
        pager.ensure(70f)
        pager.text(title, titlePaint, CONTENT_W, maxLines = 2)
        pager.y += 4f
        pager.text(
            res.getString(R.string.wish_sheet_subtitle, DateFormat.getDateInstance(DateFormat.LONG, locale).format(Date())),
            smallPaint, CONTENT_W, maxLines = 3,
        )
        pager.y += 16f

        // Wishes: three cards per row
        val cardW = (CONTENT_W - GAP * (WISH_COLS - 1)) / WISH_COLS
        wishes.chunked(WISH_COLS).forEach { row ->
            val blocks = row.map { e ->
                listOfNotNull(
                    layout(e.name, namePaint, cardW, 2),
                    e.details?.let { layout(it, smallPaint, cardW, 2) },
                    e.nameFi?.let { layout(res.getString(R.string.wish_sheet_fi, it), smallPaint, cardW, 2) },
                    priceText(e, nf)?.let { layout(it, pricePaint, cardW, 2) },
                )
            }
            val rowH = WISH_IMG_H + 8f + blocks.maxOf { list -> list.sumOf { it.height.toDouble() }.toFloat() + 2f * (list.size - 1) }
            pager.ensure(rowH)
            row.forEachIndexed { i, e ->
                val x = MARGIN + i * (cardW + GAP)
                picture(pager.canvas, e, RectF(x, pager.y, x + cardW, pager.y + WISH_IMG_H))
                var ty = pager.y + WISH_IMG_H + 8f
                blocks[i].forEach { l -> pager.canvas.save(); pager.canvas.translate(x, ty); l.draw(pager.canvas); pager.canvas.restore(); ty += l.height + 2f }
            }
            pager.y += rowH + 18f
        }

        // What she already has: small pictures, six per row
        if (owned.isNotEmpty()) {
            pager.ensure(60f + OWNED_IMG_H)
            pager.y += 6f
            pager.canvas.drawLine(MARGIN, pager.y, MARGIN + CONTENT_W, pager.y, rulePaint)
            pager.y += 14f
            pager.text(res.getString(R.string.wish_sheet_owned), headingPaint, CONTENT_W, maxLines = 2)
            pager.y += 10f
            val smallW = (CONTENT_W - SMALL_GAP * (OWNED_COLS - 1)) / OWNED_COLS
            owned.chunked(OWNED_COLS).forEach { row ->
                val labels = row.map { layout(it.name, tinyPaint, smallW, 2) }
                val rowH = OWNED_IMG_H + 4f + labels.maxOf { it.height }
                pager.ensure(rowH)
                row.forEachIndexed { i, e ->
                    val x = MARGIN + i * (smallW + SMALL_GAP)
                    picture(pager.canvas, e, RectF(x, pager.y, x + smallW, pager.y + OWNED_IMG_H))
                    pager.canvas.save(); pager.canvas.translate(x, pager.y + OWNED_IMG_H + 4f); labels[i].draw(pager.canvas); pager.canvas.restore()
                }
                pager.y += rowH + 10f
            }
        }

        pager.finish()
        out.parentFile?.mkdirs()
        out.outputStream().use { doc.writeTo(it) }
        doc.close()
    }

    private fun priceText(e: SheetEntry, nf: NumberFormat): String? = when {
        e.lowNok != null && e.highNok != null && e.lowNok != e.highNok ->
            res.getString(if (e.retail) R.string.wish_sheet_price_retail else R.string.wish_sheet_price, nf.format(e.lowNok), nf.format(e.highNok))
        (e.lowNok ?: e.highNok) != null ->
            res.getString(if (e.retail) R.string.wish_sheet_price_retail_single else R.string.wish_sheet_price_single, nf.format(e.lowNok ?: e.highNok))
        else -> null
    }

    /** Catalog picture (whole, on white) if there is one, else the user's own photo (cropped), else an empty frame. */
    private fun picture(canvas: Canvas, e: SheetEntry, box: RectF) {
        canvas.drawRoundRect(box, 8f, 8f, framePaint)
        // A bundled picture, or the photo behind one of the user's own catalog entries
        val catalogBitmap = e.catalogId?.let(catalog::imageUri)?.let { uri ->
            runCatching {
                if (uri.startsWith(ASSET)) assets.open(uri.removePrefix(ASSET)).use { decode(it.readBytes(), box) }
                else File(uri.removePrefix("file://")).takeIf { it.isFile }?.let { decode(it.readBytes(), box) }
            }.getOrNull()
        }
        val bitmap = catalogBitmap
            ?: e.ownPhoto?.let { name -> photos.file(name).takeIf { it.isFile }?.let { f -> runCatching { decode(f.readBytes(), box) }.getOrNull() } }
            ?: return
        val src = Rect(0, 0, bitmap.width, bitmap.height)
        val inner = RectF(box.left + 4f, box.top + 4f, box.right - 4f, box.bottom - 4f)
        val scale = if (catalogBitmap != null) minOf(inner.width() / bitmap.width, inner.height() / bitmap.height)
        else maxOf(inner.width() / bitmap.width, inner.height() / bitmap.height)
        val w = bitmap.width * scale; val h = bitmap.height * scale
        val dst = RectF(inner.centerX() - w / 2, inner.centerY() - h / 2, inner.centerX() + w / 2, inner.centerY() + h / 2)
        canvas.save()
        canvas.clipRect(inner)
        canvas.drawBitmap(bitmap, src, dst, imagePaint)
        canvas.restore()
        bitmap.recycle()
    }

    /** Decodes at about 1.5 times the printed size (about 110 dpi: fine on paper, small file). */
    private fun decode(bytes: ByteArray, box: RectF): Bitmap? {
        val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        BitmapFactory.decodeByteArray(bytes, 0, bytes.size, bounds)
        val target = maxOf(box.width(), box.height()) * 1.5f
        var sample = 1
        while (maxOf(bounds.outWidth, bounds.outHeight) / (sample * 2) >= target) sample *= 2
        val full = BitmapFactory.decodeByteArray(bytes, 0, bytes.size, BitmapFactory.Options().apply { inSampleSize = sample }) ?: return null
        // The PDF keeps every picture at its pixel size: scale to about twice the printed size so a long list stays small.
        val scale = target / maxOf(full.width, full.height)
        if (scale >= 1f) return full
        val scaled = Bitmap.createScaledBitmap(full, (full.width * scale).toInt().coerceAtLeast(1), (full.height * scale).toInt().coerceAtLeast(1), true)
        if (scaled !== full) full.recycle()
        return scaled
    }

    private fun layout(text: String, paint: TextPaint, width: Float, maxLines: Int): StaticLayout =
        StaticLayout.Builder.obtain(text, 0, text.length, paint, width.toInt())
            .setAlignment(Layout.Alignment.ALIGN_NORMAL)
            .setMaxLines(maxLines)
            .setEllipsize(TextUtils.TruncateAt.END)
            .build()

    /** Keeps track of the current page and starts a new one (with a footer on the old) when a block does not fit. */
    private inner class Pager(private val doc: PdfDocument) {
        private var number = 0
        private var page: PdfDocument.Page = newPage()
        val canvas: Canvas get() = page.canvas
        var y = MARGIN

        private fun newPage(): PdfDocument.Page {
            number++
            return doc.startPage(PdfDocument.PageInfo.Builder(PAGE_W, PAGE_H, number).create())
        }

        fun ensure(height: Float) {
            if (y + height <= PAGE_H - BOTTOM) return
            footer(); doc.finishPage(page)
            page = newPage(); y = MARGIN
        }

        fun text(s: String, paint: TextPaint, width: Float, maxLines: Int) {
            val l = layout(s, paint, width, maxLines)
            canvas.save(); canvas.translate(MARGIN, y); l.draw(canvas); canvas.restore()
            y += l.height
        }

        private fun footer() {
            val s = res.getString(R.string.wish_sheet_footer, number)
            canvas.drawText(TextUtils.ellipsize(s, tinyPaint, CONTENT_W, TextUtils.TruncateAt.END).toString(), MARGIN, PAGE_H - 22f, tinyPaint)
        }

        fun finish() { footer(); doc.finishPage(page) }
    }

    private companion object {
        const val ASSET = "file:///android_asset/"

        // A4 in PostScript points
        const val PAGE_W = 595
        const val PAGE_H = 842
        const val MARGIN = 36f
        const val BOTTOM = 48f
        const val CONTENT_W = PAGE_W - 2 * MARGIN
        const val GAP = 14f
        const val SMALL_GAP = 8f
        const val WISH_COLS = 3
        const val OWNED_COLS = 6
        const val WISH_IMG_H = 112f
        const val OWNED_IMG_H = 52f

        val INK = Color.rgb(0x1A, 0x1C, 0x20)
        val MUTED = Color.rgb(0x5A, 0x5F, 0x69)
        val ACCENT = Color.rgb(0x2B, 0x5C, 0x8F)

        fun paint(size: Float, color: Int, bold: Boolean = false) = TextPaint(Paint.ANTI_ALIAS_FLAG).apply {
            textSize = size; this.color = color
            if (bold) typeface = Typeface.create(Typeface.DEFAULT, Typeface.BOLD)
        }

        val titlePaint = paint(22f, INK, bold = true)
        val headingPaint = paint(14f, INK, bold = true)
        val namePaint = paint(11.5f, INK, bold = true)
        val smallPaint = paint(9f, MUTED)
        val pricePaint = paint(9.5f, ACCENT, bold = true)
        val tinyPaint = paint(7.5f, MUTED)
        val framePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = Color.rgb(0xD0, 0xD4, 0xDC); style = Paint.Style.STROKE; strokeWidth = 0.8f }
        val rulePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = Color.rgb(0xD0, 0xD4, 0xDC); strokeWidth = 1f }
        val imagePaint = Paint(Paint.ANTI_ALIAS_FLAG or Paint.FILTER_BITMAP_FLAG)
    }
}
