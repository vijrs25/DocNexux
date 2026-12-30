# Phase 1 architecture
```text
Angular browser UI (127.0.0.1:8765)
    | JSON REST + X-DocNexus: 1
    v
Spring Boot / ApiController --> LocalOnlyFilter
    |
    v
FileEngine (single background worker)
    |  walkFileTree, file attributes, paging, copy
    v
User-selected source folders --> new output folder
```
Scan state and metadata are in memory. The browser polls status every 900 ms while jobs are active. File pages are bounded to 200 entries (60 default in UI). File bytes are streamed on preview; metadata only for list. Copy progress is per file and preserves relative structure. Limits prevent unbounded catalog growth; JVM heap configured at 768 MB in launcher.

## API
All paths prefixed with /api. Add header X-DocNexus: 1. The service is loopback only.
- GET /health
- POST /choose-folder {}
- POST /scans {path}
- GET /scans/{id}
- POST /scans/{id}/cancel {}
- GET /scans/{id}/files?kind=ALL|PDF|IMAGE|OTHER&q=&offset=0&limit=60
- GET /scans/{id}/files/{fileId}/preview
- POST /scans/{id}/copy {destination,selected:[1,2],allSupported:false}
- GET /scans/{id}/copy
- POST /scans/{id}/copy/cancel {}

## Phase 2 AI integration (design, not implemented)
Keep the FileEngine inventory and copy plan independent from AI. Add a separate enrichment job after scanning and before a user approves an organization plan.
1. Java sends a job referencing a verified local file and a scan/entry ID to a loopback Python FastAPI service. Restrict Python access to the selected root, bind loopback, validate paths, use explicit access token.
2. A plugin interface returns structured findings: document category, OCR text, object tags, face cluster IDs and confidence. Do not treat model output as a file path.
3. Store metadata with scan ID and file checksum. Preserve user overrides and allow preview before creating any copy. Keep AI fail-safe (unknown classification).
4. Use one GPU worker at a time on RTX 3050 Ti 4GB; small local inference models; CPU fallback; unload after jobs. No need for GPU at Phase 1.
5. Add pgvector/SQLite or equivalent for local metadata, local embeddings, and RAG. Add Redis/Kafka only when async processing or distributed workflow is demonstrated. Kubernetes is an optional learning environment, not required for the Windows MVP.
6. Add LogNexus for structured timing and bounded operation errors; avoid logging personal document content, secret credentials or face embeddings.
