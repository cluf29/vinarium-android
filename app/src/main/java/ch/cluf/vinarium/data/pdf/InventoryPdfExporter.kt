package ch.cluf.vinarium.data.pdf

import android.content.Context
import android.content.Intent
import androidx.core.content.FileProvider
import ch.cluf.vinarium.R
import ch.cluf.vinarium.core.InventoryReport
import ch.cluf.vinarium.settings.AppLocale
import java.io.File
import java.io.IOException
import java.util.Locale

/**
 * Writes the cellar inventory PDF to the app cache and builds a FileProvider
 * share intent (no storage permission, no network). Blocking calls must run
 * off the main thread.
 */
class InventoryPdfExporter(context: Context) {
    private val appContext = context.applicationContext

    private fun localizedContext(): Context = AppLocale.localizedContext(appContext)

    fun labels(): InventoryPdfLabels {
        val ctx = localizedContext()
        return InventoryPdfLabels(
            documentTitle = ctx.getString(R.string.pdf_title),
            bottles = ctx.getString(R.string.pdf_kpi_bottles),
            wines = ctx.getString(R.string.pdf_kpi_wines),
            producers = ctx.getString(R.string.pdf_kpi_producers),
            knownValue = ctx.getString(R.string.pdf_kpi_known_value),
            colVintage = ctx.getString(R.string.pdf_col_vintage),
            colFormat = ctx.getString(R.string.pdf_col_format),
            colQty = ctx.getString(R.string.pdf_col_qty),
            colValue = ctx.getString(R.string.pdf_col_value),
            total = ctx.getString(R.string.pdf_total),
            valueNote = ctx.getString(R.string.pdf_value_note),
            pagePattern = ctx.getString(R.string.pdf_page_pattern),
            footerPattern = ctx.getString(R.string.pdf_footer_pattern),
            emptyTitle = ctx.getString(R.string.pdf_empty_title),
            emptyBody = ctx.getString(R.string.pdf_empty_body),
        )
    }

    /**
     * Renders [report] into `cacheDir/exports` and returns the PDF file.
     * Older exports are deleted first so the private cache stays bounded.
     */
    fun export(report: InventoryReport): File {
        val dir = File(appContext.cacheDir, EXPORT_DIR)
        if (!dir.exists() && !dir.mkdirs()) {
            throw IOException("Cannot create export directory: $dir")
        }
        dir.listFiles()?.forEach { file -> if (file.isFile) file.delete() }
        val file = File(dir, "vinarium-inventaire-${report.generatedOn}.pdf")
        val locales = localizedContext().resources.configuration.locales
        val locale = if (locales.isEmpty) Locale.getDefault() else locales[0]
        InventoryPdfRenderer.write(report, labels(), locale, file)
        return file
    }

    /** Chooser intent sharing [file] as `application/pdf` via the app FileProvider. */
    fun shareIntent(file: File): Intent {
        val uri = FileProvider.getUriForFile(appContext, "${appContext.packageName}.fileprovider", file)
        val ctx = localizedContext()
        val send = Intent(Intent.ACTION_SEND).apply {
            type = PDF_MIME
            putExtra(Intent.EXTRA_STREAM, uri)
            putExtra(Intent.EXTRA_SUBJECT, ctx.getString(R.string.pdf_share_subject))
            addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
        }
        return Intent.createChooser(send, ctx.getString(R.string.pdf_share_chooser))
    }

    companion object {
        const val EXPORT_DIR = "exports"
        private const val PDF_MIME = "application/pdf"
    }
}
