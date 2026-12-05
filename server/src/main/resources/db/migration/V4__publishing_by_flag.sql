-- Publishing to the catalog is a right of the person, not a separate token (docs/server-and-sync.md, D21 replaced): a session of a user with
-- can_publish may publish and delete its own courses. The flag is set by hand in the database (no roles yet).
ALTER TABLE users ADD COLUMN can_publish boolean NOT NULL DEFAULT false;
DROP TABLE publish_tokens;
