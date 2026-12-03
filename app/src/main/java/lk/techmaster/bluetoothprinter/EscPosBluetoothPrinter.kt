package lk.techmaster.bluetoothprinter

import android.Manifest
import android.bluetooth.BluetoothAdapter
import android.bluetooth.BluetoothSocket
import android.content.Context
import android.content.pm.PackageManager
import android.graphics.Bitmap
import android.graphics.Color
import android.graphics.pdf.PdfRenderer
import android.os.Build
import android.os.ParcelFileDescriptor
import java.io.OutputStream
import java.util.UUID
import kotlin.math.roundToInt

/**
 * Bluetooth Classic SPP ESC/POS transport shared by the Android PrintService.
 * A fresh RFCOMM connection is opened for each system print job.
 */
object EscPosBluetoothPrinter {
    private val sppUuid: UUID =
        UUID.fromString("00001101-0000-1000-8000-00805F9B34FB")

    const val DOTS_58 = 384
    const val DOTS_80 = 576

    fun printPdf(
        context: Context,
        printerAddress: String,
        source: ParcelFileDescriptor,
        paperDots: Int
    ) {
        checkBluetoothPermission(context)
        val adapter = BluetoothAdapter.getDefaultAdapter()
            ?: throw IllegalStateException("Bluetooth is not available")
        if (!adapter.isEnabled) throw IllegalStateException("Turn on Bluetooth first")

        val device = adapter.getRemoteDevice(printerAddress)
        val socket = device.createRfcommSocketToServiceRecord(sppUuid)
        try {
            socket.connect()
            val output = socket.outputStream
            output.write(byteArrayOf(0x1B, 0x40)) // Initialize printer

            val duplicated = ParcelFileDescriptor.dup(source.fileDescriptor)
            try {
                PdfRenderer(duplicated).use { renderer ->
                    for (pageIndex in 0 until renderer.pageCount) {
                        renderer.openPage(pageIndex).use { page ->
                            val width = paperDots.coerceIn(DOTS_58, DOTS_80)
                            val height = (page.height.toFloat() * width / page.width)
                                .roundToInt().coerceAtLeast(1)
                            val bitmap = Bitmap.createBitmap(
                                width, height, Bitmap.Config.ARGB_8888
                            )
                            try {
                                bitmap.eraseColor(Color.WHITE)
                                page.render(
                                    bitmap, null, null,
                                    PdfRenderer.Page.RENDER_MODE_FOR_PRINT
                                )
                                val trimmed = trimBottomWhitespace(bitmap)
                                try {
                                    sendRasterInBands(output, trimmed)
                                } finally {
                                    if (trimmed !== bitmap) trimmed.recycle()
                                }
                            } finally {
                                bitmap.recycle()
                            }
                        }
                        output.write(byteArrayOf(0x1B, 0x64, 0x03)) // Feed
                        output.write(byteArrayOf(0x1D, 0x56, 0x00)) // Full cut if supported
                    }
                }
            } finally {
                duplicated.close()
            }
            output.flush()
        } finally {
            try { socket.close() } catch (_: Exception) {}
        }
    }

    fun printText(context: Context, printerAddress: String, text: String) {
        checkBluetoothPermission(context)
        val adapter = BluetoothAdapter.getDefaultAdapter()
            ?: throw IllegalStateException("Bluetooth is not available")
        if (!adapter.isEnabled) throw IllegalStateException("Turn on Bluetooth first")
        val socket = adapter.getRemoteDevice(printerAddress)
            .createRfcommSocketToServiceRecord(sppUuid)
        try {
            socket.connect()
            socket.outputStream.apply {
                write(byteArrayOf(0x1B, 0x40))
                write(text.toByteArray(Charsets.UTF_8))
                write(byteArrayOf(0x0A, 0x0A, 0x0A, 0x1D, 0x56, 0x00))
                flush()
            }
        } finally {
            try { socket.close() } catch (_: Exception) {}
        }
    }

    private fun checkBluetoothPermission(context: Context) {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S &&
            context.checkSelfPermission(Manifest.permission.BLUETOOTH_CONNECT) !=
            PackageManager.PERMISSION_GRANTED
        ) {
            throw SecurityException(
                "Bluetooth permission is not granted. Open PrintNovaer and allow Nearby devices."
            )
        }
    }

    private fun trimBottomWhitespace(source: Bitmap): Bitmap {
        val width = source.width
        val height = source.height
        val threshold = 246
        var lastInk = height - 1
        val scanStart = (height - 1).coerceAtLeast(0)
        val minY = 0
        loop@ for (y in scanStart downTo minY) {
            for (x in 0 until width step 3) {
                val c = source.getPixel(x, y)
                val lum = (Color.red(c) * 299 + Color.green(c) * 587 + Color.blue(c) * 114) / 1000
                if (lum < threshold) {
                    lastInk = y
                    break@loop
                }
            }
        }
        val cropHeight = (lastInk + 1).coerceAtLeast(1)
        if (cropHeight >= height) return source
        return Bitmap.createBitmap(source, 0, 0, width, cropHeight)
    }

    private fun sendRasterInBands(output: OutputStream, bitmap: Bitmap) {
        val widthBytes = (bitmap.width + 7) / 8
        val bandHeight = 256
        var top = 0
        while (top < bitmap.height) {
            val rows = minOf(bandHeight, bitmap.height - top)
            output.write(
                byteArrayOf(
                    0x1D, 0x76, 0x30, 0x00,
                    (widthBytes and 0xFF).toByte(),
                    ((widthBytes shr 8) and 0xFF).toByte(),
                    (rows and 0xFF).toByte(),
                    ((rows shr 8) and 0xFF).toByte()
                )
            )
            for (y in top until top + rows) {
                for (xb in 0 until widthBytes) {
                    var value = 0
                    for (bit in 0..7) {
                        val x = xb * 8 + bit
                        if (x < bitmap.width) {
                            val pixel = bitmap.getPixel(x, y)
                            val luminance =
                                (Color.red(pixel) * 299 +
                                 Color.green(pixel) * 587 +
                                 Color.blue(pixel) * 114) / 1000
                            if (luminance < 180) value = value or (1 shl (7 - bit))
                        }
                    }
                    output.write(value)
                }
            }
            top += rows
        }
    }
}
