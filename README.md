# MTZ-KRDRX

MTZ-KRDRX is an Android MTZ theme catalog and direct-apply client. This repository starts with the catalog API backend.

## Architecture

- Cloudflare Workers: HTTP API
- Cloudflare D1: catalog metadata
- Cloudflare R2: only MTZ files with explicit redistribution permission
- External downloads: redirect metadata to the original publisher/source
- Android client: Kotlin + Jetpack Compose (separate implementation phase)

## API

- `GET /v1/health`
- `GET /v1/themes?q=&category=&platform=&page=&limit=`
- `GET /v1/themes/:id`
- `GET /v1/themes/:id/download`
- `GET /v1/categories`
- `GET /v1/sources`

## Local development

1. Install Node.js 20+ and npm.
2. Run `npm install`.
3. Create a local D1 database or use the configured local D1 binding.
4. Apply schema: `npx wrangler d1 execute mtz-krdrx-catalog --local --file=./migrations/0001_initial.sql`.
5. Run: `npm run dev`.

## Deployment

Create a Cloudflare D1 database named `mtz-krdrx-catalog`, update `database_id` in `wrangler.toml`, then run the migration against the remote database and `npm run deploy`.

R2 bucket binding is optional until licensed files are hosted. Configure the bucket named `MTZ_FILES` before enabling R2-hosted downloads.

## Rights and safety

The catalog stores source attribution and redistribution status. A theme with `license_status=unknown` or `restricted` must not be copied into R2. External links should remain attributed to their original source. Validate MTZ archives before they are offered for application.

## Current scope

This initial commit implements a read-only catalog API and database schema. It does not yet scrape third-party sites, host MTZ files, deploy to Cloudflare, or apply themes on Android. Those steps require source-specific permission, Cloudflare account configuration, and device compatibility testing.
