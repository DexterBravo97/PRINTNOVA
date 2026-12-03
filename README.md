# PrintNova — Bluetooth ESC/POS & Android Print Service

**Developed by Sheheran Nazar (Sri Lankan Android Developer)**

PrintNova is an Android companion app for paired Bluetooth Classic ESC/POS thermal printers. It combines a POS WebView, direct Bluetooth receipt printing and an Android system Print Service for compatible Android print workflows.

## Features

- Modern dashboard with connection status and quick actions.
- Existing POS WebView.
- Pair/select a Bluetooth Classic printer from Android's bonded devices.
- Test receipt printing.
- Android Print Service registration.
- PDF-to-raster conversion for ESC/POS printers.
- 58mm and 80mm thermal roll profiles.
- Printer compatibility profile selector: Generic ESC/POS, Xprinter, HOIN, Rongta, GOOJPRT, Zjiang, MTP, Epson TM, Bixolon, SNBC and Custom/Unknown.
- Persistent user preferences.
- GitHub Actions debug APK build.
- App launcher icon and branded UI.

## Supported printer connection

This implementation targets Bluetooth Classic SPP/RFCOMM devices that support ESC/POS raster commands. It lists printers that are already paired in Android Bluetooth settings. It does not perform BLE discovery or automatically infer the exact printer command dialect.

The model selector is a compatibility/profile label, not a certified vendor driver. The current transport uses common ESC/POS initialization and raster commands. Vendor-specific cutters, status reporting, cash-drawer commands and proprietary protocols may require model-specific implementation.

## Paper sizes and limitations

Current raster output profiles:
- 58mm thermal roll: 384 dots (common 203-dpi printable width).
- 80mm thermal roll: 576 dots (common 203-dpi printable width).
- 110/112mm wide roll choices are shown as future/wide-format profiles but require calibration to the printer's actual printable dot width and should not be assumed supported by every printer.

The Android Print Service advertises 58mm and 80mm custom roll media. Common document page sizes such as A4, A5, Letter and Legal can be rendered to a thermal roll by the Android print pipeline only if selected/advertised by the service and appropriately scaled; they are not physical A4/Letter paper on a thermal printer. This initial version does not claim every international paper size is supported.

## Install and enable

1. Build and install the APK.
2. Open the app and grant Nearby devices permission.
3. Pair your printer using Android Bluetooth settings.
4. In PrintNova, tap Connect printer and select the paired printer.
5. Print a test receipt.
6. Tap Open print service settings.
7. Enable PrintNova Bluetooth Print Service.
8. From a compatible Android app, open a PDF/document and select Print.
9. Select the PrintNova printer entry and choose a supported thermal roll size.

## Build with GitHub Actions

Upload the project contents to the repository root. The workflow is `.github/workflows/build-apk.yml`.

- Push to `main`, or
- Open Actions and run **Build PrintNova Bluetooth Print Service APK**.

Download the artifact named `PrintNova-Bluetooth-Print-Service-APK`.

## Important test checklist

- [ ] Install on target Android device.
- [ ] Grant Nearby devices permission.
- [ ] Pair a Bluetooth Classic SPP ESC/POS printer.
- [ ] Connect and print test receipt.
- [ ] Enable the Android Print Service in Settings.
- [ ] Print a one-page PDF at 58mm.
- [ ] Print a one-page PDF at 80mm.
- [ ] Check margins, density, page scaling and feed/cut behaviour.
- [ ] Verify the printer model's supported ESC/POS raster command.

## Known limitations

- Only already-paired Bluetooth Classic printers are discovered.
- BLE-only printers are not supported by this SPP implementation.
- Model names are user-selectable profiles; actual protocol support varies.
- Actual printable width differs by printer model. Adjust dot-width constants after checking the printer specification.
- PDF pages are rasterized; long pages, margins and page scaling depend on the Android print spooler and source document.
- The system Print Service opens its own RFCOMM connection per print job.
- Sinhala and other scripts are preserved in PDF raster printing; raw text printing depends on printer code-page support.
- Physical printer testing is required. The GitHub build must pass before installation; no claim of certification or universal printer compatibility is made.

## Developer

**Developed by Sheheran Nazar (Sri Lankan Android Developer).**


## Brand and compatibility

The app's public brand is **PrintNova**. The Android application ID and the legacy JavaScript bridge name `TechMasterPrinter` are retained internally so existing installations and POS website integrations continue to work. These internal identifiers are not displayed as the product name.

**Developed by Sheheran Nazar (Sri Lankan Android Developer).**
