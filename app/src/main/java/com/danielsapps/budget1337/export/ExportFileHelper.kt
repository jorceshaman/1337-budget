package com.danielsapps.budget1337.export

import android.content.Context
import android.content.Intent
import android.net.Uri
import androidx.core.content.FileProvider
import com.danielsapps.budget1337.R
import java.io.File

object ExportFileHelper {

    const val MIME_XLSX = "application/vnd.openxmlformats-officedocument.spreadsheetml.sheet"
    const val MIME_CSV = "text/csv"
    const val MIME_PDF = "application/pdf"
    const val MIME_BAK = "application/octet-stream"
    private const val GOOGLE_SHEETS_PACKAGE = "com.google.android.apps.docs.editors.sheets"
    private const val TEMP_FILE_MAX_AGE_MS = 24L * 60L * 60L * 1000L

    fun writeTempExportFile(context: Context, fileName: String, bytes: ByteArray): Uri {
        val dir = File(context.cacheDir, "exports").apply { mkdirs() }
        val cutoff = System.currentTimeMillis() - TEMP_FILE_MAX_AGE_MS
        dir.listFiles()?.forEach { existing ->
            if (existing.isFile && existing.lastModified() < cutoff) {
                existing.delete()
            }
        }
        val file = File(dir, fileName)
        file.writeBytes(bytes)
        return FileProvider.getUriForFile(
            context,
            "${context.packageName}.fileprovider",
            file
        )
    }

    fun openInGoogleSheetsOrShare(context: Context, uri: Uri, mimeType: String) {
        val sheetsIntent = Intent(Intent.ACTION_VIEW).apply {
            setDataAndType(uri, mimeType)
            setPackage(GOOGLE_SHEETS_PACKAGE)
            addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
        }
        if (sheetsIntent.resolveActivity(context.packageManager) != null) {
            context.startActivity(sheetsIntent)
            return
        }
        shareFile(context, uri, mimeType, context.getString(R.string.chooser_open_share_sheets))
    }

    fun openOrSharePdf(context: Context, uri: Uri) {
        val viewIntent = Intent(Intent.ACTION_VIEW).apply {
            setDataAndType(uri, MIME_PDF)
            addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
        }
        val chooser = Intent.createChooser(viewIntent, context.getString(R.string.chooser_open_pdf))
        if (viewIntent.resolveActivity(context.packageManager) != null) {
            context.startActivity(chooser)
        } else {
            shareFile(context, uri, MIME_PDF, context.getString(R.string.chooser_share_pdf))
        }
    }

    fun shareFile(context: Context, uri: Uri, mimeType: String, chooserTitle: String) {
        val shareIntent = Intent(Intent.ACTION_SEND).apply {
            type = mimeType
            putExtra(Intent.EXTRA_STREAM, uri)
            addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
        }
        context.startActivity(Intent.createChooser(shareIntent, chooserTitle))
    }
}
