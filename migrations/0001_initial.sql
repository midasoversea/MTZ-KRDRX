PRAGMA foreign_keys = ON;

CREATE TABLE IF NOT EXISTS sources (
  id TEXT PRIMARY KEY,
  name TEXT NOT NULL,
  base_url TEXT NOT NULL,
  source_type TEXT NOT NULL CHECK (source_type IN ('website', 'community_api', 'contributor', 'official')),
  indexing_permission TEXT NOT NULL DEFAULT 'unknown'
    CHECK (indexing_permission IN ('allowed', 'restricted', 'unknown')),
  active INTEGER NOT NULL DEFAULT 1 CHECK (active IN (0, 1)),
  created_at TEXT NOT NULL DEFAULT CURRENT_TIMESTAMP,
  updated_at TEXT NOT NULL DEFAULT CURRENT_TIMESTAMP
);

CREATE TABLE IF NOT EXISTS themes (
  id TEXT PRIMARY KEY,
  name TEXT NOT NULL,
  author TEXT,
  description TEXT,
  category TEXT NOT NULL DEFAULT 'other',
  source_id TEXT NOT NULL,
  source_page_url TEXT NOT NULL,
  download_url TEXT,
  storage_type TEXT NOT NULL DEFAULT 'external'
    CHECK (storage_type IN ('external', 'r2', 'unavailable')),
  r2_object_key TEXT,
  license_status TEXT NOT NULL DEFAULT 'unknown'
    CHECK (license_status IN ('allowed', 'restricted', 'unknown')),
  redistribution_evidence TEXT,
  file_size_bytes INTEGER CHECK (file_size_bytes IS NULL OR file_size_bytes >= 0),
  sha256 TEXT,
  validation_status TEXT NOT NULL DEFAULT 'pending'
    CHECK (validation_status IN ('pending', 'valid', 'invalid', 'not_checked')),
  is_published INTEGER NOT NULL DEFAULT 0 CHECK (is_published IN (0, 1)),
  created_at TEXT NOT NULL DEFAULT CURRENT_TIMESTAMP,
  updated_at TEXT NOT NULL DEFAULT CURRENT_TIMESTAMP,
  FOREIGN KEY (source_id) REFERENCES sources(id),
  CHECK (
    storage_type != 'r2'
    OR (license_status = 'allowed' AND r2_object_key IS NOT NULL)
  )
);

CREATE TABLE IF NOT EXISTS theme_platforms (
  theme_id TEXT NOT NULL,
  platform TEXT NOT NULL CHECK (platform IN ('miui', 'hyperos')),
  version TEXT NOT NULL,
  compatibility_note TEXT,
  PRIMARY KEY (theme_id, platform, version),
  FOREIGN KEY (theme_id) REFERENCES themes(id) ON DELETE CASCADE
);

CREATE TABLE IF NOT EXISTS theme_previews (
  id INTEGER PRIMARY KEY AUTOINCREMENT,
  theme_id TEXT NOT NULL,
  image_url TEXT NOT NULL,
  sort_order INTEGER NOT NULL DEFAULT 0,
  FOREIGN KEY (theme_id) REFERENCES themes(id) ON DELETE CASCADE
);

CREATE INDEX IF NOT EXISTS idx_themes_published_updated
  ON themes(is_published, updated_at DESC);
CREATE INDEX IF NOT EXISTS idx_themes_category
  ON themes(category, is_published);
CREATE INDEX IF NOT EXISTS idx_themes_source
  ON themes(source_id);
CREATE INDEX IF NOT EXISTS idx_platforms_lookup
  ON theme_platforms(platform, version, theme_id);
CREATE INDEX IF NOT EXISTS idx_previews_theme
  ON theme_previews(theme_id, sort_order);
