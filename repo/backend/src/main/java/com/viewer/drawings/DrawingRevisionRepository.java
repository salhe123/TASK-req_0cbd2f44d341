package com.viewer.drawings;

import org.springframework.data.jpa.repository.JpaRepository;

import java.util.Collection;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

public interface DrawingRevisionRepository extends JpaRepository<DrawingRevision, UUID> {

    Optional<DrawingRevision> findFirstByProjectIdAndFileSha256(UUID projectId, String fileSha256);

    Optional<DrawingRevision> findTopByDrawingIdOrderByRevisionNumberDesc(UUID drawingId);

    List<DrawingRevision> findByDrawingIdOrderByRevisionNumberAsc(UUID drawingId);

    long countByDrawingIdAndStatusIn(UUID drawingId, Collection<RevisionStatus> statuses);

    List<DrawingRevision> findByDrawingIdAndStatusOrderByRevisionNumberAsc(UUID drawingId, RevisionStatus status);

    List<DrawingRevision> findByDrawingIdAndStatusInOrderByRevisionNumberDesc(UUID drawingId, Collection<RevisionStatus> statuses);

    List<DrawingRevision> findByDrawingIdOrderByRevisionNumberDesc(UUID drawingId);

    List<DrawingRevision> findByProjectIdAndStatus(UUID projectId, RevisionStatus status);

    List<DrawingRevision> findByStatusAndSoftDeletedAtBefore(RevisionStatus status, java.time.Instant cutoff);
}
