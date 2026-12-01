# CacheGuard

CacheGuard is a local security demo built with Java 25, Spring Boot 3.5, Redis Stack, and a React dashboard. It demonstrates Redis-backed sliding-window rate limiting and a sample login-risk pipeline. The built React dashboard is served by Spring Boot at `http://localhost:8080/`; the legacy `/dashboard.html` URL redirects to the current console.

This is a learning/demo project. Its in-memory credential map is not production authentication, the CAPTCHA response is only an unverified challenge signal, and its risk signals are examples rather than a complete security product.

## Architecture

```mermaid
flowchart LR
  Browser -->|React dashboard| App[Spring Boot :8080]
  App -->|Lua rate limit, counters, streams, sorted set| Redis[(Redis Stack :6379)]
  Console[React source in console/] -->|pnpm build integrates static assets| App
  Harness[Python demo script] --> App
```

- `RateLimiterFilter` applies an atomic Redis Lua sliding window to `/api` routes, grouping paths with usernames into route buckets.
- `LoginEventService` stores demo login events in Redis Streams, device IDs in per-user HyperLogLogs, and repeat-credential fingerprints in a Redis Bloom Filter.
- Each login stream is approximate-trimmed to 10,000 events; API reads return at most 100 newest events and worker reads at most 100 new events per user per poll.
- `StreamConsumerWorker` scans login events and updates per-user scores in the Redis `risk:hotlist` sorted set. If a Bloom Filter command fails, the event is still recorded and that event receives no repeat-credential points.
- Redis Stack is required because the demo uses Bloom Filter commands. HyperLogLog counts are estimates, not exact device totals.
- The dashboard reads cumulative counters, the risk hotlist, and recent events from the API. It does not invent historical traffic data or Redis topology measurements.

## Run with Docker on Windows 11

Install Docker Desktop with its Linux container engine enabled. In PowerShell, from the repository folder:

```powershell
docker compose up --build -d
docker compose ps
Invoke-RestMethod http://localhost:8080/api/health
```

