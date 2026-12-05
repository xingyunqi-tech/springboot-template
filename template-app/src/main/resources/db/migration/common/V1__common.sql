-- 签发与验证角色都迁移的表；引用用户只存 id（约定 §10），不建外键。

CREATE TABLE files (
    id           uuid PRIMARY KEY DEFAULT uuidv7(),
    owner_id     uuid        NOT NULL,
    purpose      text        NOT NULL,
    name         text        NOT NULL,
    storage_key  text        NOT NULL UNIQUE,
    content_type text        NOT NULL,
    size         bigint      NOT NULL CHECK (size >= 0),
    sha256       text        NOT NULL,
    created_at   timestamptz NOT NULL DEFAULT now(),
    updated_at   timestamptz NOT NULL DEFAULT now()
);

CREATE INDEX files_owner_id_idx ON files (owner_id, created_at);

CREATE TABLE audit_logs (
    id            uuid PRIMARY KEY DEFAULT uuidv7(),
    actor_id      uuid,
    action        text        NOT NULL,
    resource_type text        NOT NULL,
    resource_id   text,
    request_id    text,
    ip            text,
    metadata      jsonb       NOT NULL DEFAULT '{}'::jsonb,
    created_at    timestamptz NOT NULL DEFAULT now()
);

CREATE INDEX audit_logs_created_at_idx ON audit_logs (created_at DESC, id DESC);
CREATE INDEX audit_logs_actor_id_idx ON audit_logs (actor_id, created_at DESC);
