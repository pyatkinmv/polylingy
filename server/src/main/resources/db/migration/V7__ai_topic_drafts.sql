-- AI topic drafts (docs/server-and-sync.md, D41): who may use the AI, the presets (the texts are put in by hand in the database, never by a migration),
-- and every request that reached the model. The texts of requests and answers are kept for a limited time only (AiRetention); the rest stays.
ALTER TABLE users ADD COLUMN can_use_ai boolean NOT NULL DEFAULT false;

CREATE TABLE ai_presets (
    slug            text PRIMARY KEY,
    title           text NOT NULL,
    description     text NOT NULL DEFAULT '',
    prompt          text NOT NULL,
    model           text NOT NULL,
    -- NULL: the model decides how long to think; 0: not at all
    thinking_budget int,
    enabled         boolean NOT NULL DEFAULT true,
    created_at      timestamptz NOT NULL DEFAULT now()
);

CREATE TABLE ai_requests (
    id              uuid PRIMARY KEY,
    user_id         uuid NOT NULL REFERENCES users(id),
    -- chosen by the client, so that the same request sent twice (a lost answer) is answered once and counted once
    request_key     uuid NOT NULL,
    created_at      timestamptz NOT NULL,
    preset_slug     text NOT NULL,
    model           text NOT NULL,
    course_id       uuid NOT NULL,
    -- started, ok, invalid (the model's answer did not pass the checks), unavailable and timeout (the model's side: not counted against the quota)
    status          text NOT NULL,
    attempts        int NOT NULL DEFAULT 0,
    input_tokens    int,
    output_tokens   int,
    thinking_tokens int,
    duration_ms     int,
    request_text    text,
    response_text   text,
    UNIQUE (user_id, request_key)
);
CREATE INDEX ai_requests_user_day ON ai_requests(user_id, created_at);
CREATE INDEX ai_requests_day ON ai_requests(created_at);
