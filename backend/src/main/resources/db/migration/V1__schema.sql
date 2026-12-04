-- CloudVault starter schema (blueprint §6), hardened per "Schema hardening before production".
CREATE EXTENSION IF NOT EXISTS pgcrypto;

CREATE TABLE tenants (
  id          UUID PRIMARY KEY DEFAULT gen_random_uuid(),
  name        VARCHAR(200) NOT NULL,
  tenant_type VARCHAR(20)  NOT NULL CHECK (tenant_type IN ('PERSONAL','BUSINESS')),
  status      VARCHAR(20)  NOT NULL DEFAULT 'ACTIVE',
  created_at  TIMESTAMPTZ  NOT NULL DEFAULT now()
);

CREATE TABLE users (
  id              UUID PRIMARY KEY DEFAULT gen_random_uuid(),
  email           VARCHAR(320) NOT NULL UNIQUE,
  password_hash   TEXT NOT NULL,
  full_name       VARCHAR(200),
  status          VARCHAR(20) NOT NULL DEFAULT 'ACTIVE',
  platform_role   VARCHAR(20) NOT NULL DEFAULT 'USER' CHECK (platform_role IN ('USER','ADMIN')),
  mfa_enabled     BOOLEAN NOT NULL DEFAULT false,
  mfa_secret      VARCHAR(64),
  notification_prefs JSONB NOT NULL DEFAULT '{"email":true,"shareActivity":true,"billing":true,"storageAlerts":true}',
  default_tenant_id UUID REFERENCES tenants(id),
  created_at      TIMESTAMPTZ NOT NULL DEFAULT now()
);

CREATE TABLE tenant_members (
  tenant_id  UUID NOT NULL REFERENCES tenants(id),
  user_id    UUID NOT NULL REFERENCES users(id),
  role       VARCHAR(30) NOT NULL CHECK (role IN ('OWNER','ADMIN','MEMBER','VIEWER')),
  status     VARCHAR(20) NOT NULL DEFAULT 'ACTIVE',
  joined_at  TIMESTAMPTZ NOT NULL DEFAULT now(),
  PRIMARY KEY (tenant_id, user_id)
);
CREATE INDEX idx_members_user ON tenant_members(user_id);

CREATE TABLE invitations (
  id          UUID PRIMARY KEY DEFAULT gen_random_uuid(),
  tenant_id   UUID NOT NULL REFERENCES tenants(id),
  email       VARCHAR(320) NOT NULL,
  role        VARCHAR(30) NOT NULL,
  invited_by  UUID NOT NULL REFERENCES users(id),
  status      VARCHAR(20) NOT NULL DEFAULT 'PENDING',
  created_at  TIMESTAMPTZ NOT NULL DEFAULT now(),
  expires_at  TIMESTAMPTZ NOT NULL
);
CREATE INDEX idx_invitations_email ON invitations(lower(email), status);

CREATE TABLE plans (
  id                    UUID PRIMARY KEY DEFAULT gen_random_uuid(),
  code                  VARCHAR(50) UNIQUE NOT NULL,
  name                  VARCHAR(100) NOT NULL,
  audience              VARCHAR(20) NOT NULL CHECK (audience IN ('PERSONAL','BUSINESS')),
  price_paise           BIGINT NOT NULL DEFAULT 0,
  billing_period        VARCHAR(20) NOT NULL,
  storage_limit_bytes   BIGINT NOT NULL,
  max_users             INT NOT NULL DEFAULT 1,
  max_file_bytes        BIGINT NOT NULL,
  max_share_links       INT NOT NULL DEFAULT 10,
  password_links        BOOLEAN NOT NULL DEFAULT false,
  version_days          INT NOT NULL DEFAULT 7,
  trash_days            INT NOT NULL DEFAULT 7,
  team_folders          BOOLEAN NOT NULL DEFAULT false,
  audit_logs            VARCHAR(20) NOT NULL DEFAULT 'NONE',
  priority_support      BOOLEAN NOT NULL DEFAULT false,
  monthly_download_bytes BIGINT NOT NULL,
  sort_order            INT NOT NULL DEFAULT 0,
  custom_pricing        BOOLEAN NOT NULL DEFAULT false,
  active                BOOLEAN NOT NULL DEFAULT true
);

