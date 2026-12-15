package com.localllm.locie.rag;

import java.io.IOException;
import java.io.UncheckedIOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.UUID;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Service;
import org.springframework.web.multipart.MultipartFile;

/**
 * Stores an uploaded file under the managed uploads folder and indexes its text.
 *
 * <p>The file is written first, then indexed; if indexing fails the stored file is removed again,
 * so a failed upload leaves neither a file nor an index row behind.
 */
@Service
public class UploadService {

    private final RagService rag;
    private final DocumentTextExtractor extractor;
    private final Path uploadsDir;
    private final long maxBytes;

    public UploadService(RagService rag, DocumentTextExtractor extractor,
                         @Value("${locie.uploads-dir:data/uploads}") String uploadsDir,
                         @Value("${locie.upload.max-bytes:10485760}") long maxBytes) {
        this.rag = rag;
        this.extractor = extractor;
        this.uploadsDir = Path.of(uploadsDir).toAbsolutePath().normalize();
        this.maxBytes = maxBytes;
    }

    public RagDocumentView upload(MultipartFile file) {
        if (file == null || file.isEmpty()) {
            throw new IllegalArgumentException("Choose a file to upload");
        }
        if (file.getSize() > maxBytes) {
            throw new IllegalArgumentException("File is larger than " + (maxBytes / (1024 * 1024)) + " MB");
        }
        String originalName = safeName(file.getOriginalFilename());
        byte[] bytes;
        try {
            bytes = file.getBytes();
        } catch (IOException ex) {
            throw new UncheckedIOException("Could not read the uploaded file", ex);
        }
        String text = extractor.extract(originalName, bytes);

        Path target;
        try {
            Files.createDirectories(uploadsDir);
            // One folder per upload keeps paths unique while the file keeps its real name, so
            // citations show "notes.md" instead of a generated name.
            String storedName = originalName.replaceAll("[\\\\/:*?\"<>|]", "_");
            target = uploadsDir.resolve(UUID.randomUUID().toString()).resolve(storedName).normalize();
            if (!target.startsWith(uploadsDir) || target.getFileName() == null) {
                throw new IllegalArgumentException("Invalid file name");
            }
            Files.createDirectories(target.getParent());
            Files.write(target, bytes);
        } catch (IOException ex) {
            throw new UncheckedIOException("Could not store the uploaded file", ex);
        }

        try {
            return rag.indexUpload(target.toString(), originalName, text, bytes.length);
        } catch (RuntimeException ex) {
            try {
                Files.deleteIfExists(target);
            } catch (IOException ignored) {
                // the index row was not written; a leftover file is never referenced
            }
            throw ex;
        }
    }

    /** Removes the index rows and, for an uploaded file, the stored copy. */
    public void delete(UUID documentId) {
        RagDocumentView removed = rag.delete(documentId);
        if (removed.source() == RagDocumentSource.UPLOAD) {
            Path stored = Path.of(removed.path()).toAbsolutePath().normalize();
            if (stored.startsWith(uploadsDir)) {
                try {
                    Files.deleteIfExists(stored);
                    Path owner = stored.getParent();
                    if (owner != null && !owner.equals(uploadsDir)) {
                        Files.deleteIfExists(owner);
                    }
                } catch (IOException ignored) {
                    // the document is gone from the index; an orphaned file is harmless
                }
            }
        }
    }

    private static String safeName(String original) {
        if (original == null || original.isBlank()) {
            return "file.txt";
        }
        String name = original.replace('\\', '/');
        int slash = name.lastIndexOf('/');
        String base = slash >= 0 ? name.substring(slash + 1) : name;
        return base.isBlank() ? "file.txt" : base;
    }

}
