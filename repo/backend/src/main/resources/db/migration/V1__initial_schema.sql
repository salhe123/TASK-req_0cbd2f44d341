-- V1 — Initial schema for Construction Drawing Viewer & Markup Management System.
-- All PKs are UUID, all timestamps are TIMESTAMPTZ in UTC.
-- PostgreSQL 13+ provides gen_random_uuid() without pgcrypto.

----------------------------------------------------------------------
-- Identity & access
----------------------------------------------------------------------
CREATE TABLE users (
    id                UUID         PRIMARY KEY DEFAULT gen_random_uuid(),
    username          VARCHAR(100) NOT NULL,
    password_hash     VARCHAR(255) NOT NULL,
    role              VARCHAR(20)  NOT NULL,
    failed_attempts   INTEGER      NOT NULL DEFAULT 0,
    first_failed_at   TIMESTAMPTZ,
    locked_until      TIMESTAMPTZ,
    last_activity_at  TIMESTAMPTZ,
    is_active         BOOLEAN      NOT NULL DEFAULT TRUE,
    created_at        TIMESTAMPTZ  NOT NULL DEFAULT now(),
    CONSTRAINT uq_users_username UNIQUE (username),
    CONSTRAINT ck_users_role CHECK (role IN ('ADMIN', 'VIEWER'))
);

CREATE TABLE sessions (
    id                UUID         PRIMARY KEY DEFAULT gen_random_uuid(),
    user_id           UUID         NOT NULL REFERENCES users(id) ON DELETE CASCADE,
    token_hash        VARCHAR(255) NOT NULL,
    issued_at         TIMESTAMPTZ  NOT NULL DEFAULT now(),
    last_activity_at  TIMESTAMPTZ  NOT NULL DEFAULT now(),
    expires_at        TIMESTAMPTZ  NOT NULL,
    revoked_at        TIMESTAMPTZ,
    source_ip         VARCHAR(64)
);
CREATE INDEX idx_sessions_user ON sessions(user_id);
CREATE INDEX idx_sessions_token_hash ON sessions(token_hash);

----------------------------------------------------------------------
-- Projects & drawings
----------------------------------------------------------------------
CREATE TABLE projects (
    id                 UUID         PRIMARY KEY DEFAULT gen_random_uuid(),
    name               VARCHAR(255) NOT NULL,
    description        TEXT,
    default_unit       VARCHAR(20)  NOT NULL DEFAULT 'FEET_INCHES',
    retention_days     INTEGER      NOT NULL DEFAULT 365,
    retention_enabled  BOOLEAN      NOT NULL DEFAULT TRUE,
    created_at         TIMESTAMPTZ  NOT NULL DEFAULT now(),
    created_by         UUID         REFERENCES users(id),
    CONSTRAINT ck_projects_unit CHECK (default_unit IN ('FEET_INCHES','METRIC_MM','METRIC_M','UNITLESS')),
    CONSTRAINT ck_projects_retention CHECK (retention_days BETWEEN 30 AND 3650)
);
CREATE INDEX idx_projects_name_tsv ON projects USING gin (to_tsvector('english', coalesce(name, '')));

CREATE TABLE project_assignments (
    user_id    UUID NOT NULL REFERENCES users(id)    ON DELETE CASCADE,
    project_id UUID NOT NULL REFERENCES projects(id) ON DELETE CASCADE,
    PRIMARY KEY (user_id, project_id)
);
CREATE INDEX idx_project_assignments_project ON project_assignments(project_id);

CREATE TABLE drawings (
    id            UUID         PRIMARY KEY DEFAULT gen_random_uuid(),
    project_id    UUID         NOT NULL REFERENCES projects(id) ON DELETE CASCADE,
    sheet_number  VARCHAR(100) NOT NULL,
    title         VARCHAR(255),
    discipline    VARCHAR(50),
    sheet_size    VARCHAR(50),
    native_unit   VARCHAR(20)  NOT NULL DEFAULT 'UNITLESS',
    CONSTRAINT ck_drawings_unit CHECK (native_unit IN ('FEET_INCHES','METRIC_MM','METRIC_M','UNITLESS'))
);
CREATE UNIQUE INDEX uq_drawings_project_sheet ON drawings(project_id, LOWER(sheet_number));
CREATE INDEX idx_drawings_title_tsv ON drawings USING gin (to_tsvector('english', coalesce(title, '')));

-- project_id and discipline denormalized from drawings to honour the
-- composite index (project_id, discipline, uploaded_at) called for in plan.md §1.
CREATE TABLE drawing_revisions (
    id               UUID         PRIMARY KEY DEFAULT gen_random_uuid(),
    drawing_id       UUID         NOT NULL REFERENCES drawings(id) ON DELETE CASCADE,
    project_id       UUID         NOT NULL REFERENCES projects(id) ON DELETE CASCADE,
    discipline       VARCHAR(50),
    revision_number  INTEGER      NOT NULL,
    file_sha256      CHAR(64)     NOT NULL,
    file_path        VARCHAR(1024) NOT NULL,
    uploaded_at      TIMESTAMPTZ  NOT NULL DEFAULT now(),
    uploaded_by      UUID         REFERENCES users(id),
    status           VARCHAR(20)  NOT NULL DEFAULT 'ACTIVE',
    thumbnail_path   VARCHAR(1024),
    soft_deleted_at  TIMESTAMPTZ,
    CONSTRAINT ck_revision_status CHECK (status IN ('ACTIVE','SOFT_DELETED','PINNED')),
    CONSTRAINT uq_revisions_drawing_num UNIQUE (drawing_id, revision_number)
);
CREATE INDEX idx_revisions_sha256_project ON drawing_revisions(file_sha256, project_id);
CREATE INDEX idx_revisions_filter ON drawing_revisions(project_id, discipline, uploaded_at);

