# Krikbuzz Live | Spring Boot backend

A mobile cricket match centre built with Java 21, Spring Boot, Spring JDBC, native WebSockets and a browser client served by the same app. For match `demo`, the simulator waits one second by default after each scheduled delivery finishes. Processing time adds to the interval, so a delayed delivery never triggers a catch-up burst. No external sports feed is needed.

## First run in Cursor on macOS

Start in the backend directory containing pom.xml and mvnw. For the combined app, the root README also provides a one-command start. Go to Terminal → New Terminal. Check the installed JDKs.

```sh
/usr/libexec/java_home -V
```

If 21 is absent, install [Temurin JDK 21 for macOS Apple Silicon](https://adoptium.net/temurin/releases/?arch=aarch64&mode=filter&os=mac&version=21) and reopen Cursor. Use a JDK with the Java compiler. Select 21 and start the application.

```sh
export JAVA_HOME=$(/usr/libexec/java_home -v 21)
"$JAVA_HOME/bin/javac" -version
chmod +x mvnw
./mvnw test
./mvnw spring-boot:run
```

The first run downloads Maven and dependencies. Expect 19 automatic tests and BUILD SUCCESS. Keep the server terminal open. Visit [the match](http://localhost:8080/) twice and compare the # number. Check [health](http://localhost:8080/api/health), [score and next window](http://localhost:8080/api/matches) and [ball history](http://localhost:8080/api/matches/demo/balls?since=0). Use Sign in → New here? Create account. Use synthetic data. Stop with Control+C.

Spring Boot serves the static client directly. The default embedded H2 database is stored in data/krikbuzz.mv.db. No extra npm, Python, Docker or database install is required for local development.

### A second terminal

```sh
export JAVA_HOME=$(/usr/libexec/java_home -v 21)
./mvnw -Dtest=LiveCheck test
```

The explicit live check opens 50 sockets to the running server, measures 12 deliveries per fan (about 12 seconds at the default delay, plus setup and replay), checks every sequence and tests replay against the HTTP history. It estimates clock offset from the lowest of five HTTP round trips. Asymmetric networks can affect estimates. The maximum matters for the one-second requirement. Rerun against your own public host, replacing the example.

```sh
./mvnw -Dtest=LiveCheck -Dbase=https://YOUR-SERVICE.onrender.com test
```

## First exercise

Open Cricket.java and CricketTest.java. In Cursor Ask mode, trace a wide before the first legal ball of an over. Predict the next sequence, total, overs and open prediction window. Compare with the test. Add a new test for a no-ball followed by a dot and run `./mvnw -Dtest=CricketTest test`. Keep a real history of your own changes and disclose AI assistance according to your event's rules.

## Configuration and AI

Copy the local example once. This file is ignored by Git and Cursor indexing. Never post secrets in chat or commit them.

```sh
cp -n local.example.properties local.properties
open -e local.properties
```

| Local setting | Host environment | Purpose |
| --- | --- | --- |
| app.groq-key | GROQ_API_KEY | Private key from [Groq](https://console.groq.com/keys) |
| app.groq-model | GROQ_MODEL | Defaults to `openai/gpt-oss-20b` with strict JSON output for commentary. Verify in [the model list](https://console.groq.com/docs/models) |
| app.ball-interval-ms | APP_BALL_INTERVAL_MS | Fixed delay in milliseconds, default `1000` |
| app.commentary-mode | COMMENTARY_MODE | `cached` by default or `per_ball` |
| app.admin-email | ADMIN_EMAIL | Fresh admin address for first startup |
| app.admin-password | ADMIN_PASSWORD | Unique admin password of 16–128 characters |

Restart after changes. For local use, edit local.properties. For hosting, leave the file out and set dashboard variables. Both admin properties can stay blank. If both are set, the first startup creates an admin in the database. An existing fan can never be promoted by signup. Existing admin passwords are not rotated by changing startup settings. Sign in using the regular login endpoint.

Use this separate, opt-in test with your own key. It consumes up to three calls with synthetic data. The normal test suite uses no model credits.

```sh
./mvnw -Dtest=GroqCheck test
```

- **Commentary.** The committed ball carries an immediate factual line. A Java virtual thread asks Groq to compose calls using valid opening and ending phrases for that delivery. Only bounded index pairs are accepted. Names are filled from the ball. A successful result is stored and sent as a commentary frame keyed by ballSeq. Cached mode reuses model-composed phrases for identical outcomes and conserves quota. For a fresh model request on each delivery choose per_ball, subject to rate limits and failures. With the default delay, automatic deliveries in per-ball mode can approach 60 requests per minute or 86,400 per day before chat and Q&A. Check [provider quotas](https://console.groq.com/docs/rate-limits) and costs. State the chosen mode to reviewers.
- **Ask.** The model identifies a supported lookup and whether to cite a delivery. The server checks the intent against a small English vocabulary and computes all numbers from a saved snapshot. It never uses free-form model statistics or SQL. Unrecognized wording and forecasts are refused. Match top scorer combines both innings unless the question specifies an innings. It excludes extras and reports ties. Other metrics refer to the current innings. Try “Who is the top scorer?”, “What is the run rate?”, “How many sixes?” and “Who will win tomorrow?”.
- **Chat.** The server applies local checks and model moderation before writing or broadcasting. A rejected message returns 422. An accepted message limit of five per rolling ten seconds is checked inside the chat write lock. A separate attempt cap limits model traffic. Moderation can make mistakes. Keep personal information out of messages and questions, which may be sent to Groq when enabled.
- **Failures.** With a blank key, invalid response, timeout or exhausted quota, local rules remain available. An actual model response is marked groq. Local rules are less comprehensive. Demonstrate genuine provider access before claiming the AI requirements.

## Where the code lives

Open src/main/java/in/krikbuzz. The request paths are in ApiController.java. Tests are under src/test/java/in/krikbuzz.

| Class | Purpose |
| --- | --- |
| KrikbuzzApplication | Starts Spring Boot and scheduling |
| Cricket | Immutable state records, scoring, strike, window and points |
| MatchService | Scheduler, one ordered producer, prediction locks and background commentary |
| MatchStore | Parameterized SQL, transactions, replay pages, board and chat history |
| LiveSocket and Room | Plain WebSocket, one bounded queue and one writer per fan |
| AuthService | Salted PBKDF2 password hashes, server-side roles and random bearer sessions |
| ChatService and MatchAI | Moderation, grounded Q&A and bounded model calls |
| src/main/resources/schema.sql | Creates durable tables and indexes |
| src/main/resources/static | Generated React bundle. Edit frontend/src at the project root |

## Contract and examples

All paths below are relative to your origin. M means /api/matches/demo. For authenticated routes use the HTTP header `Authorization: Bearer YOUR_TOKEN`. Sessions expire after 24 hours. The database stores a digest of each random token. The browser uses sessionStorage.

| Method and path | Usage |
| --- | --- |
| GET /api/health | Returns {"status":"ok"} |
| POST /api/auth/signup | {"email":"fan@example.test","password":"unique-test-value","name":"Fan"} |
| POST /api/auth/login | Same email and password. Both endpoints return token and user |
| POST /api/auth/logout | Invalidate this bearer token |
| GET /api/matches | matches[0] contains score, seq, next, recent and AI status |
| GET M/balls?since=42 | All balls with seq greater than 42, in order |
| WS /ws?matchId=demo&since=42 | Raw WebSocket. Only type=ball advances the sequence |
| POST M/predictions | Use innings and over from matches[0].next, optional roundId and bucket 0-5, 6-10 or 11+ |
| GET M/predictions | The fan’s ten most recent predictions |
| GET M/leaderboard | Up to 50 ranked fans, cumulative across rounds |
| GET M/chat | Latest 50 accepted messages |
| POST M/chat | {"text":"Beautiful strike!"} |
| POST M/ask | {"question":"Who is the top scorer?"} returns answer, source and asOf |
| POST M/simulate | Admin only. Adds one delivery without stopping the clock |

In Postman use Body → raw → JSON. After signup, choose Authorization → Bearer Token and paste just the token. Exercise the simulate endpoint without a token (401), with a fan (403) and with a private admin (200). A duplicate or locked prediction returns 409. Blocked text returns 422. Excessive messages return 429.

## Walkthrough

**How replay stays ordered.** A single JVM owns the simulator. MatchService synchronizes subscription and ticks on the same monitor. Subscription registers a bounded per-client queue and captures the latest committed seq. A writer reads the missed rows in ascending pages through that cutoff. Later events wait in the queue. After replay it drains the queue. Slow consumers disconnect and can reconnect by cursor. Only ball messages advance the cursor. The browser requests an optional sync=1 marker, counts missed deliveries for its recap and reloads chat and leaderboard after catching up. It skips duplicates and reconnects on gaps. The snapshot contains at most 60 recent deliveries and the UI displays up to 30 at once. The HTTP endpoint retains full history.

**Cricket and predictions.** Each round lasts two innings of up to five overs. Ten wickets or a completed chase can finish an innings early. Round boundaries reset score and preserve seq. Wides and no-balls add one extra and zero legal balls. This demo omits byes, free hits and bat runs on no-balls. Rate is runs times six divided by legal balls. Only the advertised next window accepts picks. Innings and overs start at 1. The first delivery locks the over, even a wide. A primary key covers fan, round, innings and over. A correct bucket gets 10, adjacent 3 and opposite 0. The final partial over settles at its actual total. Unstarted cancelled overs are void. The ball and resulting awards commit together before broadcast.

**Scaling.** Start by measuring memory per connection, open file limits, p99 and max fan-out lag, queue depth, bandwidth and database writes. At 100,000 fans, 1 kB per delivery at one delivery per second is roughly 100 MB/s before overhead and chat. Move to one elected simulator, multiple socket gateways, durable shared PostgreSQL history indexed by match and sequence, shared rate limits and external AI workers. Redis pub/sub can notify gateways. Durable storage still supplies replay. The starter supports one demo match and one JVM. Additional matches need match IDs throughout keys, queries and room routing.

## Deploy one instance

A Dockerfile is supplied for a [Docker web service on Render](https://render.com/docs/docker). Set the service root to backend. Use one always-on instance, branch main and health path /api/health. The app respects PORT. Serve HTTPS and WSS. Review costs before provisioning. Two alternatives for persistence are available.

1. **H2.** Mount a [persistent disk](https://render.com/docs/disks) at /app/data. Keep the DB variables unset. A sleeping instance with temporary files does not meet the always-live requirement.
2. **PostgreSQL.** Use an empty database and set DB_URL to a JDBC URL such as jdbc:postgresql://HOST:5432/DBNAME?sslmode=require along with DB_USER and DB_PASSWORD. Follow the provider's TLS settings. The PostgreSQL driver is included. Existing H2 records are not automatically migrated.

Verify on a real deployment. Register a test fan, post chat, predict, restart and check login, messages, prediction and increasing seq. Open a signed-out link on mobile data. Run LiveCheck from another connection. Save measured results and limitations. Keep the service active through judging.

## Troubleshooting

- **No pom.xml**. Run pwd and ls. Open the unzipped folder containing pom.xml.
- **Release 21 not supported**. Install the full JDK and check the Java version printed by ./mvnw -v in this terminal.
- **Permission denied**. Use chmod +x mvnw or sh mvnw test.
- **Port 8080 busy**. Stop the earlier instance before restarting. Two processes cannot share this embedded file.
- **Blank offline page**. Load the site once online over HTTPS or localhost and wait for the service worker. Offline mode shows the most recent saved score.
- **AI fallback**. Check local.properties, restart and run the opt-in GroqCheck. Confirm your model and rate limits.

The scorecard works offline. When online, sign in to Ask the Match and type a question or select a suggestion. Multi-instance Redis, push alerts and AI innings summaries are outside this starter.
