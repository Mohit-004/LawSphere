# LawSphere

LawSphere is planned as an offline-first Indian legal research and document assistant. The first release will use retrieval-augmented generation (RAG); an ontology and knowledge-graph extension is reserved for a later version.

## Current milestone: Phase 2 RAG foundation

The current implementation establishes the local Python API boundary, SQLite metadata storage, local Ollama detection/model listing, a JavaFX status dashboard, Windows packaging scripts, and ingestion for pasted text plus PDF, DOCX, and TXT files with offset-tracked chunks. Scanned PDF pages can use optional local Tesseract OCR. Stored chunks can be embedded and searched locally, and a first grounded answer endpoint returns its retrieved source passages alongside the answer.

### Run the API

The model listing endpoint reports whether the configured embedding and chat models are installed. The desktop overview shows an `ollama pull` command when a required model is missing.

From `ai-engine/`, create and activate a virtual environment, then install the pinned dependencies:

```powershell
python -m venv .venv
.\.venv\Scripts\Activate.ps1
python -m pip install -r requirements.txt
uvicorn app.main:app --host 127.0.0.1 --port 8000
```

The service binds to loopback by default. Visit `http://127.0.0.1:8000/docs` for the local API schema. Startup creates `local-data/database/lawsphere.db`; set `LAWSPHERE_DATABASE_PATH` to use another local path. `GET /api/v1/system/status` reports API, SQLite, and Ollama availability. `GET /api/v1/models` lists models already installed in Ollama. Configure the local Ollama endpoint with `LAWSPHERE_OLLAMA_BASE_URL`; checks time out quickly and report unavailable when the service cannot be reached.

### Ingest plain text

`POST /api/v1/documents/text` stores a title, optional source reference, normalized text, and overlapping chunks in the local SQLite database. Each chunk records its offsets in the stored text for later source references. Requests accept up to 2 million characters. For example:

Chunking defaults to 1,200 characters with 160 characters of overlap. Set `LAWSPHERE_CHUNK_SIZE` and `LAWSPHERE_CHUNK_OVERLAP` to tune future ingests; overlap must be smaller than the chunk size. Existing documents are not re-chunked when these settings change.

```powershell
$body = @{
    title = "Sample legal source"
    source = "Manual import"
    content = "Paste source text here. Paragraphs and line breaks are retained."
} | ConvertTo-Json
Invoke-RestMethod -Uri "http://127.0.0.1:8000/api/v1/documents/text" `
    -Method Post -ContentType "application/json" -Body $body
Invoke-RestMethod -Uri "http://127.0.0.1:8000/api/v1/documents"
```

PDF, DOCX, and UTF-8 TXT files can be submitted as multipart uploads to `POST /api/v1/documents/upload` (20 MB maximum). The original file is saved under the local `documents/` data folder; extracted text and chunks go into SQLite. Text files are decoded as UTF-8 (an optional UTF-8 BOM is accepted). PDF chunk metadata includes its page number. Password-protected PDFs are rejected. Pages without embedded text use local Tesseract OCR when it is installed; PyMuPDF invokes Tesseract for OCR ([OCR API documentation](https://pymupdf.readthedocs.io/en/latest/page.html#Page.get_textpage_ocr)). Install Tesseract and the desired language data separately; the default language is English (`eng`). Set `LAWSPHERE_OCR_LANGUAGE` for another installed language, `LAWSPHERE_OCR_DPI` to adjust resolution, and `LAWSPHERE_OCR_TESSDATA_PATH` if the language data directory is not auto-detected. Set `LAWSPHERE_OCR_ENABLED=false` to disable OCR. An optional HTTP/HTTPS source URL can be attached during upload or text ingestion; it is kept as local metadata, included in retrieved citations and Markdown exports, and is not fetched automatically. For a manual upload, use the interactive form at `http://127.0.0.1:8000/docs`, or run:

