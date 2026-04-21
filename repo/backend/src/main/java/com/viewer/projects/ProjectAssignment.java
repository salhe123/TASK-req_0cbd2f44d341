package com.viewer.projects;

import jakarta.persistence.EmbeddedId;
import jakarta.persistence.Entity;
import jakarta.persistence.Table;

@Entity
@Table(name = "project_assignments")
public class ProjectAssignment {

    @EmbeddedId
    private ProjectAssignmentId id;

    public ProjectAssignment() {}

    public ProjectAssignment(ProjectAssignmentId id) {
        this.id = id;
    }

    public ProjectAssignmentId getId() { return id; }
    public void setId(ProjectAssignmentId id) { this.id = id; }
}
