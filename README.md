# Krikbuzz Live

**[Open the live demo on Railway](https://krikbuzz-live-production-fb38300f.up.railway.app/)** · [Backend guide](backend/README.md) · [Verification results](#verification-results)

**India AI Open · AccioJob**

Krikbuzz Live is a real-time cricket match centre for a simulated five-over match. Each delivery updates the score, commentary and prediction window for everyone watching. When a fan reconnects, the app replays the balls they missed before resuming live updates.

Open the demo in two tabs and compare the delivery numbers. Sign in to predict the next over, join chat or ask who leads the scoring. To try offline mode, load the scorecard online first, disconnect and reload. The saved score stays visible until the app reconnects.

## Verification results

Results for [commit `b2b17bd`](https://github.com/ManasiKhot/krikbuzz-live/commit/b2b17bdbd0915c8553afe98528275fe7e6b05dce).

| Check | Recorded result |
| --- | ---: |
| Concurrent WebSocket clients on Railway | 50 |
| Ordered deliveries received, 12 per client | 600/600 |
| Maximum estimated delivery latency | 534.1 ms |
| Maximum observed simulator interval across 125 intervals | 1.153 seconds |
| Regular backend tests passed | 19/19 |

The latency estimate measures delivery to a client. The simulator interval measures the time between consecutive balls. These are separate measurements from a specific run. They do not guarantee the same performance under different network conditions or higher load.

## Features

- **Live scorecard and commentary** with a ball-by-ball feed, highlights and a recap after reconnecting. Wides and no-balls advance the event sequence without consuming a legal ball.
- **Predictions** for one of three run ranges per fan per over. The first delivery locks the over, including a wide. Exact, adjacent and opposite ranges earn 10, 3 and 0 points. Rankings accumulate across rounds.
- **Fan chat** with moderation and a rolling limit of five accepted messages per fan every ten seconds.
- **Ask the Match** accepts typed questions and suggestions. Try “Who is the top scorer?” or “How many sixes?”
- **Accounts** use salted PBKDF2 password hashes, server-assigned roles and 24-hour bearer sessions. Only admins can manually add a delivery.
- **Offline scorecard** shows the last public score saved on the device after an online visit over HTTPS or localhost. Live updates and submissions require connectivity.

## Technology stack

| Layer | Technologies |
| --- | --- |
| Browser | React 19, TypeScript, Tailwind CSS, Vite, Lucide, service worker |
| Application | Java 21, Spring Boot, Spring JDBC, REST, raw WebSockets |
| Storage | PostgreSQL on Railway, file-backed H2 locally, isolated H2 for tests |
| AI | Groq with `openai/gpt-oss-20b` by default, backed by local rules |
| Build and hosting | Maven Wrapper, Docker, Railway |

## Architecture

```mermaid
flowchart TD
    UI[React · TypeScript · Tailwind CSS] -->|HTTP JSON| API[Spring Boot REST API]
    API --> Match[MatchService]
    Clock[One simulator] --> Match
    Match -->|Ball and awards in one transaction| DB[(H2 or PostgreSQL)]
    API -->|Accounts, chat and history via JDBC| DB
    Match -->|After commit| Room[WebSocket room]
    DB -->|Ordered replay| Writer[Per-client writer]
    Room -->|Queued live frames| Writer
    Writer -->|Raw WebSocket| UI
    API --> Rules[MatchAI and local rules]
    Match -->|Background commentary| Rules
    Rules -. Optional .-> Provider[Groq]
```

Java 21 and Spring Boot serve the API, WebSocket and compiled React client from one origin. Vite bundles the frontend. Edit [frontend/src](frontend/src) and keep the generated [static assets](backend/src/main/resources/static) in Git because the Docker build uses only the backend directory.

The simulator waits one second by default after each scheduled delivery finishes. A slow delivery therefore delays the next one without triggering a burst of catch-up balls. The server commits the delivery and any prediction awards before broadcasting. AI commentary can arrive later without holding up the score.

## Database design and prediction locking

PostgreSQL stores fans, sessions, deliveries, predictions and chat. The [schema](backend/src/main/resources/schema.sql) uses the same five tables locally. A global sequence number orders deliveries across rounds. The leaderboard is calculated from settled predictions.

Only the window advertised by `matches[0].next` accepts a prediction. The simulator and prediction endpoint share a lock, so the first delivery closes that over even when it is a wide or no-ball. A composite primary key prevents duplicate picks for the same fan, round, innings and over. See the [table relationships and settlement rules](backend/README.md#database-design).

## Run locally

Install a JDK 21. The Maven Wrapper downloads build dependencies on first use. From the project root with the bundled client:

```sh
sh start.sh
```

Visit [the match](http://localhost:8080/) and [health endpoint](http://localhost:8080/api/health). Stop with Ctrl+C. Local defaults use file-backed H2 under `backend/data`. No provider key is required. Use a fresh checkout without private overrides for local-only operation.

For UI development, install Node.js 22.12+ and npm. With Spring running on port 8080, use a second terminal:

```sh
cd frontend
npm ci
npm run dev
```

[Vite on port 5173](http://localhost:5173) forwards `/api` and `/ws` to Spring. Before packaging, run `npm run build` in `frontend` to type-check and refresh the bundled client. Restart Spring to see the new assets.

## REST API

Use JSON for request bodies. In the table, `M` means `/api/matches/demo`. Signed-in routes require `Authorization: Bearer <token>`. The browser keeps the token in session storage. The server stores its digest.

| Method | Path | Access | Request or result |
| --- | --- | --- | --- |
| GET | `/api/health` | Public | `{"status":"ok"}` for process health |
| GET | `/api/matches` | Public | Current score, sequence, recent balls and next prediction window |
| POST | `/api/auth/signup` | Public | Send name, email and password. Returns a fan and token |
| POST | `/api/auth/login` | Public | Send email and password. Returns user and token |
| POST | `/api/auth/logout` | Signed in | Invalidates the current token |
| GET | `M/balls?since=42` | Public | All deliveries after sequence 42 in ascending order |
| POST | `M/predictions` | Signed in | Copy `matches[0].next` and add a bucket of `0-5`, `6-10` or `11+` |
| GET | `M/predictions` | Signed in | Your last ten picks |
| GET | `M/leaderboard` | Public | Top 50 fans across rounds |
| GET | `M/chat` | Public | Latest 50 accepted messages |
| POST | `M/chat` | Signed in | `{"text":"Great shot!"}` |
| POST | `M/ask` | Signed in | `{"question":"Run rate?"}` returns answer, source and asOf |
| POST | `M/simulate` | Admin | Adds one delivery while the simulator continues |

Common errors include 401 for invalid sessions, 403 for insufficient permissions, 409 for duplicate or locked picks, 422 for invalid or blocked content and 429 for rate limits.

## WebSocket replay and reconnection

1. Read `matches[0].seq` from the snapshot. Open a raw WebSocket at `/ws?matchId=demo&since=42`, replacing 42 with that cursor. The React client adds `&sync=1` for synchronization markers. Use WSS over HTTPS.
2. The server registers the connection and captures a committed cutoff under the same lock. It replays missing deliveries through that cutoff while queueing newer frames.
3. **Only an ordered ball advances the cursor.** Ignore duplicate sequences. Reconnect on a gap using the last contiguous sequence. Commentary refers to `ballSeq`. Chat and leaderboard frames leave the cursor unchanged.
4. With synchronization enabled, verify `caught_up.through` against the cursor and refresh chat and rankings. A `reset` means the client is ahead of the server and must fetch a fresh snapshot. Reconnect delays start at 600 ms and double up to 8 seconds.

## AI grounding, moderation and offline access

- **Commentary.** Groq selects pairs of phrase indices using a strict JSON schema for GPT-OSS. Java validates the indices and supplies the player names and delivery facts. Cached mode reuses selections for the same outcome. If the provider fails, the original factual line remains available.
- **Ask the Match.** The model suggests a supported lookup. The server checks it against the question and calculates the answer from recorded balls. The response identifies its source and the last delivery considered. Unsupported questions and forecasts are refused.
- **Moderation.** Local abuse checks run before optional Groq moderation. Rejected messages never reach chat history or the live room. When the provider is unavailable, local rules provide narrower coverage. Moderation can make mistakes. Questions and messages may reach Groq when enabled, so avoid personal information.
- **Offline PWA.** The service worker caches public app assets. The browser stores the last public score separately in local storage. The saved score can be stale. Chat, predictions and questions require a connection.

## Build and test

Run from the project root:

```sh
(cd frontend && npm ci && npm run check && npm run build)
(cd backend && sh mvnw test && sh mvnw -DskipTests package)
```

The regular suite uses isolated H2 data and local rules. It covers scoring, authentication, concurrent predictions, chat limits, ordered replay and reopening a temporary database. The separate 50-client check requires a running server on port 8080:

```sh
(cd backend && sh mvnw -Dtest=LiveCheck test)
```

For the Chrome smoke test, install Chrome and run the following in a **fresh checkout** with no local overrides or provider credentials. This creates a synthetic fan in a disposable database. Run the two commands in separate terminals from the root.

```sh
(cd backend && PORT=18764 DB_URL='jdbc:h2:mem:qa;MODE=PostgreSQL;DATABASE_TO_LOWER=TRUE' sh mvnw spring-boot:run)
```

```sh
npm install --prefix backend/target/browser playwright-core
NODE_PATH="$PWD/backend/target/browser/node_modules" node frontend/qa.cjs
```

## Railway deployment

The live demo runs a Dockerized Spring Boot service on Railway with PostgreSQL. The [Dockerfile](backend/Dockerfile) packages the compiled React client and Java application together. Railway serves HTTPS and the client connects over WSS on the same host.

Build the frontend before packaging. Use `backend` as the Docker build context and keep one active simulator. The [Railway configuration guide](backend/README.md#railway-deployment) covers database variables, health checks and recovery.

## Scaling to 100,000 fans

**Proposed design.** The measured deployment served 50 concurrent WebSocket clients. At 100,000 fans, a 1 kB frame sent once per second would require about 100 MB/s of outbound payload before chat, TLS and protocol overhead.

Keep one authoritative simulator and distribute committed events to multiple WebSocket gateways. Each gateway would send events to its own clients and use durable history to recover gaps. Shared rate limits, separate AI workers and staged load tests would be needed before claiming this capacity. See the [scaling plan](backend/README.md#scaling-plan).

## Current limitations

The app simulates one match at a time. It has no external sports feed. The simplified rules omit byes, free hits and bat runs on no-balls. Sessions and match data persist in the database, but live connections, commentary selections and parts of rate limiting are local to one process. Running independent replicas today would start competing simulators.
