package com.viewer.search;

import com.viewer.auth.Role;
import com.viewer.auth.User;
import com.viewer.common.ApiException;
import com.viewer.common.ErrorCodes;
import com.viewer.projects.ProjectAssignmentRepository;
import com.viewer.search.dto.SearchResponse;
import jakarta.persistence.EntityManager;
import jakarta.persistence.Query;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.math.BigDecimal;
import java.util.ArrayList;
import java.util.Collections;
import java.util.Comparator;
import java.util.List;
import java.util.Set;
import java.util.UUID;
import java.util.stream.Collectors;

@Service
public class SearchService {

    private static final Set<String> VALID_SCOPES = Set.of("projects", "drawings", "markups", "all");
    private static final int LIMIT = 50;

    private final EntityManager em;
    private final ProjectAssignmentRepository assignmentRepository;

    public SearchService(EntityManager em, ProjectAssignmentRepository assignmentRepository) {
        this.em = em;
        this.assignmentRepository = assignmentRepository;
    }

    @Transactional(readOnly = true)
    public SearchResponse search(User actor, String q, UUID projectId, String scope) {
        if (q == null || q.isBlank()) {
            throw new ApiException(HttpStatus.BAD_REQUEST, ErrorCodes.VALIDATION_FAILED,
                "q is required");
        }
        String effectiveScope = scope == null || scope.isBlank() ? "all" : scope;
        if (!VALID_SCOPES.contains(effectiveScope)) {
            throw new ApiException(HttpStatus.BAD_REQUEST, ErrorCodes.VALIDATION_FAILED,
                "scope must be one of projects|drawings|markups|all");
        }

        List<UUID> visibleProjectIds = resolveVisibleProjectIds(actor, projectId);
        // Viewer with zero assignments ⇒ nothing is visible.
        if (actor.getRole() != Role.ADMIN && visibleProjectIds.isEmpty()) {
            return new SearchResponse(effectiveScope, List.of());
        }

        List<SearchResponse.Hit> hits = new ArrayList<>();
        if ("projects".equals(effectiveScope) || "all".equals(effectiveScope)) hits.addAll(searchProjects(q, actor, visibleProjectIds));
        if ("drawings".equals(effectiveScope) || "all".equals(effectiveScope)) hits.addAll(searchDrawings(q, actor, visibleProjectIds));
        if ("markups".equals(effectiveScope) || "all".equals(effectiveScope))  hits.addAll(searchMarkups(q, actor, visibleProjectIds));

        hits.sort(Comparator.comparingDouble(SearchResponse.Hit::rank).reversed());
        if (hits.size() > LIMIT) hits = hits.subList(0, LIMIT);
        return new SearchResponse(effectiveScope, hits);
    }

    private List<UUID> resolveVisibleProjectIds(User actor, UUID projectId) {
        if (actor.getRole() == Role.ADMIN) {
            return projectId == null ? List.of() : List.of(projectId);
        }
        // Viewer: projectId limits to a single assigned project (or 404 if not assigned).
        List<UUID> assigned = assignmentRepository.findByIdUserId(actor.getId()).stream()
            .map(a -> a.getId().getProjectId())
            .collect(Collectors.toList());
        if (projectId != null) {
            if (!assigned.contains(projectId)) {
                throw new ApiException(HttpStatus.NOT_FOUND, ErrorCodes.NOT_FOUND, "Project not found");
            }
            return List.of(projectId);
        }
        return assigned;
    }

