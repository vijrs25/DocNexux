# DocNexus 5.1 — Exact document recognition + People Organizer

Windows local browser application: Java 17, Spring Boot, Angular, Python, FastAPI, PDFBox, Tesseract OCR, OpenCV, NumPy, SQLite. No paid API or cloud uploads.

## Start on Windows
1. Stop the old server (Ctrl+C). Extract the whole ZIP into a new folder, not over a previous version.
2. Install Java 17+ x64 and Python 3.12 x64 (3.11 also supported) if needed.
3. Double-click **SETUP-AI.cmd** once. Initial dependency installation requires internet. The models are bundled.
4. For OCR, install Tesseract 5 x64 with English language data (see below). Digital PDF extraction and technical metadata classification work without it. Run **START-DocNexus.cmd**. Open http://127.0.0.1:8765.
5. Paste or browse to your photo folder. Click Start scan. Go to Image intelligence and click Analyze images.
6. Review People groups using aligned cropped face covers, sorted by group size. Select single-photo groups to review likely fragments. Click a group to inspect full photos.
7. Save a name only after checking all members. Merge another group when both represent the same person; manually select photos to split into a different named group. Review moves a photo into a separate review group. These changes are saved locally.
8. Choose a destination and Copy group. Source files are never renamed, moved, overwritten or deleted.
9. Next time, scan the same folder again and click Analyze. Unchanged files are reused from the SQLite cache; new or changed files are processed. Saved group assignments are used in clustering.

## Smart Documents (4.2)
1. Scan the folder and open **Smart documents**.
2. Choose whether to OCR image files and include technical files. For a photo-heavy folder disable OCR images unless needed. Select a PDF page limit (default first 5; maximum 20).
3. Click **Analyze documents**. Real progress includes results and cache counts.
4. High priority: Identity, Education, Banking, Medical, Employment, Legal, Insurance. Normal: Invoices and Travel. Low: technical files, including XML, SH, BAT, CMD, JSON, YAML, configuration and selected code extensions. Review: ambiguous, unreadable or insufficient evidence. Technical files are metadata-only and never executed.
5. Filter priority, category, exact document type, owner, or expiry. Search extracted text, names, or simple phrases such as "show me my 12th marksheet". Open Review to inspect metadata and evidence, correct type, category, priority, owner, year, authority, dates or marks. Corrections are saved locally. Use Show extracted text to reveal OCR text.
6. Choose a destination and copy High priority, selected, or all classified documents. Creates a new unique output folder, grouped as Documents / Category / Exact document type, with documents directly inside their type folder and collision-safe names. Optionally group by owner or use suggested copy filenames. Originals are never modified.
7. The first scan reads documents, subsequent analysis reuses cached extraction for unchanged files. Classification is transparent keyword rules on content, not a trained document classifier. Evidence labels are qualitative, not a probability. High priority is suggested, not a judgment of the actual importance of your document. Review all suggestions, especially financial or identity files.

### Exact recognition and metadata
- Distinguishes Class X, Class XII, semester marksheets, degree/diploma certificates, transcripts, common identity, employment, insurance, banking, medical, invoice, legal and travel documents.
- Extracts explicitly labelled readable name, issuing authority, year, issue/expiry date, marks/percentage and masked document number where available. Missing values stay blank. Names are suggestions, not verified identities; different spellings may form separate groups.
- Expiry filters find expired and upcoming documents (within 90 days). This is an in-app indicator, not a scheduled reminder.
- Suggested names such as 12th_Marksheet_2014.pdf apply only to copies when enabled. Review low-confidence results before copying. The classification engine still uses rules; see Local RAG below for optional document Q&A.
- Filename hints (for example drivingLicense.pdf, AadhaarCard.png and PAN_card.pdf) can assign a specific folder even if OCR cannot verify the type. Such items get Review priority and _Review on their copied filename. A contradictory specific content result takes precedence and is flagged for review. Unrecognized or ambiguous filenames are not guessed.
- Click Document folders cards to filter by actual document type, or copy the entire folder with the Copy [type] folder action. Copy all into folders includes Review items. Review suffix is retained even when suggested names are switched off. No source move/delete.
- Previous 4.0 OCR cache may be reused if you privately copy ai/data into the new folder before launch. Retain a backup; the cache is unencrypted.

### Windows OCR setup
Tesseract is a separate free, local executable, **not bundled**. Install Tesseract 5 x64 with English data using the Windows installer linked by the Tesseract documentation:
https://tesseract-ocr.github.io/tessdoc/Installation.html
The app checks PATH and C:\Program Files\Tesseract-OCR\tesseract.exe. If installed elsewhere, open Command Prompt in DocNexus and run:
```bat
set "DOCNEXUS_TESSERACT=C:\Path\To\tesseract.exe"
START-DocNexus.cmd
```
Run CHECK-OCR.cmd to check the usual path. English is default; install the Hindi language data separately and run `set DOCNEXUS_OCR_LANG=eng+hin` before START-DocNexus.cmd if required. Hindi OCR was not tested. No internet after dependencies and Tesseract are installed. Windows install and performance must be tested on your machine.