CREATE TABLE subscriptions (
  id                      UUID PRIMARY KEY DEFAULT gen_random_uuid(),
  tenant_id               UUID NOT NULL REFERENCES tenants(id),
  plan_id                 UUID NOT NULL REFERENCES plans(id),
  status                  VARCHAR(30) NOT NULL,
  gateway                 VARCHAR(30),
  gateway_subscription_id TEXT,
  started_at              TIMESTAMPTZ NOT NULL,
  current_period_end      TIMESTAMPTZ,
  grace_until             TIMESTAMPTZ,
  cancel_at_period_end    BOOLEAN NOT NULL DEFAULT false,
  created_at              TIMESTAMPTZ NOT NULL DEFAULT now()
);
CREATE INDEX idx_subscriptions_tenant ON subscriptions(tenant_id, created_at DESC);
CREATE INDEX idx_subscriptions_renewal ON subscriptions(status, current_period_end);

CREATE TABLE payments (
  id               UUID PRIMARY KEY DEFAULT gen_random_uuid(),
  tenant_id        UUID NOT NULL REFERENCES tenants(id),
  subscription_id  UUID REFERENCES subscriptions(id),
  plan_id          UUID NOT NULL REFERENCES plans(id),
  gateway          VARCHAR(30) NOT NULL,
  gateway_order_id TEXT NOT NULL UNIQUE,
  gateway_payment_id TEXT,
  amount_paise     BIGINT NOT NULL,
  currency         VARCHAR(3) NOT NULL DEFAULT 'INR',
  status           VARCHAR(20) NOT NULL,
  idempotency_key  VARCHAR(100),
  invoice_number   VARCHAR(40) UNIQUE,
  created_at       TIMESTAMPTZ NOT NULL DEFAULT now(),
  paid_at          TIMESTAMPTZ,
  UNIQUE (tenant_id, idempotency_key)
);
CREATE INDEX idx_payments_tenant ON payments(tenant_id, created_at DESC);

CREATE TABLE payment_webhook_events (
  id          UUID PRIMARY KEY DEFAULT gen_random_uuid(),
  gateway     VARCHAR(30) NOT NULL,
  event_id    TEXT NOT NULL,
  event_type  VARCHAR(80) NOT NULL,
  payload     TEXT NOT NULL,
  processed   BOOLEAN NOT NULL DEFAULT false,
  received_at TIMESTAMPTZ NOT NULL DEFAULT now(),
  UNIQUE (gateway, event_id)
);

CREATE TABLE subscription_events (
  id              UUID PRIMARY KEY DEFAULT gen_random_uuid(),
  tenant_id       UUID NOT NULL REFERENCES tenants(id),
  subscription_id UUID NOT NULL REFERENCES subscriptions(id),
  from_status     VARCHAR(30),
  to_status       VARCHAR(30) NOT NULL,
  note            TEXT,
  created_at      TIMESTAMPTZ NOT NULL DEFAULT now()
);

CREATE TABLE folders (
  id          UUID PRIMARY KEY DEFAULT gen_random_uuid(),
  tenant_id   UUID NOT NULL REFERENCES tenants(id),
  parent_id   UUID,
  name        VARCHAR(255) NOT NULL,
  created_by  UUID NOT NULL REFERENCES users(id),
  created_at  TIMESTAMPTZ NOT NULL DEFAULT now(),
  updated_at  TIMESTAMPTZ NOT NULL DEFAULT now(),
  deleted_at  TIMESTAMPTZ,
  version     BIGINT NOT NULL DEFAULT 0,
  UNIQUE (tenant_id, id),
  -- tenant-aware FK: a folder's parent must belong to the same tenant
  FOREIGN KEY (tenant_id, parent_id) REFERENCES folders(tenant_id, id)
);
CREATE INDEX idx_folders_tenant_parent ON folders(tenant_id, parent_id) WHERE deleted_at IS NULL;

CREATE TABLE files (
  id               UUID PRIMARY KEY DEFAULT gen_random_uuid(),
  tenant_id        UUID NOT NULL REFERENCES tenants(id),
  folder_id        UUID,
  owner_id         UUID NOT NULL REFERENCES users(id),
  name             VARCHAR(500) NOT NULL,
  object_key       TEXT NOT NULL UNIQUE,
  mime_type        VARCHAR(255),
  size_bytes       BIGINT NOT NULL CHECK (size_bytes >= 0),
  checksum_sha256  VARCHAR(64),
  status           VARCHAR(30) NOT NULL CHECK (status IN ('PENDING','ACTIVE','FAILED')),
  scan_status      VARCHAR(30) NOT NULL DEFAULT 'PENDING' CHECK (scan_status IN ('PENDING','CLEAN','QUARANTINED')),
  last_accessed_at TIMESTAMPTZ,
  created_at       TIMESTAMPTZ NOT NULL DEFAULT now(),
  updated_at       TIMESTAMPTZ NOT NULL DEFAULT now(),
  deleted_at       TIMESTAMPTZ,
  version          BIGINT NOT NULL DEFAULT 0,
  UNIQUE (tenant_id, id),
  FOREIGN KEY (tenant_id, folder_id) REFERENCES folders(tenant_id, id)
);
CREATE INDEX idx_files_tenant_folder ON files(tenant_id, folder_id, created_at DESC);
CREATE INDEX idx_files_tenant_status ON files(tenant_id, status, deleted_at);
CREATE INDEX idx_files_scan ON files(scan_status) WHERE scan_status = 'PENDING' AND status = 'ACTIVE';
CREATE INDEX idx_files_name_search ON files(tenant_id, lower(name));

