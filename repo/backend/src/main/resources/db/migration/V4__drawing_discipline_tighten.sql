-- V4 — Tighten discipline enum to the prompt-canonical set of 5 values.
-- Values outside the set are normalised to NULL so the new CHECK passes.

UPDATE drawings
SET discipline = NULL
WHERE discipline IS NOT NULL
  AND discipline NOT IN ('ARCHITECTURAL','STRUCTURAL','MECHANICAL','ELECTRICAL','PLUMBING');

UPDATE drawing_revisions
SET discipline = NULL
WHERE discipline IS NOT NULL
  AND discipline NOT IN ('ARCHITECTURAL','STRUCTURAL','MECHANICAL','ELECTRICAL','PLUMBING');

ALTER TABLE drawings DROP CONSTRAINT IF EXISTS ck_drawings_discipline;
ALTER TABLE drawings
    ADD CONSTRAINT ck_drawings_discipline
    CHECK (discipline IS NULL OR discipline IN (
        'ARCHITECTURAL','STRUCTURAL','MECHANICAL','ELECTRICAL','PLUMBING'));

ALTER TABLE drawing_revisions DROP CONSTRAINT IF EXISTS ck_drawing_revisions_discipline;
ALTER TABLE drawing_revisions
    ADD CONSTRAINT ck_drawing_revisions_discipline
    CHECK (discipline IS NULL OR discipline IN (
        'ARCHITECTURAL','STRUCTURAL','MECHANICAL','ELECTRICAL','PLUMBING'));
