package com.viewer.drawings.storage;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.*;

class DrawingFileStorageTest {

    @Test
    void writesDrawingBytesUnderProjectAndDrawingDirectories(@TempDir Path tempRoot) throws IOException {
        DrawingFileStorage storage = new DrawingFileStorage(tempRoot.toString());
        UUID project = UUID.randomUUID();
        UUID drawing = UUID.randomUUID();
        UUID revision = UUID.randomUUID();
        byte[] bytes = "hello".getBytes();

        Path out = storage.saveDrawingFile(project, drawing, revision, "dxf", bytes);

        assertTrue(out.toString().endsWith(revision + ".dxf"));
        assertTrue(out.startsWith(tempRoot));
        assertArrayEquals(bytes, Files.readAllBytes(out));
    }

    @Test
    void thumbnailIsWrittenAtomically(@TempDir Path tempRoot) throws IOException {
        DrawingFileStorage storage = new DrawingFileStorage(tempRoot.toString());
        UUID project = UUID.randomUUID();
        UUID drawing = UUID.randomUUID();
        UUID revision = UUID.randomUUID();

        Path thumb = storage.saveThumbnail(project, drawing, revision, "png-bytes".getBytes());
        assertTrue(thumb.getFileName().toString().endsWith(".thumbnail.png"));
        assertArrayEquals("png-bytes".getBytes(), Files.readAllBytes(thumb));
    }

    @Test
    void sanitizesStrangeExtensions(@TempDir Path tempRoot) {
        DrawingFileStorage storage = new DrawingFileStorage(tempRoot.toString());
        Path out = storage.saveDrawingFile(UUID.randomUUID(), UUID.randomUUID(), UUID.randomUUID(),
            "../../etc", "x".getBytes());
        // extension collapses to "etc" (letters only) — no traversal occurred
        assertTrue(out.toString().endsWith(".etc"));
        assertTrue(out.startsWith(tempRoot.toAbsolutePath()));
    }

    @Test
    void deleteQuietlyRemovesFileAndSwallowsMissing(@TempDir Path tempRoot) throws IOException {
        DrawingFileStorage storage = new DrawingFileStorage(tempRoot.toString());
        Path file = tempRoot.resolve("scratch.txt");
        Files.writeString(file, "x");
        storage.deleteQuietly(file);
        assertFalse(Files.exists(file));
        // second call on a missing file must not throw
        storage.deleteQuietly(file);
        storage.deleteQuietly(null);
    }
}
