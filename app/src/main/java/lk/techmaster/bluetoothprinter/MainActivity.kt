package lk.techmaster.bluetoothprinter

import android.Manifest
import android.annotation.SuppressLint
import android.app.Activity
import android.app.AlertDialog
import android.bluetooth.BluetoothAdapter
import android.bluetooth.BluetoothDevice
import android.bluetooth.BluetoothSocket
import android.content.Intent
import android.content.pm.PackageManager
import android.graphics.Bitmap
import android.graphics.Color
import android.graphics.Typeface
import android.graphics.drawable.GradientDrawable
import android.graphics.pdf.PdfRenderer
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.os.ParcelFileDescriptor
import android.view.Gravity
import android.view.ViewGroup
import android.view.View
import android.webkit.JavascriptInterface
import android.webkit.WebChromeClient
import android.webkit.WebView
import android.webkit.WebViewClient
import android.widget.*
import java.io.ByteArrayOutputStream
import java.io.InputStream
import java.util.UUID
import kotlin.concurrent.thread
import kotlin.math.roundToInt

class MainActivity : Activity() {
    private lateinit var webView: WebView
    private lateinit var statusText: TextView
    private lateinit var printerText: TextView
    private var selectedPaperDots: Int = 576
    private var selectedPrinterProfile: String = "Generic ESC/POS"
    private var bluetoothSocket: BluetoothSocket? = null
    private var connectedDeviceName: String? = null
    private val sppUuid: UUID = UUID.fromString("00001101-0000-1000-8000-00805F9B34FB")
    private val prefs by lazy { getSharedPreferences("printer_settings", MODE_PRIVATE) }

    companion object {
        private const val REQUEST_BLUETOOTH = 1001
    }

    @SuppressLint("SetJavaScriptEnabled")
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        selectedPaperDots = prefs.getInt("paper_dots", 576)
        buildScreen()
        requestBluetoothPermissionIfNeeded()

        webView.settings.javaScriptEnabled = true
        webView.settings.domStorageEnabled = true
        webView.settings.allowFileAccess = false
        webView.settings.allowContentAccess = true
        webView.webChromeClient = WebChromeClient()
        webView.webViewClient = object : WebViewClient() {
            override fun shouldOverrideUrlLoading(view: WebView?, url: String?): Boolean {
                if (url == null) return false
                return !url.startsWith("https://techmastermobile.ai.studio") &&
                       !url.startsWith("about:")
            }
        }
        webView.addJavascriptInterface(PosPrinterBridge(), "TechMasterPrinter")
        webView.loadUrl("https://techmastermobile.ai.studio/")

