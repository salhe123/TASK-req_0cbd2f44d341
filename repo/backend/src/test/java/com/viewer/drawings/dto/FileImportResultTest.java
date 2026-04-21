package com.viewer.drawings.dto;

import com.fasterxml.jackson.databind.ObjectMapper;
import org.junit.jupiter.api.Test;

import java.util.List;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

class FileImportResultTest {

    private final ObjectMapper mapper = new ObjectMapper();

    @Test
    void acceptedSerializationOmitsNullFields() throws Exception {
        UUID d = UUID.randomUUID();
        UUID r = UUID.randomUUID();
        FileImportResult result = FileImportResult.accepted("A-101.dxf", d, r, 1);
        String json = mapper.writeValueAsString(result);
        assertTrue(json.contains("\"status\":\"ACCEPTED\""));
        assertTrue(json.contains("\"revisionNumber\":1"));
        assertFalse(json.contains("\"error\""), "null error field must be omitted");
        assertFalse(json.contains("\"existingRevisionNumber\""));
    }

    @Test
    void duplicateOmitsRevisionNumberFieldButKeepsExisting() throws Exception {
        FileImportResult result = FileImportResult.duplicate("A-101.dxf", UUID.randomUUID(), 3);
        String json = mapper.writeValueAsString(result);
        assertTrue(json.contains("\"status\":\"DUPLICATE_REVISION\""));
        assertTrue(json.contains("\"existingRevisionNumber\":3"));
        assertFalse(json.contains("\"revisionNumber\""));
    }

    @Test
    void invalidFormatIncludesErrorMessage() throws Exception {
        FileImportResult result = FileImportResult.invalidFormat("broken.svg", "Missing <svg> root");
        String json = mapper.writeValueAsString(result);
        assertTrue(json.contains("\"status\":\"INVALID_FORMAT\""));
        assertTrue(json.contains("Missing <svg> root"));
    }

    @Test
    void revisionLimitCarriesDrawingId() {
        UUID d = UUID.randomUUID();
        FileImportResult result = FileImportResult.revisionLimit("A-101.dxf", d, "all pinned");
        assertEquals(ImportStatus.REVISION_LIMIT_EXCEEDED, result.status());
        assertEquals(d, result.drawingId());
    }

    @Test
    void errorFactoryReportsErrorStatus() {
        FileImportResult result = FileImportResult.error("x.dxf", "boom");
        assertEquals(ImportStatus.ERROR, result.status());
    }

    @Test
    void batchImportResponseCountsAcceptedVsRejected() {
        List<FileImportResult> rows = List.of(
            FileImportResult.accepted("a", UUID.randomUUID(), UUID.randomUUID(), 1),
            FileImportResult.accepted("b", UUID.randomUUID(), UUID.randomUUID(), 1),
            FileImportResult.invalidFormat("c", "x"),
            FileImportResult.duplicate("d", UUID.randomUUID(), 2));
        BatchImportResponse resp = BatchImportResponse.from(rows);
        assertEquals(2, resp.acceptedCount());
        assertEquals(2, resp.rejectedCount());
        assertEquals(4, resp.results().size());
    }
}
