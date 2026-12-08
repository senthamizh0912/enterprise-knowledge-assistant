# Enterprise Knowledge Assistant

A secure **RAG (Retrieval-Augmented Generation)** backend that lets users upload their own documents (PDF, TXT, Markdown) and ask questions about them in plain English. Answers are grounded in the retrieved document text and come with **source citations**, so every answer can be checked.

Built with **Java 21, Spring Boot, Spring AI, PostgreSQL + PGVector**, and runs fully on free, local tools (Ollama) — with an optional Google Gemini profile for faster answers.

![CI](https://github.com/senthamizh0912/enterprise-knowledge-assistant/actions/workflows/ci.yml/badge.svg)

---

## The problem

Employees spend a lot of time digging through PDFs, policies and manuals. A general-purpose LLM can't help, because it has never seen those private documents and will guess.

This project fixes that with RAG: it finds the most relevant parts of *your* documents first, then asks the model to answer **only from that text**. If the answer isn't in the documents, it says so instead of inventing one.

---

## Features

- **Authentication** — registration and login with BCrypt-hashed passwords and stateless JWT tokens
- **Roles** — `USER` and `ADMIN`, enforced with Spring Security
- **Per-user document ownership** — users can only see, search and delete their own documents
- **Document upload** — PDF, TXT and Markdown, validated for type and size (10 MB limit)
- **Ingestion pipeline** — text extraction (PDFBox), line-preserving chunking with overlap, embeddings, storage in PGVector
- **RAG chat** — semantic search scoped to the user's documents, grounded prompt, answer + citations
- **Precise citations** — a `SourceSelector` step keeps only the chunks the answer actually used (typically 1–2 instead of 5)
- **Streaming answers** — Server-Sent Events (SSE) endpoint
- **Chat history** — every question, answer and its sources are saved
- **Simple web frontend** — served by Spring Boot at `/index.html`
- **Production hardening** — rate limiting, `prod` profile with Swagger toggle, security-event logging (unsuccessful logins, invalid JWTs, access denied), consistent JSON error responses
- **Evaluation harness** — a fixed question set to measure answer quality (see [Evaluation](#evaluation))
- **Docker Compose** setup and **GitHub Actions CI**

---

## Tech stack

| Area | Tools |
|------|-------|
| Language & framework | Java 21, Spring Boot 4, Maven |
| AI | Spring AI 2.x, Ollama (`llama3.2` chat, `nomic-embed-text` embeddings), optional Google Gemini |
| Database | PostgreSQL with the PGVector extension (Spring AI `PgVectorStore`, 768-dim vectors) |
| Security | Spring Security, JWT, BCrypt |
| Documents | Apache PDFBox 3 |
| API docs | springdoc-openapi (Swagger UI) |
| Testing | JUnit 5, Mockito, MockMvc |
| DevOps | Docker, Docker Compose, GitHub Actions, Spring Boot Actuator |

---

## Architecture

```text
Client (frontend / Swagger / curl)
        |
        v
  JWT filter + rate limiter
        |
        v
  Controllers  ->  Services  ->  Repositories / Vector store  ->  PostgreSQL + PGVector
                       |
                       +-------->  Spring AI  ->  LLM + embedding model (Ollama or Gemini)
```

**Ingestion flow (on upload)**

```text
Upload -> validate type/size -> extract text (per page) -> split into overlapping chunks
       -> generate embeddings -> store chunks + vectors + metadata (owner, document, page)
       -> mark document INGESTED
```

**Chat flow (on question)**

```text
Question -> validate -> embed question -> similarity search (top 5, threshold, only this user's documents)
         -> order chunks by position in document -> build grounded prompt -> LLM
         -> select sources actually used -> save to history -> return answer + citations
```

Prompt-injection protection: system instructions and user content are kept in separate messages, and the model is told to answer only from the provided context.

---

## API endpoints

| Method | Endpoint | Access | Description |
|--------|----------|--------|-------------|
| POST | `/api/v1/auth/register` | Public | Create an account |
| POST | `/api/v1/auth/login` | Public | Get a JWT access token |
| GET | `/api/v1/users/me` | User | Current user profile |
| POST | `/api/v1/documents/upload` | User | Upload and ingest a document |
| GET | `/api/v1/documents` | User | List your documents |
| GET | `/api/v1/documents/{id}` | User | Document details |
| DELETE | `/api/v1/documents/{id}` | User | Delete a document and its vectors |
| POST | `/api/v1/chat` | User | Ask a question, get answer + sources |
| POST | `/api/v1/chat/stream` | User | Same, streamed with SSE |
| GET | `/actuator/health` | Public | Health check |
| GET | `/swagger-ui/index.html` | Public (toggle in prod) | Interactive API docs |

### Example: ask a question

```http
POST /api/v1/chat
Authorization: Bearer <access-token>
Content-Type: application/json

{
  "question": "How long does a refund take for a credit card payment?"
}
```

```json
{
  "success": true,
  "message": "Answer generated",
  "data": {
    "answer": "Refunds to a credit card take 3–5 business days after the return is processed.",
    "sources": [
      { "documentTitle": "Amazon Return Policy", "chunkIndex": 2 }
    ]
  }
}
```

If the information isn't in the user's documents, the answer is:
`"I could not find this information in the available documents."`

---

## Running locally

### Prerequisites

- Java 21
- Docker Desktop
- [Ollama](https://ollama.com) (free, runs models on your own machine)
- Git

Maven does not need to be installed — the project includes the Maven wrapper (`./mvnw`, or `mvnw.cmd` on Windows).

### 1. Clone the repository

```bash
git clone https://github.com/senthamizh0912/enterprise-knowledge-assistant.git
cd enterprise-knowledge-assistant
```

### 2. Pull the local models

```bash
ollama pull llama3.2
ollama pull nomic-embed-text
```

### 3. Create a `.env` file in the project root

```env
DB_NAME=knowledge
DB_USERNAME=admin
DB_PASSWORD=change-me
JWT_SECRET=replace-with-a-long-random-secret-at-least-32-characters
# Optional, only for the Gemini profiles:
GEMINI_API_KEY=your-google-ai-studio-key
```

`.env` is listed in `.gitignore` — never commit it.

### 4a. Run everything with Docker Compose

```bash
docker compose up --build
```

This starts the PostgreSQL + PGVector database and the app on port 8080. Ollama keeps running on your machine.

### 4b. Or run the database in Docker and the app from your IDE

```bash
docker compose up -d db
./mvnw spring-boot:run
```

### 5. Open the app

- Frontend: http://localhost:8080/index.html
- Swagger UI: http://localhost:8080/swagger-ui/index.html
- Health: http://localhost:8080/actuator/health

### Using Google Gemini instead of Ollama (optional)

| Profile | Chat model | Embeddings |
|---------|-----------|------------|
| *(default)* | Ollama `llama3.2` | Ollama `nomic-embed-text` |
| `gemini-chat` | Gemini Flash Lite | Ollama `nomic-embed-text` |
| `gemini` | Gemini | Gemini embeddings |

```bash
SPRING_PROFILES_ACTIVE=gemini-chat ./mvnw spring-boot:run
```

Gemini has a free tier through Google AI Studio. Switching the **embedding** model means existing documents must be re-uploaded, because vectors from different models can't be compared.

---

## Evaluation

Answer quality is measured with a small evaluation harness (`eval/EvalRunner.java`) against a real return-policy document.

- `eval/questions-v1.txt` — 27 questions covering tables (refund timelines), exceptions, return windows, fees and "not in the document" cases
- `eval/questions-heldout.txt` — 10 questions kept aside and run only once, to check the tuning didn't just overfit the main set

| Setup | Main set | Held-out set |
|-------|----------|--------------|
| Baseline, `llama3.2` (local) | 16/25 | — |
| After chunking, retrieval and prompt tuning, `llama3.2` | 23/27 | — |
| Same pipeline, Gemini 3.5 Flash Lite chat (~1 s/answer) | 25–26 / 26 | 9/10 |

The biggest improvements came from line-preserving chunking (keeps table rows together), sorting PDF text by position, returning retrieved chunks in document order, and a temperature of 0.

---

## Testing

```bash
./mvnw test
```

58 tests covering text extraction, chunking, ingestion, retrieval, the chat service, security rules (public vs. protected endpoints, ownership checks), controllers (MockMvc) and static page access.

CI runs the full test suite and builds the Docker image on every push via GitHub Actions.

---

## Project structure

```text
enterprise-knowledge-assistant/
├── .github/workflows/        # GitHub Actions CI
├── eval/                     # Evaluation runner and question sets
├── src/
│   ├── main/
│   │   ├── java/com/example/knowledge_assistant/
│   │   │   ├── ai/           # Ingestion, retrieval, prompt building, source selection
│   │   │   ├── config/       # Security, OpenAPI, retrieval settings
│   │   │   ├── controller/   # REST endpoints
│   │   │   ├── dto/          # Request and response objects
│   │   │   ├── exception/    # Global exception handler and custom exceptions
│   │   │   ├── model/        # JPA entities (User, Document, ChatMessage)
│   │   │   ├── repository/   # Spring Data repositories
│   │   │   ├── security/     # JWT service, JWT filter, rate limiting
│   │   │   ├── service/      # Business logic
│   │   │   └── util/         # Text extraction and chunking helpers
│   │   └── resources/
│   │       ├── static/       # Frontend (index.html, styles.css, app.js)
│   │       └── application*.yml
│   └── test/                 # Unit and integration tests
├── Dockerfile
├── docker-compose.yml
└── pom.xml
```

---

## Security

- Passwords hashed with BCrypt; login responses take the same time whether or not the email exists
- Stateless JWT authentication; secret read from an environment variable
- Every document query and every vector search is filtered by the owner's user ID
- File type and size validated before processing
- Rate limiting on the API
- Security events logged: unsuccessful logins, invalid tokens, access denied, unauthenticated requests
- No secrets in source control — all sensitive values come from environment variables

---

## Future improvements

- OCR for scanned PDFs
- DOCX and Excel ingestion
- Hybrid search (keyword + vector)
- Answer feedback buttons feeding back into the evaluation set
- Admin dashboard and audit logs
- Live cloud deployment

---

## Author

**Senthamizh** — B.Tech Computer Science Engineering, Manakula Vinayagar Institute of Technology, Puducherry

GitHub: [senthamizh0912](https://github.com/senthamizh0912)

## License

MIT