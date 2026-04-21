package com.viewer.revisions;

import com.viewer.audit.AuditAction;
import com.viewer.audit.AuditService;
import com.viewer.drawings.Drawing;
import com.viewer.drawings.DrawingRepository;
import com.viewer.drawings.DrawingRevision;
import com.viewer.drawings.DrawingRevisionRepository;
import com.viewer.drawings.RevisionStatus;
import com.viewer.projects.Project;
import com.viewer.projects.ProjectRepository;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;

import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.util.Comparator;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

/**
 * plan.md §7: Retention — daily @ 02:00 local.
 *
 * For each project with retention_enabled = true, for each drawing:
 *   - soft-delete revisions older than retention_days
 *   - always preserve the 2 most recent ACTIVE revisions (exception 1)
 *   - never auto-soft-delete PINNED revisions (exception 2)
 *
 * Writes one RETENTION_APPLIED audit row per drawing actually affected.
 */
@Component
public class RetentionJob {

    private static final Logger log = LoggerFactory.getLogger(RetentionJob.class);
    private static final int PRESERVED_RECENT = 2;

    private final ProjectRepository projectRepository;
    private final DrawingRepository drawingRepository;
    private final DrawingRevisionRepository revisionRepository;
    private final AuditService auditService;
    private final Clock clock;

    public RetentionJob(ProjectRepository projectRepository,
                        DrawingRepository drawingRepository,
                        DrawingRevisionRepository revisionRepository,
                        AuditService auditService,
                        Clock clock) {
        this.projectRepository = projectRepository;
        this.drawingRepository = drawingRepository;
        this.revisionRepository = revisionRepository;
        this.auditService = auditService;
        this.clock = clock;
    }

    @Scheduled(cron = "0 0 2 * * *", zone = "${user.timezone:UTC}")
    public void runScheduled() {
        RetentionSummary summary = run();
        log.info("Retention job complete: {} drawings affected, {} revisions soft-deleted",
            summary.drawingsAffected(), summary.revisionsSoftDeleted());
    }

    @Transactional
    public RetentionSummary run() {
        Instant now = Instant.now(clock);
        int affectedDrawings = 0;
        int softDeleted = 0;

        for (Project project : projectRepository.findAll()) {
            if (!project.isRetentionEnabled()) continue;
            int retentionDays = project.getRetentionDays();
            if (retentionDays < 30 || retentionDays > 3650) continue;
            Instant cutoff = now.minus(Duration.ofDays(retentionDays));

            Map<java.util.UUID, List<DrawingRevision>> byDrawing = new HashMap<>();
            for (DrawingRevision r : revisionRepository.findByProjectIdAndStatus(project.getId(), RevisionStatus.ACTIVE)) {
                byDrawing.computeIfAbsent(r.getDrawingId(), k -> new java.util.ArrayList<>()).add(r);
            }

            for (Map.Entry<java.util.UUID, List<DrawingRevision>> e : byDrawing.entrySet()) {
                List<DrawingRevision> active = e.getValue();
                active.sort(Comparator.comparing(DrawingRevision::getUploadedAt).reversed());

                int evictedForDrawing = 0;
                // Skip the 2 most recent ACTIVE; inspect the rest.
                for (int i = PRESERVED_RECENT; i < active.size(); i++) {
                    DrawingRevision candidate = active.get(i);
                    if (candidate.getUploadedAt().isBefore(cutoff)) {
                        candidate.setStatus(RevisionStatus.SOFT_DELETED);
                        candidate.setSoftDeletedAt(now);
                        revisionRepository.save(candidate);
                        evictedForDrawing++;
                    }
                }

                if (evictedForDrawing > 0) {
                    affectedDrawings++;
                    softDeleted += evictedForDrawing;
                    auditService.record(AuditAction.RETENTION_APPLIED, null, "system",
                        "Drawing", e.getKey(), null,
                        "{\"softDeleted\":" + evictedForDrawing
                            + ",\"retentionDays\":" + retentionDays + "}");
                }
            }
        }

        return new RetentionSummary(affectedDrawings, softDeleted);
    }

    public record RetentionSummary(int drawingsAffected, int revisionsSoftDeleted) {}
}
