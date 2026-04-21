-- V6 — Per-drawing scale factor.
--
-- Measurements in the viewer apply this multiplier to the raw Euclidean
-- coordinate delta before formatting per native_unit. A value of 1.0
-- treats the drawing's coordinate units as 1:1 (the behaviour prior to
-- this migration). Admins can edit the value via PATCH /api/drawings/{id}
-- so operators can calibrate against a known dimension on the sheet.

ALTER TABLE drawings
    ADD COLUMN scale_factor DOUBLE PRECISION NOT NULL DEFAULT 1.0;

ALTER TABLE drawings
    ADD CONSTRAINT ck_drawings_scale_factor_positive
    CHECK (scale_factor > 0);
