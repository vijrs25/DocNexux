# Validation results (synthetic fixtures only) — Phase 1 base
- Java FileEngine self-test: PASS — nested directories, extension classification, filtering, copy without overwrite, identical names in subdirectories, original byte equality, changed-source rejection.
- Angular production build: PASS.
- Spring Boot server launched on loopback using bundled Java classes and pinned runtime dependencies: PASS.
- HTTP verification: PASS — local header required, static Angular bundle, real PDF byte streaming, scan/filter, copy selected and copy all supported, distinct output folders, byte equality.
- Headless Chromium interaction: PASS — real scan, search, filters, PNG preview, confirmed copy, 100% progress, no page JS errors.
- Unverified: Windows native chooser/Windows filesystem behavior; physical JDK 17 runtime; real PDF viewer rendering; full Maven lifecycle in this environment. No production scale claim.
- Runtime compilation: Java 21 compiler -source 17 -target 17, classfile major 61. Standard Maven config targets Java 17.

## Phase 2 validation
- Python OpenCV CPU model load and inference: PASS. Four sample images (original image with a visible face, byte-for-byte duplicate, resized version and solid-color image): 3 detected faces in one suggested group; exact duplicate pair and near-duplicate group detected. Sample images excluded from release.
- ONNX Runtime CPU embedding vs OpenCV CPU embedding: cosine similarity approximately 0.99999994 for sample face.
- Angular production build and Java runtime compilation: PASS.
- End-to-end Spring API: scan, actual thumbnail JPEG, Python process progress/result, group rename, removal and safe group copy: PASS.
- Headless Chromium UI: scanned four images, loaded thumbnails, ran local face analysis, saved group name, removed one member, copied remaining two images and verified copy count; no page JavaScript errors.
- Original sample files unchanged after copying.
- Windows Python package installation, WinForms picker, Windows DirectML GPU inference, physical RTX 3050 Ti performance and large-library AI speed remain unverified.

## Version 3.0
- Python clustering unit tests: PASS (3). Different synthetic identities, shared-photo membership, same-photo exclusion, distinct manually confirmed tags.
- Actual CPU inference fixture: two public sample images, scaled/flipped/rotated variants, non-face test image. Seven files, six detected faces, two correct face groups (4 and 2 photos), one no-face photo. Face covers generated. This is not a representative accuracy benchmark.
- Spring API end-to-end: PASS. Group rename, split, merge; second scan reused all 7 cached image observations and preserved the manually assigned label. Copied 4 photos.
- Chromium browser end-to-end: PASS. Eight files including a composite with both sample faces; 2 groups, shared photo included in both groups; face covers loaded, rename, split, merge and safe copy of 5 photos; no page JS errors.
- Angular optimized production build and Java 17-target compilation: PASS. Linux host JDK 21.
- GPU acceleration on Windows RTX 3050 Ti and Windows folder chooser are unverified. No real-album accuracy or performance claim. No SCRFD, ArcFace, or FAISS packaged.
- Test sample images and derived face-cache data are excluded from the release.

## Version 4.0
- Angular production build, Java 17-target compilation: PASS (Linux Java 21 test host).
- Document classification unit tests: PASS (3).
- Real PDFBox/Tesseract/FastAPI end-to-end fixture: 7 synthetic files. Digital education PDF, banking PDF, image identity OCR, scanned medical PDF OCR all High; invoice Normal; XML and SH Low metadata only. Zero errors. Technical files were not executed.
- Content search (CGPA), priority filtering, extracted text retrieval, manual priority correction, safe High priority copy of five files, unchanged original SHA-256, repeated scan with all five OCR/PDF records cached and priority correction retained: PASS.
- Chromium browser UI: priority count cards, Low technical filter, keyword search, extracted text review, manual priority edit and high-priority copy of three files: PASS. No page JS errors.
- Tesseract Linux CPU v5.5.0 used for tests. Windows Tesseract installation, OCR speed, Windows GPU and folder picker unverified. No real-album classification benchmark. No RAG/semantic search yet.
- Test fixture documents, derived OCR text and all face data are excluded from release.

## 4.1 recognition validation
- Angular production build passed; Java source compiled targeting Java 17 (class version 61).
- Spring Boot REST integration test on Linux/Java 21 with 9 synthetic documents: Class X and XII marksheets, semester marksheet, degree certificate, health insurance, passport, PAN image, unknown PDF, and XML. All nine received expected types; PAN OCR and masking, explicit metadata, type/owner/expiry filters and natural-phrase keyword query verified.
- Saved metadata correction persisted across re-analysis; 8 cached extractions reused. Safe copy used owner/category/subtype and suggested rename; SHA-256 of the original was unchanged.
- Windows execution, physical GPU, real-world private documents, and OCR accuracy across all supported categories still require user testing.

## 4.2 folder organization and filename hints
- Angular production build passed, Java compiled targeting major version 61; Java file engine self-test passed.
- Filename rules: five unit tests passed covering alias names, false positives (panel/panorama), content-confirmed driving licence, conflicts and technical files. Existing document rules passed.
- Seven synthetic PDFs tested through Spring Boot and Python: Driving Licence x3 (two filename-only, one content-confirmed), Aadhaar x1, PAN x1, unknown x2. Folder-only and all-folder copy passed, including duplicate names in one flat folder, mandatory Review suffix when suggested names disabled, and SHA-256 source verification.
- Tests ran on Linux using Java 21 targeting Java 17. Windows hardware and real document accuracy still require local testing.

## 5.0 — RAG and observability
- Angular production build passed. Java compiled with source/target 17, executed on Java 21 Linux.
- Started real Spring Boot Actuator/Micrometer/Prometheus registry; /actuator/health returned UP; /actuator/prometheus contained HTTP request, JVM heap, document processed and RAG question timer metrics.
- Two synthetic PDF documents were recursively scanned and correctly classified (12th Marksheet and Health Insurance). A mock Ollama HTTP server returned deterministic vectors and a test answer: built 2-chunk index, retrieved marksheet excerpt, included source reference and response timing. Real Ollama model inference and semantic quality not tested.
- Monitoring recorded 33 requests, one expected non-success status and 9 route patterns. Request logs stored only templated routes, request ID, time, status and elapsed time; assertions confirmed filenames, sample names and question were absent.
- Optional Loki forwarding exercised against a mock local Loki HTTP endpoint. Actual Prometheus server, Grafana and Loki Windows executable startup not tested. User must install those optional binaries using monitoring/README.md.
- 4.2 file engine and document functionality retained. Windows launch requires user testing.

## 5.1 — performance and tracing
- Angular production build passed. Java compiled with source/target 17; runtime tested on Linux Java 21. Existing Spring Boot Actuator health remained UP.
- Three independent Spring Boot launches used two generated synthetic PDFs and a mock local Ollama service. First index: 2 embedded, 0 reused. After restarting with the same files: 0 embedded, 2 reused. After modifying one PDF: 1 embedded, 1 reused. Actual disk persistence and content-based invalidation were exercised; no speed claims from mock timing.
- NDJSON endpoint returned sources, two separate delta events, and a done event with final answer, source document, trace ID, query-embedding time, retrieval time, generation time and first-token delay. Real inference not tested.
- NVIDIA sampling tested with a mock nvidia-smi executable; parsed utilization/VRAM/temperature and Prometheus gauge exposure verified. Physical GPU not tested.
- Actual OpenTelemetry SDK produced eight spans across index and query; local mock OTLP HTTP receiver verified named index/cache/embedding/retrieval/generation spans. Real Docker Tempo/Grafana integration and Windows script execution not tested.
- Original document workflow retained; no test caches or logs included in ZIP.
