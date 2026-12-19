# The backend on the shared virtual machine (manual deploy)

Polylingy's backend and database run on the Google Cloud VM `dictara-main` (project `gen-lang-client-0721625814`, zone `europe-west4-a`, e2-small, 2 GB), next to Dictara. Dictara is never touched: it has its own folder (`~/dictara`), its own Compose project (`dictara`) and its own CI. Polylingy has its own CI deploy, made like Dictara's (below).

## What is where

| What | Where |
|---|---|
| Folder | `/home/polylingy-ci/polylingy`: only `docker-compose.yml` and `.env`; the image comes from `ghcr.io/pyatkinmv/polylingy/backend`. The folder of the first manual deploy (`~/polylingy` of `pyatk`) was removed on 2026-12-06 |
| Compose project | `polylingy`: containers `polylingy-backend-1` (the Spring Boot server) and `polylingy-db-1` (`postgres:16`), volumes `polylingy_dbdata`, `polylingy_files` (the files of courses until the bucket below takes them over) |
| Files of courses | bucket `gen-lang-client-0721625814-polylingy` (europe-west4, uniform access, public access prevented, soft delete 7 days): `courses/<slug>/v<N>.zip`, one whole archive per version (D39). Reached with a service account of its own, `polylingy-files`, which may touch this bucket only; its JSON key is in `.env` as `POLYLINGY_FILES_GCS_KEY`, the bucket's name as `POLYLINGY_FILES_BUCKET`. Without the bucket the server writes to the volume |
| Public address | **`https://polylingy.com`**: Cloudflare (domain bought and DNS there, record A `@` → the VM, **Proxied**, SSL mode **Full (strict)**) → Caddy on the VM (a `polylingy.com` block in `/etc/caddy/Caddyfile` passing to `localhost:18080`, its own Let's Encrypt certificate) → the backend |
| Firewall | nothing of its own: the backend listens only on `127.0.0.1:18080` (`POLYLINGY_BIND=127.0.0.1`), and only Caddy reaches it. The temporary rule `polylingy-backend-18080` and the tag `polylingy-backend` were removed on 2026-12-06 |
| Settings | `~/polylingy/.env` on the VM, mode 600: `POLYLINGY_DB_USER`, `POLYLINGY_DB_PASSWORD` (generated there, kept nowhere else), `POLYLINGY_PORT=18080`, `POLYLINGY_BIND=127.0.0.1`, `POLYLINGY_DEV_LOGIN=false`, `POLYLINGY_GOOGLE_CLIENT_ID`, `POLYLINGY_FILES_BUCKET`, `POLYLINGY_FILES_GCS_KEY` (the key as one line of JSON in single quotes) |
| Memory limits | backend 384 MB, db 128 MB, no swap beyond the limit, `restart: unless-stopped` (the compose file); measured: about 150 MB and 45 MB at rest |

Ports used by Dictara on the host: 22, 80, 443, 2019, 3000, 3100, 5432, 8080, 9090, 9091, 9100, 20201, 20202, 5355. Polylingy takes 18080 (below the range 32768–60999 that Linux uses for outgoing connections) and publishes its database only on `127.0.0.1:55432`.

## Automatic deploy (GitHub Actions)

`.github/workflows/ci.yml`: every push to `master` runs the tests (`test`); then `build-image` builds `:server:bootJar` and pushes the image to `ghcr.io/pyatkinmv/polylingy/backend` (tags `latest` and the commit) when the server or what it depends on changed; then `deploy` goes by SSH to the VM as the user **`polylingy-ci`** (group `docker`, no sudo, its own key), downloads `docker-compose.yml` of that commit, logs in to ghcr with the job's token, `docker compose pull backend && up -d backend`, logs out, waits for `/api/v1/health` and prunes dangling images. The database container is not touched. Secrets of the repository: `SSH_HOST`, `SSH_USER`, `SSH_PRIVATE_KEY` (the key is only for this user; to revoke it delete its line in `/home/polylingy-ci/.ssh/authorized_keys`). A change of `.env` is still made by hand on the VM. `:server:checkDeploy` (version against `docs/released-app-version`) is not part of the gate yet.

## Publishing courses to the catalog

Publishing is a right of the account's role (D44): `users.role` is `user` by default (no rights) or `admin` (`roles.permissions` = `{"publish": true, "ai": true}`: publish any course, delete a course from the catalog, add a topic, use the AI). Roles are given by hand. After the person signs in once (the app or `./gradlew :client:signIn -Pserver=https://polylingy.com`), on the VM:

```
docker compose exec -T db psql -U "$POLYLINGY_DB_USER" polylingy -c "UPDATE users SET role = 'admin' WHERE id = (SELECT user_id FROM user_identities WHERE email = '<the person's e-mail>')"
```

To take the rights away, set `role = 'user'`. The owner of a course (`courses.owner_user_id`) is only a record of who first published it; an admin publishes any course whoever that is. A new right is one row: `UPDATE roles SET permissions = permissions || '{"<right>": true}'::jsonb WHERE name = 'admin'` (and the code that asks for it).

The server takes a course of up to 400 MB and holds none of it in memory (it goes to a temporary file, is read as a stream and sent to the bucket from a file). Cloudflare, which polylingy.com is behind, refuses a request over 100 MB (413 from Cloudflare, tested 2026-12-06): a bigger course is sent to the server directly by adding `--resolve polylingy.com:443:<the IP of the VM>` to the curl command (the certificate of the VM is for polylingy.com).

Then `curl -X PUT https://polylingy.com/api/v1/publish -H "Authorization: Bearer $(cat publisher-session.txt)" --data-binary @course.zip`. The session of `signIn` is a device named "curl" in the app's list; ending it there (or "sign out everywhere") ends publishing too.

## AI topic drafts (once, then by hand)

The server asks Gemini for a draft of a topic about a text the learner selected (`POST /api/v1/ai/topic-drafts`, D41). Three things are done by hand on the VM, none of them by a migration:

1. The key: `POLYLINGY_AI_KEY=<a Gemini API key>` in `~/polylingy/.env` (mode 600); use a key of its own, with a spending limit set in the Google console, not the one the picture scripts use. Optional: `POLYLINGY_AI_DAILY_LIMIT` (20 per person), `POLYLINGY_AI_GLOBAL_DAILY_LIMIT` (200), `POLYLINGY_AI_RETENTION_DAYS` (30). Then `docker compose up -d backend`. Without a key the operation answers 502 `ai-unavailable`.
2. A person may use the AI by the right `ai` of their role (today only `admin` has it; see "Publishing courses to the catalog" for how a role is given).

3. The presets live in the table `ai_presets`; the text of a preset (`prompt`) is put in and changed there by hand (never in a migration or in the repository). One row: `slug` (what the app sends), `title`, `description`, `prompt`, `model` (for example `gemini-3.5-flash`), `thinking_budget` (1024; `NULL` lets the model decide, `0` switches thinking off), `enabled`. To change the text without writing it in a shell, put it in a file and use `psql -v prompt="$(cat prompt.md)"` with `UPDATE ai_presets SET prompt = :'prompt' WHERE slug = '...'`.

A copy of the first preset (`grammar`: the text and its settings) is kept outside the repository, on the author's computer, in `Documents/polylingy-private/ai-presets/` (`grammar.md`, `grammar.meta.txt`); the database is the only other place the text lives, so change it in both.

Every request is a row of `ai_requests` (who, when, preset, tokens, time, and the texts of the request and of the answer). The texts are emptied after 30 days (every night at 04:00 UTC and when the server starts); the rows stay. The privacy page says so.

## The bucket for the files of courses (once)

From a machine with `gcloud` (the project is the one above). The key is created here, goes into `.env` on the VM and is deleted here.

```
gcloud storage buckets create gs://gen-lang-client-0721625814-polylingy --location=europe-west4 --uniform-bucket-level-access --public-access-prevention
gcloud iam service-accounts create polylingy-files --display-name="Polylingy files"
gcloud storage buckets add-iam-policy-binding gs://gen-lang-client-0721625814-polylingy --member=serviceAccount:polylingy-files@gen-lang-client-0721625814.iam.gserviceaccount.com --role=roles/storage.objectAdmin
gcloud iam service-accounts keys create polylingy-files-key.json --iam-account=polylingy-files@gen-lang-client-0721625814.iam.gserviceaccount.com
```

Then in `~/polylingy/.env` on the VM (mode 600): `POLYLINGY_FILES_BUCKET=gen-lang-client-0721625814-polylingy` and `POLYLINGY_FILES_GCS_KEY='<the key file as one line>'`; `docker compose up -d backend`. The archives published before this existed (`courses/<id>/latest.zip` in the volume) were copied once to `courses/<slug>/v<N>.zip` in the bucket and their `file_key` was set in the database (2026-12-06); a new course needs nothing of this.

## Update (by hand, if CI is not available)

The files are in `/home/polylingy-ci/polylingy` (copy them there with `sudo`); the Compose project is `polylingy`, so the containers and volumes are the same.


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

The app runs against it with `scripts/relaunch.ps1 -Server https://polylingy.com` (or `./gradlew :app:run -PpolylingyServer=…`, or `-Dpolylingy.server=…`). The installed app talks to `https://polylingy.com` by itself (`PUBLIC_SERVER` in `Main.kt`, since 0.9.0).

## Things to keep in mind

- **The domain** `polylingy.com` is bought at Cloudflare (like `dictary.app` for Dictara; renew it yearly, auto-renew on). To change the Caddyfile: `sudo caddy validate --config /etc/caddy/Caddyfile`, then `sudo systemctl reload caddy`, never `restart` (it serves Dictara too). A new DNS record can be seen late on a home router that cached the earlier "no such name"; public resolvers (1.1.1.1, 8.8.8.8) and a phone on mobile data show the truth.
- **Dictara's CI prunes Docker** (`docker system prune -f`, `docker builder prune -af`) after each deploy. Polylingy's containers are always running, so they are safe, but images and stopped containers of Polylingy are not. Do not stop them for long.
- **Memory is tight** (about 680 MB available after the backend started, 850 MB of swap in use by Dictara already). Look at `free -m` and `docker stats` after any change. If it gets worse, Dictara's monitoring (Loki, Promtail, Prometheus, node-exporter, about 160 MB) is the first thing to stop, and then a bigger machine.
- **No backups yet** (no snapshot schedule, no dump): step I3b in `docs/server-and-sync.md`.
- Google sign-in is on the server: `POLYLINGY_GOOGLE_CLIENT_ID` is the same OAuth client as the app's (`docs/server-and-sync.md`).
