export interface Env {
  DB: D1Database;
  API_VERSION?: string;
}

type JsonRecord = Record<string, unknown>;

const CORS_HEADERS = {
  "Access-Control-Allow-Origin": "*",
  "Access-Control-Allow-Methods": "GET, OPTIONS",
  "Access-Control-Allow-Headers": "Content-Type",
  "Cache-Control": "no-store"
};

function json(data: unknown, status = 200): Response {
  return new Response(JSON.stringify(data), {
    status,
    headers: { ...CORS_HEADERS, "Content-Type": "application/json; charset=utf-8" }
  });
}

function error(message: string, status: number): Response {
  return json({ error: { message, status } }, status);
}

function safeInteger(value: string | null, fallback: number, min: number, max: number): number {
  const parsed = Number.parseInt(value ?? "", 10);
  if (!Number.isFinite(parsed)) return fallback;
  return Math.min(max, Math.max(min, parsed));
}

function mapTheme(row: JsonRecord, previews: string[], platforms: JsonRecord[]) {
  return {
    id: row.id,
    name: row.name,
    author: row.author,
    description: row.description,
    category: row.category,
    source: {
      id: row.source_id,
      name: row.source_name,
      pageUrl: row.source_page_url
    },
    storageType: row.storage_type,
    licenseStatus: row.license_status,
    fileSizeBytes: row.file_size_bytes,
    sha256: row.sha256,
    validationStatus: row.validation_status,
    previews,
    compatibility: platforms
  };
}

async function loadTheme(db: D1Database, id: string) {
  const row = await db.prepare(
    `SELECT t.*, s.name AS source_name
     FROM themes t JOIN sources s ON s.id = t.source_id
     WHERE t.id = ? AND t.is_published = 1`
  ).bind(id).first<JsonRecord>();

  if (!row) return null;

  const [previewRows, platformRows] = await Promise.all([
    db.prepare("SELECT image_url FROM theme_previews WHERE theme_id = ? ORDER BY sort_order")
      .bind(id).all<{ image_url: string }>(),
    db.prepare("SELECT platform, version, compatibility_note FROM theme_platforms WHERE theme_id = ? ORDER BY platform, version")
      .bind(id).all<JsonRecord>()
  ]);

  return mapTheme(row, previewRows.results.map(item => item.image_url), platformRows.results);
}

