package ie.bitstep.artifuse.controller;

import ie.bitstep.artifuse.model.ArtifactPathParser;
import ie.bitstep.artifuse.model.ParsedArtifactPath;
import ie.bitstep.artifuse.service.ArtifactService;
import ie.bitstep.artifuse.service.ChecksumService;
import ie.bitstep.artifuse.service.ServiceResult;
import jakarta.servlet.http.HttpServletRequest;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import java.nio.charset.StandardCharsets;

@RestController
@RequestMapping("/repository/maven")
public class MavenRepositoryController {

    private static final Logger log = LoggerFactory.getLogger(MavenRepositoryController.class);

    private final ArtifactPathParser pathParser;
    private final ArtifactService artifactService;
    private final ChecksumService checksumService;

    public MavenRepositoryController(ArtifactPathParser pathParser,
                                     ArtifactService artifactService,
                                     ChecksumService checksumService) {
        this.pathParser = pathParser;
        this.artifactService = artifactService;
        this.checksumService = checksumService;
    }

    @GetMapping("/**")
    public ResponseEntity<byte[]> handleRequest(HttpServletRequest request) {
        String fullPath = request.getRequestURI();
        String prefix = "/repository/maven";
        String artifactPath = fullPath.startsWith(prefix)
                ? fullPath.substring(prefix.length())
                : fullPath;
        if (artifactPath.startsWith("/")) {
            artifactPath = artifactPath.substring(1);
        }

        log.info("Incoming request: {}", fullPath);

        if (checksumService.isChecksumPath(artifactPath)) {
            return handleChecksum(fullPath, artifactPath);
        }

        return handleArtifact(fullPath, artifactPath);
    }

    private ResponseEntity<byte[]> handleChecksum(String fullPath, String checksumPath) {
        String algorithm = checksumService.algorithm(checksumPath);
        String basePath = checksumService.stripExtension(checksumPath);
        log.debug("Checksum request [{}] for: {}", algorithm, basePath);

        ServiceResult result = resolve(basePath);

        if (result instanceof ServiceResult.Found found) {
            String hex = checksumService.hex(found.bytes(), algorithm);
            log.info("Returning {} checksum for: {}", algorithm, basePath);
            return ResponseEntity.ok()
                    .contentType(MediaType.TEXT_PLAIN)
                    .body(hex.getBytes(StandardCharsets.UTF_8));
        }
        return toErrorResponse(fullPath, result);
    }

    private ResponseEntity<byte[]> handleArtifact(String fullPath, String artifactPath) {
        ServiceResult result = resolve(artifactPath);

        if (result instanceof ServiceResult.Found found) {
            log.info("Returning 200 for: {}", fullPath);
            return ResponseEntity.ok()
                    .contentType(MediaType.parseMediaType(found.contentType()))
                    .body(found.bytes());
        }
        return toErrorResponse(fullPath, result);
    }

    /** Resolves a path as either a metadata or artifact request. */
    private ServiceResult resolve(String path) {
        ParsedArtifactPath parsed = pathParser.parse(path);
        if (parsed.metadata()) {
            log.debug("Detected metadata request: groupId={}, artifactId={}", parsed.groupId(), parsed.artifactId());
            return artifactService.fetchMetadata(parsed.groupId(), parsed.artifactId());
        } else {
            log.debug("Detected artifact request: path={}", parsed.rawPath());
            return artifactService.fetchArtifact(parsed.rawPath());
        }
    }

    private ResponseEntity<byte[]> toErrorResponse(String fullPath, ServiceResult result) {
        if (result instanceof ServiceResult.NotFound) {
            log.info("Returning 404 for: {}", fullPath);
            return ResponseEntity.notFound().build();
        } else if (result instanceof ServiceResult.Gone) {
            log.info("Returning 410 for: {}", fullPath);
            return ResponseEntity.status(HttpStatus.GONE).build();
        } else {
            log.warn("Returning 503 for: {}", fullPath);
            return ResponseEntity.status(HttpStatus.SERVICE_UNAVAILABLE).build();
        }
    }
}