    private List<SearchResponse.Hit> searchProjects(String q, User actor, List<UUID> visibleIds) {
        StringBuilder sql = new StringBuilder(
            "SELECT id, name, ts_rank(to_tsvector('english', coalesce(name,'')), plainto_tsquery('english', :q)) AS rank "
                + "FROM projects "
                + "WHERE to_tsvector('english', coalesce(name,'')) @@ plainto_tsquery('english', :q) ");
        if (actor.getRole() != Role.ADMIN) {
            sql.append("AND id IN (:ids) ");
        } else if (!visibleIds.isEmpty()) {
            sql.append("AND id IN (:ids) ");
        }
        sql.append("ORDER BY rank DESC LIMIT :limit");
        Query query = em.createNativeQuery(sql.toString())
            .setParameter("q", q)
            .setParameter("limit", LIMIT);
        if (actor.getRole() != Role.ADMIN || !visibleIds.isEmpty()) {
            query.setParameter("ids", visibleIds);
        }
        return toHits(query.getResultList(), "Project", row ->
            new SearchResponse.Hit("Project",
                (UUID) row[0], (UUID) row[0], (String) row[1], null, asDouble(row[2])));
    }

    private List<SearchResponse.Hit> searchDrawings(String q, User actor, List<UUID> visibleIds) {
        StringBuilder sql = new StringBuilder(
            "SELECT d.id, d.project_id, coalesce(d.title, d.sheet_number), "
                + "ts_rank(to_tsvector('english', coalesce(d.title,'')), plainto_tsquery('english', :q)) AS rank "
                + "FROM drawings d "
                + "WHERE to_tsvector('english', coalesce(d.title,'')) @@ plainto_tsquery('english', :q) ");
        if (actor.getRole() != Role.ADMIN || !visibleIds.isEmpty()) {
            sql.append("AND d.project_id IN (:ids) ");
        }
        sql.append("ORDER BY rank DESC LIMIT :limit");
        Query query = em.createNativeQuery(sql.toString())
            .setParameter("q", q)
            .setParameter("limit", LIMIT);
        if (actor.getRole() != Role.ADMIN || !visibleIds.isEmpty()) {
            query.setParameter("ids", visibleIds);
        }
        return toHits(query.getResultList(), "Drawing", row ->
            new SearchResponse.Hit("Drawing",
                (UUID) row[0], (UUID) row[1], (String) row[2], null, asDouble(row[3])));
    }

    private List<SearchResponse.Hit> searchMarkups(String q, User actor, List<UUID> visibleIds) {
        StringBuilder sql = new StringBuilder(
            "SELECT m.id, r.project_id, left(coalesce(m.note_text,''), 120), "
                + "ts_rank(to_tsvector('english', coalesce(m.note_text,'')), plainto_tsquery('english', :q)) AS rank "
                + "FROM markups m "
                + "JOIN drawing_revisions r ON m.drawing_revision_id = r.id "
                + "WHERE m.deleted_at IS NULL AND "
                + "to_tsvector('english', coalesce(m.note_text,'')) @@ plainto_tsquery('english', :q) ");
        if (actor.getRole() != Role.ADMIN || !visibleIds.isEmpty()) {
            sql.append("AND r.project_id IN (:ids) ");
        }
        sql.append("ORDER BY rank DESC LIMIT :limit");
        Query query = em.createNativeQuery(sql.toString())
            .setParameter("q", q)
            .setParameter("limit", LIMIT);
        if (actor.getRole() != Role.ADMIN || !visibleIds.isEmpty()) {
            query.setParameter("ids", visibleIds);
        }
        return toHits(query.getResultList(), "Markup", row ->
            new SearchResponse.Hit("Markup",
                (UUID) row[0], (UUID) row[1], null, (String) row[2], asDouble(row[3])));
    }

    @SuppressWarnings("unchecked")
    private List<SearchResponse.Hit> toHits(List<?> rows, String type,
                                            java.util.function.Function<Object[], SearchResponse.Hit> mapper) {
        List<SearchResponse.Hit> out = new ArrayList<>();
        for (Object raw : rows) {
            if (raw instanceof Object[] arr) out.add(mapper.apply(arr));
        }
        return Collections.unmodifiableList(out);
    }

    private static double asDouble(Object v) {
        if (v instanceof Number n) return n.doubleValue();
        if (v instanceof BigDecimal bd) return bd.doubleValue();
        return 0.0;
    }
}
