-- The cover of a version of a course (D40): the name of a file in the store under covers/, made of the hash of its content and its extension
-- (e.g. 3f9a….png), so that the same picture is kept once however many versions and courses use it. NULL: the version has no cover.
ALTER TABLE course_versions ADD COLUMN cover text;
