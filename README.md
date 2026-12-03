# PrintNova — Bluetooth Thermal Printer

**Developed by Sheheran Nazar (Sri Lankan Android Developer)**

PrintNova is a public Android printing utility for Bluetooth Classic ESC/POS thermal printers. It provides a clean native interface for connecting a paired printer, selecting common printer profiles and paper widths, printing a test receipt, and sending PDF documents to a thermal printer.

## Features

- Native Android interface — no private POS website or POS system is bundled.
- Connect to already-paired Bluetooth Classic ESC/POS printers.
- Print a test receipt.
- Select common printer profiles including Generic ESC/POS, Xprinter, HOIN, Rongta, GOOJPRT, Zjiang, MTP, Epson TM, Bixolon and SNBC.
- Select 58mm or 80mm thermal paper widths.
- Choose a PDF from device storage and rasterize it for ESC/POS printing.
- Receive PDF files through Android share/open intents.
- Android Print Service integration for compatible system print workflows.
- Remember printer and paper preferences.
- GitHub Actions debug APK workflow.

## Supported printer connection

This implementation uses Bluetooth Classic SPP/RFCOMM and common ESC/POS commands. Printers must first be paired in Android Bluetooth settings. BLE-only printers are not supported by this transport. The model selector is a convenience profile label, not a certified vendor-specific driver.

## Paper widths

- 58mm thermal: 384 dots (common 203-dpi width).
- 80mm thermal: 576 dots (common 203-dpi width).
- A4, A5, Letter, Legal and 4×6 documents are scaled to the selected thermal width; they are not printed on physical A4/Letter paper by a thermal printer.

Actual printable width varies by printer model. Verify the printer specification and calibrate before production use.

## Getting started

1. Install the APK.
2. Grant the Nearby devices permission when requested.
3. Pair your Bluetooth printer in Android Bluetooth settings.
4. Open PrintNova and select **Connect printer**.
5. Choose your paired printer.
6. Select the paper width and printer profile.
7. Print a test receipt or choose a PDF file.
8. To print from other supported apps, enable **PrintNova Print Service** in Android Printing settings.

## Build

Push the project to GitHub and run the workflow at `.github/workflows/build-apk.yml`, or trigger it manually from the Actions tab. Download the generated APK from the workflow artifact.

## Limitations

- Only already-paired Bluetooth Classic SPP printers are listed.
- BLE-only devices are not supported by the current Bluetooth transport.
- Model names are profile labels; actual protocol capabilities depend on printer firmware.
- Paper width and print density require testing on the target printer.
- PDF pages are rasterized, so large documents may take time and use memory.
- Physical printer testing is required; successful compilation does not guarantee compatibility with every printer.

## Developer

**Developed by Sheheran Nazar (Sri Lankan Android Developer).**
