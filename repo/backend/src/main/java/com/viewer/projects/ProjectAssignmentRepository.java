package com.viewer.projects;

import org.springframework.data.jpa.repository.JpaRepository;

import java.util.List;
import java.util.UUID;

public interface ProjectAssignmentRepository extends JpaRepository<ProjectAssignment, ProjectAssignmentId> {
    List<ProjectAssignment> findByIdUserId(UUID userId);
    boolean existsByIdUserIdAndIdProjectId(UUID userId, UUID projectId);
    void deleteByIdProjectId(UUID projectId);
}
