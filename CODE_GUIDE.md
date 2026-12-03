# PrintNova — source code guide

## Main app UI
`app/src/main/java/lk/techmaster/bluetoothprinter/MainActivity.kt`

Contains the branded dashboard, POS WebView, paired Bluetooth printer selector, test print, print-service settings shortcut, printer profile selector and thermal roll preferences.

## Android system Print Service
`PrintNovaPrintService.kt`

- Registers a native Android `PrintService`.
- Lists paired Bluetooth Classic devices as print destinations.
- Advertises 58mm and 80mm custom thermal media.
- Receives Android print jobs and forwards the PDF descriptor to the raster engine.

## ESC/POS engine
`EscPosBluetoothPrinter.kt`

- Opens Bluetooth Classic SPP/RFCOMM.
- Renders PDF pages using Android `PdfRenderer`.
- Converts pages to monochrome raster bands.
- Sends ESC/POS `GS v 0` raster commands.

## UI branding and icon
- `app/src/main/res/drawable/ic_launcher_foreground.xml`
- `app/src/main/res/mipmap-anydpi-v26/ic_launcher.xml`
- `app/src/main/res/values/colors.xml`
- Dashboard UI is native Kotlin in `MainActivity.kt`.

## Printer profiles
The model selector is stored in SharedPreferences as `printer_profile`. It currently records the selected compatibility label; it does not yet switch vendor-specific ESC/POS dialects. Add a real model-specific profile implementation only after testing the target printer command set.

## Paper widths
The engine currently has 384 dots (58mm) and 576 dots (80mm) common defaults. Wider rolls require the actual printer's printable dot width and additional Android PrintService media capability definitions. Do not advertise a width as supported until tested.

## GitHub build
`.github/workflows/build-apk.yml` builds `assembleDebug`, uploads the APK and preserves a diagnostic build log.