-- Stars are per user (favourites), not per file.
CREATE TABLE file_stars (
  user_id    UUID NOT NULL REFERENCES users(id),
  file_id    UUID NOT NULL REFERENCES files(id),
  created_at TIMESTAMPTZ NOT NULL DEFAULT now(),
  PRIMARY KEY (user_id, file_id)
);

CREATE TABLE file_versions (
  id              UUID PRIMARY KEY DEFAULT gen_random_uuid(),
  tenant_id       UUID NOT NULL REFERENCES tenants(id),
  file_id         UUID NOT NULL,
  object_key      TEXT NOT NULL UNIQUE,
  size_bytes      BIGINT NOT NULL CHECK (size_bytes >= 0),
  checksum_sha256 VARCHAR(64),
  mime_type       VARCHAR(255),
  created_by      UUID REFERENCES users(id),
  created_at      TIMESTAMPTZ NOT NULL DEFAULT now(),
  FOREIGN KEY (tenant_id, file_id) REFERENCES files(tenant_id, id)
);
CREATE INDEX idx_versions_file ON file_versions(file_id, created_at DESC);

CREATE TABLE upload_sessions (
  id              UUID PRIMARY KEY DEFAULT gen_random_uuid(),
  tenant_id       UUID NOT NULL REFERENCES tenants(id),
  user_id         UUID NOT NULL REFERENCES users(id),
  file_id         UUID NOT NULL,
  folder_id       UUID,
  file_name       VARCHAR(500) NOT NULL,
  mime_type       VARCHAR(255),
  object_key      TEXT NOT NULL UNIQUE,
  reserved_bytes  BIGINT NOT NULL CHECK (reserved_bytes > 0),
  checksum_sha256 VARCHAR(64),
  replaces_file_id UUID,
  status          VARCHAR(20) NOT NULL CHECK (status IN ('PENDING','COMPLETED','ABORTED','EXPIRED')),
  idempotency_key VARCHAR(100),
  created_at      TIMESTAMPTZ NOT NULL DEFAULT now(),
  expires_at      TIMESTAMPTZ NOT NULL,
  UNIQUE (tenant_id, user_id, idempotency_key)
);
CREATE INDEX idx_upload_expiry ON upload_sessions(status, expires_at);

CREATE TABLE storage_usage (
  tenant_id      UUID PRIMARY KEY REFERENCES tenants(id),
  used_bytes     BIGINT NOT NULL DEFAULT 0 CHECK (used_bytes >= 0),
  reserved_bytes BIGINT NOT NULL DEFAULT 0 CHECK (reserved_bytes >= 0),
  file_count     BIGINT NOT NULL DEFAULT 0,
  downloaded_bytes_month BIGINT NOT NULL DEFAULT 0,
  download_month VARCHAR(7),
  updated_at     TIMESTAMPTZ NOT NULL DEFAULT now()
);

CREATE TABLE storage_ledger (
  id           UUID PRIMARY KEY DEFAULT gen_random_uuid(),
  tenant_id    UUID NOT NULL REFERENCES tenants(id),
  file_id      UUID,
  event_type   VARCHAR(40) NOT NULL,
  delta_bytes  BIGINT NOT NULL,
  reference_id UUID,
  created_at   TIMESTAMPTZ NOT NULL DEFAULT now(),
  UNIQUE (event_type, reference_id)
);
CREATE INDEX idx_ledger_tenant ON storage_ledger(tenant_id, created_at DESC);

CREATE TABLE shared_links (
  id             UUID PRIMARY KEY DEFAULT gen_random_uuid(),
  tenant_id      UUID NOT NULL REFERENCES tenants(id),
  file_id        UUID NOT NULL,
  created_by     UUID NOT NULL REFERENCES users(id),
  token_hash     TEXT NOT NULL UNIQUE,
  expires_at     TIMESTAMPTZ,
  password_hash  TEXT,
  max_downloads  INT,
  download_count INT NOT NULL DEFAULT 0,
  created_at     TIMESTAMPTZ NOT NULL DEFAULT now(),
  revoked_at     TIMESTAMPTZ,
  FOREIGN KEY (tenant_id, file_id) REFERENCES files(tenant_id, id)
);
CREATE INDEX idx_links_tenant ON shared_links(tenant_id, created_at DESC);

