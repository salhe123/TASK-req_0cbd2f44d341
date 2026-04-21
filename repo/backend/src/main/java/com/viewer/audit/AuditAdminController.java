package com.viewer.audit;

import com.viewer.audit.dto.AuditLogEntry;
import jakarta.servlet.http.HttpServletResponse;
import org.springframework.format.annotation.DateTimeFormat;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.*;

import java.io.IOException;
import java.io.PrintWriter;
import java.time.Instant;
import java.util.List;
import java.util.Map;
import java.util.UUID;

@RestController
@RequestMapping("/api/admin/audit/logs")
@PreAuthorize("hasRole('ADMIN')")
public class AuditAdminController {

    private final AuditQueryRepository queryRepository;

    public AuditAdminController(AuditQueryRepository queryRepository) {
        this.queryRepository = queryRepository;
    }

    @GetMapping
    public Map<String, Object> list(@RequestParam(required = false) UUID actorUserId,
                                    @RequestParam(required = false) UUID projectId,
                                    @RequestParam(required = false) String action,
                                    @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE_TIME) Instant dateFrom,
                                    @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE_TIME) Instant dateTo,
                                    @RequestParam(defaultValue = "0") int page,
                                    @RequestParam(defaultValue = "50") int size) {
        int clampedSize = Math.min(500, Math.max(1, size));
        int clampedPage = Math.max(0, page);
        int offset = clampedPage * clampedSize;
        List<AuditLog> rows = queryRepository.search(actorUserId, projectId, action, dateFrom, dateTo,
            offset, clampedSize);
        return Map.of(
            "page", clampedPage,
            "size", clampedSize,
            "results", rows.stream().map(AuditLogEntry::from).toList()
        );
    }

    @GetMapping("/export")
    public void export(@RequestParam(required = false) UUID actorUserId,
                       @RequestParam(required = false) UUID projectId,
                       @RequestParam(required = false) String action,
                       @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE_TIME) Instant dateFrom,
                       @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE_TIME) Instant dateTo,
                       HttpServletResponse response) throws IOException {
        response.setContentType("text/csv");
        response.setCharacterEncoding("UTF-8");
        response.setHeader(HttpHeaders.CONTENT_DISPOSITION,
            "attachment; filename=\"audit-logs.csv\"");

        try (PrintWriter w = response.getWriter()) {
            w.println("id,created_at,actor_user_id,action,resource_type,resource_id,source_ip,before_json,after_json");
            int page = 0;
            while (true) {
                List<AuditLog> batch = queryRepository.search(actorUserId, projectId, action,
                    dateFrom, dateTo, page * 500, 500);
                if (batch.isEmpty()) break;
                for (AuditLog row : batch) {
                    w.println(toCsvRow(row));
                }
                page++;
                if (batch.size() < 500) break;
            }
        }
    }

    private String toCsvRow(AuditLog row) {
        return csv(row.getId())
            + "," + csv(row.getCreatedAt())
            + "," + csv(row.getActorUserId())
            + "," + csv(row.getAction())
            + "," + csv(row.getResourceType())
            + "," + csv(row.getResourceId())
            + "," + csv(row.getSourceIp())
            + "," + csv(AuditMask.mask(row.getBeforeJson()))
            + "," + csv(AuditMask.mask(row.getAfterJson()));
    }

    private String csv(Object v) {
        if (v == null) return "";
        String s = v.toString();
        if (s.contains(",") || s.contains("\"") || s.contains("\n") || s.contains("\r")) {
            return "\"" + s.replace("\"", "\"\"") + "\"";
        }
        return s;
    }
}
