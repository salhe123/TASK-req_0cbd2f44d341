-- V5 — Tighten sheet_size enum to the prompt-canonical A0..A4 set.
-- Values outside the set (ARCH_A..E, UNSIZED from V3) are normalised to NULL
-- before the CHECK is rewritten.

UPDATE drawings
SET sheet_size = NULL
WHERE sheet_size IS NOT NULL
  AND sheet_size NOT IN ('A0','A1','A2','A3','A4');

ALTER TABLE drawings DROP CONSTRAINT IF EXISTS ck_drawings_sheet_size;
ALTER TABLE drawings
    ADD CONSTRAINT ck_drawings_sheet_size
    CHECK (sheet_size IS NULL OR sheet_size IN ('A0','A1','A2','A3','A4'));