async function handleRequest(request: Request, env: Env): Promise<Response> {
  const url = new URL(request.url);
  const path = url.pathname.replace(/\/+$/, "") || "/";

  if (request.method === "OPTIONS") {
    return new Response(null, { status: 204, headers: CORS_HEADERS });
  }
  if (request.method !== "GET") return error("Method not allowed", 405);

  if (path === "/v1/health") {
    return json({ status: "ok", service: "mtz-krdrx-catalog-api", version: env.API_VERSION ?? "v1" });
  }

  if (path === "/v1/categories") {
    const result = await env.DB.prepare(
      "SELECT category, COUNT(*) AS theme_count FROM themes WHERE is_published = 1 GROUP BY category ORDER BY category"
    ).all<{ category: string; theme_count: number }>();
    return json({ data: result.results });
  }

  if (path === "/v1/sources") {
    const result = await env.DB.prepare(
      "SELECT id, name, base_url, source_type FROM sources WHERE active = 1 ORDER BY name"
    ).all<JsonRecord>();
    return json({ data: result.results });
  }

  if (path === "/v1/themes") {
    const q = (url.searchParams.get("q") ?? "").trim().slice(0, 100);
    const category = (url.searchParams.get("category") ?? "").trim().slice(0, 40);
    const platform = (url.searchParams.get("platform") ?? "").trim().toLowerCase();
    const version = (url.searchParams.get("version") ?? "").trim().slice(0, 30);
    const page = safeInteger(url.searchParams.get("page"), 1, 1, 100000);
    const limit = safeInteger(url.searchParams.get("limit"), 20, 1, 50);
    if (platform && platform !== "miui" && platform !== "hyperos") {
      return error("platform must be miui or hyperos", 400);
    }

    const where = ["t.is_published = 1"];
    const binds: (string | number)[] = [];
    if (q) {
      where.push("(t.name LIKE ? OR t.author LIKE ? OR t.description LIKE ?)");
      const term = `%${q.replace(/[\\%_]/g, "\\$&")}%`;
      binds.push(term, term, term);
    }
    if (category) {
      where.push("t.category = ?");
      binds.push(category);
    }
    if (platform) {
      where.push("EXISTS (SELECT 1 FROM theme_platforms p WHERE p.theme_id = t.id AND p.platform = ?)");
      binds.push(platform);
      if (version) {
        where.push("EXISTS (SELECT 1 FROM theme_platforms p2 WHERE p2.theme_id = t.id AND p2.platform = ? AND p2.version = ?)");
        binds.push(platform, version);
      }
    }

    const clause = where.join(" AND ");
    const countRow = await env.DB.prepare(`SELECT COUNT(*) AS total FROM themes t WHERE ${clause}`)
      .bind(...binds).first<{ total: number }>();
    const total = countRow?.total ?? 0;
    const offset = (page - 1) * limit;
    const rows = await env.DB.prepare(
      `SELECT t.id, t.name, t.author, t.description, t.category, t.source_id,
              t.source_page_url, t.storage_type, t.license_status, t.file_size_bytes,
              t.sha256, t.validation_status, s.name AS source_name
       FROM themes t JOIN sources s ON s.id = t.source_id
       WHERE ${clause}
       ORDER BY t.updated_at DESC LIMIT ? OFFSET ?`
    ).bind(...binds, limit, offset).all<JsonRecord>();

    const data = await Promise.all(rows.results.map(async row => {
      const [previews, compatibility] = await Promise.all([
        env.DB.prepare("SELECT image_url FROM theme_previews WHERE theme_id = ? ORDER BY sort_order LIMIT 4")
          .bind(row.id as string).all<{ image_url: string }>(),
        env.DB.prepare("SELECT platform, version, compatibility_note FROM theme_platforms WHERE theme_id = ? ORDER BY platform, version")
          .bind(row.id as string).all<JsonRecord>()
      ]);
      return mapTheme(row, previews.results.map(item => item.image_url), compatibility.results);
    }));

    return json({ data, pagination: { page, limit, total, totalPages: Math.ceil(total / limit) } });
  }

  const themeMatch = path.match(/^\/v1\/themes\/([A-Za-z0-9_-]+)(\/download)?$/);
  if (themeMatch) {
    const id = themeMatch[1];
    const isDownload = Boolean(themeMatch[2]);
    const row = await env.DB.prepare(
      `SELECT t.id, t.name, t.storage_type, t.download_url, t.r2_object_key,
              t.license_status, t.validation_status
       FROM themes t WHERE t.id = ? AND t.is_published = 1`
    ).bind(id).first<JsonRecord>();

    if (!row) return error("Theme not found", 404);
    if (!isDownload) {
      const theme = await loadTheme(env.DB, id);
      return theme ? json({ data: theme }) : error("Theme not found", 404);
    }

    if (row.validation_status !== "valid") {
      return error("Theme file has not passed validation", 409);
    }
    if (row.storage_type === "external" && typeof row.download_url === "string") {
      return json({ mode: "external", url: row.download_url, attributionRequired: true });
    }
    if (row.storage_type === "r2" && row.license_status === "allowed" && row.r2_object_key) {
      return error("R2 download handler is not configured yet", 501);
    }
    return error("No downloadable file is currently available", 404);
  }

  return error("Route not found", 404);
}

export default {
  async fetch(request: Request, env: Env): Promise<Response> {
    try {
      return await handleRequest(request, env);
    } catch {
      return error("Internal server error", 500);
    }
  }
};
