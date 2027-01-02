# FENRIR Release Proxy Backend (Zero PAT in APK)

Why this exists: GitHub returns HTTP **404** for private repositories (like `Omega1301/JARVIS`) whenever a client calls the API without authentication. Instead of embedding a permanent GitHub PAT inside the Android APK, deploy this tiny zero-dependency Node.js proxy to hold a **read-only fine-grained token (`Contents: Read`)** strictly server-side.

## Endpoints
- `GET /health` — liveness + config check (never prints secret values).
- `GET /catalogue.json` — fetches non-draft releases from `GITHUB_REPO`, preserves `sha256`, `signingCertSha256`, and `versionCode`, and rewrites `apkUrl` to stream through this proxy.
- `GET /releases/:assetId/:filename` — streams allowlisted APK assets from GitHub API with full HTTP `Range` / `206 Partial Content` / `416` resume support.

## Minimum Token Permission
Create a GitHub **Fine-grained Personal Access Token** scoped ONLY to:
- Repository: `Omega1301/JARVIS`
- Permission: `Contents: Read-only` (metadata read is included automatically).

## Deploy Option 1 — Render Free Tier (Recommended Blueprint)
A ready-to-use `render.yaml` Blueprint is included at the repository root.
1. Open Render Dashboard → **New → Blueprint** → connect `Omega1301/Fenrir` (branch `rewrite`).
2. Render creates web service `jarvis-release-proxy` (`plan: free`, Docker, health check `/health`).
3. Set `GITHUB_READ_TOKEN` (fine-grained PAT, `Contents: Read-only` only on `Omega1301/JARVIS`) in Render Environment Variables. No proxy API key is required: the service exposes read-only release assets from this fixed repository and does not permit arbitrary asset proxying.
4. Once live, verify:
   - `curl https://<your-render-host>.onrender.com/health`
   - `curl https://<your-render-host>.onrender.com/catalogue.json`
   - `curl -H "Range: bytes=0-1023" -I https://<your-render-host>.onrender.com/releases/<assetId>/<apkName>`

## Deploy Option 2 — Cloud Run
```bash
gcloud run deploy jarvis-release-proxy \
  --source backend/release-proxy \
  --region us-east1 \
  --allow-unauthenticated \
  --set-env-vars GITHUB_REPO=Omega1301/JARVIS \
  --set-secrets GITHUB_READ_TOKEN=fenrir-github-read-token:latest
```

## Configure FENRIR Manager
1. Open **FENRIR Manager → Admin → Backend**.
2. Select **Remote Catalogue JSON (HTTPS)**.
3. Enter `https://<your-proxy-host>/catalogue.json`.
4. Tap **Save Backend Settings → Test & Sync Now**.

Every future release published to `Omega1301/JARVIS` becomes discoverable and updatable inside FENRIR Manager. The proxy keeps the GitHub PAT server-side; the Manager's proxy bearer key is entered in Admin → Backend and stored using Android Keystore.

## Local Test
```bash
node --test backend/release-proxy/server.test.mjs
```
