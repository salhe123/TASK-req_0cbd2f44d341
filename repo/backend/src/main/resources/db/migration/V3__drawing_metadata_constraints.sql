-- V3 — Constrain discipline and sheet_size to a known enumeration so metadata
-- driven filtering/search is reliable.
--
-- discipline enum:  plan.md §1 / AIA-style disciplines. Uppercase codes.
-- sheet_size enum:  ISO A0-A4 plus imperial ARCH_A..E plus UNSIZED for
--                   drawings imported before metadata was known.
--
-- Existing rows with out-of-range values are normalised to NULL so the
-- constraint can be added without losing rows. NULL is still allowed.

UPDATE drawings
SET discipline = NULL
WHERE discipline IS NOT NULL
  AND discipline NOT IN ('ARCHITECTURAL','STRUCTURAL','MECHANICAL','ELECTRICAL',
                         'PLUMBING','CIVIL','LANDSCAPE','FIRE_PROTECTION',
                         'TELECOM','GENERAL');

UPDATE drawings
SET sheet_size = NULL
WHERE sheet_size IS NOT NULL
  AND sheet_size NOT IN ('A0','A1','A2','A3','A4',
                         'ARCH_A','ARCH_B','ARCH_C','ARCH_D','ARCH_E',
                         'UNSIZED');

UPDATE drawing_revisions
SET discipline = NULL
WHERE discipline IS NOT NULL
  AND discipline NOT IN ('ARCHITECTURAL','STRUCTURAL','MECHANICAL','ELECTRICAL',
                         'PLUMBING','CIVIL','LANDSCAPE','FIRE_PROTECTION',
                         'TELECOM','GENERAL');

ALTER TABLE drawings
    ADD CONSTRAINT ck_drawings_discipline
    CHECK (discipline IS NULL OR discipline IN (
        'ARCHITECTURAL','STRUCTURAL','MECHANICAL','ELECTRICAL',
        'PLUMBING','CIVIL','LANDSCAPE','FIRE_PROTECTION',
        'TELECOM','GENERAL'));

ALTER TABLE drawings
    ADD CONSTRAINT ck_drawings_sheet_size
    CHECK (sheet_size IS NULL OR sheet_size IN (
        'A0','A1','A2','A3','A4',
        'ARCH_A','ARCH_B','ARCH_C','ARCH_D','ARCH_E',
        'UNSIZED'));

ALTER TABLE drawing_revisions
    ADD CONSTRAINT ck_drawing_revisions_discipline
    CHECK (discipline IS NULL OR discipline IN (
        'ARCHITECTURAL','STRUCTURAL','MECHANICAL','ELECTRICAL',
        'PLUMBING','CIVIL','LANDSCAPE','FIRE_PROTECTION',
        'TELECOM','GENERAL'));
