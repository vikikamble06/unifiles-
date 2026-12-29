# UniFiles — One App. Every File.

Native Android productivity workspace built with **Kotlin**, **Jetpack Compose**, **Material 3**, **Clean Architecture + MVVM**, **Room**, **DataStore**, **Android Keystore**, **Storage Access Framework (SAF)**, **PdfRenderer / PdfDocument**, and **Firebase AI Logic (Gemini)**.

## Implemented Modules

- **Home Dashboard**: Real `StatFs` device vs workspace storage breakdown, category distribution bar, quick access shortcuts, smart tools strip, custom workspaces, and recent documents.
- **File Explorer**: Browse UniFiles workspace directories and linked external device folders via SAF (`ACTION_OPEN_DOCUMENT_TREE` with persistable URI grants). Supports List/Grid views, sorting, multi-select, Create Folder, Import, Rename, Copy, Move, Delete, Share, Open With, Properties, ZIP compression, and **ZIP Slip–protected** extraction.
- **Universal Viewer & Office Suite**:
  - **Word (`.docx`)**: Real OOXML ZIP/XML reader & writer with headings, bold/italic/underline/strikethrough, alignment, highlight, lists, editable tables, and PDF export.
  - **Excel (`.xlsx` & `.csv`)**: Multi-sheet OOXML workbook reader & writer with recursive-descent formula engine (`SUM`, `AVERAGE`, `COUNT`, `COUNTA`, `MAX`, `MIN`, `IF`, `SUMIF`, `COUNTIF`, `VLOOKUP`, `XLOOKUP`, `CONCAT`, `LEFT`, `RIGHT`, `TODAY`, `ABS`, `ROUND`), circular-reference detection, and Canvas bar chart preview.
  - **PowerPoint (`.pptx`)**: Real OOXML slide deck reader & writer with themes, speaker notes, slide thumbnails, fullscreen slideshow mode, and PDF export.
  - **PDF Reader & Annotator**: Native `PdfRenderer` viewer with zoom, dark reading mode, page rotation, and freehand/highlight/signature overlay saved back to PDF.
  - **Media & Archives**: Zoomable image viewer, native audio/video playback, safe ZIP inspector/extractor, and graceful fallback for unsupported formats.
- **PDF Toolkit**: Merge PDFs, split/extract pages, compress PDFs (Low/Balanced/High with exact byte savings report), zero-permission Photo Picker Images-to-PDF, and diagonal watermark + page numbering.
- **Document Scanner & OCR**: Camera (`TakePicture`) and Photo Picker capture, rotation, grayscale, contrast adjustment, multi-page PDF generation, and consented Gemini AI OCR text extraction.
- **AI Document Assistant**: Powered by **Firebase AI Logic (`Firebase.ai`)** with App Check attestation (no client-side API key), `gemini-4-hydrogen` (`ThinkingLevel.LOW`) with automatic failover to `gemini-3.5-flash-lite` (`ThinkingLevel.MINIMAL`), streaming responses, and explicit opt-in consent before sending document content.
- **Secure Vault**: Android Keystore **AES-256-GCM** authenticated encryption and salted **PBKDF2-HMAC-SHA256** PIN verification, auto-lock timer, change PIN, restore, and reset flow.
- **Smart Tools**: SHA-256 Duplicate File Finder, Large File Analyzer, Custom Workspaces, and Recent Activity log.
- **Settings**: DataStore-persisted Light/Dark/System theme, default view mode, default save folder, dark PDF mode, AI consent policy, vault auto-lock timer, and linked SAF folder management.

## Optional Third-Party SDK Boundaries (Honestly Documented)

- **Complex Legacy / Embedded Office Editing**: UniFiles reads/writes genuine `.docx`, `.xlsx`, and `.pptx` OpenXML files offline. Legacy binary formats (`.doc`, `.xls`, `.ppt`) or complex embedded OLE objects/macros require an optional commercial Office engine (e.g., ONLYOFFICE / Collabora SDK) or opening with an external app via **Open With**.
- **PDF-to-Office Round-Trip Conversion & PDF Password Encryption**: Requires a dedicated commercial PDF SDK (e.g., Apryse/PSPDFKit) or server-side converter.
- **Cloud Storage Providers**: Google Drive, OneDrive, Dropbox, and Firebase Storage require per-provider OAuth client credentials and redirect URIs. No simulated cloud accounts or fake uploads are included.

## Signing & Build Notes

- Debug builds use the environment's `debug.keystore`.
- Release builds read `KEYSTORE_PATH`, `STORE_PASSWORD`, and `KEY_PASSWORD` environment variables.
