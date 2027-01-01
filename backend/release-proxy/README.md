# FENRIR Release Proxy Backend (Zero PAT in APK)

Why this exists: GitHub returns HTTP **404** for private repositories (like `Omega1301/Fenrir-Algiz`) whenever a client calls the API without authentication. Instead of embedding a permanent GitHub PAT inside the Android APK, deploy this tiny zero-dependency Node.js proxy to hold a **read-only fine-grained token (`Contents: Read`)** strictly server-side.

## Endpoints
- `GET /health` — liveness + config check (never prints secret values).
- `GET /catalogue.json` — fetches non-draft releases from `GITHUB_REPO`, preserves `sha256`, `signingCertSha256`, and `versionCode`, and rewrites `apkUrl` to stream through this proxy.
- `GET /releases/:assetId/:filename` — streams allowlisted APK assets from GitHub API with full HTTP `Range` / `206 Partial Content` / `416` resume support.

## Minimum Token Permission
Create a GitHub **Fine-grained Personal Access Token** scoped ONLY to:
- Repository: `Omega1301/Fenrir-Algiz`
- Permission: `Contents: Read-only` (metadata read is included automatically).

## Deploy (e.g. Cloud Run)
```bash
gcloud run deploy fenrir-release-proxy \
  --source backend/release-proxy \
  --region us-east1 \
  --allow-unauthenticated \
  --set-env-vars GITHUB_REPO=Omega1301/Fenrir-Algiz \
  --set-secrets GITHUB_READ_TOKEN=fenrir-github-read-token:latest
```
*(Or deploy the `Dockerfile` on Railway / Render / Fly.io with the same env vars from `.env.example`.)*

## Configure FENRIR Manager
1. Open **FENRIR Manager → Admin → Backend**.
2. Select **Remote Catalogue JSON (HTTPS)**.
3. Enter `https://<your-proxy-host>/catalogue.json`.
4. Tap **Save Backend Settings → Test & Sync Now**.

Every future release published to `Omega1301/Fenrir-Algiz` becomes automatically discoverable and updatable inside FENRIR Manager with zero manual APK handling and zero PAT stored in the APK.

## Local Test
```bash
node --test backend/release-proxy/server.test.mjs
```