### Architecture & limits
- Angular -> Spring Boot REST -> job-scoped FastAPI server on randomized loopback port with random authorization token -> PDFBox isolated Java helper, Tesseract OCR, keyword rules, SQLite cache. No network upload; FastAPI service is killed after completion/cancellation.
- Up to 2,000 PDFs/images and 12,000 total entries (including selected technical extensions) per job; files over 64 MB are skipped except metadata-only technical files. PDF extraction/OCR processes up to the chosen page limit and stores a bounded 24,000 characters per file. Scanned or sparse PDF pages are rasterized for OCR. Encrypted/unsupported files go to Needs review. OCR may be inaccurate on handwriting, poor scans, complex layouts, or languages not installed.
- Document cache and feedback live under ai/data (unencrypted, local only). They can contain sensitive extracted text; don't upload that folder. Stop the server and remove documents.sqlite3 plus document-feedback-*.json to clear document data (does not delete originals). Cancellation or abrupt termination may leave temporary raster files in the system temp directory; remove only the app's docnexus-pdf-* and docnexus-ocr-* temp folders after stopping the app. Restrict local access.
- To migrate prior face data, copy the previous ai/data folder into the new version before starting. No migration required for a fresh install; never overwrite your only copy. This release excludes all test data.
- Smart Documents filters remain lexical; the separate Ask Documents module uses local vector retrieval and Ollama. Kafka, Docker, Kubernetes and distributed tracing are not implemented in this release.

## People Organizer (3.0 features retained)
- EXIF correction, rotation fallback for images with no detected faces, larger input size, landmark alignment, mirrored embedding averaging and quality-ranked representative face crops.
- Quality-first adaptive cosine grouping using centroids and multiple examples, a second reconciliation pass, co-occurrence constraints and human-assigned group seeds.
- Manual merge, split, rename, review; full original photos are preserved. Photos with multiple people appear in the relevant groups.
- SQLite incremental cache with local face vectors, face cover crops, duplicate metadata. Saved user decisions are JSON files keyed by root folder.
- Cache hit count, clustering stage, elapsed time. No trained model updates: correction data guides later grouping rather than retraining a model.

## Model choices and limits
- Bundled YuNet and SFace are the existing model files, with their license notices in ai/models. This release does NOT bundle SCRFD, ArcFace or FAISS. The common InsightFace model zoo pretrained weights are restricted to non-commercial research; commercial use needs appropriate model licensing. NumPy vectorized cosine comparison is sufficient for this bounded MVP. Replaceable engine boundary remains available for a future licensed model.
- Neither Google Photos-level accuracy nor a fixed percentage is claimed. Test on actual private albums and compare verified people counts. Similar faces, small faces, occlusion, age differences, lighting and dense group photographs can still cause mistakes. Review groups manually.
- Up to 10,000 images and 30,000 detected faces per analysis; each image up to 64 MB and 50M-pixel Pillow limit. Thumbnail and preview format support varies. Rotation fallback only runs if no upright face was detected.
- A manually split group may temporarily use a placeholder cover if no representative crop is available; re-analysis recreates face covers.
- Merge/split/rename assignment applies to currently scanned faces, not a guaranteed identity. Corrections are based on face keys scoped to the same file path, hash and model version; moved/changed files may need review.
- The SQLite cache uses path, size and precise modified time to detect unchanged files. For deliberately altered timestamps or a full refresh, stop the server and remove ai/data/faces.sqlite3 (this does not erase feedback files).
- Cached derived biometric data and corrections are unencrypted under ai/data. Use authorized private photos, restrict folder access, and remove that data directory after stopping the server if you want to clear all saved AI information. Do not publish the data folder or personal albums. Original files are unaffected.
- DirectML is optional. Face detection/alignment run on CPU; embeddings can use GPU. Provider selection does not guarantee the NVIDIA adapter. CPU fallback remains. Run with GPU unchecked if unstable. Windows physical GPU and folder picker were not tested in this environment. 
- Local loopback only, not a publicly accessible service. No external API credentials. Do not open port 8765 to the internet.

## Source build
The normal prebuilt Windows launch requires Java and AI setup as above. To rebuild source, use JDK 17+, Maven 3.9+, Node.js 22 and npm, then BUILD-From-Source.cmd and RUN-Source-Build.cmd. Frontend source is in frontend/, Spring Boot backend in backend/, AI worker in ai/. The runtime uses Java class major 61 and was exercised on Java 21 in Linux.

## Validation
See docs/TEST-RESULTS.md. The prior 16,467 files in 5 seconds was metadata inventory, not a face AI speed benchmark. Test 50–100 of your own photos first.

