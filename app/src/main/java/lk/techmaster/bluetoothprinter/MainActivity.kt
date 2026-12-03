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
import android.view.View
import android.view.ViewGroup
import android.widget.*
import java.io.ByteArrayOutputStream
import java.io.InputStream
import java.util.UUID
import kotlin.concurrent.thread
import kotlin.math.roundToInt

class MainActivity : Activity() {
    private lateinit var statusText: TextView
    private lateinit var printerText: TextView
    private lateinit var connectionIndicator: View
    private var selectedPaperDots: Int = 576
    private var selectedPrinterProfile: String = "Generic ESC/POS"
    private var bluetoothSocket: BluetoothSocket? = null
    private var connectedDeviceName: String? = null
    private val sppUuid: UUID = UUID.fromString("00001101-0000-1000-8000-00805F9B34FB")
    private val prefs by lazy { getSharedPreferences("printer_settings", MODE_PRIVATE) }

    companion object {
        private const val REQUEST_BLUETOOTH = 1001
        private const val REQUEST_PDF = 1002
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        selectedPaperDots = prefs.getInt("paper_dots", 576)
        buildScreen()
        requestBluetoothPermissionIfNeeded()
        handleIncomingIntent(intent)
        restorePrinterLabel()
    }

    private fun dp(value: Int): Int = (value * resources.displayMetrics.density).toInt()

    private fun systemBarHeight(resourceName: String): Int {
        val resourceId = resources.getIdentifier(resourceName, "dimen", "android")
        return if (resourceId > 0) resources.getDimensionPixelSize(resourceId) else 0
    }

    private fun rounded(color: Int, radius: Float = 18f, stroke: Int? = null): GradientDrawable =
        GradientDrawable().apply {
            setColor(color)
            cornerRadius = dp(radius.toInt()).toFloat()
            if (stroke != null) setStroke(dp(1), stroke)
        }

    private fun text(value: String, size: Float, color: Int, bold: Boolean = false): TextView =
        TextView(this).apply {
            text = value
            textSize = size
            setTextColor(color)
            if (bold) setTypeface(typeface, Typeface.BOLD)
        }

