package com.viewer.audit;

import jakarta.persistence.EntityManager;
import jakarta.persistence.Query;
import org.springframework.stereotype.Repository;

import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;

@Repository
public class AuditQueryRepository {

    private final EntityManager em;

    public AuditQueryRepository(EntityManager em) {
        this.em = em;
    }

    /**
     * Search audit logs by actor/project/action/date.
     *
     * Project filter semantics: when `projectId` is present, the result includes
     * every action whose resource belongs to that project, not just rows where
     * resource_type = 'Project'. That covers:
     *   - Project / ProjectAssignment actions keyed by the project id
     *   - Drawing actions whose drawing.project_id matches
     *   - DrawingRevision actions whose revision.project_id matches
     *   - Markup actions on a revision that belongs to the project
     *   - BackupArchive / system actions are excluded from project-scoped queries
     */
    @SuppressWarnings("unchecked")
    public List<AuditLog> search(UUID actorUserId, UUID projectId, String action,
                                 Instant dateFrom, Instant dateTo,
                                 int offset, int limit) {
        StringBuilder sql = new StringBuilder("SELECT a.* FROM audit_logs a WHERE 1=1 ");
        List<Object[]> binds = new ArrayList<>();

        if (actorUserId != null) { sql.append(" AND a.actor_user_id = ?"); binds.add(new Object[]{actorUserId}); }
        if (projectId != null) {
            sql.append(" AND (")
               .append("    (a.resource_type IN ('Project','ProjectAssignment') AND a.resource_id = ?)")
               .append(" OR (a.resource_type = 'Drawing' AND a.resource_id IN (SELECT d.id FROM drawings d WHERE d.project_id = ?))")
               .append(" OR (a.resource_type = 'DrawingRevision' AND a.resource_id IN (SELECT r.id FROM drawing_revisions r WHERE r.project_id = ?))")
               .append(" OR (a.resource_type = 'Markup' AND a.resource_id IN (SELECT m.id FROM markups m JOIN drawing_revisions r ON m.drawing_revision_id = r.id WHERE r.project_id = ?))")
               .append(")");
            binds.add(new Object[]{projectId});
            binds.add(new Object[]{projectId});
            binds.add(new Object[]{projectId});
            binds.add(new Object[]{projectId});
        }
        if (action != null && !action.isBlank()) { sql.append(" AND a.action = ?"); binds.add(new Object[]{action}); }
        if (dateFrom != null) { sql.append(" AND a.created_at >= ?"); binds.add(new Object[]{dateFrom}); }
        if (dateTo != null)   { sql.append(" AND a.created_at <  ?"); binds.add(new Object[]{dateTo}); }

        sql.append(" ORDER BY a.created_at DESC");

        Query q = em.createNativeQuery(sql.toString(), AuditLog.class);
        int idx = 1;
        for (Object[] b : binds) q.setParameter(idx++, b[0]);
        q.setFirstResult(Math.max(0, offset));
        q.setMaxResults(Math.min(500, Math.max(1, limit)));
        return (List<AuditLog>) q.getResultList();
    }
}