## Version 5.0 foundation — Ask Documents + Observability
- Keep your existing 4.2 folder unchanged. If desired copy its private ai/data to the new folder while both servers are stopped. Do not share this sensitive cache.
- Run SETUP-AI.cmd (existing OCR/face dependencies). Launch START-DocNexus.cmd. The original scan, people grouping, OCR, type folders and copy-only flow are retained.
- Monitoring opens immediately, even before scanning. Shows live API counts, 4xx/5xx, average/max duration by templated route, JVM heap, process CPU, system RAM and the most recent 100 request IDs. Metrics reset on restart; local sanitized rolling JSON logs persist in logs/requests.jsonl.
- Real Spring Boot Actuator + Micrometer + Prometheus registry: /actuator/health, /actuator/metrics, /actuator/prometheus. Background document counters (processed, cached, errors and job duration) and RAG index/question timing are exposed once operations occur. HTTP metric counts may include polling; the built-in request monitor excludes its own polling. Version 5.1 adds NVIDIA GPU metrics and OpenTelemetry RAG spans.
- Optional native Windows Prometheus, Grafana and Loki configuration, dashboard and startup scripts are in monitoring/. See monitoring/README.md. Third-party binaries are not bundled. Log forwarding is optional, local-only and best effort. No questions, extracted text, raw dynamic URLs, identity numbers or filenames are sent in these request events. Request IDs are per inbound Spring Boot request, not distributed traces.

### Local RAG setup
1. Install Ollama for Windows separately. Run SETUP-RAG.cmd once (internet required to pull nomic-embed-text and qwen2.5:1.5b); keep Ollama running. No paid API. The models are not bundled in this ZIP.
2. Scan a folder, then complete Smart Documents analysis. Click Ask documents > Build / refresh index.
3. The service chunks extracted text into up to 2,400 overlapping approximately 1,200-character chunks, computes local embeddings via Ollama and stores normalized vectors in memory. This bounded exact cosine search avoids a separate vector database and large Python ML dependency stack. Refresh after a server restart, re-analysis or manual correction; unchanged embeddings are reused from a persistent cache. If the cap is reached, use smaller folders.
4. Type a question and click Ask documents. Top four retrieved excerpts are provided to the local model. Inspect retrieved source excerpts and open the original file. Source numbers in generated answers are model suggestions, not independently validated claims. The model may make mistakes, especially for poor OCR and large or ambiguous collections. Do not treat the response as authoritative.
5. Small model selection targets the user's 15.25 GB RAM / 4 GB VRAM laptop. Actual inference speed, GPU selection and memory depend on Ollama and installed drivers. Do not run heavy OCR and model tasks simultaneously. Close unused apps if low on memory.
6. Ollama endpoints are fixed to 127.0.0.1:11434; the app does not call cloud AI providers. Use only local Ollama models. The RAG index is in memory; persistent cache stores content hashes and embedding vectors (private and unencrypted). Existing OCR cache is private and unencrypted. No LangChain, FAISS, external vector database, Kafka or Kubernetes is included. Optional Tempo integration is described below.

### Version 5.0 integration validation
See docs/TEST-RESULTS.md. Windows setup scripts and real Ollama model quality must be verified on the target PC. Mock model tests validate HTTP integration and retrieval wiring, not real semantic/model accuracy.


## Version 5.1 — Performance optimization
- Existing 5.0 folders/organizer and RAG retained. Copy private ai/data from your locally used 5.0 into 5.1 **only with both servers stopped**, retaining a backup. The ZIP excludes all caches and logs. Models already installed in Ollama are reused; no new model download is necessary.
- First scan/analyze and build the index. On restart scan/analyze the same folder and click Build / refresh index. Cached extracted content from existing OCR cache can be reused; identical chunks reuse embeddings stored in ai/data/rag-vectors-v1.bin. The cache stores normalized vectors and SHA-256 keys, not raw text, but derived data remains private; do not share it. Delete this file only when server is stopped to force a rebuild. Atomic replacement retains the most recent indexed corpus (up to 2,400 unique chunks); switching folders can replace cached entries. Model digest (from local Ollama /api/tags) is part of the cache identity; model changes invalidate old embeddings. Index still requires scan and analysis to reconstruct document links. New or modified text is re-embedded; removed documents no longer appear after refresh.
- Stream answer tokens from Ollama through Spring Boot NDJSON to Angular. Stage timings, first token delay, generation speed and Trace ID show with completed answers. No numerical speed-up promise: real model/VRAM-dependent timings must be measured on the target PC. Local model keep-alive is three minutes (Ollama may unload under memory pressure).
- Monitoring reports first NVIDIA GPU utilization, VRAM and temperature using nvidia-smi every five seconds. Unavailable/malformed samples are displayed explicitly; no invented GPU numbers. Metrics are exposed via Micrometer/Actuator.
- OpenTelemetry SDK creates RAG index and query root spans and child spans for cache load/save, embedding, retrieval and generation. Optional custom OTLP/HTTP JSON exporter sends fixed span names/timing/IDs only to local Tempo. No document text, filenames or questions exported. Other services are not automatically traced. See monitoring/README.md for optional Docker-based Tempo (not required for the regular application).

## 6.0 Automation
Open http://127.0.0.1:8765/automation.html. Select a folder and start a background scan and document analysis. Keep the server running; browser may close. Avoid simultaneous manual jobs. Expiry dates are saved in ai/data/automation.json and shown on reopening the page. No automatic move/copy, scheduled folder watching or Windows notifications. Verify extracted dates. The automation page is standalone HTML/JS alongside the existing Angular UI. Source rebuild: copy frontend/src/automation/index.html to runtime/classes/static/automation.html after build.
