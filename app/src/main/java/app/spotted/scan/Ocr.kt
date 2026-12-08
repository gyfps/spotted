package app.spotted.scan

import android.content.Context
import android.graphics.Bitmap
import android.net.Uri
import app.spotted.core.OcrLine
import com.google.android.gms.tasks.Task
import com.google.mlkit.vision.barcode.BarcodeScannerOptions
import com.google.mlkit.vision.barcode.BarcodeScanning
import com.google.mlkit.vision.barcode.common.Barcode
import com.google.mlkit.vision.common.InputImage
import com.google.mlkit.vision.text.Text
import com.google.mlkit.vision.text.TextRecognition
import com.google.mlkit.vision.text.latin.TextRecognizerOptions
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlin.coroutines.resume
import kotlin.coroutines.resumeWithException

suspend fun <T> Task<T>.await(): T = suspendCancellableCoroutine { cont ->
    addOnSuccessListener { cont.resume(it) }
    addOnFailureListener { cont.resumeWithException(it) }
    addOnCanceledListener { cont.cancel() }
}

/** On-device text and barcode reading (ML Kit, bundled model: works offline, nothing leaves the phone). */
object Ocr {
    private val text by lazy { TextRecognition.getClient(TextRecognizerOptions.DEFAULT_OPTIONS) }
    private val barcodes by lazy {
        BarcodeScanning.getClient(
            BarcodeScannerOptions.Builder()
                .setBarcodeFormats(Barcode.FORMAT_EAN_13, Barcode.FORMAT_EAN_8, Barcode.FORMAT_UPC_A, Barcode.FORMAT_UPC_E)
                .build()
        )
    }

    fun image(context: Context, uri: Uri): InputImage = InputImage.fromFilePath(context, uri)
    fun image(bitmap: Bitmap, rotation: Int = 0): InputImage = InputImage.fromBitmap(bitmap, rotation)

    suspend fun read(image: InputImage): Text = text.process(image).await()

    fun lines(t: Text): List<OcrLine> = t.textBlocks.flatMap { b ->
        b.lines.mapNotNull { l -> l.boundingBox?.let { OcrLine(l.text, it.left, it.top, it.right, it.bottom, l.angle) } }
    }

    suspend fun barcode(image: InputImage): String? =
        barcodes.process(image).await().firstNotNullOfOrNull { it.rawValue?.takeIf { v -> v.all(Char::isDigit) } }
}
