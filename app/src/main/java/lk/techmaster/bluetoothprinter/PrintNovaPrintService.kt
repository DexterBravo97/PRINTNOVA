
package lk.techmaster.bluetoothprinter

import android.printservice.PrintJob
import android.printservice.PrintService
import android.printservice.PrinterDiscoverySession
import android.util.Log
import java.io.File
import java.io.FileOutputStream

class PrintNovaPrintService : PrintService() {

    companion object {
        private const val TAG = "PrintNovaService"
    }

    override fun onCreatePrinterDiscoverySession():
        PrinterDiscoverySession {
        return PrintNovaDiscoverySession()
    }

    override fun onPrintJobQueued(printJob: PrintJob) {
        try {
            // Mark the incoming job as started.
            printJob.start()

            val document = printJob.document
            val source = document.data

            val outputFile = File(
                cacheDir,
                "printnova_${System.currentTimeMillis()}.pdf"
            )

            FileOutputStream(outputFile).use { output ->
                android.os.ParcelFileDescriptor
                    .AutoCloseInputStream(source)
                    .use { input ->
                        input.copyTo(output)
                    }
            }

            Log.i(TAG, "PDF received: ${outputFile.absolutePath}")

            // PDF is received successfully.
            // Bluetooth ESC/POS transmission must be connected here.
            printJob.fail(
                "PDF received, but no Bluetooth printer transmission is configured."
            )

        } catch (e: Exception) {
            Log.e(TAG, "Print job failed", e)

            try {
                printJob.fail(
                    e.message ?: "PrintNova could not process this document."
                )
            } catch (ignored: Exception) {
                Log.e(TAG, "Could not update print job", ignored)
            }
        }
    }

    override fun onRequestCancelPrintJob(printJob: PrintJob) {
        try {
            printJob.cancel()
        } catch (e: Exception) {
            Log.e(TAG, "Cancel failed", e)
        }
    }

    override fun onConnected() {
        super.onConnected()
        Log.i(TAG, "PrintNova service connected")
    }

    override fun onDisconnected() {
        super.onDisconnected()
        Log.i(TAG, "PrintNova service disconnected")
    }

    private inner class PrintNovaDiscoverySession :
        PrinterDiscoverySession() {

        override fun onStartPrinterDiscovery(
            priorityList: MutableList<android.print.PrinterId>
        ) {
            Log.i(TAG, "Printer discovery requested")
        }

        override fun onStopPrinterDiscovery() {
            Log.i(TAG, "Printer discovery stopped")
        }

        override fun onValidatePrinters(
            printerIds: MutableList<android.print.PrinterId>
        ) {
            Log.i(TAG, "Printer validation requested")
        }

        override fun onStartPrinterStateTracking(
            printerId: android.print.PrinterId
        ) {
            Log.i(TAG, "Tracking printer: $printerId")
        }

        override fun onStopPrinterStateTracking(
            printerId: android.print.PrinterId
        ) {
            Log.i(TAG, "Stopped tracking printer: $printerId")
        }

        override fun onDestroy() {
            Log.i(TAG, "Discovery session destroyed")
        }
    }
}
