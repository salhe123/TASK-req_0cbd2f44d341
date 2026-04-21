package com.viewer.viewer;

import org.springframework.data.jpa.repository.JpaRepository;

import java.util.Optional;

public interface ViewerStateRepository extends JpaRepository<ViewerState, ViewerStateId> {
    Optional<ViewerState> findByUserIdAndDrawingId(java.util.UUID userId, java.util.UUID drawingId);
}
