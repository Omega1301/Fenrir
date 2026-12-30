# FENRIR Manager Backend Setup (Free-Tier Friendly)

FENRIR Manager does **not** fake cloud connections. Out of the box it works as a real **Local Private Vault** (you can import `.apk` files directly in Admin Panel, inspect real metadata & SHA-256, and install via Android's official installer).

To distribute apps over the internet for **₹0/month**, choose either option below and configure it inside **Admin → Backend** in the app (no code edits needed).

## Option A — Simplest: `catalogue.json` + GitHub Releases (Recommended Free Tier)
1. Create a separate repository (or release host) for your apps.
2. Upload each APK as a GitHub Release asset (HTTPS download URL + automatic SHA-256 digest on newer GitHub releases).
3. Either:
   - Set **Mode = GitHub Releases Feed** and enter `owner/repo` inside **Admin → Backend**.
   - **OR** export `catalogue.json` from **Admin → Export JSON**, fill in your HTTPS APK URLs & SHA-256 checksums (see [`catalogue.example.json`](catalogue.example.json)), host it on GitHub Pages / Cloudflare R2 / raw HTTPS URL, and set **Mode = Remote Catalogue JSON**.

## Option B — Dynamic Cloud Admin: Supabase Free Tier + Storage
1. Create a free Supabase project.
2. Run [`supabase-schema.sql`](supabase-schema.sql) in the SQL Editor.
3. Create Storage buckets `fenrir-apks` and `fenrir-assets`.
4. Add an Edge Function returning the `CatalogueDocument` JSON format.
5. Configure **Mode = Custom / Supabase HTTPS API** in **Admin → Backend**. Paste your token only inside the app (it is encrypted with Android Keystore).

## Missing External Credentials (Never Hardcoded)
- No Firebase `google-services.json` is committed, so background update notifications use **WorkManager** periodic HTTPS checks instead of FCM push.
- No release signing keystore is committed yet; CI builds a reproducible debug APK ready to sideload.
