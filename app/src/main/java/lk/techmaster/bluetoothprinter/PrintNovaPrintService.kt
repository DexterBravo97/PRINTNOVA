package lk.techmaster.bluetoothprinter

import android.annotation.SuppressLint
import android.bluetooth.BluetoothAdapter
import android.content.Context
import android.print.PrintAttributes
import android.print.PrintJob
import android.print.PrinterCapabilitiesInfo
import android.print.PrinterId
import android.print.PrinterInfo
import android.printservice.PrintService
import android.printservice.PrinterDiscoverySession
import android.os.Handler
import android.os.Looper
import android.os.ParcelFileDescriptor
import android.util.Log
import java.util.concurrent.Executors

/**
 * Android system Print Service. It exposes paired Bluetooth Classic printers
 * in Android's print dialog and converts incoming PDF print jobs to ESC/POS.
 */
class PrintNovaPrintService : PrintService() {
    private val executor = Executors.newSingleThreadExecutor()

    override fun onCreatePrinterDiscoverySession(): PrinterDiscoverySession {
        return PrintNovaDiscoverySession()
    }

    override fun onPrintJobQueued(printJob: PrintJob) {
        // PrintJob and PrintDocument APIs must be queried on the main thread.
        printJob.start()

        val info = printJob.info
        val printerId = info.printerId
        if (printerId == null) {
            printJob.fail("No printer was selected")
            return
        }

        val sourceDescriptor = try {
            printJob.document.data
        } catch (e: Exception) {
            Log.e(TAG, "Unable to access print document", e)
            printJob.fail("Unable to read the print document")
            return
        }

        if (sourceDescriptor == null) {
            printJob.fail("Print job did not contain a PDF document")
            return
        }

        val duplicatedDescriptor = try {
            ParcelFileDescriptor.dup(sourceDescriptor.fileDescriptor)
        } catch (e: Exception) {
            try { sourceDescriptor.close() } catch (_: Exception) {}
            Log.e(TAG, "Unable to duplicate print document descriptor", e)
            printJob.fail("Unable to open the print document")
            return
        }
        try { sourceDescriptor.close() } catch (_: Exception) {}

        val address = printerId.localId
        val mediaId = info.attributes.mediaSize?.id ?: MEDIA_80_ID
        val dots = if (mediaId == MEDIA_58_ID) {
            EscPosBluetoothPrinter.DOTS_58
        } else {
            EscPosBluetoothPrinter.DOTS_80
        }

        executor.execute {
            try {
                EscPosBluetoothPrinter.printPdf(
                    this,
                    address,
                    duplicatedDescriptor,
                    dots
                )
                mainHandler.post {
                    if (!printJob.isCancelled) {
                        printJob.complete()
                    }
                }
            } catch (e: Exception) {
                Log.e(TAG, "Print job failed", e)
                mainHandler.post {
                    if (!printJob.isCancelled) {
                        printJob.fail(e.message ?: "Bluetooth printing failed")
                    }
                }
            } finally {
                try { duplicatedDescriptor.close() } catch (_: Exception) {}
            }
        }
    }

    override fun onRequestCancelPrintJob(printJob: PrintJob) {
        try {
            printJob.cancel()
        } catch (e: Exception) {
            Log.w(TAG, "Unable to cancel print job", e)
        }
    }

    override fun onDestroy() {
        executor.shutdownNow()
        super.onDestroy()
    }

    private inner class PrintNovaDiscoverySession : PrinterDiscoverySession() {
        @SuppressLint("MissingPermission")
        override fun onStartPrinterDiscovery(priorityList: MutableList<PrinterId>) {
            discoverPairedPrinters()
        }

        @SuppressLint("MissingPermission")
        override fun onValidatePrinters(printerIds: MutableList<PrinterId>) {
            discoverPairedPrinters()
        }

        override fun onStopPrinterDiscovery() = Unit

        override fun onStartPrinterStateTracking(printerId: PrinterId) {
            discoverPairedPrinters()
        }

        override fun onStopPrinterStateTracking(printerId: PrinterId) = Unit

        override fun onDestroy() = Unit

        @SuppressLint("MissingPermission")
        private fun discoverPairedPrinters() {
            try {
                val adapter = BluetoothAdapter.getDefaultAdapter()
                if (adapter == null || !adapter.isEnabled) {
                    addPrinters(mutableListOf())
                    return
                }

                val devices = adapter.bondedDevices ?: emptySet()
                val printers = devices.map { device ->
                    val id = generatePrinterId(device.address)
                    val capabilities = PrinterCapabilitiesInfo.Builder(id)
                        .addMediaSize(MEDIA_80, true)
                        .addMediaSize(MEDIA_58, false)
                        .addMediaSize(MEDIA_A4, false)
                        .addMediaSize(MEDIA_A5, false)
                        .addMediaSize(MEDIA_LETTER, false)
                        .addMediaSize(MEDIA_LEGAL, false)
                        .addMediaSize(MEDIA_4X6, false)
                        .addResolution(
                            PrintAttributes.Resolution(
                                "TM_203_DPI", "203 dpi", 203, 203
                            ),
                            true
                        )
                        .setColorModes(
                            PrintAttributes.COLOR_MODE_MONOCHROME,
                            PrintAttributes.COLOR_MODE_MONOCHROME
                        )
                        .setMinMargins(PrintAttributes.Margins.NO_MARGINS)
                        .build()

                    PrinterInfo.Builder(
                        id,
                        "${device.name ?: "Bluetooth printer"} (PrintNova)",
                        PrinterInfo.STATUS_IDLE
                    )
                        .setDescription("Bluetooth ESC/POS • Select 58mm or 80mm paper")
                        .setCapabilities(capabilities)
                        .build()
                }
                addPrinters(printers.toMutableList())
            } catch (e: SecurityException) {
                Log.e(TAG, "Bluetooth permission missing for printer discovery", e)
                addPrinters(mutableListOf())
            } catch (e: Exception) {
                Log.e(TAG, "Printer discovery failed", e)
                addPrinters(mutableListOf())
            }
        }
    }

    private val mainHandler = Handler(Looper.getMainLooper())

    companion object {
        private const val TAG = "PrintNovaPrintService"
        private const val MEDIA_58_ID = "TM_58_ROLL"
        private const val MEDIA_80_ID = "TM_80_ROLL"

        // Android MediaSize dimensions are in mils (1/1000 inch).
        // Document sizes are page-layout choices; output is still rasterized
        // to the selected thermal printer's 58mm/80mm print width.
        private val MEDIA_58 = PrintAttributes.MediaSize(
            MEDIA_58_ID, "58 mm Thermal Roll", 2283, 11811
        )
        private val MEDIA_80 = PrintAttributes.MediaSize(
            MEDIA_80_ID, "80 mm Thermal Roll", 3150, 11811
        )
        private val MEDIA_A4 = PrintAttributes.MediaSize(
            "ISO_A4", "A4 (scaled to thermal roll)", 8270, 11690
        )
        private val MEDIA_A5 = PrintAttributes.MediaSize(
            "ISO_A5", "A5 (scaled to thermal roll)", 5830, 8270
        )
        private val MEDIA_LETTER = PrintAttributes.MediaSize(
            "NA_LETTER", "US Letter (scaled to thermal roll)", 8500, 11000
        )
        private val MEDIA_LEGAL = PrintAttributes.MediaSize(
            "NA_LEGAL", "US Legal (scaled to thermal roll)", 8500, 14000
        )
        private val MEDIA_4X6 = PrintAttributes.MediaSize(
            "PHOTO_4X6", "4 x 6 inch (scaled to thermal roll)", 4000, 6000
        )
    }
}
