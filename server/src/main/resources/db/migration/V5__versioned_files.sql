-- Every published version keeps its own whole archive (D39): `file_key` says where it is in the file store, e.g. courses/movies_english/v29.zip.
-- NULL for versions published before this: only the last of them has a file, under the old key courses/<id>/latest.zip (the code falls back to it).
ALTER TABLE course_versions ADD COLUMN file_key text;

-- The slug is chosen once, when the course is first published, and then stays (it is in the paths of the files): so it must be unique.
UPDATE courses c SET slug = c.slug || '_' || substr(c.id::text, 1, 8)
 WHERE c.id <> (SELECT o.id FROM courses o WHERE o.slug = c.slug ORDER BY o.created_at, o.id LIMIT 1);
CREATE UNIQUE INDEX courses_slug ON courses(slug);
