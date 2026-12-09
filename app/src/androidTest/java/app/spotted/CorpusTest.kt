package app.spotted

import android.net.Uri
import android.os.ParcelFileDescriptor
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import app.spotted.core.ReceiptParser
import app.spotted.scan.Ocr
import kotlinx.coroutines.runBlocking
import org.json.JSONArray
import org.json.JSONObject
import org.junit.Test
import org.junit.runner.RunWith
import java.io.File

/**
 * Runs the real on-device pipeline (ML Kit OCR, then ReceiptParser) over every picture in the app's
 * corpus folder and writes what it read and understood next to it. CI pushes photos of real receipts
 * there (scripts/corpus.py); the OCR output becomes replay fixtures for the JVM tests.
 */
@RunWith(AndroidJUnit4::class)
class CorpusTest {
    @Test fun readCorpus() = runBlocking {
        val ctx = InstrumentationRegistry.getInstrumentation().targetContext
        val app = ctx.applicationContext as SpottedApp
        val out = File(ctx.getExternalFilesDir(null), "corpus_out").apply { mkdirs() }
        // adb pushes the pictures to /data/local/tmp, which only the shell can read: copy them through it.
        val ui = InstrumentationRegistry.getInstrumentation().uiAutomation
        fun shell(cmd: String): ByteArray = ParcelFileDescriptor.AutoCloseInputStream(ui.executeShellCommand(cmd)).use { it.readBytes() }
        val names = String(shell("ls $SRC")).lines().map { it.trim() }
            .filter { it.substringAfterLast('.').lowercase() in setOf("jpg", "jpeg", "png") }.sorted()
        val files = names.map { n -> File(ctx.cacheDir, n).apply { writeBytes(shell("cat $SRC/$n")) } }
        for (f in files) {
            val text = Ocr.read(Ocr.image(ctx, Uri.fromFile(f)))
            val lines = Ocr.lines(text)
            val r = ReceiptParser(app.repo.catalog).parse(lines)
            val j = JSONObject()
                .put("file", f.name)
                .put("lines", JSONArray(lines.map {
                    JSONObject().put("text", it.text).put("left", it.left).put("top", it.top)
                        .put("right", it.right).put("bottom", it.bottom).put("angle", it.angle.toDouble())
                }))
                .put("merchant", r.merchant).put("total", r.total).put("currency", r.currency)
                .put("date", r.date?.toString()).put("unmatched", r.unmatched)
                .put("hits", JSONArray(r.hits.map { JSONObject().put("t", it.t).put("amount", it.amount).put("role", it.role).put("labels", JSONArray(it.labels)) }))
                .put("rows", JSONArray(r.rows.map { JSONObject().put("text", it.text).put("amount", it.amount).put("t", it.t).put("role", it.role) }))
            File(out, f.nameWithoutExtension + ".json").writeText(j.toString(1))
        }
        File(out, "done.txt").writeText("${files.size}\n")
    }

    private companion object { const val SRC = "/data/local/tmp/corpus" }
}