CREATE TABLE drawing_layers (
    id                    UUID         PRIMARY KEY DEFAULT gen_random_uuid(),
    drawing_revision_id   UUID         NOT NULL REFERENCES drawing_revisions(id) ON DELETE CASCADE,
    layer_name            VARCHAR(255) NOT NULL,
    color_rgb             INTEGER      NOT NULL DEFAULT 0,
    default_visible       BOOLEAN      NOT NULL DEFAULT TRUE
);
CREATE INDEX idx_layers_revision ON drawing_layers(drawing_revision_id);

CREATE TABLE viewer_states (
    user_id           UUID             NOT NULL REFERENCES users(id)    ON DELETE CASCADE,
    drawing_id        UUID             NOT NULL REFERENCES drawings(id) ON DELETE CASCADE,
    zoom_percent      INTEGER          NOT NULL DEFAULT 100,
    pan_x             DOUBLE PRECISION NOT NULL DEFAULT 0,
    pan_y             DOUBLE PRECISION NOT NULL DEFAULT 0,
    rotation_degrees  INTEGER          NOT NULL DEFAULT 0,
    hidden_layers     JSONB            NOT NULL DEFAULT '[]'::jsonb,
    snap_enabled      BOOLEAN          NOT NULL DEFAULT FALSE,
    updated_at        TIMESTAMPTZ      NOT NULL DEFAULT now(),
    PRIMARY KEY (user_id, drawing_id),
    CONSTRAINT ck_viewer_zoom CHECK (zoom_percent BETWEEN 10 AND 2000),
    CONSTRAINT ck_viewer_rotation CHECK (rotation_degrees IN (0, 90, 180, 270))
);

----------------------------------------------------------------------
-- Markups
----------------------------------------------------------------------
CREATE TABLE markups (
    id                     UUID         PRIMARY KEY DEFAULT gen_random_uuid(),
    drawing_revision_id    UUID         NOT NULL REFERENCES drawing_revisions(id) ON DELETE CASCADE,
    author_user_id         UUID         REFERENCES users(id),
    type                   VARCHAR(20)  NOT NULL,
    geometry_json          JSONB        NOT NULL,
    note_text              TEXT,
    color                  VARCHAR(20)  NOT NULL,
    copied_from_markup_id  UUID         REFERENCES markups(id),
    created_at             TIMESTAMPTZ  NOT NULL DEFAULT now(),
    updated_at             TIMESTAMPTZ  NOT NULL DEFAULT now(),
    deleted_at             TIMESTAMPTZ,
    CONSTRAINT ck_markup_type CHECK (type IN ('PIN','SKETCH','HIGHLIGHT_RECT')),
    CONSTRAINT ck_markup_color CHECK (color IN ('RED','BLUE','GREEN','BLACK'))
);
CREATE INDEX idx_markups_revision ON markups(drawing_revision_id);
CREATE INDEX idx_markups_note_tsv ON markups USING gin (to_tsvector('english', coalesce(note_text, '')));

----------------------------------------------------------------------
-- Audit
----------------------------------------------------------------------
-- Append-only. Retention enforced by BEFORE-INSERT trigger (V2) keeping
-- no more than 10000 rows via FIFO eviction. Intentionally no FK on
-- actor_user_id so logs survive user deletion.
CREATE TABLE audit_logs (
    id              UUID         PRIMARY KEY DEFAULT gen_random_uuid(),
    actor_user_id   UUID,
    action          VARCHAR(50)  NOT NULL,
    resource_type   VARCHAR(50),
    resource_id     UUID,
    source_ip       VARCHAR(64),
    before_json     JSONB,
    after_json      JSONB,
    created_at      TIMESTAMPTZ  NOT NULL DEFAULT now()
);
CREATE INDEX idx_audit_created ON audit_logs(created_at);
CREATE INDEX idx_audit_actor ON audit_logs(actor_user_id);
CREATE INDEX idx_audit_action ON audit_logs(action);

----------------------------------------------------------------------
-- Backups
----------------------------------------------------------------------
CREATE TABLE backup_archives (
    id          UUID         PRIMARY KEY DEFAULT gen_random_uuid(),
    file_path   VARCHAR(1024) NOT NULL,
    size_bytes  BIGINT        NOT NULL DEFAULT 0,
    created_at  TIMESTAMPTZ   NOT NULL DEFAULT now()
);

CREATE TABLE restore_events (
    id                     UUID         PRIMARY KEY DEFAULT gen_random_uuid(),
    archive_id             UUID         REFERENCES backup_archives(id),
    administrator_user_id  UUID,
    started_at             TIMESTAMPTZ  NOT NULL DEFAULT now(),
    finished_at            TIMESTAMPTZ,
    outcome                VARCHAR(20),
    CONSTRAINT ck_restore_outcome CHECK (outcome IS NULL OR outcome IN ('SUCCESS','FAILED','IN_PROGRESS'))
);
