import http from "node:http";
import { Readable } from "node:stream";

/**
 * FENRIR Manager — Minimal Zero-PAT Release Proxy Backend
 *
 * Keeps a read-only GitHub credential (GITHUB_READ_TOKEN, Contents: Read) strictly
 * server-side so private repositories (like Omega1301/Fenrir-Algiz) can be discovered
 * and updated by FENRIR Manager without ever embedding a PAT inside the Android APK.
 *
 * Endpoints:
 *   GET /health
 *   GET /catalogue.json
 *   GET /releases/:assetId/:filename   (streams APK bytes + forwards HTTP Range / 206 / 416)
 */

export function createReleaseProxyServer(options = {}) {
  const githubRepo = (options.githubRepo ?? process.env.GITHUB_REPO ?? "Omega1301/Fenrir-Algiz").trim();
  const githubToken = (options.githubToken ?? process.env.GITHUB_READ_TOKEN ?? "").trim();
  const githubApiBase = (options.githubApiBase ?? process.env.GITHUB_API_BASE ?? "https://api.github.com").replace(/\/+$/, "");
  const proxyApiKey = (options.proxyApiKey ?? process.env.PROXY_API_KEY ?? "").trim();
  const publicBaseUrl = (options.publicBaseUrl ?? process.env.PUBLIC_BASE_URL ?? "").replace(/\/+$/, "");
  const cacheTtlMs = Number(options.cacheTtlMs ?? process.env.CACHE_TTL_MS ?? 60_000);
  const fetchImpl = options.fetchImpl ?? fetch;

  if (!/^[a-zA-Z0-9._-]+\/[a-zA-Z0-9._-]+$/.test(githubRepo)) {
    throw new Error(`Invalid GITHUB_REPO format: ${githubRepo}`);
  }

  let cache = {
    fetchedAt: 0,
    catalogue: null,
    allowedAssets: new Map(), // assetId (string) -> { name, apiUrl, size }
  };

  function sendJson(res, statusCode, payload) {
    const body = JSON.stringify(payload);
    res.writeHead(statusCode, {
      "Content-Type": "application/json; charset=utf-8",
      "Cache-Control": "no-store",
      "X-Content-Type-Options": "nosniff",
    });
    res.end(body);
  }

  function ghHeaders(accept) {
    const headers = {
      Accept: accept,
      "User-Agent": "FENRIR-Release-Proxy/1.0",
    };
    if (githubToken) {
      headers.Authorization = `Bearer ${githubToken}`;
    }
    return headers;
  }

  function originFor(req) {
    if (publicBaseUrl) return publicBaseUrl;
    const proto = String(req.headers["x-forwarded-proto"] || "http").split(",")[0].trim();
    const host = String(req.headers["x-forwarded-host"] || req.headers.host || "localhost").split(",")[0].trim();
    return `${proto}://${host}`;
  }

  function classifyUpstreamError(status, remainingHeader) {
    const remaining = remainingHeader != null ? Number(remainingHeader) : null;
    if (status === 429 || (status === 403 && remaining === 0)) {
      return { code: 429, error: "rate_limited", message: "GitHub API rate limit exceeded. Retry later." };
    }
    if (status === 401) {
      return { code: 502, error: "upstream_auth_invalid", message: "Server GitHub credential is invalid or expired." };
    }
    if (status === 403) {
      return { code: 502, error: "upstream_permission_denied", message: "Server GitHub credential lacks read permission for this repository." };
    }
    if (status === 404) {
      return { code: 404, error: "repository_or_release_not_found", message: `Repository '${githubRepo}' or release was not found with the server credential.` };
    }
    return { code: 502, error: "upstream_error", message: `Upstream GitHub API returned HTTP ${status}.` };
  }

  async function refreshCatalogue(reqOrigin, force = false) {
    const now = Date.now();
    if (!force && cache.catalogue && now - cache.fetchedAt < cacheTtlMs) {
      return { ok: true, data: cache.catalogue, allowedAssets: cache.allowedAssets };
    }

    let releasesRes;
    try {
      releasesRes = await fetchImpl(`${githubApiBase}/repos/${githubRepo}/releases?per_page=20`, {
        headers: ghHeaders("application/vnd.github+json"),
      });
    } catch {
      return {
        ok: false,
        status: 502,
        payload: { error: "network_error", message: "Unable to contact GitHub API." },
      };
    }

    if (!releasesRes.ok) {
      const classified = classifyUpstreamError(releasesRes.status, releasesRes.headers.get("x-ratelimit-remaining"));
      return { ok: false, status: classified.code, payload: { error: classified.error, message: classified.message } };
    }

    const releases = await releasesRes.json();
    if (!Array.isArray(releases) || releases.length === 0) {
      return {
        ok: false,
        status: 404,
        payload: { error: "no_releases", message: `No published releases found for '${githubRepo}'.` },
      };
    }

    const allowedAssets = new Map();
    const collectedApps = [];

    for (const rel of releases) {
      if (!rel || rel.draft) continue;
      const assets = Array.isArray(rel.assets) ? rel.assets : [];
      let catAsset = null;
      const apkByName = new Map();

      for (const a of assets) {
        if (!a || !a.id || !a.name || !a.url) continue;
        if (String(a.name).toLowerCase() === "catalogue.json") {
          catAsset = a;
        } else if (String(a.name).toLowerCase().endsWith(".apk")) {
          const idStr = String(a.id);
          allowedAssets.set(idStr, { name: a.name, apiUrl: a.url, size: Number(a.size || 0) });
          apkByName.set(a.name, { id: idStr, name: a.name, apiUrl: a.url });
        }
      }

      if (!catAsset) continue;
      let catRes;
      try {
        catRes = await fetchImpl(catAsset.url, { headers: ghHeaders("application/octet-stream") });
      } catch {
        continue;
      }
      if (!catRes.ok) continue;

      let doc;
      try {
        doc = await catRes.json();
      } catch {
        continue;
      }
      const apps = Array.isArray(doc?.apps) ? doc.apps : [];
      for (const app of apps) {
        const latest = app?.latestRelease;
        if (!latest?.apkUrl) continue;
        const fileName = String(latest.apkUrl).split("/").pop() || "";
        const matched = apkByName.get(fileName) || [...apkByName.values()][0];
        if (!matched) continue;
        collectedApps.push({
          ...app,
          latestRelease: {
            ...latest,
            apkUrl: `${reqOrigin}/releases/${encodeURIComponent(matched.id)}/${encodeURIComponent(matched.name)}`,
            apiAssetUrl: "",
            changelog: latest.changelog || rel.body || "",
          },
          published: true,
          sourceType: "REMOTE",
        });
      }
    }

    // Keep highest versionCode per packageName.
    const latestByPkg = new Map();
    for (const app of collectedApps) {
      const prev = latestByPkg.get(app.packageName);
      if (!prev || Number(app.latestRelease?.versionCode || 0) > Number(prev.latestRelease?.versionCode || 0)) {
        latestByPkg.set(app.packageName, app);
      }
    }

    const appsList = [...latestByPkg.values()];
    if (appsList.length === 0) {
      return {
        ok: false,
        status: 404,
        payload: { error: "no_catalogue_assets", message: "Releases found, but no valid catalogue.json + APK pair was available." },
      };
    }

    const catalogue = {
      schemaVersion: 1,
      vaultName: "FENRIR ᛉ Releases",
      generatedAtEpochMs: Date.now(),
      categories: [{ id: "media", name: "Media", rune: "ᛉ" }],
      apps: appsList,
      announcements: [],
    };

    cache = { fetchedAt: now, catalogue, allowedAssets };
    return { ok: true, data: catalogue, allowedAssets };
  }

  function isAuthorized(req) {
    if (!proxyApiKey) return true;
    const auth = String(req.headers.authorization || "");
    return auth === `Bearer ${proxyApiKey}`;
  }

  const server = http.createServer(async (req, res) => {
    const reqUrl = new URL(req.url || "/", originFor(req));
    const pathname = reqUrl.pathname;

    if (req.method !== "GET" && req.method !== "HEAD") {
      return sendJson(res, 405, { error: "method_not_allowed", message: "Only GET and HEAD are supported." });
    }

    if (pathname === "/health") {
      return sendJson(res, 200, {
        status: "ok",
        repo: githubRepo,
        tokenConfigured: Boolean(githubToken),
        authRequired: Boolean(proxyApiKey),
      });
    }

    if (pathname === "/preview") {
      const html = `<!doctype html><html lang="en"><head><meta charset="utf-8"><meta name="viewport" content="width=device-width,initial-scale=1"><title>FENRIR Manager — Live Proxy Preview</title>
<style>
  :root{--bg:#070a0f;--card:#11161f;--border:#253042;--text:#eef2f7;--muted:#8b9bb0;--accent:#38bdf8;--ok:#22c55e;--warn:#f59e0b;--bad:#ef4444}
  body{margin:0;background:var(--bg);color:var(--text);font-family:system-ui,-apple-system,sans-serif;padding:24px;display:flex;justify-content:center}
  .wrap{width:100%;max-width:440px}.card{background:var(--card);border:1px solid var(--border);border-radius:18px;padding:18px;margin-bottom:14px}
  .pill{display:inline-block;padding:4px 10px;border-radius:999px;font-size:11px;font-weight:700;letter-spacing:.04em}
  .ok{background:rgba(34,197,94,.16);color:var(--ok)}.warn{background:rgba(245,158,11,.16);color:var(--warn)}.bad{background:rgba(239,68,68,.16);color:var(--bad)}.acc{background:rgba(56,189,248,.16);color:var(--accent)}
  .mono{font-family:ui-monospace,monospace;font-size:12px;word-break:break-all;color:var(--accent)}
  button{background:var(--warn);color:#000;border:0;border-radius:12px;padding:10px 14px;font-weight:700;cursor:pointer;width:100%;margin-top:10px}
</style></head><body><div class="wrap">
  <h2 style="margin:0 0 4px">ᛉ FENRIR Manager — Live Release Proxy</h2>
  <p style="margin:0 0 16px;color:var(--muted);font-size:13px">Accessible HTTPS status &amp; update preview for <b>${githubRepo}</b></p>
  <div class="card"><div id="healthPill" class="pill acc">CHECKING /health…</div><p id="healthText" style="font-size:13px;color:var(--muted);margin:10px 0 0"></p></div>
  <div class="card"><div id="catPill" class="pill acc">CHECKING /catalogue.json…</div><div id="catBody" style="font-size:13px;margin-top:10px;color:var(--muted)"></div><button onclick="loadAll()">Retry Check</button></div>
  <div class="card"><div style="font-size:12px;color:var(--muted)">Configure in Manager → Admin → Backend (Remote Catalogue JSON) or set repo variable <span class="mono">FENRIR_RELEASE_PROXY_URL</span>:</div><div id="catUrl" class="mono" style="margin-top:8px"></div></div>
</div><script>
  const base = location.origin; document.getElementById('catUrl').textContent = base + '/catalogue.json';
  async function loadAll(){
    try{const h=await (await fetch('/health')).json();const hp=document.getElementById('healthPill');hp.className='pill '+(h.tokenConfigured?'ok':'warn');hp.textContent=h.tokenConfigured?'PROXY HEALTHY • TOKEN SET':'TOKEN MISSING ON SERVER';document.getElementById('healthText').textContent='Repo: '+h.repo+' • Auth required: '+h.authRequired;}
    catch(e){const hp=document.getElementById('healthPill');hp.className='pill bad';hp.textContent='PROXY UNAVAILABLE';document.getElementById('healthText').textContent=String(e);}
    try{const r=await fetch('/catalogue.json');const j=await r.json();const cp=document.getElementById('catPill');
      if(!r.ok){cp.className='pill bad';cp.textContent='ERROR HTTP '+r.status;document.getElementById('catBody').textContent=j.message||j.error;return;}
      const app=j.apps&&j.apps[0];if(!app){cp.className='pill warn';cp.textContent='EMPTY CATALOGUE';document.getElementById('catBody').textContent='No releases found.';return;}
      cp.className='pill ok';cp.textContent='CATALOGUE READY';
      document.getElementById('catBody').innerHTML='<b>'+app.name+'</b> v'+app.latestRelease.versionName+' (code '+app.latestRelease.versionCode+')<br><span class="mono">'+app.latestRelease.sha256+'</span>';
    }catch(e){const cp=document.getElementById('catPill');cp.className='pill bad';cp.textContent='CATALOGUE ERROR';document.getElementById('catBody').textContent=String(e);}
  }
  loadAll();
</script></body></html>`;
      res.writeHead(200, {
        "Content-Type": "text/html; charset=utf-8",
        "Cache-Control": "no-store",
        "X-Content-Type-Options": "nosniff",
      });
      res.end(html);
      return;
    }

    if (!isAuthorized(req)) {
      return sendJson(res, 401, { error: "unauthorized", message: "Missing or invalid API bearer token." });
    }

    if (pathname === "/catalogue.json") {
      const result = await refreshCatalogue(originFor(req), false);
      if (!result.ok) return sendJson(res, result.status, result.payload);
      return sendJson(res, 200, result.data);
    }

    const assetMatch = pathname.match(/^\/releases\/([0-9]+)\/([^/]+)$/);
    if (assetMatch) {
      const [, assetId, encodedName] = assetMatch;
      const requestedName = decodeURIComponent(encodedName);

      // Ensure allowlist is hydrated (prevents arbitrary asset ID proxying / SSRF).
      let entry = cache.allowedAssets.get(assetId);
      if (!entry) {
        const refreshed = await refreshCatalogue(originFor(req), true);
        if (!refreshed.ok) return sendJson(res, refreshed.status, refreshed.payload);
        entry = refreshed.allowedAssets.get(assetId);
      }
      if (!entry || entry.name !== requestedName) {
        return sendJson(res, 404, { error: "asset_not_found", message: "Requested release asset is not in this repository allowlist." });
      }

      const upstreamHeaders = ghHeaders("application/octet-stream");
      if (req.headers.range) {
        upstreamHeaders.Range = String(req.headers.range);
      }

      let upstreamRes;
      try {
        upstreamRes = await fetchImpl(entry.apiUrl, { headers: upstreamHeaders });
      } catch {
        return sendJson(res, 502, { error: "network_error", message: "Unable to stream APK from GitHub API." });
      }

      if (!upstreamRes.ok && upstreamRes.status !== 416) {
        const classified = classifyUpstreamError(upstreamRes.status, upstreamRes.headers.get("x-ratelimit-remaining"));
        return sendJson(res, classified.code, { error: classified.error, message: classified.message });
      }

      const headers = {
        "Content-Type": "application/vnd.android.package-archive",
        "Accept-Ranges": "bytes",
        "Cache-Control": "private, max-age=300",
        "X-Content-Type-Options": "nosniff",
        "Content-Disposition": `attachment; filename="${entry.name.replace(/"/g, "")}"`,
      };
      const contentLen = upstreamRes.headers.get("content-length");
      const contentRange = upstreamRes.headers.get("content-range");
      if (contentLen) headers["Content-Length"] = contentLen;
      if (contentRange) headers["Content-Range"] = contentRange;

      res.writeHead(upstreamRes.status, headers);
      if (req.method === "HEAD" || !upstreamRes.body || upstreamRes.status === 416) {
        res.end();
        return;
      }
      Readable.fromWeb(upstreamRes.body).pipe(res);
      return;
    }

    return sendJson(res, 404, { error: "not_found", message: "Unknown endpoint." });
  });

  return server;
}

const isMain = import.meta.url === `file://${process.argv[1]}`;
if (isMain) {
  const port = Number(process.env.PORT || 8080);
  const server = createReleaseProxyServer();
  server.listen(port, "0.0.0.0", () => {
    console.log(`FENRIR release proxy listening on :${port}`);
  });
}
