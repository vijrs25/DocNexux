# Phase 2 architecture

Angular browser (127.0.0.1:8765)
  -> Spring Boot REST API -> Java FileEngine (inventory, previews, safe copy)
                          -> ImageAnalysis (bounded manifest, child process lifecycle)
                               -> Python analyzer (JSON-lines progress/result)
                                  -> SHA-256 / dHash
                                  -> YuNet face detection + SFace embeddings
                                  -> optional ONNX Runtime DirectML / OpenCV CPU

Java owns filesystem paths and selected entry IDs. Worker receives only scanned image inventory for the chosen scan. It sends group IDs and progress; Java validates operations and owns copy. Work stays on the device, results are session-local, and manual review is required for similarity matches.

The subprocess boundary allows a future Python FastAPI service to use comparable request/progress/result contracts, but FastAPI itself is deliberately not included in Phase 2.

See README for constraints, model limitations, setup and runtime requirements. ARCHITECTURE.md documents the underlying Phase 1 scanner and APIs.
