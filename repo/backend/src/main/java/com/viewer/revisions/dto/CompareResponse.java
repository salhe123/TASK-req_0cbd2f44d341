package com.viewer.revisions.dto;

import java.util.UUID;

/**
 * plan.md §7: "Split-pane comparison is rendered client-side — server only
 * returns metadata and file URLs for both revisions. Do not composite two
 * drawings into one server-side image."
 */
public record CompareResponse(
    UUID drawingId,
    RevisionResponse left,
    RevisionResponse right
) {}
