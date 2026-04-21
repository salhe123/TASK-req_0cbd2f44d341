package com.viewer.drawings;

import com.viewer.auth.User;
import com.viewer.common.ApiException;
import com.viewer.common.ErrorCodes;
import com.viewer.drawings.dto.BatchImportResponse;
import com.viewer.drawings.dto.FileImportResult;
import com.viewer.projects.ProjectAuthorizationService;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.web.multipart.MultipartFile;

import java.io.IOException;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;

@Service
public class DrawingImportService {

    public static final int MAX_FILES_PER_BATCH = 200;

    private final FileImportPipeline pipeline;
    private final ProjectAuthorizationService projectAuthz;

    public DrawingImportService(FileImportPipeline pipeline,
                                ProjectAuthorizationService projectAuthz) {
        this.pipeline = pipeline;
        this.projectAuthz = projectAuthz;
    }

    public BatchImportResponse importBatch(User actor, UUID projectId, MultipartFile[] files, String sourceIp) {
        projectAuthz.requireAccessibleProject(actor, projectId);

        if (files == null || files.length == 0) {
            throw new ApiException(HttpStatus.BAD_REQUEST, ErrorCodes.VALIDATION_FAILED,
                "At least one file is required");
        }
        if (files.length > MAX_FILES_PER_BATCH) {
            throw new ApiException(HttpStatus.BAD_REQUEST, ErrorCodes.VALIDATION_FAILED,
                "Batch size exceeds cap of " + MAX_FILES_PER_BATCH + " files");
        }

        List<FileImportResult> results = new ArrayList<>(files.length);
        for (MultipartFile file : files) {
            String name = file.getOriginalFilename() == null ? "unnamed" : file.getOriginalFilename();
            try {
                byte[] bytes = file.getBytes();
                results.add(pipeline.process(actor.getId(), projectId, name, bytes, sourceIp));
            } catch (IOException ioe) {
                results.add(FileImportResult.error(name, "Unable to read upload: " + ioe.getMessage()));
            } catch (RuntimeException re) {
                results.add(FileImportResult.error(name, re.getMessage() != null ? re.getMessage() : re.getClass().getSimpleName()));
            }
        }
        return BatchImportResponse.from(results);
    }
}
