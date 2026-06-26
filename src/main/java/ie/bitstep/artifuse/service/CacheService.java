package ie.bitstep.artifuse.service;

import ie.bitstep.artifuse.config.ArtifuseProperties;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;

import java.io.IOException;
import java.io.UncheckedIOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Duration;
import java.time.LocalDateTime;
import java.util.Optional;

/**
 * Manages artifact caching (filesystem) and upstream result state (H2 database).
 */
@Service
public class CacheService {

    private static final Logger log = LoggerFactory.getLogger(CacheService.class);

    private static final String RESULT_FAILURE = "FAILURE";
    private static final String RESULT_GONE = "GONE";

    private final Path cacheDir;
    private final JdbcTemplate jdbc;

    public CacheService(ArtifuseProperties properties, JdbcTemplate jdbc) {
        this.cacheDir = expandHome(properties.getCacheDir());
        this.jdbc = jdbc;
        try {
            Files.createDirectories(this.cacheDir);
        } catch (IOException e) {
            throw new UncheckedIOException("Failed to create cache directory: " + this.cacheDir, e);
        }
    }

    /**
     * Returns true if the artifact bytes are present in the filesystem cache.
     */
    public boolean isCached(String artifactPath) {
        Path file = resolveFile(artifactPath);
        boolean cached = Files.exists(file);
        log.debug("Cache check for {}: {}", artifactPath, cached ? "HIT" : "MISS");
        return cached;
    }

    /**
     * Reads the cached artifact bytes from the filesystem.
     */
    public byte[] readCached(String artifactPath) {
        Path file = resolveFile(artifactPath);
        try {
            log.debug("Reading cached artifact: {}", artifactPath);
            return Files.readAllBytes(file);
        } catch (IOException e) {
            throw new UncheckedIOException("Failed to read cached artifact: " + artifactPath, e);
        }
    }

    /**
     * Writes artifact bytes to the filesystem cache.
     */
    public void writeCached(String artifactPath, byte[] bytes) {
        Path file = resolveFile(artifactPath);
        try {
            Files.createDirectories(file.getParent());
            Files.write(file, bytes);
            log.debug("Written to cache: {} ({} bytes)", artifactPath, bytes.length);
        } catch (IOException e) {
            throw new UncheckedIOException("Failed to write cached artifact: " + artifactPath, e);
        }
    }

    /**
     * Returns the upstream ID that previously successfully served this artifact, if any.
     */
    public Optional<String> getKnownSource(String artifactPath) {
        try {
            String sql = "SELECT upstream_id FROM artifact_source WHERE artifact_path = ?";
            return jdbc.query(sql, rs -> {
                if (rs.next()) {
                    return Optional.of(rs.getString("upstream_id"));
                }
                return Optional.<String>empty();
            }, artifactPath);
        } catch (Exception e) {
            log.warn("Failed to query known source for {}: {}", artifactPath, e.getMessage());
            return Optional.empty();
        }
    }

    /**
     * Records that a given upstream successfully served this artifact.
     */
    public void recordSuccess(String artifactPath, String upstreamId) {
        LocalDateTime now = LocalDateTime.now();
        String sql = """
                MERGE INTO artifact_source (artifact_path, upstream_id, updated_at)
                KEY (artifact_path)
                VALUES (?, ?, ?)
                """;
        jdbc.update(sql, artifactPath, upstreamId, now);

        // Remove any existing failure/gone record for this upstream
        String deleteSql = "DELETE FROM upstream_result_cache WHERE artifact_path = ? AND upstream_id = ?";
        jdbc.update(deleteSql, artifactPath, upstreamId);

        log.debug("Recorded success for {} from upstream {}", artifactPath, upstreamId);
    }

    /**
     * Records a temporary failure for this artifact/upstream combination.
     */
    public void recordFailure(String artifactPath, String upstreamId, Duration ttl, String message) {
        LocalDateTime now = LocalDateTime.now();
        LocalDateTime expiresAt = now.plus(ttl);
        String sql = """
                MERGE INTO upstream_result_cache (artifact_path, upstream_id, result_type, expires_at, message, updated_at)
                KEY (artifact_path, upstream_id)
                VALUES (?, ?, ?, ?, ?, ?)
                """;
        jdbc.update(sql, artifactPath, upstreamId, RESULT_FAILURE, expiresAt, message, now);
        log.debug("Recorded failure for {} from upstream {} (expires at {})", artifactPath, upstreamId, expiresAt);
    }

    /**
     * Records that this artifact is permanently gone at this upstream (within TTL window).
     */
    public void recordGone(String artifactPath, String upstreamId, Duration ttl) {
        LocalDateTime now = LocalDateTime.now();
        LocalDateTime expiresAt = now.plus(ttl);
        String sql = """
                MERGE INTO upstream_result_cache (artifact_path, upstream_id, result_type, expires_at, message, updated_at)
                KEY (artifact_path, upstream_id)
                VALUES (?, ?, ?, ?, NULL, ?)
                """;
        jdbc.update(sql, artifactPath, upstreamId, RESULT_GONE, expiresAt, now);
        log.debug("Recorded gone for {} from upstream {} (expires at {})", artifactPath, upstreamId, expiresAt);
    }

    /**
     * Returns true if a non-expired failure record exists for this artifact/upstream.
     */
    public boolean isFailureSuppressed(String artifactPath, String upstreamId) {
        return isSuppressed(artifactPath, upstreamId, RESULT_FAILURE);
    }

    /**
     * Returns true if a non-expired gone record exists for this artifact/upstream.
     */
    public boolean isGoneSuppressed(String artifactPath, String upstreamId) {
        return isSuppressed(artifactPath, upstreamId, RESULT_GONE);
    }

    private boolean isSuppressed(String artifactPath, String upstreamId, String resultType) {
        try {
            String sql = """
                    SELECT COUNT(*) FROM upstream_result_cache
                    WHERE artifact_path = ? AND upstream_id = ? AND result_type = ? AND expires_at > ?
                    """;
            Integer count = jdbc.queryForObject(sql, Integer.class, artifactPath, upstreamId, resultType, LocalDateTime.now());
            boolean suppressed = count != null && count > 0;
            log.debug("Suppression check ({}) for {} from {}: {}", resultType, artifactPath, upstreamId, suppressed);
            return suppressed;
        } catch (Exception e) {
            log.warn("Failed to check suppression for {} from {}: {}", artifactPath, upstreamId, e.getMessage());
            return false;
        }
    }

    private Path resolveFile(String artifactPath) {
        // Normalize the path to prevent directory traversal
        String normalized = artifactPath.startsWith("/") ? artifactPath.substring(1) : artifactPath;
        return cacheDir.resolve(normalized).normalize();
    }

    private static Path expandHome(String path) {
        if (path.startsWith("~/") || path.equals("~")) {
            return Path.of(System.getProperty("user.home"), path.substring(1));
        }
        return Path.of(path);
    }
}
