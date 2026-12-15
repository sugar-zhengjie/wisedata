package com.wisedata.core.knowledge;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.wisedata.common.context.ProjectContextHolder;
import com.wisedata.common.exception.BizException;
import com.wisedata.core.config.KnowledgeProperties;
import com.wisedata.core.entity.AgentKnowledgeDoc;
import com.wisedata.core.knowledge.dto.KnowledgeUploadInitRequest;
import com.wisedata.core.knowledge.dto.KnowledgeUploadInitResponse;
import com.wisedata.core.knowledge.dto.KnowledgeUploadProgressResponse;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;

import java.io.InputStream;
import java.io.OutputStream;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardOpenOption;
import java.util.HashSet;
import java.util.Set;
import java.util.UUID;
import java.util.regex.Pattern;

/**
 * 大文件分片上传：每片单独请求，合并后再触发向量化。
 */
@Service
@RequiredArgsConstructor
public class KnowledgeDocChunkUploadService {

    private static final Pattern UPLOAD_ID = Pattern.compile("^[0-9a-f]{8}-[0-9a-f]{4}-[0-9a-f]{4}-[0-9a-f]{4}-[0-9a-f]{12}$");

    private final KnowledgeProperties properties;
    private final DocumentKnowledgeService documentKnowledgeService;
    private final ObjectMapper objectMapper;

    public KnowledgeUploadInitResponse init(KnowledgeUploadInitRequest request) {
        if (request == null || request.getTotalSize() <= 0) {
            throw new BizException("totalSize is required");
        }
        if (request.getTotalSize() > properties.getMaxFileBytes()) {
            throw new BizException("file exceeds max size: " + properties.getMaxFileBytes() + " bytes");
        }
        String filename = sanitizeFilename(request.getFilename());
        int chunkSize = properties.getChunkSizeBytes();
        int totalChunks = chunkCount(request.getTotalSize(), chunkSize);
        String uploadId = UUID.randomUUID().toString();
        UploadSession session = new UploadSession();
        session.uploadId = uploadId;
        session.filename = filename;
        session.totalSize = request.getTotalSize();
        session.agentId = request.getAgentId() != null ? request.getAgentId() : "etl";
        session.projectId = ProjectContextHolder.requireProjectId();
        session.chunkSize = chunkSize;
        session.totalChunks = totalChunks;
        session.received = new HashSet<>();
        try {
            Path dir = sessionDir(uploadId);
            Files.createDirectories(dir);
            writeSession(dir, session);
        } catch (Exception e) {
            throw new BizException("failed to create upload session: " + e.getMessage());
        }
        return KnowledgeUploadInitResponse.builder()
                .uploadId(uploadId)
                .chunkSize(chunkSize)
                .totalChunks(totalChunks)
                .build();
    }

    public KnowledgeUploadProgressResponse uploadChunk(String uploadId, int chunkIndex, InputStream body, long contentLength) {
        requireUploadId(uploadId);
        if (chunkIndex < 0) {
            throw new BizException("invalid chunk index");
        }
        Path dir = sessionDir(uploadId);
        UploadSession session = readSession(dir);
        assertProject(session);
        if (chunkIndex >= session.totalChunks) {
            throw new BizException("chunk index out of range");
        }
        long expected = expectedChunkBytes(session, chunkIndex);
        if (contentLength != expected) {
            throw new BizException("chunk size mismatch: expected " + expected + ", got " + contentLength);
        }
        synchronized (lockFor(uploadId)) {
            session = readSession(dir);
            assertProject(session);
            if (session.received.contains(chunkIndex)) {
                return progress(session);
            }
            Path part = dir.resolve(chunkIndex + ".part");
            try (OutputStream out = Files.newOutputStream(part, StandardOpenOption.CREATE, StandardOpenOption.TRUNCATE_EXISTING)) {
                body.transferTo(out);
            } catch (Exception e) {
                throw new BizException("failed to save chunk: " + e.getMessage());
            }
            session.received.add(chunkIndex);
            try {
                writeSession(dir, session);
            } catch (Exception e) {
                throw new BizException("failed to update upload session: " + e.getMessage());
            }
            return progress(session);
        }
    }

