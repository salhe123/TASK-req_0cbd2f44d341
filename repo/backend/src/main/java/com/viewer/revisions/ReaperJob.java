package com.viewer.revisions;

import com.viewer.drawings.DrawingRevision;
import com.viewer.drawings.DrawingRevisionRepository;
import com.viewer.drawings.RevisionStatus;
import com.viewer.drawings.storage.DrawingFileStorage;
import com.viewer.markups.MarkupRepository;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;

import java.nio.file.Path;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.util.List;

/**
 * plan.md §7: Reaper — daily @ 03:00 local.
 *
 *   - Hard-delete files for revisions SOFT_DELETED &gt; 30 days ago.
 *   - Skip any revision still referenced by live (non-deleted) markups.
 *
 * The revision row itself is retained for audit cross-references; only its
 * stored file bytes + thumbnail are reaped. (If a future phase needs hard
 * row deletion we can add it here.)
 */
@Component
public class ReaperJob {

    private static final Logger log = LoggerFactory.getLogger(ReaperJob.class);
    private static final int COOLING_PERIOD_DAYS = 30;

    private final DrawingRevisionRepository revisionRepository;
    private final MarkupRepository markupRepository;
    private final DrawingFileStorage fileStorage;
    private final Clock clock;

    public ReaperJob(DrawingRevisionRepository revisionRepository,
                     MarkupRepository markupRepository,
                     DrawingFileStorage fileStorage,
                     Clock clock) {
        this.revisionRepository = revisionRepository;
        this.markupRepository = markupRepository;
        this.fileStorage = fileStorage;
        this.clock = clock;
    }

    @Scheduled(cron = "0 0 3 * * *", zone = "${user.timezone:UTC}")
    public void runScheduled() {
        ReaperSummary summary = run();
        log.info("Reaper job complete: {} revisions reaped, {} skipped (referenced)",
            summary.reaped(), summary.skippedDueToReferences());
    }

    @Transactional
    public ReaperSummary run() {
        Instant cutoff = Instant.now(clock).minus(Duration.ofDays(COOLING_PERIOD_DAYS));
        int reaped = 0;
        int skipped = 0;

        List<DrawingRevision> candidates = revisionRepository
            .findByStatusAndSoftDeletedAtBefore(RevisionStatus.SOFT_DELETED, cutoff);

        for (DrawingRevision r : candidates) {
            boolean hasLiveMarkups = !markupRepository
                .findByDrawingRevisionIdAndDeletedAtIsNullOrderByCreatedAtAsc(r.getId()).isEmpty();
            if (hasLiveMarkups) {
                skipped++;
                continue;
            }

            if (r.getFilePath() != null) {
                fileStorage.deleteQuietly(Path.of(r.getFilePath()));
            }
            if (r.getThumbnailPath() != null) {
                fileStorage.deleteQuietly(Path.of(r.getThumbnailPath()));
            }
            // Clear stored paths so lookups no longer point at nothing.
            r.setFilePath("");
            r.setThumbnailPath(null);
            revisionRepository.save(r);
            reaped++;
        }

        return new ReaperSummary(reaped, skipped);
    }

    public record ReaperSummary(int reaped, int skippedDueToReferences) {}
}
