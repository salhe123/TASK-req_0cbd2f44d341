package com.viewer.markups;

import org.springframework.data.jpa.repository.JpaRepository;

import java.util.List;
import java.util.UUID;

public interface MarkupRepository extends JpaRepository<Markup, UUID> {

    List<Markup> findByDrawingRevisionIdAndDeletedAtIsNullOrderByCreatedAtAsc(UUID drawingRevisionId);

    List<Markup> findByDrawingRevisionIdOrderByCreatedAtAsc(UUID drawingRevisionId);
}
