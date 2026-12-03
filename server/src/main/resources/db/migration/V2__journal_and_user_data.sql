-- The journal of a learner (D9, D13): of an event only the envelope is read, the body is kept as text, byte for byte.
CREATE TABLE journal (
    user_id        uuid   NOT NULL REFERENCES users(id),
    seq            bigint NOT NULL,
    event_id       uuid   NOT NULL,
    device_id      uuid   NOT NULL,
    occurred_at    timestamptz NOT NULL,
    received_at    timestamptz NOT NULL DEFAULT now(),
    schema_version integer NOT NULL,
    event_type     text   NOT NULL,
    course_id      uuid,
    body           text   NOT NULL,
    PRIMARY KEY (user_id, seq),
    UNIQUE (user_id, event_id)
);

-- The settings of one course of one learner, all of them as one set; the last change wins (D16). The body is opaque to the server.
CREATE TABLE user_settings (
    user_id    uuid NOT NULL REFERENCES users(id),
    course_id  uuid NOT NULL,
    updated_at timestamptz NOT NULL,
    body       text NOT NULL,
    PRIMARY KEY (user_id, course_id)
);

-- "My courses" (D15): a row is kept also after the course was taken out of the list, so that every device learns of it.
CREATE TABLE user_courses (
    user_id    uuid NOT NULL REFERENCES users(id),
    course_id  uuid NOT NULL,
    present    boolean NOT NULL,
    changed_at timestamptz NOT NULL,
    PRIMARY KEY (user_id, course_id)
);