CREATE TABLE file_permissions (
  id           UUID PRIMARY KEY DEFAULT gen_random_uuid(),
  tenant_id    UUID NOT NULL REFERENCES tenants(id),
  file_id      UUID NOT NULL,
  principal_id UUID NOT NULL REFERENCES users(id),
  permission   VARCHAR(20) NOT NULL CHECK (permission IN ('VIEW','EDIT')),
  granted_by   UUID NOT NULL REFERENCES users(id),
  created_at   TIMESTAMPTZ NOT NULL DEFAULT now(),
  UNIQUE (file_id, principal_id),
  FOREIGN KEY (tenant_id, file_id) REFERENCES files(tenant_id, id)
);
CREATE INDEX idx_permissions_principal ON file_permissions(principal_id);

CREATE TABLE audit_logs (
  id          UUID PRIMARY KEY DEFAULT gen_random_uuid(),
  tenant_id   UUID REFERENCES tenants(id),
  actor_id    UUID REFERENCES users(id),
  action      VARCHAR(60) NOT NULL,
  resource_type VARCHAR(40),
  resource_id UUID,
  detail      TEXT,
  ip_address  VARCHAR(64),
  created_at  TIMESTAMPTZ NOT NULL DEFAULT now()
);
CREATE INDEX idx_audit_tenant ON audit_logs(tenant_id, created_at DESC);

CREATE TABLE device_sessions (
  id                 UUID PRIMARY KEY DEFAULT gen_random_uuid(),
  user_id            UUID NOT NULL REFERENCES users(id),
  refresh_token_hash TEXT NOT NULL UNIQUE,
  user_agent         VARCHAR(500),
  ip_address         VARCHAR(64),
  created_at         TIMESTAMPTZ NOT NULL DEFAULT now(),
  last_used_at       TIMESTAMPTZ NOT NULL DEFAULT now(),
  expires_at         TIMESTAMPTZ NOT NULL,
  revoked_at         TIMESTAMPTZ
);
CREATE INDEX idx_sessions_user ON device_sessions(user_id);

CREATE TABLE password_reset_tokens (
  id         UUID PRIMARY KEY DEFAULT gen_random_uuid(),
  user_id    UUID NOT NULL REFERENCES users(id),
  token_hash TEXT NOT NULL UNIQUE,
  expires_at TIMESTAMPTZ NOT NULL,
  used_at    TIMESTAMPTZ
);

CREATE TABLE malware_scan_results (
  id         UUID PRIMARY KEY DEFAULT gen_random_uuid(),
  tenant_id  UUID NOT NULL REFERENCES tenants(id),
  file_id    UUID NOT NULL,
  object_key TEXT NOT NULL,
  verdict    VARCHAR(20) NOT NULL,
  engine     VARCHAR(40) NOT NULL,
  detail     TEXT,
  scanned_at TIMESTAMPTZ NOT NULL DEFAULT now()
);

CREATE TABLE notification_logs (
  id         UUID PRIMARY KEY DEFAULT gen_random_uuid(),
  user_id    UUID REFERENCES users(id),
  channel    VARCHAR(20) NOT NULL,
  recipient  VARCHAR(320) NOT NULL,
  subject    VARCHAR(300) NOT NULL,
  body       TEXT NOT NULL,
  created_at TIMESTAMPTZ NOT NULL DEFAULT now()
);

CREATE TABLE reconciliation_runs (
  id              UUID PRIMARY KEY DEFAULT gen_random_uuid(),
  started_at      TIMESTAMPTZ NOT NULL DEFAULT now(),
  tenants_checked INT NOT NULL DEFAULT 0,
  mismatches      INT NOT NULL DEFAULT 0,
  detail          TEXT
);

CREATE TABLE support_tickets (
  id         UUID PRIMARY KEY DEFAULT gen_random_uuid(),
  tenant_id  UUID REFERENCES tenants(id),
  user_id    UUID REFERENCES users(id),
  subject    VARCHAR(300) NOT NULL,
  message    TEXT NOT NULL,
  status     VARCHAR(20) NOT NULL DEFAULT 'OPEN',
  created_at TIMESTAMPTZ NOT NULL DEFAULT now()
);