```powershell
curl.exe -F "file=@C:\path\to\document.pdf" `
    -F "title=Imported legal document" `
    -F "source=Manual import" `
    http://127.0.0.1:8000/api/v1/documents/upload
```

PyMuPDF is dual-licensed under AGPL-3.0 or a commercial license; review its [license terms](https://pypi.org/project/pymupdf/) before distributing a packaged build.

### Embed and index stored chunks

Install Ollama separately and pull the default embedding model once while online: `ollama pull embeddinggemma`. Embedding requests then run against the configured local Ollama endpoint. The API uses Ollama's local batch embedding interface and stores vectors and citation metadata with Qdrant's persistent local client ([Ollama embedding API](https://docs.ollama.com/capabilities/embeddings), [Qdrant Python client](https://pypi.org/project/qdrant-client/)). No model is downloaded automatically. To index a previously ingested document, send `POST /api/v1/documents/{document_id}/index`; the ID is returned by the text/upload endpoints. By default vector files are in `ai-engine/local-data/vectors`, or `%LOCALAPPDATA%\LawSphere\vectors` when launched by the desktop app. Override with `LAWSPHERE_VECTOR_STORE_PATH`.

```powershell
$documentId = "<id returned by the ingest request>"
Invoke-RestMethod -Uri "http://127.0.0.1:8000/api/v1/documents/$documentId/index" -Method Post
```

### Search indexed chunks

Send a question or search phrase to `POST /api/v1/search`. Results include ranked text excerpts, similarity scores, document titles, source references, and page/offset metadata for citations. Include an optional `document_id` in the JSON body to limit retrieval to one source. Only indexed chunks are searched; an empty result list means no chunks are indexed yet for the configured embedding model. For example:

```powershell
$body = @{ query = "What does the source say about bail?"; limit = 5 } | ConvertTo-Json
# Optionally add document_id = $documentId to restrict this search to one source.
Invoke-RestMethod -Uri "http://127.0.0.1:8000/api/v1/search" `
    -Method Post -ContentType "application/json" -Body $body
```

### Ask from indexed sources

