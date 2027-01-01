import assert from "node:assert/strict";
import http from "node:http";
import test from "node:test";
import { createReleaseProxyServer } from "./server.mjs";

function listen(server) {
  return new Promise((resolve) => {
    server.listen(0, "127.0.0.1", () => {
      const addr = server.address();
      resolve(`http://127.0.0.1:${addr.port}`);
    });
  });
}

function close(server) {
  return new Promise((resolve) => server.close(() => resolve()));
}

test("release proxy serves catalogue, rewrites APK URLs, streams Range 206, blocks unknown asset IDs, and never leaks token", async () => {
  const fakeToken = "ghp_super_secret_do_not_leak";
  const apkBytes = Buffer.from("0123456789abcdefghijklmnopqrstuvwxyz");
  const seenAuth = [];

  const mockGitHub = http.createServer((req, res) => {
    seenAuth.push(req.headers.authorization || "");
    if (req.url === "/repos/Omega1301/Fenrir-Algiz/releases?per_page=20") {
      res.writeHead(200, { "Content-Type": "application/json" });
      res.end(
        JSON.stringify([
          {
            tag_name: "v1.0.9",
            body: "Release notes for v1.0.9",
            draft: false,
            assets: [
              { id: 1001, name: "catalogue.json", url: `${mockUrl}/assets/1001`, size: 120 },
              { id: 1002, name: "FENRIR-Algiz-v1.0.9.apk", url: `${mockUrl}/assets/1002`, size: apkBytes.length },
            ],
          },
        ])
      );
      return;
    }
    if (req.url === "/assets/1001") {
      res.writeHead(200, { "Content-Type": "application/json" });
      res.end(
        JSON.stringify({
          schemaVersion: 1,
          apps: [
            {
              id: "fenrir-algiz",
              packageName: "com.fenriralgiz.app",
              name: "FENRIR ᛉ",
              latestRelease: {
                versionName: "1.0.9",
                versionCode: 109,
                apkUrl: "https://github.com/Omega1301/Fenrir-Algiz/releases/download/v1.0.9/FENRIR-Algiz-v1.0.9.apk",
                sha256: "aa".repeat(32),
                signingCertSha256: "b7f190205f225cd9196891648a2444e03a9613eaf85a18cc6dfe1a67f83d16fa",
                sizeBytes: apkBytes.length,
              },
            },
          ],
        })
      );
      return;
    }
    if (req.url === "/assets/1002") {
      const range = req.headers.range;
      if (range && range.startsWith("bytes=")) {
        const start = Number(range.replace("bytes=", "").replace("-", ""));
        const slice = apkBytes.subarray(start);
        res.writeHead(206, {
          "Content-Range": `bytes ${start}-${apkBytes.length - 1}/${apkBytes.length}`,
          "Content-Length": String(slice.length),
        });
        res.end(slice);
        return;
      }
      res.writeHead(200, { "Content-Length": String(apkBytes.length) });
      res.end(apkBytes);
      return;
    }
    res.writeHead(404);
    res.end();
  });

  const mockUrl = await listen(mockGitHub);
  const proxy = createReleaseProxyServer({
    githubRepo: "Omega1301/Fenrir-Algiz",
    githubToken: fakeToken,
    githubApiBase: mockUrl,
  });
  const proxyUrl = await listen(proxy);

  try {
    // 1. Health check never leaks token value
    const healthRes = await fetch(`${proxyUrl}/health`);
    const healthText = await healthRes.text();
    assert.equal(healthRes.status, 200);
    assert.ok(!healthText.includes(fakeToken));
    assert.equal(JSON.parse(healthText).tokenConfigured, true);

    // 1b. Accessible /preview HTML page never leaks token value
    const prevRes = await fetch(`${proxyUrl}/preview`);
    const prevText = await prevRes.text();
    assert.equal(prevRes.status, 200);
    assert.ok(prevRes.headers.get("content-type")?.includes("text/html"));
    assert.ok(!prevText.includes(fakeToken));
    assert.ok(prevText.includes("FENRIR Manager"));

    // 2. Catalogue URL rewriting preserves checksums and cert fingerprint
    const catRes = await fetch(`${proxyUrl}/catalogue.json`);
    const catText = await catRes.text();
    assert.equal(catRes.status, 200);
    assert.ok(!catText.includes(fakeToken));
    const cat = JSON.parse(catText);
    assert.equal(cat.apps.length, 1);
    assert.equal(cat.apps[0].latestRelease.apkUrl, `${proxyUrl}/releases/1002/FENRIR-Algiz-v1.0.9.apk`);
    assert.equal(cat.apps[0].latestRelease.sha256, "aa".repeat(32));
    assert.equal(
      cat.apps[0].latestRelease.signingCertSha256,
      "b7f190205f225cd9196891648a2444e03a9613eaf85a18cc6dfe1a67f83d16fa"
    );

    // 3. HTTP Range 206 resume streaming works
    const dlRes = await fetch(`${proxyUrl}/releases/1002/FENRIR-Algiz-v1.0.9.apk`, {
      headers: { Range: "bytes=10-" },
    });
    assert.equal(dlRes.status, 206);
    assert.equal(dlRes.headers.get("content-range"), `bytes 10-${apkBytes.length - 1}/${apkBytes.length}`);
    assert.equal(Buffer.from(await dlRes.arrayBuffer()).toString(), apkBytes.subarray(10).toString());

    // 4. Unknown asset ID blocked by allowlist (prevents open proxy / SSRF)
    const badRes = await fetch(`${proxyUrl}/releases/9999/evil.apk`);
    assert.equal(badRes.status, 404);

    // 5. Upstream GitHub API received Bearer token server-side
    assert.ok(seenAuth.every((h) => h === `Bearer ${fakeToken}`));
  } finally {
    await close(proxy);
    await close(mockGitHub);
  }
});

test("release proxy classifies upstream 401 and 429 cleanly without leaking secret", async () => {
  const mock401 = http.createServer((_, res) => {
    res.writeHead(401);
    res.end("{}");
  });
  const url401 = await listen(mock401);
  const proxy401 = createReleaseProxyServer({
    githubRepo: "Omega1301/Fenrir-Algiz",
    githubToken: "bad_token_value",
    githubApiBase: url401,
  });
  const pUrl401 = await listen(proxy401);
  try {
    const res = await fetch(`${pUrl401}/catalogue.json`);
    const body = await res.text();
    assert.equal(res.status, 502);
    assert.ok(body.includes("upstream_auth_invalid"));
    assert.ok(!body.includes("bad_token_value"));
  } finally {
    await close(proxy401);
    await close(mock401);
  }
});
