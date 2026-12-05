-- Published courses (docs/server-i3-plan.md, step 3.4). visibility is always 'public' for now (docs/server-and-sync.md, section 12).
CREATE TABLE courses (
    id            uuid PRIMARY KEY,
    slug          text NOT NULL,
    name          text NOT NULL,
    owner_user_id uuid NOT NULL REFERENCES users(id),
    visibility    text NOT NULL DEFAULT 'public',
    created_at    timestamptz NOT NULL DEFAULT now(),
    -- A deleted course is kept and not offered in the catalog; learners who have it keep it (D27).
    deleted_at    timestamptz
);

-- Every published version, the whole document; hash is of the content (the same file again is no new version).
CREATE TABLE course_versions (
    course_id       uuid NOT NULL REFERENCES courses(id),
    version         int NOT NULL,
    hash            text NOT NULL,
    min_app_version text NOT NULL,
    body            text NOT NULL,
    published_at    timestamptz NOT NULL DEFAULT now(),
    PRIMARY KEY (course_id, version)
);

-- The author's tokens for publishing (D21): only the hash is kept, the token is shown once.
CREATE TABLE publish_tokens (
    id         uuid PRIMARY KEY,
    user_id    uuid NOT NULL REFERENCES users(id),
    token_hash text NOT NULL UNIQUE,
    scope      text NOT NULL DEFAULT 'publish',
    name       text NOT NULL,
    created_at timestamptz NOT NULL DEFAULT now(),
    revoked_at timestamptz
);
CREATE INDEX publish_tokens_user ON publish_tokens(user_id);

-- One-time codes that let a publication which loses ids (kind 'ids-removed') or a deletion (kind 'delete') go through (D21, D27).
-- A code is for one user, one course and the very content it was issued for.
CREATE TABLE confirm_codes (
    code_hash    text PRIMARY KEY,
    user_id      uuid NOT NULL REFERENCES users(id),
    course_id    uuid NOT NULL,
    kind         text NOT NULL,
    content_hash text NOT NULL,
    expires_at   timestamptz NOT NULL,
    used_at      timestamptz
);