Open [http://localhost:8080/](http://localhost:8080/). Redis Stack is available on `localhost:6379`; RedisInsight is available on `http://localhost:8001/`.

Redis data is stored in a named local Docker volume. Stop and restart without deleting it:

```powershell
docker compose stop
docker compose start
```

Stop and remove containers while keeping data:

```powershell
docker compose down
```

Reset only this local demo's data by removing its named volume:

```powershell
docker compose down --volumes
```

The last command deletes the demo's Redis data. Never run `FLUSHALL` against a Redis instance that might be shared or used for production.

## Run locally with Spring Boot

Install Java 25, Maven, Node.js 22, Corepack/pnpm, Docker Desktop, and Python 3.9 or later. Start Redis Stack:

```powershell
docker compose up -d redis
```

Build the React app and integrate its current hashed bundles into Spring Boot's static resources, then start the service:

```powershell
corepack pnpm@10.4.1 install --frozen-lockfile
corepack pnpm@10.4.1 --dir console run build
mvn spring-boot:run
```

For frontend-only development, run `corepack pnpm@10.4.1 --dir console dev`; Vite proxies `/api` to `http://localhost:8080`. Set `CACHEGUARD_API_TARGET` to change that development proxy target.

## Rate limit and proxy settings

| Environment variable | Default | Meaning |
| --- | ---: | --- |
| `CACHEGUARD_RATE_LIMIT_MAX_REQUESTS` | `200` | Allowed requests in one window |
| `CACHEGUARD_RATE_LIMIT_WINDOW_SECONDS` | `60` | Sliding-window length |
| `CACHEGUARD_TRUSTED_PROXIES` | empty | Exact immediate peer IPs allowed to supply `X-Forwarded-For` |
| `REDIS_HOST` | `localhost` | Redis hostname |
| `REDIS_PORT` | `6379` | Redis port |
| `REDIS_TIMEOUT` | `2000ms` | Redis command timeout |

Forwarded addresses are ignored unless the socket's immediate peer exactly matches a configured trusted proxy. When Redis is unavailable, API requests fail closed with HTTP 503. Do not trust arbitrary networks or enable forwarded-IP trust on an internet-facing instance without a controlled proxy.

## Demo login and risk signals

The sample login endpoint accepts `username`, `password`, and optional `ip` and `deviceId` values. It uses hardcoded demonstration accounts in source code; account details are intentionally omitted here. This is not production authentication.

The login route checks the current score before checking the demo credentials. At `allowScoreMax` (default `30`) it returns `requiresCaptcha: true`; this project has no challenge-verification endpoint, so that response does not prove a user solved a CAPTCHA. At `captchaScoreMax` (default `60`) it returns HTTP 403. For each event, the worker adds `deviceSpikePoints` (default `25`) when the event's recorded approximate device count exceeds `deviceCountThreshold` (default `3`), and `repeatedCredentialPoints` (default `15`) when that exact username/password fingerprint was already seen. The event score and worker cursor update atomically. Thresholds and weights are validated in `src/main/resources/application.yml`.

The Bloom Filter only records whether a username/password pair was seen before in this demo. A repeated pair is not evidence that the password is compromised, and a Bloom Filter can report false positives. The credential fingerprint is a plain SHA-256 digest, which is vulnerable to guessing if Redis data is exposed. Do not use real passwords with this demo.

## API

| Method and path | Response |
| --- | --- |
| `GET /api/health` | `OK` when Redis responds to `PING` |
| `GET /api/stats` | `totalRequests`, `blockedCount`, `rateLimitedCount`, `riskBlockedCount`, `flaggedCount`, `hotlistSize` |
| `GET /api/hotlist?top=10` | `{ count, entries: [{ username, score }] }` |
| `GET /api/risk/{username}` | `{ username, score }` |
| `GET /api/events/{username}?limit=20` | `{ username, count, events }` newest first |
| `POST /api/login` | Demo login result, challenge signal, or HTTP 403 risk block |

`/api/stats` counters are cumulative Redis counters. `blockedCount` remains the aggregate for compatibility; `rateLimitedCount` and `riskBlockedCount` split new HTTP 429 and risk-gate rejections. Those split counters begin at zero when introduced and do not classify older aggregate blocks. The API does not provide traffic history, Redis latency/topology, or scored reasons for a hotlist entry; the dashboard labels these unavailable.

## Python demo scenarios

Install `requests` and run a mode from the repository root:

```powershell
py -3 -m pip install -r scripts/requirements.txt
py -3 scripts/load_test.py --normal
py -3 scripts/load_test.py --attack
py -3 scripts/load_test.py --stuffing
```

See [scripts/README.md](scripts/README.md) for Windows setup, optional trusted-proxy IP simulation, options, and reset instructions. `py -3` is preferred on Windows; `python` also works if it points to the intended interpreter.

## Tests and builds

```powershell
mvn test
mvn package
corepack pnpm@10.4.1 --dir console run check
corepack pnpm@10.4.1 --dir console run build
py -3 -m unittest discover -s scripts -p "test_*.py" -v
docker compose config
```

The Docker build runs the same frontend build and embeds its generated static resources. The production assets in `src/main/resources/static` are generated by the frontend build; do not copy hashed bundles by hand.

## Known limitations

- Demo credentials are hardcoded; there is no production authentication, session handling, or verified CAPTCHA flow.
- The login event `ip` field comes from the request body and is client-claimed. Network identity for rate limiting comes from the socket unless a configured proxy is trusted.
- A stream retains at most approximately 10,000 events per username. Extreme bursts above worker capacity can trim events before they are scored; the event system is a bounded demo pipeline, not a durable audit log.
- Bloom Filter detections are probabilistic and the SHA-256 credential fingerprint is not suitable for protecting real passwords.
- HyperLogLog is approximate; current worker scoring and per-user state need careful limits before this pattern is used beyond a local demo.
- Counters are cumulative and Redis-backed. There are no time-series traffic metrics or Redis topology measurements.
- Redis Stack is a required dependency; a plain Redis image does not provide the Bloom Filter module commands.
- The usage guide PDF in `docs/` is supplemental to this README and documents the current Windows demo workflow.
