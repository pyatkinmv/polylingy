-- One row per person; everything else refers to it. deleted_at is for the day accounts can be deleted (D24).
CREATE TABLE users (
    id          uuid PRIMARY KEY,
    created_at  timestamptz NOT NULL DEFAULT now(),
    deleted_at  timestamptz,
    -- The number of the last journal event of this user; taken under the row's lock so that numbers come in the order of commit.
    journal_seq bigint NOT NULL DEFAULT 0
);

-- A way of signing in (D20): one person may have several.
CREATE TABLE user_identities (
    user_id    uuid NOT NULL REFERENCES users(id),
    provider   text NOT NULL,
    subject    text NOT NULL,
    email      text,
    created_at timestamptz NOT NULL DEFAULT now(),
    PRIMARY KEY (provider, subject)
);
CREATE INDEX user_identities_user ON user_identities(user_id);

-- A device's session (D25): only the hash of the token is kept; no expiry, ended by revoking.
CREATE TABLE sessions (
    id           uuid PRIMARY KEY,
    user_id      uuid NOT NULL REFERENCES users(id),
    token_hash   text NOT NULL UNIQUE,
    device_id    uuid NOT NULL,
    device_name  text NOT NULL,
    created_at   timestamptz NOT NULL DEFAULT now(),
    last_used_at timestamptz NOT NULL DEFAULT now(),
    revoked_at   timestamptz
);
CREATE INDEX sessions_user ON sessions(user_id);
