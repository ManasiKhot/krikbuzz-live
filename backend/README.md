# Krikbuzz Live backend

**[Open the live demo on Railway](https://krikbuzz-live-production-fb38300f.up.railway.app/)** · [Project overview](../README.md) · [REST API](../README.md#rest-api)

The Java 21 Spring Boot service runs the simulated match, persists each delivery and streams committed events to fans. It serves the compiled React app, REST endpoints and raw WebSocket from one origin.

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

## Request and event flow

```mermaid
flowchart LR
    Timer[Fixed-delay scheduler] --> Match[MatchService]
    Admin[Admin simulation request] --> Match
    Pick[Fan prediction] --> Match
    Match -->|Validate and write| Store[MatchStore]
    Store -->|JDBC transaction| DB[(PostgreSQL)]
    Match -->|After commit| Room[Room]
    Match -->|Virtual thread| AI[MatchAI]
    AI -->|Validated commentary| Store
    AI -->|Later commentary frame| Room
    DB -->|Missed balls in sequence| WS[LiveSocket writer]
    Room -->|Queued frames| WS
    WS --> Fan[Browser]
```

[MatchService](src/main/java/in/krikbuzz/MatchService.java) uses a fixed delay of 1,000 ms by default. The delay begins when the scheduled method returns, so time spent saving a delivery adds to the interval. A manual admin delivery is independent of this delay. Each round has two innings of up to five overs each. Ten wickets or a completed chase can end an innings early.

## Database design

[Schema definition](src/main/resources/schema.sql) · [JDBC queries and transactions](src/main/java/in/krikbuzz/MatchStore.java)

| Table | Key and relationships | Purpose |
| --- | --- | --- |
| `fans` | Primary key `id`, unique email | Display name, salted PBKDF2 hash and server-assigned role |
| `sessions` | Primary key `digest`, foreign key `fan_id` | Token digest and expiry. Each fan can have multiple sessions |
| `balls` | Primary key `seq`, index on `(round_id, seq)` | Serialized delivery and score snapshot for replay and restart |
| `picks` | Primary key `(fan_id, round_id, innings, over_no)`, foreign key `fan_id` | Bucket, actual runs, awarded points and cancellation flag |
| `messages` | Primary key `id`, foreign key `fan_id`, index on `(fan_id, sent)` | Accepted chat and rolling message counts |

### Prediction locking and settlement

1. Read `next` from `GET /api/matches`. Send the round, innings and over with one bucket of `0-5`, `6-10` or `11+`.
2. The same server lock serializes window checks, inserts and deliveries. The first event closes that over, including a wide or no-ball. The database rejects concurrent duplicates through the primary key. A locked or duplicate pick returns HTTP 409.
3. At over completion, the server inserts the ball and settles predictions in one transaction. The exact bucket earns 10 points, an adjacent bucket 3 and the opposite bucket 0. A final partial over settles at its actual total. Unstarted cancelled overs are void.
4. After commit the server publishes the ball and refreshed leaderboard. Rankings sum settled points across rounds. Open picks have null points and do not contribute.

## WebSocket replay

Connect to `/ws?matchId=demo&since=42` with the latest contiguous delivery sequence. The browser adds `&sync=1`. This is a raw WebSocket protocol.

- **Subscribe.** Under the simulator lock, register the fan and record the committed cutoff. New live frames enter a bounded queue while the writer reads missed deliveries in ascending pages of up to 128.
- **Catch up.** With synchronization enabled, the server sends `caught_up` with `through` equal to the cutoff before draining queued frames. The browser checks that value, refreshes chat and rankings and displays a recap.
- **Advance.** Only a contiguous `ball` advances the browser cursor. A wide or no-ball increments the sequence without consuming a legal ball. Commentary uses `ballSeq`. Chat and leaderboard updates never advance the cursor.
- **Recover.** Ignore duplicates and reconnect on a gap. A cursor ahead of the server produces a `reset` for synchronized clients, prompting a new snapshot. If a fan’s 256-frame queue fills, the server disconnects that fan so other clients can continue.

The [browser client](../frontend/src/useMatch.ts) retries from 600 ms up to 8 seconds. The [service worker](../frontend/public/sw.js) caches public assets only. Offline reloads show the last locally saved score until replay restores live state.

## AI and chat safety

[MatchAI](src/main/java/in/krikbuzz/MatchAI.java) runs commentary after the ball has been published. GPT-OSS commentary requests use strict JSON output, low reasoning effort and a 1,024-token completion budget. The server accepts only valid pairs of opening and ending indices for that outcome. Cached mode reuses those choices and inserts the current names on each delivery. Failed generation leaves the immediate factual commentary intact.

Ask the Match supports typed questions and suggestions. The server checks the proposed lookup against its supported English vocabulary and calculates the answer from saved deliveries. Top scorer combines both innings unless an innings is specified, excludes extras and reports ties. Other metrics refer to the current innings. Predictions about future results are refused.

Chat passes through local checks and optional model moderation before storage or broadcast. A blocked message returns HTTP 422. The server counts accepted messages inside the write lock and returns HTTP 429 after five per fan in a rolling ten-second window. The count survives restart because it uses stored timestamps. Separate in-memory attempt limits protect provider quota.

Without a key, or when the provider fails, local rules remain available. They cover fewer cases. Moderation can produce false positives and misses. When enabled, the provider may receive questions and chat text. Keep personal data out of both.

## Railway deployment

The production app uses a Railway web service built from the [Dockerfile](Dockerfile) and a Railway PostgreSQL database. Local development defaults to file-backed H2. The application stores production records in PostgreSQL independently of the container filesystem.

1. From the repository root, run `(cd frontend && npm ci && npm run build)`. Include the generated `backend/src/main/resources/static` files in the build source.
2. Set the Railway application root to `backend`. The Docker build uses a Java 21 JDK to package the JAR and a Java 21 runtime to run it as a non-root user. Keep one active application instance because every instance owns a simulator.
3. Connect the PostgreSQL service through Railway variables. Construct `DB_URL` in JDBC format, for example `jdbc:postgresql://<host>:<port>/<database>`. Supply the username and password separately. A plain `postgresql://` connection string cannot be passed unchanged to the JDBC driver.
4. Use `/api/health` for liveness. Check `/api/matches` for a progressing sequence and verify WSS upgrades on `/ws`. After replacement, confirm that login, chat, predictions and sequence continuity survive.

| Railway variable | Meaning |
| --- | --- |
| `PORT` | Railway-provided HTTP port, default 8080 locally |
| `DB_URL`, `DB_USER`, `DB_PASSWORD` | PostgreSQL JDBC URL and credentials from the database service |
| `APP_BALL_INTERVAL_MS` | Delay after a scheduled delivery, default 1000 ms |
| `ADMIN_EMAIL`, `ADMIN_PASSWORD` | Optional initial admin. Set both or neither. Use a new address and a unique 16–128 character password |
| `GROQ_API_KEY`, `GROQ_MODEL` | Optional server-side provider key and model override. Default model is `openai/gpt-oss-20b` |
| `COMMENTARY_MODE` | Defaults to `cached`. The `per_ball` option can consume quota on every delivery |

Use Railway variables for secrets and keep `local.properties` out of Git and Docker. Changing the bootstrap password does not rotate an existing admin password. The database user needs permission to create tables and indexes. Switching from H2 does not migrate data. Monitor history growth, back up PostgreSQL and test restores.

## Run and verify

From the repository root, run `sh start.sh` with JDK 21 installed. The bundled UI opens at [localhost:8080](http://localhost:8080/). For the commands below, work in `backend`.

```sh
sh mvnw test
```

The regular suite uses isolated H2 data and local rules. It tests authentication, replay, scoring, concurrent picks, chat limits, commentary validation and recovery after a database restart. Live provider and hosted PostgreSQL checks are separate.

With the local service already running, use a separate terminal for the 50-client check.

```sh
sh mvnw -Dtest=LiveCheck test
```

[LiveCheck](src/test/java/in/krikbuzz/LiveCheck.java) accepts `-Dbase=https://<authorized-host>` for remote checks. It estimates clock offset from the shortest of five HTTP round trips, verifies sequence continuity and compares reconnect replay against HTTP history. Network asymmetry can affect latency estimates. The 125-interval timing sample was a separate measurement.

The optional `GroqCheck` uses real provider quota. It is excluded from the regular suite. See the [REST contract](../README.md#rest-api) for request bodies, access requirements and response codes.

## Scaling plan

**Target for future testing: 100,000 concurrent fans.** The current single-process implementation has been measured with 50 concurrent clients. One 1 kB event per second for 100,000 fans would generate about 100 MB/s of payload before protocol overhead, chat and replay.

1. **Protect the write order.** Elect one simulator per match and prevent a former leader from writing after failover. Route predictions through the same owner to preserve the lock boundary. Keep ball insertion and settlement atomic.
2. **Distribute delivery.** Publish committed sequences through a transactional outbox to a broker. Split sockets across gateways behind a WebSocket-capable load balancer. Each gateway should distribute a single event to its local subscribers and recover gaps from PostgreSQL.
3. **Control reconnect load.** Keep bounded per-client queues, add randomized reconnect delays and cache recent replay pages. Monitor queue depth, memory per socket, open files, bandwidth and database reads.
4. **Isolate expensive work.** Share rate limits across gateways, move model calls to bounded workers and cache rankings after settlement. Keep moderation ahead of message publication.
5. **Validate capacity in stages.** Increase concurrent clients gradually, measure p95, p99 and maximum delivery delay, and test slow readers, mass reconnects and simulator failover. Check for duplicate sequences and double awards at each stage.
