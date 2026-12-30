# Smart Documents architecture
Angular UI -> Spring Boot REST -> Java inventory / job manager -> token-protected, job-scoped FastAPI (loopback, ephemeral port) -> Apache PDFBox (isolated Java process, text and sparse-page rasterization) / Tesseract subprocess -> weighted content rules -> SQLite document text cache and local correction JSON -> Spring Boot classified search, review and safe copy.

Default priority:
- High: Identity, Education, Banking, Medical, Employment, Legal.
- Normal: Invoices, Travel.
- Low: supported technical extensions (XML, shell scripts and others), metadata only.
- Review: insufficient evidence, unknown or unreadable.

Manual category/priority corrections persist for unchanged files within the same root. A single copy operation can create the output path Documents/High/Identity, Documents/Normal/Invoices, Documents/Low/Technical files, etc., preserving relative paths. The originals are never modified or executed. 
Classification is rule-based, not trained AI or RAG; evidence is not a calibrated score. Tesseract is separate installation. Local cache is unencrypted; see README.
