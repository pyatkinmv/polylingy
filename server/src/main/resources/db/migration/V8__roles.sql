-- Roles instead of flags on the user (D44): a person has exactly one role, and what a role may do is a JSON of rights in the role's row
-- (`permissions`), like the plans of Dictara. A right that is not in the JSON is not granted. The rights now: `publish` (publish a new
-- version of any course, delete a course from the catalog, add a topic) and `ai` (AI drafts of topics). The owner of a course
-- (`courses.owner_user_id`) is only a record of who first published it; no check looks at it. Roles are given by hand in the database.
CREATE TABLE roles (
    name        text PRIMARY KEY,
    permissions jsonb NOT NULL DEFAULT '{}'
);

INSERT INTO roles(name, permissions) VALUES
    ('user',  '{}'),
    ('admin', '{"publish": true, "ai": true}');

ALTER TABLE users ADD COLUMN role text NOT NULL DEFAULT 'user' REFERENCES roles(name);

-- Whoever could publish or use the AI becomes an admin: there are only two roles.
UPDATE users SET role = 'admin' WHERE can_publish OR can_use_ai;

ALTER TABLE users DROP COLUMN can_publish;
ALTER TABLE users DROP COLUMN can_use_ai;
