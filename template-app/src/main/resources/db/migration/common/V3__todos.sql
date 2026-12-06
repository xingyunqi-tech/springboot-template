CREATE TABLE todos (
    id          uuid PRIMARY KEY DEFAULT uuidv7(),
    owner_id    uuid        NOT NULL,
    title       text        NOT NULL,
    description text,
    status      text        NOT NULL DEFAULT 'open' CHECK (status IN ('open', 'done')),
    due_date    date,
    version     bigint      NOT NULL DEFAULT 0,
    created_at  timestamptz NOT NULL DEFAULT now(),
    updated_at  timestamptz NOT NULL DEFAULT now()
);
CREATE INDEX todos_owner_id_idx ON todos (owner_id, created_at DESC, id DESC);