Pull the default local chat model with `ollama pull llama3.2` (or set `LAWSPHERE_CHAT_MODEL` to another installed Ollama model). `POST /api/v1/search/ask` retrieves relevant indexed passages, sends the question and excerpts to Ollama's local chat API, and returns the answer with the retrieved passages in `sources`. Include the optional `document_id` field to restrict an answer to one source. The prompt asks the model to cite source markers such as `[S1]`, avoid unsupported claims, and say when the indexed material is insufficient. The API warns when markers are missing or point outside the returned source list. This check does not assess whether factual claims are actually supported, so review answers against the excerpts; this is research assistance, not legal advice. Chat uses Ollama's local `/api/chat` endpoint ([Ollama chat API](https://docs.ollama.com/api/chat)).

```powershell
$body = @{ query = "What do the indexed materials say about bail?"; limit = 5 } | ConvertTo-Json
Invoke-RestMethod -Uri "http://127.0.0.1:8000/api/v1/search/ask" `
    -Method Post -ContentType "application/json" -Body $body
```

### JavaFX desktop shell

Install Python 3.11 or later, Java 21, and Maven. From the project folder, prepare the Python environment with the setup script. The script installs it in `%LOCALAPPDATA%\LawSphere\python-env` on Windows. Then launch the dashboard from `desktop-app/`. It starts the local API if needed, checks service and Ollama readiness on a background thread, and lists installed models. Use the **Library** tab to upload PDF/DOCX/TXT files or paste plain text, inspect stored documents, index their chunks, or delete a document. The list shows the last embedding model used for each source, so documents indexed with a different configured model are marked for reindexing. Documents indexed before model status was added may need one reindex operation to record their model. The Ask source selector only offers documents indexed with the current embedding model. Deletion asks for confirmation, removes local metadata and vectors, and deletes the stored original when accessible. The **Ask** tab sends questions to the local grounded-answer endpoint, optionally scoped to a selected document, and displays the answer with retrieved source excerpts. Save a completed answer and its citation excerpts as a Markdown report from the Ask tab. Closing the window stops only the backend process started by this application. Managed runs keep the database and logs under `%LOCALAPPDATA%\LawSphere`.

```powershell
.\scripts\setup-python.ps1
Set-Location .\desktop-app
mvn javafx:run
```

Set `LAWSPHERE_PYTHON_EXECUTABLE` if you need to select a different Python executable. Set `LAWSPHERE_PROJECT_ROOT` when launching from outside the project folders.

### Build a Windows package

Run packaging on 64-bit Windows with Java 21, Maven, and WiX Toolset 3.x on `PATH` for `.exe` or `.msi` installers. An app image can be built without WiX. The bundle contains the Java runtime, desktop app, and Python source. Install Python and prepare its environment separately with the included setup script; Ollama and AI models are also installed separately. Generated packages go under `packaging/build/`.

```powershell
.\packaging\package-windows.ps1
# or create an MSI / app image:
.\packaging\package-windows.ps1 -PackageType msi
.\packaging\package-windows.ps1 -PackageType app-image
```

Application data is stored under `%LOCALAPPDATA%\LawSphere` and remains outside the installed files when the app is uninstalled.

## Roadmap

- [x] Phase 1, slice 1: local API skeleton, environment settings, status response contract
- [x] Phase 1, slice 2: local SQLite initialization
- [x] Phase 1, slice 3: local Ollama connectivity and installed-model listing
- [x] Phase 1, slice 4: Java HTTP client for Python API status and model endpoints
- [x] Phase 1, slice 5: Java-managed local Python service startup and shutdown
- [x] Phase 1, slice 6: JavaFX dashboard for local service and model status
- [x] Phase 1, slice 7: Python environment setup script and startup recovery guidance
- [x] Packaging preparation: Windows EXE/MSI and app-image build script added
- [ ] Build and verify the Windows installer on a Windows packaging machine
- [x] Phase 2, slice 1: normalized plain-text storage and offset-tracked chunks
- [x] Phase 2, slice 2: PDF/DOCX upload and local text extraction
- [x] Phase 2, slice 3: local Ollama chunk embeddings and persistent Qdrant indexing
- [x] Phase 2, slice 4: semantic search with ranked chunk and citation metadata
- [x] Phase 2, slice 5: local grounded answer generation with returned source excerpts
- [x] Phase 2, slice 6: optional local OCR fallback for scanned PDF pages
- [x] Phase 2, slice 7: missing and out-of-range answer citation marker warnings
- [x] Phase 2, slice 8: configurable chunk size and overlap for new ingests
- [ ] Phase 2: answer quality evaluation
- [x] Desktop UI slice 1: ask from indexed sources and inspect retrieved citations
- [x] Desktop UI slice 2: PDF/DOCX upload, library listing, and document indexing
- [x] Desktop UI slice 3: paste and ingest plain text sources
- [x] Desktop UI slice 4: scope semantic search and answers to one document
- [x] Desktop UI slice 5: confirm and delete a document with its local vectors
- [x] Desktop UI slice 6: export a grounded answer and source excerpts as Markdown
- [x] Desktop UI slice 7: show configured Ollama model readiness and install commands
- [x] Desktop UI slice 8: upload UTF-8 TXT source files
- [x] Desktop UI slice 9: show indexing state for the configured embedding model
- [x] Desktop UI slice 10: show the last embedding model used and identify documents needing reindexing
- [x] Desktop UI slice 11: display a legal research and source verification notice with answers
- [x] Phase 3, slice 1: preserve manually supplied HTTP/HTTPS source URLs in document metadata and citations
- [ ] Phase 3 onward: authoritative Indian legal sources, document management improvements, packaging
- [ ] Version 2: ontology and knowledge-graph extension after Version 1 is functional

## Privacy direction

The API binds to `127.0.0.1` by default. Legal documents, prompts, and embeddings are intended to remain local. Do not add external AI services or transmit user content outside the device.
