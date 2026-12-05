# The backend on the shared virtual machine (manual deploy)

Polylingy's backend and database run on the Google Cloud VM `dictara-main` (project `gen-lang-client-0721625814`, zone `europe-west4-a`, e2-small, 2 GB), next to Dictara. Dictara is never touched: it has its own folder (`~/dictara`), its own Compose project (`dictara`) and its own CI. A CI deploy for Polylingy, made like Dictara's, is planned and not built (`docs/server-and-sync.md`).

## What is where

| What | Where |
|---|---|
| Folder | `~/polylingy` (files: `docker-compose.yml`, `server/Dockerfile`, `server/build/libs/server.jar`, `.env`) |
| Compose project | `polylingy`: containers `polylingy-backend-1` (the Spring Boot server) and `polylingy-db-1` (`postgres:16`), volumes `polylingy_dbdata`, `polylingy_files` |
| Public address | **`https://polylingy.com`**: Cloudflare (domain bought and DNS there, record A `@` → the VM, **Proxied**, SSL mode **Full (strict)**) → Caddy on the VM (a `polylingy.com` block in `/etc/caddy/Caddyfile` passing to `localhost:18080`, its own Let's Encrypt certificate; a backup of the file is `Caddyfile.bak-2026-12-06`) → the backend |
| Firewall | nothing of its own: the backend listens only on `127.0.0.1:18080` (`POLYLINGY_BIND=127.0.0.1`), and only Caddy reaches it. The temporary rule `polylingy-backend-18080` and the tag `polylingy-backend` were removed on 2026-12-06 |
| Settings | `~/polylingy/.env` on the VM, mode 600: `POLYLINGY_DB_USER`, `POLYLINGY_DB_PASSWORD` (generated there, kept nowhere else), `POLYLINGY_PORT=18080`, `POLYLINGY_BIND=127.0.0.1`, `POLYLINGY_DEV_LOGIN=false`, `POLYLINGY_GOOGLE_CLIENT_ID` |
| Memory limits | backend 384 MB, db 128 MB, no swap beyond the limit, `restart: unless-stopped` (the compose file); measured: about 150 MB and 45 MB at rest |

Ports used by Dictara on the host: 22, 80, 443, 2019, 3000, 3100, 5432, 8080, 9090, 9091, 9100, 20201, 20202, 5355. Polylingy takes 18080 (below the range 32768–60999 that Linux uses for outgoing connections) and publishes its database only on `127.0.0.1:55432`.

## Update (by hand)

Never build with Gradle on the VM: it needs more memory than Dictara leaves. Build here, copy, restart there.

```powershell
./gradlew :server:bootJar
$z = '--zone','europe-west4-a','--project','gen-lang-client-0721625814','--quiet'
gcloud compute scp docker-compose.yml dictara-main:polylingy/docker-compose.yml @z
gcloud compute scp server/Dockerfile dictara-main:polylingy/server/Dockerfile @z
gcloud compute scp server/build/libs/server.jar dictara-main:polylingy/server/build/libs/server.jar @z
gcloud compute ssh dictara-main @z --command 'cd ~/polylingy && docker compose up -d --build'
```

Check: `https://polylingy.com/api/v1/health` answers `{"status":"ok",…}`, and `free -m` on the VM still shows memory available.

The app runs against it with `scripts/relaunch.ps1 -Server https://polylingy.com` (or `./gradlew :app:run -PpolylingyServer=…`, or `-Dpolylingy.server=…`). The installed app still has no server address.

## Things to keep in mind

- **The domain** `polylingy.com` is bought at Cloudflare (like `dictary.app` for Dictara; renew it yearly, auto-renew on). To change the Caddyfile: `sudo caddy validate --config /etc/caddy/Caddyfile`, then `sudo systemctl reload caddy`, never `restart` (it serves Dictara too). A new DNS record can be seen late on a home router that cached the earlier "no such name"; public resolvers (1.1.1.1, 8.8.8.8) and a phone on mobile data show the truth.
- **Dictara's CI prunes Docker** (`docker system prune -f`, `docker builder prune -af`) after each deploy. Polylingy's containers are always running, so they are safe, but images and stopped containers of Polylingy are not. Do not stop them for long.
- **Memory is tight** (about 680 MB available after the backend started, 850 MB of swap in use by Dictara already). Look at `free -m` and `docker stats` after any change. If it gets worse, Dictara's monitoring (Loki, Promtail, Prometheus, node-exporter, about 160 MB) is the first thing to stop, and then a bigger machine.
- **No backups yet** (no snapshot schedule, no dump): step I3b in `docs/server-and-sync.md`.
- Google sign-in is on the server: `POLYLINGY_GOOGLE_CLIENT_ID` is the same OAuth client as the app's (`docs/server-and-sync.md`).
