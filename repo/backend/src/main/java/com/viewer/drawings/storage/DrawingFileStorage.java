package com.viewer.drawings.storage;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;

import java.io.IOException;
import java.io.UncheckedIOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.Paths;
import java.nio.file.StandardCopyOption;
import java.util.UUID;

/**
 * Persists uploaded drawing bytes under FILE_STORAGE_ROOT/&lt;project&gt;/&lt;drawing&gt;/.
 * Paths are deliberately constructed component-by-component to block any
 * directory-traversal via user input.
 */
@Component
public class DrawingFileStorage {

    private final Path root;

    public DrawingFileStorage(@Value("${viewer.file-storage-root:/var/viewer/files}") String root) {
        this.root = Paths.get(root).toAbsolutePath().normalize();
    }

    public Path root() {
        return root;
    }

    public Path saveDrawingFile(UUID projectId, UUID drawingId, UUID revisionId,
                                String extension, byte[] bytes) {
        try {
            Path dir = ensureDir(projectId, drawingId);
            Path target = dir.resolve(revisionId + "." + sanitizedExtension(extension));
            Files.write(target, bytes);
            return target;
        } catch (IOException ex) {
            throw new UncheckedIOException("failed to save drawing bytes", ex);
        }
    }

    public Path saveThumbnail(UUID projectId, UUID drawingId, UUID revisionId, byte[] pngBytes) {
        try {
            Path dir = ensureDir(projectId, drawingId);
            Path target = dir.resolve(revisionId + ".thumbnail.png");
            Path tmp = dir.resolve(revisionId + ".thumbnail.png.tmp");
            Files.write(tmp, pngBytes);
            Files.move(tmp, target, StandardCopyOption.REPLACE_EXISTING, StandardCopyOption.ATOMIC_MOVE);
            return target;
        } catch (IOException ex) {
            throw new UncheckedIOException("failed to save thumbnail", ex);
        }
    }

    public void deleteQuietly(Path path) {
        if (path == null) return;
        try { Files.deleteIfExists(path); } catch (IOException ignored) {}
    }

    private Path ensureDir(UUID projectId, UUID drawingId) throws IOException {
        Path dir = root
            .resolve(projectId.toString())
            .resolve(drawingId.toString())
            .normalize();
        if (!dir.startsWith(root)) {
            throw new SecurityException("path traversal detected: " + dir);
        }
        Files.createDirectories(dir);
        return dir;
    }

    private String sanitizedExtension(String extension) {
        if (extension == null) return "bin";
        String lower = extension.toLowerCase();
        return lower.replaceAll("[^a-z0-9]", "").isEmpty() ? "bin" : lower.replaceAll("[^a-z0-9]", "");
    }
}