    private fun button(title: String, icon: String, primary: Boolean = false, onClick: () -> Unit): LinearLayout {
        val blue = Color.rgb(48, 91, 220)
        val surface = if (primary) blue else Color.rgb(241, 244, 250)
        val foreground = if (primary) Color.WHITE else Color.rgb(38, 53, 78)
        return LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER
            background = rounded(surface, 14f)
            isClickable = true
            isFocusable = true
            setPadding(dp(12), 0, dp(12), 0)
            minimumHeight = dp(50)
            addView(text(icon, 18f, foreground, true).apply {
                gravity = Gravity.CENTER
                includeFontPadding = false
            }, LinearLayout.LayoutParams(dp(24), -1))
            addView(text(title, 13f, foreground, true).apply {
                gravity = Gravity.CENTER
                setPadding(dp(5), 0, 0, 0)
            })
            setOnClickListener { onClick() }
        }
    }

    private fun card(): LinearLayout = LinearLayout(this).apply {
        orientation = LinearLayout.VERTICAL
        setPadding(dp(18), dp(18), dp(18), dp(18))
        background = rounded(Color.WHITE, 20f, Color.rgb(232, 236, 244))
        elevation = dp(1).toFloat()
    }

    private fun addGap(parent: LinearLayout, height: Int) {
        parent.addView(View(this), LinearLayout.LayoutParams(1, dp(height)))
    }

    private fun buildScreen() {
        val page = Color.rgb(246, 248, 252)
        val ink = Color.rgb(27, 39, 61)
        val muted = Color.rgb(111, 123, 144)
        val blue = Color.rgb(48, 91, 220)

        val root = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setBackgroundColor(page)
            // Keep the dashboard clear of Android's status and navigation bars.
            setPadding(0, systemBarHeight("status_bar_height"), 0, systemBarHeight("navigation_bar_height"))
        }
        window.statusBarColor = page
        window.navigationBarColor = page
        @Suppress("DEPRECATION")
        window.decorView.systemUiVisibility = View.SYSTEM_UI_FLAG_LIGHT_STATUS_BAR or View.SYSTEM_UI_FLAG_LIGHT_NAVIGATION_BAR
        val scroll = ScrollView(this).apply { isFillViewport = true }
        val content = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(18), dp(22), dp(18), dp(24))
        }

        // Compact brand header
        val header = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
        }
        val logo = TextView(this).apply {
            text = "▤"
            textSize = 27f
            gravity = Gravity.CENTER
            setTextColor(Color.WHITE)
            background = rounded(blue, 16f)
            layoutParams = LinearLayout.LayoutParams(dp(54), dp(54))
        }
        val brand = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(13), 0, 0, 0)
        }
        brand.addView(text("PrintNova", 23f, ink, true))
        brand.addView(text("Simple, reliable mobile printing", 12f, muted))
        header.addView(logo)
        header.addView(brand, LinearLayout.LayoutParams(0, -2, 1f))
        content.addView(header)

        addGap(content, 22)
        content.addView(text("Printer connection", 18f, ink, true))
        addGap(content, 10)

        val connection = card()
        val connectionTop = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
        }
        connectionIndicator = View(this).apply {
            background = rounded(Color.rgb(245, 174, 62), 50f)
            layoutParams = LinearLayout.LayoutParams(dp(10), dp(10))
        }
        printerText = text("No printer connected", 16f, ink, true).apply {
            setPadding(dp(9), 0, 0, 0)
        }
        connectionTop.addView(connectionIndicator)
        connectionTop.addView(printerText)
        connection.addView(connectionTop)
        addGap(connection, 6)
        connection.addView(text("Pair your Bluetooth ESC/POS printer with your phone, then connect here.", 12f, muted))
        addGap(connection, 15)
        val connectButton = button("Connect printer", "⌁", true) { showPairedPrinters() }
        connection.addView(connectButton, LinearLayout.LayoutParams(-1, dp(50)))
        addGap(connection, 9)
        val testButton = button("Print test receipt", "▤", false) { printTestReceipt() }
        connection.addView(testButton, LinearLayout.LayoutParams(-1, dp(50)))
        content.addView(connection)

        addGap(content, 22)
        content.addView(text("Print a document", 18f, ink, true))
        addGap(content, 10)
        val document = card()
        document.addView(text("PDF printing", 16f, ink, true))
        addGap(document, 5)
        document.addView(text("Choose a PDF from your device and print it directly to your connected thermal printer.", 12f, muted))
        addGap(document, 14)
        document.addView(button("Choose PDF file", "＋", true) { openPdfPicker() },
            LinearLayout.LayoutParams(-1, dp(50)))
        content.addView(document)

        addGap(content, 22)
        content.addView(text("Print settings", 18f, ink, true))
        addGap(content, 10)
        val settings = card()
        settings.addView(text("Printer model", 13f, ink, true))
        addGap(settings, 6)
        val models = listOf("Generic ESC/POS", "Xprinter", "HOIN", "Rongta", "GOOJPRT", "Zjiang", "MTP", "Epson TM", "Bixolon", "SNBC", "Custom / Unknown")
        val modelSpinner = Spinner(this).apply {
            adapter = spinnerAdapter(models)
            selectedPrinterProfile = prefs.getString("printer_profile", "Generic ESC/POS") ?: "Generic ESC/POS"
            setSelection(models.indexOf(selectedPrinterProfile).coerceAtLeast(0))
            onItemSelectedListener = object : android.widget.AdapterView.OnItemSelectedListener {
                override fun onItemSelected(parent: android.widget.AdapterView<*>?, view: View?, position: Int, id: Long) {
                    selectedPrinterProfile = models[position]
                    prefs.edit().putString("printer_profile", selectedPrinterProfile).apply()
                }
                override fun onNothingSelected(parent: android.widget.AdapterView<*>?) {}
            }
        }
        settings.addView(modelSpinner, LinearLayout.LayoutParams(-1, dp(48)))
        addGap(settings, 15)
        settings.addView(text("Paper size", 13f, ink, true))
        addGap(settings, 6)
        val paperOptions = listOf("80 mm thermal roll", "58 mm thermal roll", "A4 (scaled to thermal)", "A5 (scaled to thermal)", "US Letter (scaled to thermal)", "US Legal (scaled to thermal)", "4 × 6 inch (scaled to thermal)")
        val paperSpinner = Spinner(this).apply {
            adapter = spinnerAdapter(paperOptions)
            val saved = prefs.getString("paper_profile", "80 mm thermal roll")
            setSelection(paperOptions.indexOf(saved).coerceAtLeast(0))
            onItemSelectedListener = object : android.widget.AdapterView.OnItemSelectedListener {
                override fun onItemSelected(parent: android.widget.AdapterView<*>?, view: View?, position: Int, id: Long) {
                    selectedPaperDots = if (position == 1) 384 else 576
                    prefs.edit().putString("paper_profile", paperOptions[position])
                        .putInt("paper_dots", selectedPaperDots).apply()
                }
                override fun onNothingSelected(parent: android.widget.AdapterView<*>?) {}
            }
        }
        settings.addView(paperSpinner, LinearLayout.LayoutParams(-1, dp(48)))
        addGap(settings, 7)
        settings.addView(text("58 mm and 80 mm are the supported thermal widths. Other document formats are scaled to the selected roll.", 11f, muted))
        content.addView(settings)

        addGap(content, 22)
        content.addView(text("Android print service", 18f, ink, true))
        addGap(content, 10)
        val service = card()
        service.addView(text("Print from other apps", 16f, ink, true))
        addGap(service, 5)
        service.addView(text("Enable PrintNova in Android Printing settings to send supported documents from other apps.", 12f, muted))
        addGap(service, 14)
        service.addView(button("Open print settings", "⚙", false) {
            try { startActivity(Intent(android.provider.Settings.ACTION_PRINT_SETTINGS)) }
            catch (_: Exception) { toast("Open Android Settings → Connected devices → Printing") }
        }, LinearLayout.LayoutParams(-1, dp(50)))
        content.addView(service)

        addGap(content, 22)
        statusText = text("Ready when you are. Connect a printer to get started.", 12f, muted).apply {
            gravity = Gravity.CENTER
            setPadding(dp(8), dp(8), dp(8), dp(8))
        }
        content.addView(statusText)
        addGap(content, 8)
        content.addView(text("Developed by Sheheran Nazar · Sri Lankan Android Developer", 10f, muted).apply {
            gravity = Gravity.CENTER
        })

        scroll.addView(content)
        root.addView(scroll, LinearLayout.LayoutParams(-1, 0, 1f))
        setContentView(root)
    }

    private fun spinnerAdapter(items: List<String>): ArrayAdapter<String> =
        ArrayAdapter(this, android.R.layout.simple_spinner_item, items).also {
            it.setDropDownViewResource(android.R.layout.simple_spinner_dropdown_item)
        }

    private fun openPdfPicker() {
        val pick = Intent(Intent.ACTION_OPEN_DOCUMENT).apply {
            addCategory(Intent.CATEGORY_OPENABLE)
            type = "application/pdf"
        }
        startActivityForResult(pick, REQUEST_PDF)
    }

    @Deprecated("Deprecated by Android, retained for compatibility with minSdk 26")
    override fun onActivityResult(requestCode: Int, resultCode: Int, data: Intent?) {
        super.onActivityResult(requestCode, resultCode, data)
        if (requestCode == REQUEST_PDF && resultCode == RESULT_OK) {
            val uri = data?.data ?: return
            status("Preparing PDF for printing…")
            thread {
                try {
                    contentResolver.openInputStream(uri)?.use { printPdfStream(it) }
                        ?: throw IllegalStateException("Cannot open selected PDF")
                } catch (e: Exception) {
                    runOnUiThread { status("PDF print failed: ${e.message}") }
                }
            }
        }
    }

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
        if (adapter == null) { toast("This device does not support Bluetooth"); return }
        if (!adapter.isEnabled) { startActivity(Intent(BluetoothAdapter.ACTION_REQUEST_ENABLE)); return }
        val devices = adapter.bondedDevices?.toList().orEmpty()
        if (devices.isEmpty()) {
            toast("Pair your printer in Android Bluetooth settings first")
            startActivity(Intent(android.provider.Settings.ACTION_BLUETOOTH_SETTINGS))
            return
        }
        val labels = devices.map { "${it.name ?: "Unknown printer"}  •  ${it.address}" }
        AlertDialog.Builder(this).setTitle("Choose a paired printer")
            .setItems(labels.toTypedArray()) { _, which -> connectToPrinter(devices[which]) }
            .setNegativeButton("Cancel", null).show()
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
                    printerText.text = "Connected · $connectedDeviceName"
                    connectionIndicator.background = rounded(Color.rgb(31, 176, 121), 50f)
                    status("Printer connected and ready")
                    toast("Printer connected")
                }
            } catch (e: Exception) {
                runOnUiThread {
                    status("Connection failed: ${e.message ?: "Check printer"}")
                    toast("Could not connect. Check that the printer is paired and powered on.")
                }
            }
        }
    }

    private fun restorePrinterLabel() {
        val address = prefs.getString("printer_address", null)
        if (address != null) printerText.text = "Previously paired · $address"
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
            status("PDF received · preparing to print…")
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
            runOnUiThread { status("Connect your Bluetooth printer first"); toast("Connect printer before printing") }
            return
        }
        var descriptor: ParcelFileDescriptor? = null
        var renderer: PdfRenderer? = null
        try {
            val temp = java.io.File(cacheDir, "receipt-${System.currentTimeMillis()}.pdf")
            temp.writeBytes(bytes)
            descriptor = ParcelFileDescriptor.open(temp, ParcelFileDescriptor.MODE_READ_ONLY)
            renderer = PdfRenderer(descriptor)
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
            sendBytes(byteArrayOf(0x1B, 0x64, 0x04))
            sendBytes(byteArrayOf(0x1D, 0x56, 0x00))
            runOnUiThread { status("PDF sent to $connectedDeviceName") }
        } catch (e: Exception) {
            runOnUiThread { status("Print error: ${e.message}") }
        } finally {
            try { renderer?.close() } catch (_: Exception) {}
            try { descriptor?.close() } catch (_: Exception) {}
        }
    }

    private fun sendBitmap(bitmap: Bitmap) {
        val widthBytes = (bitmap.width + 7) / 8
        val height = bitmap.height
        val out = ByteArrayOutputStream()
        out.write(byteArrayOf(0x1D, 0x76, 0x30, 0x00,
            (widthBytes and 0xFF).toByte(), ((widthBytes shr 8) and 0xFF).toByte(),
            (height and 0xFF).toByte(), ((height shr 8) and 0xFF).toByte()))
        for (y in 0 until height) for (xb in 0 until widthBytes) {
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
        sendBytes(out.toByteArray())
    }

    @Synchronized
    private fun sendBytes(data: ByteArray) {
        val output = bluetoothSocket?.outputStream ?: throw IllegalStateException("Printer is disconnected")
        output.write(data)
        output.flush()
    }

    private fun printTestReceipt() {
        if (bluetoothSocket?.isConnected != true) { toast("Connect a printer first"); return }
        thread {
            try {
                val paper = if (selectedPaperDots == 384) "58mm" else "80mm"
                val receipt = """
                    PRINTNOVA
                    BLUETOOTH TEST PRINT
                    --------------------------------
                    Paper: $paper
                    Connection: SUCCESS
                    --------------------------------
                    Thank you!


                """.trimIndent()
                sendBytes(byteArrayOf(0x1B, 0x40) + receipt.toByteArray(Charsets.UTF_8) + byteArrayOf(0x1D, 0x56, 0x00))
                runOnUiThread { status("Test receipt printed successfully") }
            } catch (e: Exception) {
                runOnUiThread { status("Test print failed: ${e.message}") }
            }
        }
    }

    private fun status(message: String) {
        runOnUiThread { if (::statusText.isInitialized) statusText.text = message }
    }

    private fun toast(message: String) = Toast.makeText(this, message, Toast.LENGTH_LONG).show()

    override fun onDestroy() {
        try { bluetoothSocket?.close() } catch (_: Exception) {}
        super.onDestroy()
    }
}
