# Krikbuzz Live

A real-time cricket match centre built for the India AI Open AccioJob competition. Follow a simulated five-over match, predict the next over, chat with other fans and ask questions about recorded deliveries. Open the app in two tabs to watch the same score update live. By default, the simulator waits one second after each delivery finishes before starting the next. Slow deliveries won’t trigger a burst of catch-up balls.

## Features

- **Live scorecard and commentary** with a ball-by-ball feed, highlights and a recap after reconnecting. Wides and no-balls advance the event sequence without consuming a legal ball.
- **Predictions** for one of three run ranges per fan per over. The first delivery locks the over, including a wide. Exact, adjacent and opposite ranges earn 10, 3 and 0 points. Rankings accumulate across rounds.
- **Fan chat** with moderation and a rolling limit of five accepted messages per fan every ten seconds.
- **Ask the Match** accepts typed questions and suggestions. Try “Who is the top scorer?” or “How many sixes?”
- **Accounts** use salted PBKDF2 password hashes, server-assigned roles and 24-hour bearer sessions. Only admins can manually add a delivery.
- **Offline scorecard** shows the last public score saved on the device after an online visit over HTTPS or localhost. Live updates and submissions require connectivity.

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

## AI implementation and limits

Leave `GROQ_API_KEY` unset for local rules. With a provider configured, commentary runs after the delivery commits. The model selects bounded phrase combinations. The server fills in match facts. Cached mode reuses selections, while per-ball mode can consume quota on every delivery.

For questions, the server validates supported English intents and calculates the answer from a recorded match snapshot. Forecasts and unsupported questions are refused. Local checks also filter chat. Moderation can miss abuse or reject harmless text. Provider failures fall back to limited local rules. When enabled, questions and chat may be sent to the provider. Avoid personal data.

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

## Production checklist

Build the frontend first. Use `backend` as the Docker context and run **one application instance**. Each process starts its own simulator. Avoid overlapping instances during rollouts.

```sh
docker build -t krikbuzz-live:local backend
```

| Environment variable | Purpose |
| --- | --- |
| `APP_BALL_INTERVAL_MS` | Delay between automatic deliveries in milliseconds (default `1000`) |
| `PORT` | HTTP listener, default 8080 |
| `DB_URL`, `DB_USER`, `DB_PASSWORD` | JDBC connection settings. Defaults use local H2 |
| `ADMIN_EMAIL`, `ADMIN_PASSWORD` | Optional initial admin, set both or neither. Use a fresh email and a unique 16–128 character password. Changing the variables does not rotate an existing password |
| `GROQ_API_KEY`, `GROQ_MODEL` | Optional server-side key. The model defaults to `openai/gpt-oss-20b` |
| `COMMENTARY_MODE` | `cached` by default or `per_ball` |

- **Storage:** For H2, mount a persistent volume at `/app/data` writable by UID/GID 10001. Container-local files can disappear on replacement. Alternatively, configure managed PostgreSQL with a TLS-enabled JDBC URL, separate credentials and permission to create tables and indexes. Switching databases does not migrate existing records.
- **Recovery:** Back up the database and test restoration. Monitor disk growth because delivery history accumulates. Verify login, picks, chat and sequence continuity after a restart.
- **Network:** Terminate HTTPS at a trusted proxy, sanitize forwarded headers and enable WebSocket upgrades on `/ws`. Use `/api/health` for liveness and verify database access separately with `/api/matches`.
- **Secrets:** Use the host's secret manager. Keep private files, database copies and bearer tokens outside Git and the image. Review staged changes before publishing.
- **Validation:** Test the final host with two browsers and the 50-client check. Verify provider behavior separately only when authorized.

See the [backend guide](backend/README.md) for API examples, cricket rules and scaling considerations.
