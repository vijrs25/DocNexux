# DocNexus

### Your Documents. Your Intelligence. Your Control.

**A privacy-first, AI-powered local document management, automation, and intelligent retrieval platform.**

![Version](https://img.shields.io/badge/Version-6.0.1-blue)
![Java](https://img.shields.io/badge/Java-17-orange)
![Spring Boot](https://img.shields.io/badge/Spring_Boot-Backend-green)
![Angular](https://img.shields.io/badge/Angular-Frontend-red)
![Python](https://img.shields.io/badge/Python-AI_Engine-blue)
![RAG](https://img.shields.io/badge/GenAI-RAG-purple)
![Privacy](https://img.shields.io/badge/Privacy-Local_First-green)
![Platform](https://img.shields.io/badge/Platform-Windows-blue)
![Status](https://img.shields.io/badge/Status-Pre--release-yellow)

---

## 1. Overview

DocNexus is a local-first intelligent document management platform designed to transform unstructured files into an organized, searchable, and AI-assisted digital knowledge system.

It combines enterprise Java development, computer vision, optical character recognition, semantic search, local large language models, background automation, and application observability.

Unlike conventional cloud-based document management systems, DocNexus processes personal documents locally without requiring paid AI APIs or uploading document contents to external AI providers.

## 2. Problem Statement

Personal computers accumulate thousands of unorganized files over time.

Traditional file management systems introduce several challenges:

- Documents distributed across multiple directories.
- Difficulty identifying important documents.
- Duplicate photographs and files.
- Inconsistent file naming.
- Limited content-based search.
- Forgotten document expiration dates.
- Privacy concerns associated with cloud-based AI processing.

DocNexus addresses these challenges through intelligent classification, safe organization, semantic retrieval, and document automation.

## 3. Core Features

| Module | Capabilities |
|---|---|
| File Scanner | Recursive directory scanning and file categorization |
| Document Intelligence | OCR, document recognition, and metadata extraction |
| Smart Classification | Identity, education, financial, employment, medical, and other document categories |
| Priority Management | High, Normal, Low, and Needs Review classifications |
| Face Recognition | Face detection, embeddings, and people clustering |
| Duplicate Detection | Exact and perceptual image similarity detection |
| Smart Organization | Category-based folders and suggested filenames |
| Semantic Search | Meaning-based document retrieval |
| Local RAG | Question answering using document context |
| Streaming AI | Incremental answer generation |
| Background Automation | Asynchronous document processing and cancellation |
| Expiry Management | Expired and upcoming document expiry tracking |
| Observability | API metrics, structured logging, resource monitoring, and tracing integration |

## 4. System Architecture

```mermaid
flowchart TD
    U[User] --> UI[Angular Frontend]
    UI --> API[Spring Boot REST API]

    API --> FS[Java NIO File Scanner]
    API --> DA[Document Analysis Service]
    API --> PA[Photo Analysis Engine]
    API --> RAG[RAG Service]
    API --> JOB[Background Job Manager]

    DA --> PY[Python FastAPI Engine]
    PY --> OCR[Tesseract OCR]
    DA --> PDF[Apache PDFBox]
    PY --> CLS[Document Classification]

    PA --> CV[OpenCV]
    CV --> FACE[Face Embeddings]
    CV --> DUP[Duplicate Detection]

    RAG --> EMB[Nomic Embedding Model]
    RAG --> IDX[Vector Index]
    IDX --> LLM[Qwen Local LLM]
    LLM --> STREAM[Streaming Response]

    JOB --> EXP[Expiry Management]

    API --> MET[Micrometer Metrics]
    MET --> PROM[Prometheus]
    API --> LOG[Logback and Loki]
    API --> TRACE[OpenTelemetry and Tempo]

    PROM --> GRAF[Grafana]
    LOG --> GRAF
    TRACE --> GRAF
```

The application separates frontend presentation, backend orchestration, AI processing, document retrieval, and observability into distinct functional components.

## 5. Technology Stack

| Layer | Technologies |
|---|---|
| Frontend | Angular, TypeScript, HTML, CSS |
| Backend | Java 17, Spring Boot, REST APIs |
| File Processing | Java NIO |
| Build Management | Maven, npm |
| AI Processing | Python, FastAPI, NumPy |
| Computer Vision | OpenCV, YuNet, SFace |
| Document Processing | Apache PDFBox, Tesseract OCR |
| Generative AI | Ollama, Qwen 2.5 1.5B |
| Embedding Model | Nomic Embed Text |
| Retrieval | Vector similarity search, RAG |
| Persistence | SQLite, JSON |
| Concurrency | Java ExecutorService |
| Streaming | NDJSON |
| Metrics | Spring Boot Actuator, Micrometer, Prometheus |
| Logging | SLF4J, Logback, Loki integration |
| Distributed Tracing | OpenTelemetry, Tempo integration |
| Visualization | Grafana integration |
| Version Control | Git, GitHub |

## 6. Document Intelligence Pipeline

```mermaid
flowchart LR
    A[Local Directory] --> B[Recursive Scan]
    B --> C[File Identification]
    C --> D[Text Extraction]
    D --> E[OCR if Required]
    E --> F[Document Classification]
    F --> G[Metadata Extraction]
    G --> H[Priority Assignment]
    H --> I[Review and Organization]
```

Supported document categories include:

- Aadhaar and PAN cards
- Passports and driving licences
- Educational certificates
- 10th and 12th marksheets
- Degree certificates
- Employment documents
- Bank statements
- Insurance documents
- Medical records
- Bills and invoices

Document recognition uses available text, filename evidence, and classification rules. Uncertain results require manual review.

The application uses a copy-based organization strategy to protect original files.

## 7. Retrieval-Augmented Generation

DocNexus implements a local Retrieval-Augmented Generation pipeline that allows users to ask natural-language questions about indexed documents.

```mermaid
flowchart TD
    A[Document Content] --> B[Text Chunking]
    B --> C[Content Hash]
    C --> D{Cached Embedding?}
    D -->|Yes| E[Reuse Embedding]
    D -->|No| F[Generate Embedding]
    E --> G[Vector Index]
    F --> G

    Q[User Question] --> QE[Query Embedding]
    QE --> R[Similarity Search]
    G --> R
    R --> CTX[Relevant Document Context]
    CTX --> LLM[Local Qwen LLM]
    LLM --> ANS[Streaming Answer]
```

### AI Models

| Model | Purpose |
|---|---|
| qwen2.5:1.5b | Local answer generation |
| nomic-embed-text | Document and query embeddings |

### Example Queries

- What percentage did I score in my 12th marksheet?
- When does my driving licence expire?
- Which documents contain my employment details?
- Find documents related to health insurance.
- Summarize the relevant information from my educational certificates.

Answers depend on indexed document content, OCR accuracy, retrieval quality, and local model capabilities. Important information should be verified against the original document.

## 8. Performance Optimization

DocNexus implements several strategies to reduce redundant computation:

- Content-hash-based embedding caching.
- Persistent embedding storage.
- Incremental embedding generation.
- Reuse of unchanged document chunks.
- Streaming AI responses.
- Background processing.
- Local model keep-alive.
- CPU and GPU resource monitoring.
- Stage-level processing time measurement.

The active retrieval index is rebuilt when required, while cached embeddings can be reused across application restarts.

### Observed File Scanning Benchmark

| Metric | Observed Result |
|---|---:|
| Files scanned | 16,467 |
| Total dataset size | 5.77 GB |
| PDF files | 3 |
| Image files | 2,176 |
| Other files | 14,288 |
| Approximate scanning time | 5 seconds |
| Approximate scanning throughput | 3,293 files/second |

Test environment:

- AMD Ryzen 7 6800H
- 16 GB RAM
- NVIDIA RTX 3050 Ti Laptop GPU, 4 GB VRAM
- Windows

This benchmark represents an observed directory metadata and file-extension scanning workload. It does not represent full OCR, face recognition, content hashing, or RAG indexing performance.

### Embedding Cache Integration Test

| Scenario | New Embeddings | Reused Embeddings |
|---|---:|---:|
| Initial indexing | 2 | 0 |
| Index refresh after restart | 0 | 2 |
| One document chunk modified | 1 | 1 |

The cache test demonstrates reuse behavior on a small integration-test dataset. Large-scale performance measurements remain a future testing objective.

## 9. Document Automation

Version 6.0 introduces asynchronous document processing.

```mermaid
flowchart TD
    A[Submit Job] --> B[Background Job Manager]
    B --> C[Scan Documents]
    C --> D[Extract Content]
    D --> E[Classify Documents]
    E --> F[Extract Expiry Dates]
    F --> G[Persist Expiry Records]
    G --> H[Automation Dashboard]
```

### Automation Capabilities

- Background document scanning.
- Background document analysis.
- Job status monitoring.
- Job cancellation.
- Persistent document expiry records.
- Expired document detection.
- Upcoming 90-day expiry tracking.

The Java application server must remain running while background jobs execute.

Windows push notifications and continuous folder monitoring are planned enhancements.

## 10. Application Observability

DocNexus incorporates observability to identify failures, monitor resource consumption, and understand application performance.

```mermaid
flowchart LR
    A[DocNexus Application] --> B[Metrics]
    A --> C[Logs]
    A --> D[Traces]

    B --> E[Prometheus]
    C --> F[Loki]
    D --> G[Tempo]

    E --> H[Grafana]
    F --> H
    G --> H
```

### Metrics

- HTTP request count.
- API response time.
- HTTP status codes.
- Error rates.
- CPU and memory utilization.
- JVM heap utilization.
- GPU and VRAM readings where supported.

### Logging

- Request identifiers.
- API execution details.
- Error diagnostics.
- Rolling application logs.

### Tracing

- Query embedding duration.
- Document retrieval duration.
- Model generation duration.
- Time to first token.
- Trace identifiers.

External observability services are optional. Integration testing has been performed using test services, while complete deployment validation remains ongoing.

## 11. Engineering Decisions

| Decision | Rationale |
|---|---|
| Local-first processing | Protect sensitive document contents |
| Java and Spring Boot | Structured backend orchestration and REST services |
| Python AI engine | Access to OCR, computer vision, and AI libraries |
| Angular frontend | Separation of presentation and backend processing |
| SQLite | Lightweight local persistence |
| Small local LLM | Compatibility with consumer-grade hardware |
| Embedding cache | Reduce repeated AI computation |
| ExecutorService | Background processing without unnecessary distributed infrastructure |
| Copy-based organization | Protect original documents |
| Explicit REST parameter names | Avoid runtime parameter-binding failures |
| Optional observability stack | Monitor performance without requiring external infrastructure for normal use |

## 12. Security and Privacy

DocNexus follows a local-first processing approach.

- Document processing is performed on the user's computer.
- Local AI inference uses Ollama.
- No paid external AI API is required.
- Original files are preserved during copy-based organization.
- Internal document-processing services use job-scoped authorization tokens.
- Authorization tokens are generated dynamically.
- Personal data, runtime caches, and logs should remain outside Git version control.
- Document contents and user questions are not intentionally included in routine API logs.

Local processing is not equivalent to encryption. A dedicated encrypted document vault is planned for a future release.

The application is intended for trusted local use and has not undergone a complete production security audit.

## 13. Repository Structure

```text
DocNexus/
|
|-- backend/                 Spring Boot application
|   |-- pom.xml
|   |-- src/
|
|-- frontend/                Angular application
|
|-- ai/                      Python AI engine
|   |-- analyzer.py
|   |-- clustering.py
|   |-- document_engine.py
|   |-- document_recognition.py
|   |-- document_service.py
|   |-- document_types.json
|   |-- models/
|   |-- requirements.txt
|   |-- requirements-gpu.txt
|
|-- monitoring/              Observability configuration
|-- docs/                    Technical documentation
|
|-- BUILD-From-Source.cmd
|-- RUN-Source-Build.cmd
|-- SETUP-AI.cmd
|-- SETUP-RAG.cmd
|-- CHECK-OCR.cmd
|-- START-DocNexus.cmd
|-- START-MONITORING.cmd
|-- START-TEMPO.cmd
|-- START-DocNexus-With-Loki.cmd
|-- START-DocNexus-With-Tempo.cmd
|-- .gitignore
|-- README.md
```

Generated runtime files, personal document data, local databases, model binaries, and application logs are excluded from source control.

## 14. Getting Started

### Prerequisites

- Windows 10 or Windows 11
- Java 17 or a compatible newer Java runtime
- Maven
- Node.js and npm compatible with the frontend
- Python compatible with the AI dependencies
- Git
- Tesseract OCR
- Ollama

Recommended hardware:

- 16 GB RAM
- Modern multicore processor
- Dedicated GPU optional
- Sufficient local storage for documents, models, and caches

### Clone the Repository

```powershell
git clone https://github.com/vijrs25/DocNexux.git
cd DocNexux
```

Use a Git version compatible with the repository's SHA-256 object format.

### Build from Source

```powershell
.\BUILD-From-Source.cmd
```

### Configure the AI Engine

```powershell
.\SETUP-AI.cmd
```

### Verify OCR

```powershell
.\CHECK-OCR.cmd
```

### Configure Local AI Models

Install Ollama from:

https://ollama.com/download/windows

Then execute:

```powershell
.\SETUP-RAG.cmd
```

Alternatively, download the models manually:

```powershell
ollama pull qwen2.5:1.5b
ollama pull nomic-embed-text
ollama list
```

### Start the Application

For the source-built application:

```powershell
.\RUN-Source-Build.cmd
```

For a prepared Windows distribution:

```powershell
.\START-DocNexus.cmd
```

Open:

http://127.0.0.1:8765

Automation Dashboard:

http://127.0.0.1:8765/automation.html

The source repository excludes generated runtime binaries and model files. A fresh installation requires building the application and preparing its dependencies. Refer to the included setup scripts and model source information.

## 15. Usage Workflow

1. Select a local document directory.
2. Scan the directory.
3. Open Smart Documents.
4. Analyze documents using OCR and classification.
5. Review extracted metadata and suggested categories.
6. Organize documents using safe copy operations.
7. Open Ask Documents.
8. Build or refresh the retrieval index.
9. Ask questions using natural language.
10. Monitor background jobs and document expiry records.

## 16. Testing Strategy

| Test Category | Scope |
|---|---|
| Unit Testing | Document classification and clustering logic |
| Integration Testing | REST APIs and AI service communication |
| Cache Testing | Embedding persistence and reuse |
| Regression Testing | Navigation and REST parameter binding |
| Performance Testing | Directory scanning and RAG stage timing |
| Security Testing | Local service authorization and sensitive data handling |
| End-to-End Testing | Complete Windows document-processing workflow |

The project is under active development. Comprehensive automated test coverage and complete Windows end-to-end validation remain ongoing.

## 17. Development Roadmap

| Version | Milestone | Status |
|---|---|---|
| 1.0 | Recursive file scanning | Implemented |
| 2.0 | Face recognition and duplicate detection | Implemented |
| 3.0 | Persistent people clustering and corrections | Implemented |
| 4.0 | Document intelligence and OCR | Implemented |
| 4.1 | Detailed document recognition | Implemented |
| 4.2 | Smart folder organization | Implemented |
| 5.0 | Local RAG and application monitoring | Implemented |
| 5.1 | Embedding caching, streaming, and tracing | Implemented |
| 6.0 | Background automation and expiry tracking | Initial implementation |
| 6.0.1 | Navigation and REST binding fixes | Pre-release |
| 6.1 | Folder monitoring and scheduled jobs | Planned |
| 6.2 | Event-driven processing and optional Kafka integration | Planned |
| 7.0 | Encrypted document vault | Planned |
| 8.0 | Docker, Kubernetes, and CI/CD | Planned |

## 18. Future Engineering Goals

- Continuous file-system monitoring.
- Scheduled background processing.
- Windows desktop notifications.
- Automated regression testing.
- GitHub Actions CI/CD.
- Static code analysis.
- Dependency vulnerability scanning.
- Encrypted document storage.
- Hybrid semantic and keyword retrieval.
- Improved document classification.
- Containerized deployment.
- Optional distributed processing.

Future technologies will be introduced according to actual architectural requirements rather than technology count.

## 19. Project Status

**Current Version:** v6.0.1

**Release Status:** Pre-release / Active Development

The core application, document analysis, local RAG, and performance optimization modules have been developed and tested to varying degrees.

Complete Windows regression testing, production security validation, and external monitoring deployment validation remain in progress.

## 20. Author

**Vijay Ratan Singh**

Software Engineer | Java Backend | Full Stack Development | Generative AI

GitHub: https://github.com/vijrs25

Project Repository: https://github.com/vijrs25/DocNexux

## 21. License

Project licensing is pending review.

Third-party libraries and AI models are governed by their respective licenses. Refer to the included model license files and dependency documentation before redistribution.

---

### Engineering Philosophy

Build systems that are intelligent, measurable, maintainable, and respectful of user privacy.

**DocNexus — Turning unstructured files into structured intelligence.
