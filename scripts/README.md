# CacheGuard demo harness

`load_test.py` sends synthetic traffic to a CacheGuard instance already running at `http://localhost:8080`. It supports normal traffic, a rate-limit burst, and repeated login attempts. It never starts the application or runs operating-system commands.

## Windows 11 setup

Start Docker Desktop, then from the repository root run:

```powershell
docker compose up --build -d
Invoke-RestMethod http://localhost:8080/api/health
```

Install Python 3.9 or later from python.org if `py -3 --version` does not work. Install the script dependency:

```powershell
py -3 -m pip install -r scripts/requirements.txt
```

If the Python launcher is unavailable, use `python` in the commands below. Do not use `python3.exe` from the WindowsApps alias.

## Scenarios

Run exactly one mode:

```powershell
py -3 scripts/load_test.py --normal
py -3 scripts/load_test.py --attack
py -3 scripts/load_test.py --stuffing
```

- `--normal` sends a small set of health requests.
- `--attack` sends 600 requests from the same connection address. On a clean 60-second window this should include HTTP 429 responses.
- `--stuffing` sends repeated login attempts for one username with deterministic device IDs, then polls `/api/hotlist` for that account for up to seven seconds. It reports detection only if the API confirms the username is present.

The login request contains a test IP value in its JSON body; this is client-supplied event data, not a verified network address. By default the script does not send `X-Forwarded-For`, and the rate limiter uses the socket's remote address.

To test forwarded-IP handling against a locally running Spring process, configure the immediate local peer as trusted in the same PowerShell session before starting Spring Boot:

```powershell
$env:CACHEGUARD_TRUSTED_PROXIES = "127.0.0.1,::1"
mvn spring-boot:run
```

Then run a scenario with `--spoof-source-ips`. Only configure addresses for proxies you control. Do not trust arbitrary networks or enable this setting for an internet-facing app.

## Options

```powershell
py -3 scripts/load_test.py --help
```

Useful options include `--url`, `--count`, `--delay`, `--timeout`, `--workers`, `--username`, `--wait`, and `--top`. Counts, timeouts, IPs, usernames, and URL format are checked before sending requests. Output includes the HTTP status distribution and actual request failures.

## Tests

```powershell
py -3 -m unittest discover -s scripts -p "test_*.py" -v
```

## Stop and reset the local demo

```powershell
docker compose stop
docker compose start
docker compose down
```

`docker compose down` keeps the named Redis data volume. To delete only this Compose project’s local demo data, use `docker compose down --volumes`. That permanently removes its Redis volume. Never run `FLUSHALL` against a Redis instance that could be shared or used for production.