        handleIncomingIntent(intent)
        restorePrinterLabel()
    }

    private fun buildScreen() {
        val navy = Color.rgb(12, 22, 43)
        val blue = Color.rgb(35, 103, 232)
        val ink = Color.rgb(26, 37, 56)
        val muted = Color.rgb(105, 119, 140)
        val page = Color.rgb(245, 247, 251)

        fun rounded(color: Int, radius: Float = 20f, stroke: Int? = null): GradientDrawable =
            GradientDrawable().apply {
                setColor(color)
                cornerRadius = radius
                if (stroke != null) setStroke(1, stroke)
            }

        fun label(text: String, size: Float, color: Int, bold: Boolean = false): TextView =
            TextView(this).apply {
                this.text = text
                textSize = size
                setTextColor(color)
                if (bold) setTypeface(typeface, Typeface.BOLD)
            }

        fun actionButton(text: String, background: Int, foreground: Int, onClick: () -> Unit): Button =
            Button(this).apply {
                this.text = text
                textSize = 12f
                isAllCaps = false
                setTextColor(foreground)
                this.background = rounded(background, 15f)
                setPadding(12, 8, 12, 8)
                setOnClickListener { onClick() }
                minHeight = dp(48)
                stateListAnimator = null
            }

        val outer = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setBackgroundColor(page)
        }

        val top = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(20), dp(20), dp(20), dp(18))
            background = GradientDrawable(
                GradientDrawable.Orientation.TL_BR,
                intArrayOf(Color.rgb(11, 25, 52), Color.rgb(24, 67, 135), Color.rgb(35, 103, 232))
            ).apply { cornerRadii = floatArrayOf(0f,0f,0f,0f,24f,24f,24f,24f) }
        }

        val brandRow = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
        }
        val appMark = TextView(this).apply {
            text = "T"
            textSize = 25f
            gravity = Gravity.CENTER
            setTextColor(Color.WHITE)
            setTypeface(typeface, Typeface.BOLD)
            background = rounded(Color.rgb(255,255,255), 16f)
            setTextColor(navy)
            layoutParams = LinearLayout.LayoutParams(dp(48), dp(48))
        }
        val brandText = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL; setPadding(dp(12), 0, 0, 0) }
        brandText.addView(label("PRINTNOVA", 19f, Color.WHITE, true))
        brandText.addView(label("Bluetooth • ESC/POS • Android Print Service", 11f, Color.rgb(218,230,250)))
        brandRow.addView(appMark)
        brandRow.addView(brandText)
        top.addView(brandRow)

        statusText = label("●  Ready to connect your printer", 12f, Color.rgb(222,235,255))
        statusText.setPadding(0, dp(18), 0, 0)
        top.addView(statusText)
        outer.addView(top)

        val scroll = ScrollView(this).apply { isFillViewport = false }
        val content = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(16), dp(16), dp(16), dp(22))
        }

        val connectionCard = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(16), dp(16), dp(16), dp(16))
            background = rounded(Color.WHITE, 20f, Color.rgb(229,234,242))
        }
        connectionCard.addView(label("PRINTER CONNECTION", 11f, muted, true))
        printerText = label("No printer connected", 16f, ink, true)
        printerText.setPadding(0, dp(8), 0, dp(4))
        connectionCard.addView(printerText)
        connectionCard.addView(label("Pair your ESC/POS printer in Android Bluetooth settings first.", 12f, muted))
        val connectionActions = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            setPadding(0, dp(12), 0, 0)
        }
        connectionActions.addView(actionButton("Connect printer", blue, Color.WHITE) { showPairedPrinters() },
            LinearLayout.LayoutParams(0, dp(48), 1f).apply { marginEnd = dp(6) })
        connectionActions.addView(actionButton("Test print", Color.rgb(232,240,255), blue) { printTestReceipt() },
            LinearLayout.LayoutParams(0, dp(48), 1f).apply { marginStart = dp(6) })
        connectionCard.addView(connectionActions)
        content.addView(connectionCard, marginBottom(14))

        val settingsCard = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(16), dp(16), dp(16), dp(16))
            background = rounded(Color.WHITE, 20f, Color.rgb(229,234,242))
        }
        settingsCard.addView(label("PRINT PREFERENCES", 11f, muted, true))
        settingsCard.addView(label("Printer model / command profile", 13f, ink, true).apply {
            setPadding(0, dp(12), 0, dp(5))
        })
        val models = listOf(
            "Generic ESC/POS", "Xprinter", "HOIN", "Rongta", "GOOJPRT",
            "Zjiang", "MTP", "Epson TM", "Bixolon", "SNBC", "Custom / Unknown"
        )
        val modelSpinner = Spinner(this)
        modelSpinner.adapter = ArrayAdapter(this, android.R.layout.simple_spinner_dropdown_item, models)
        selectedPrinterProfile = prefs.getString("printer_profile", "Generic ESC/POS") ?: "Generic ESC/POS"
        modelSpinner.setSelection(models.indexOf(selectedPrinterProfile).coerceAtLeast(0))
        modelSpinner.onItemSelectedListener = object : android.widget.AdapterView.OnItemSelectedListener {
            override fun onItemSelected(parent: android.widget.AdapterView<*>?, view: View?, position: Int, id: Long) {
                selectedPrinterProfile = models[position]
                prefs.edit().putString("printer_profile", selectedPrinterProfile).apply()
            }
            override fun onNothingSelected(parent: android.widget.AdapterView<*>?) {}
        }
        settingsCard.addView(modelSpinner)

        settingsCard.addView(label("Paper width", 13f, ink, true).apply {
            setPadding(0, dp(12), 0, dp(5))
        })
        val paperOptions = listOf(
            "80 mm thermal roll", "58 mm thermal roll",
            "A4 document (scaled to thermal)", "A5 document (scaled to thermal)",
            "US Letter (scaled to thermal)", "US Legal (scaled to thermal)",
            "4 x 6 inch (scaled to thermal)"
        )
        val paperSpinner = Spinner(this)
        paperSpinner.adapter = ArrayAdapter(this, android.R.layout.simple_spinner_dropdown_item, paperOptions)
        val savedPaper = prefs.getString("paper_profile", "80 mm thermal roll")
        paperSpinner.setSelection(paperOptions.indexOf(savedPaper).coerceAtLeast(0))
        paperSpinner.onItemSelectedListener = object : android.widget.AdapterView.OnItemSelectedListener {
            override fun onItemSelected(parent: android.widget.AdapterView<*>?, view: View?, position: Int, id: Long) {
                // Current raster engine supports standard 58mm and 80mm dot widths.
                selectedPaperDots = if (position == 1) 384 else 576
                prefs.edit()
                    .putString("paper_profile", paperOptions[position])
                    .putInt("paper_dots", selectedPaperDots)
                    .apply()
            }
            override fun onNothingSelected(parent: android.widget.AdapterView<*>?) {}
        }
        settingsCard.addView(paperSpinner)
        settingsCard.addView(label(
            "Model profiles are compatibility presets. Actual features depend on your printer firmware.",
            11f, muted
        ).apply { setPadding(0, dp(8), 0, 0) })
        content.addView(settingsCard, marginBottom(14))

        val serviceCard = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(16), dp(16), dp(16), dp(16))
            background = rounded(Color.WHITE, 20f, Color.rgb(229,234,242))
        }
        serviceCard.addView(label("ANDROID PRINT SERVICE", 11f, muted, true))
        serviceCard.addView(label("Print from any supported Android app", 16f, ink, true).apply {
            setPadding(0, dp(7), 0, dp(4))
        })
        serviceCard.addView(label(
            "Enable PrintNova in Android Print settings. Then open a PDF, document or image and choose Print.",
            12f, muted
        ))
        serviceCard.addView(actionButton("Open print service settings", navy, Color.WHITE) {
            try {
                startActivity(Intent(android.provider.Settings.ACTION_PRINT_SETTINGS))
            } catch (_: Exception) {
                toast("Open Android Settings > Printing")
            }
        }.apply { setPadding(dp(10), 0, dp(10), 0) },
            LinearLayout.LayoutParams(-1, dp(48)).apply { topMargin = dp(12) })
        content.addView(serviceCard, marginBottom(14))

        val webCard = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(16), dp(14), dp(16), dp(14))
            background = rounded(Color.WHITE, 20f, Color.rgb(229,234,242))
        }
        webCard.addView(label("POS SYSTEM", 11f, muted, true))
        webCard.addView(label("Your POS is ready", 15f, ink, true).apply {
            setPadding(0, dp(5), 0, 0)
        })
        webCard.addView(label(
            "Connect a printer above, then use your POS receipt print button.",
            12f, muted
        ).apply { setPadding(0, 0, 0, dp(10)) })

        // Create and attach the WebView before onCreate configures or loads it.
        // Previously webView was declared lateinit but never instantiated,
        // causing the app to crash immediately on launch.
        webView = WebView(this).apply {
            layoutParams = LinearLayout.LayoutParams(-1, dp(520))
            setBackgroundColor(Color.WHITE)
        }
        webCard.addView(webView)
        content.addView(webCard)

        val footer = label(
            "Developed by Sheheran Nazar\nSri Lankan Android Developer",
            11f, muted
        ).apply {
            gravity = Gravity.CENTER
            setPadding(dp(8), dp(20), dp(8), dp(8))
        }
        content.addView(footer)

        scroll.addView(content)
        outer.addView(scroll, LinearLayout.LayoutParams(-1, 0, 1f))
        setContentView(outer)
    }

    private fun dp(value: Int): Int = (value * resources.displayMetrics.density).toInt()

    private fun marginBottom(value: Int): LinearLayout.LayoutParams =
        LinearLayout.LayoutParams(-1, -2).apply { bottomMargin = dp(value) }

    private fun requestBluetoothPermissionIfNeeded() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S &&
            checkSelfPermission(Manifest.permission.BLUETOOTH_CONNECT) != PackageManager.PERMISSION_GRANTED) {
            requestPermissions(arrayOf(Manifest.permission.BLUETOOTH_CONNECT), REQUEST_BLUETOOTH)
        }
    }

    @SuppressLint("MissingPermission")
    private fun showPairedPrinters() {
        if (Build.VERSION.SDK_INT >= 31 &&
            checkSelfPermission(Manifest.permission.BLUETOOTH_CONNECT) != PackageManager.PERMISSION_GRANTED) {
            requestBluetoothPermissionIfNeeded()
            return
        }
        val adapter = BluetoothAdapter.getDefaultAdapter()
        if (adapter == null) {
            toast("This device does not support Bluetooth")
            return
        }
        if (!adapter.isEnabled) {
            startActivity(Intent(BluetoothAdapter.ACTION_REQUEST_ENABLE))
            return
        }
        val devices = adapter.bondedDevices?.toList().orEmpty()
        if (devices.isEmpty()) {
            toast("Pair the printer in Android Bluetooth Settings first")
            startActivity(Intent(android.provider.Settings.ACTION_BLUETOOTH_SETTINGS))
            return
        }
        val labels = devices.map { "${it.name ?: "Unknown printer"}  •  ${it.address}" }
        AlertDialog.Builder(this)
            .setTitle("Select paired printer")
            .setItems(labels.toTypedArray()) { _: android.content.DialogInterface, which: Int -> connectToPrinter(devices[which]) }
            .setNegativeButton("Cancel", null)
            .show()
    }

    @SuppressLint("MissingPermission")
    private fun connectToPrinter(device: BluetoothDevice) {
        status("Connecting to ${device.name ?: "printer"}…")
        thread {
            try {
                bluetoothSocket?.close()
                val socket = device.createRfcommSocketToServiceRecord(sppUuid)
                socket.connect()
                bluetoothSocket = socket
                connectedDeviceName = device.name ?: device.address
                prefs.edit().putString("printer_address", device.address).apply()
                runOnUiThread {
                    printerText.text = "Connected: $connectedDeviceName"
                    status("Printer connected")
                    toast("Printer connected")
                }
            } catch (e: Exception) {
                runOnUiThread {
                    status("Connection failed: ${e.message ?: "Check printer"}")
                    toast("Could not connect. Check printer is paired and powered on.")
                }
            }
        }
    }

    private fun restorePrinterLabel() {
        val address = prefs.getString("printer_address", null)
        if (address != null) printerText.text = "Saved: $address"
    }

    private inner class PosPrinterBridge {
        @JavascriptInterface
        fun isPrinterConnected(): Boolean = bluetoothSocket?.isConnected == true

        @JavascriptInterface
        fun printReceiptText(receiptText: String) {
            if (receiptText.isBlank()) {
                runOnUiThread { status("Receipt is empty") }
                return
            }
            thread {
                try {
                    if (bluetoothSocket?.isConnected != true) {
                        runOnUiThread { status("Connect your Bluetooth printer first") }
                        return@thread
                    }
                    val output = bluetoothSocket?.outputStream
                        ?: throw IllegalStateException("Printer is disconnected")
                    output.write(byteArrayOf(0x1B, 0x40))
                    output.write(receiptText.toByteArray(Charsets.UTF_8))
                    output.write(byteArrayOf(0x0A, 0x0A, 0x0A))
                    output.flush()
                    runOnUiThread { status("Receipt sent to printer") }
                } catch (e: Exception) {
                    runOnUiThread { status("Text print failed: ${e.message}") }
                }
            }
        }

        @JavascriptInterface
        fun printPdfBase64(base64Pdf: String) {
            try {
                val clean = base64Pdf.substringAfter("base64,", base64Pdf)
                val bytes = android.util.Base64.decode(clean, android.util.Base64.DEFAULT)
                runOnUiThread { status("Preparing receipt…") }
                thread { printPdfBytes(bytes) }
            } catch (e: Exception) {
                runOnUiThread { status("Could not read PDF: ${e.message}") }
            }
        }

        @JavascriptInterface
        fun showMessage(message: String) {
            runOnUiThread { status(message.take(120)) }
        }
    }

    private fun handleIncomingIntent(intent: Intent?) {
        if (intent == null) return
        val uri: Uri? = when (intent.action) {
            Intent.ACTION_VIEW -> intent.data
            Intent.ACTION_SEND -> {
                @Suppress("DEPRECATION")
                if (Build.VERSION.SDK_INT >= 33) intent.getParcelableExtra(Intent.EXTRA_STREAM, Uri::class.java)
                else intent.getParcelableExtra(Intent.EXTRA_STREAM)
            }
            else -> null
        }
        if (uri != null && (intent.type == "application/pdf" || uri.toString().endsWith(".pdf", true))) {
            status("PDF received • printing…")
            thread {
                try {
                    contentResolver.openInputStream(uri)?.use { printPdfStream(it) }
                        ?: throw IllegalStateException("Cannot open shared PDF")
                } catch (e: Exception) {
                    runOnUiThread { status("PDF print failed: ${e.message}") }
                }
            }
        }
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
        handleIncomingIntent(intent)
    }

    private fun printPdfStream(input: InputStream) = printPdfBytes(input.readBytes())

    private fun printPdfBytes(bytes: ByteArray) {
        if (bluetoothSocket?.isConnected != true) {
            runOnUiThread {
                status("Connect your Bluetooth printer first")
                toast("Connect printer before printing")
            }
            return
        }
        var descriptor: ParcelFileDescriptor? = null
        try {
            val temp = java.io.File(cacheDir, "receipt-${System.currentTimeMillis()}.pdf")
            temp.writeBytes(bytes)
            descriptor = ParcelFileDescriptor.open(temp, ParcelFileDescriptor.MODE_READ_ONLY)
            val renderer = PdfRenderer(descriptor)
            for (pageIndex in 0 until renderer.pageCount) {
                renderer.openPage(pageIndex).use { page ->
                    val width = selectedPaperDots
                    val height = (page.height.toFloat() * width / page.width).roundToInt().coerceAtLeast(1)
                    val bitmap = Bitmap.createBitmap(width, height, Bitmap.Config.ARGB_8888)
                    bitmap.eraseColor(Color.WHITE)
                    page.render(bitmap, null, null, PdfRenderer.Page.RENDER_MODE_FOR_PRINT)
                    sendBitmap(bitmap)
                    bitmap.recycle()
                }
            }
            renderer.close()
            sendBytes(byteArrayOf(0x1B, 0x64, 0x04)) // Feed 4 lines
            sendBytes(byteArrayOf(0x1D, 0x56, 0x00)) // Full cut (if supported)
            runOnUiThread { status("Receipt sent to $connectedDeviceName") }
        } catch (e: Exception) {
            runOnUiThread { status("Print error: ${e.message}") }
        } finally {
            try { descriptor?.close() } catch (_: Exception) {}
        }
    }

    private fun sendBitmap(bitmap: Bitmap) {
        val widthBytes = (bitmap.width + 7) / 8
        val height = bitmap.height
        val out = ByteArrayOutputStream()
        // GS v 0: raster bit image, normal size
        out.write(byteArrayOf(
            0x1D, 0x76, 0x30, 0x00,
            (widthBytes and 0xFF).toByte(), ((widthBytes shr 8) and 0xFF).toByte(),
            (height and 0xFF).toByte(), ((height shr 8) and 0xFF).toByte()
        ))
        for (y in 0 until height) {
            for (xb in 0 until widthBytes) {
                var value = 0
                for (bit in 0..7) {
                    val x = xb * 8 + bit
                    if (x < bitmap.width) {
                        val pixel = bitmap.getPixel(x, y)
                        val luminance = (Color.red(pixel) * 299 + Color.green(pixel) * 587 + Color.blue(pixel) * 114) / 1000
                        if (luminance < 180) value = value or (1 shl (7 - bit))
                    }
                }
                out.write(value)
            }
        }
        sendBytes(out.toByteArray())
    }

    @Synchronized
    private fun sendBytes(data: ByteArray) {
        val output = bluetoothSocket?.outputStream ?: throw IllegalStateException("Printer is disconnected")
        output.write(data)
        output.flush()
    }

    private fun printTestReceipt() {
        if (bluetoothSocket?.isConnected != true) {
            toast("Connect a printer first")
            return
        }
        thread {
            try {
                val text = """
                    PRINTNOVA
                    BLUETOOTH TEST PRINT
                    --------------------------------
                    80mm ESC/POS PRINTER
                    Connection: SUCCESS
                    --------------------------------
                    Thank you!


                """.trimIndent()
                val bytes = byteArrayOf(0x1B, 0x40) + text.toByteArray(Charsets.UTF_8) +
                        byteArrayOf(0x1D, 0x56, 0x00)
                sendBytes(bytes)
                runOnUiThread { status("Test receipt printed") }
            } catch (e: Exception) {
                runOnUiThread { status("Test print failed: ${e.message}") }
            }
        }
    }

    private fun status(message: String) {
        runOnUiThread { statusText.text = message }
    }

    private fun toast(message: String) {
        Toast.makeText(this, message, Toast.LENGTH_LONG).show()
    }

    override fun onDestroy() {
        try { bluetoothSocket?.close() } catch (_: Exception) {}
        super.onDestroy()
    }
}
