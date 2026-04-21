package com.viewer.drawings;

import org.springframework.data.jpa.repository.JpaRepository;

import java.util.List;
import java.util.UUID;

public interface DrawingLayerRepository extends JpaRepository<DrawingLayer, UUID> {
    List<DrawingLayer> findByDrawingRevisionIdOrderByLayerNameAsc(UUID drawingRevisionId);
}