    public AgentKnowledgeDoc complete(String uploadId) {
        requireUploadId(uploadId);
        Path dir = sessionDir(uploadId);
        UploadSession session;
        synchronized (lockFor(uploadId)) {
            session = readSession(dir);
            assertProject(session);
            if (session.received.size() != session.totalChunks) {
                throw new BizException("upload incomplete: " + session.received.size() + "/" + session.totalChunks + " chunks");
            }
            for (int i = 0; i < session.totalChunks; i++) {
                if (!Files.exists(dir.resolve(i + ".part"))) {
                    throw new BizException("missing chunk " + i);
                }
            }
        }
        Path storageRoot = Path.of(properties.getStoragePath());
        Path target = storageRoot.resolve(System.currentTimeMillis() + "_" + session.filename);
        try {
            Files.createDirectories(storageRoot);
            try (OutputStream out = Files.newOutputStream(target, StandardOpenOption.CREATE, StandardOpenOption.TRUNCATE_EXISTING)) {
                for (int i = 0; i < session.totalChunks; i++) {
                    Files.copy(dir.resolve(i + ".part"), out);
                }
            }
            deleteRecursive(dir);
        } catch (Exception e) {
            throw new BizException("failed to merge upload: " + e.getMessage());
        }
        return documentKnowledgeService.registerAndVectorizeAsync(target, session.filename, session.agentId);
    }

    private KnowledgeUploadProgressResponse progress(UploadSession session) {
        long receivedBytes = 0;
        for (int idx : session.received) {
            receivedBytes += expectedChunkBytes(session, idx);
        }
        return KnowledgeUploadProgressResponse.builder()
                .uploadId(session.uploadId)
                .totalChunks(session.totalChunks)
                .receivedChunks(session.received.size())
                .totalSize(session.totalSize)
                .receivedBytes(receivedBytes)
                .build();
    }

    private long expectedChunkBytes(UploadSession session, int chunkIndex) {
        if (chunkIndex < session.totalChunks - 1) {
            return session.chunkSize;
        }
        long remainder = session.totalSize - (long) (session.totalChunks - 1) * session.chunkSize;
        return remainder > 0 ? remainder : session.chunkSize;
    }

    private static int chunkCount(long totalSize, int chunkSize) {
        return (int) ((totalSize + chunkSize - 1) / chunkSize);
    }

    private void assertProject(UploadSession session) {
        if (!session.projectId.equals(ProjectContextHolder.requireProjectId())) {
            throw new BizException("upload session project mismatch");
        }
    }

    private Path sessionDir(String uploadId) {
        return Path.of(properties.getStoragePath(), "uploads", uploadId);
    }

    private void requireUploadId(String uploadId) {
        if (uploadId == null || !UPLOAD_ID.matcher(uploadId).matches()) {
            throw new BizException("invalid uploadId");
        }
    }

    private static String sanitizeFilename(String filename) {
        if (filename == null || filename.isBlank()) {
            throw new BizException("filename is required");
        }
        String base = Path.of(filename).getFileName().toString();
        if (base.isBlank() || base.contains("..")) {
            throw new BizException("invalid filename");
        }
        return base;
    }

    private UploadSession readSession(Path dir) {
        try {
            return objectMapper.readValue(dir.resolve("meta.json").toFile(), UploadSession.class);
        } catch (Exception e) {
            throw new BizException("upload session not found or corrupt");
        }
    }

    private void writeSession(Path dir, UploadSession session) throws Exception {
        objectMapper.writerWithDefaultPrettyPrinter().writeValue(dir.resolve("meta.json").toFile(), session);
    }

    private void deleteRecursive(Path dir) throws Exception {
        try (var walk = Files.walk(dir)) {
            walk.sorted((a, b) -> b.compareTo(a)).forEach(p -> {
                try {
                    Files.deleteIfExists(p);
                } catch (Exception ignored) {
                }
            });
        }
    }

    private Object lockFor(String uploadId) {
        return ("knowledge-upload-" + uploadId).intern();
    }

    static class UploadSession {
        public String uploadId;
        public String filename;
        public long totalSize;
        public String agentId;
        public Long projectId;
        public int chunkSize;
        public int totalChunks;
        public Set<Integer> received = new HashSet<>();
    }
}