package ie.bitstep.artifuse.controller;

import ie.bitstep.artifuse.model.ArtifactPathParser;
import ie.bitstep.artifuse.model.ParsedArtifactPath;
import ie.bitstep.artifuse.service.ArtifactService;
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

/**
 * Handles all Maven repository proxy requests under /repository/maven/**.
 */
@RestController
@RequestMapping("/repository/maven")
public class MavenRepositoryController {

    private static final Logger log = LoggerFactory.getLogger(MavenRepositoryController.class);

    private final ArtifactPathParser pathParser;
    private final ArtifactService artifactService;

    public MavenRepositoryController(ArtifactPathParser pathParser, ArtifactService artifactService) {
        this.pathParser = pathParser;
        this.artifactService = artifactService;
    }

    @GetMapping("/**")
    public ResponseEntity<byte[]> handleRequest(HttpServletRequest request) {
        String fullPath = request.getRequestURI();
        // Strip the /repository/maven prefix
        String prefix = "/repository/maven";
        String artifactPath = fullPath.startsWith(prefix)
                ? fullPath.substring(prefix.length())
                : fullPath;
        // Remove leading slash
        if (artifactPath.startsWith("/")) {
            artifactPath = artifactPath.substring(1);
        }

        log.info("Incoming request: {}", fullPath);

        ParsedArtifactPath parsed = pathParser.parse(artifactPath);

        ServiceResult result;
        if (parsed.metadata()) {
            log.debug("Detected metadata request: groupId={}, artifactId={}", parsed.groupId(), parsed.artifactId());
            result = artifactService.fetchMetadata(parsed.groupId(), parsed.artifactId());
        } else {
            log.debug("Detected artifact request: path={}", parsed.rawPath());
            result = artifactService.fetchArtifact(parsed.rawPath());
        }

        if (result instanceof ServiceResult.Found found) {
            log.info("Returning 200 for: {}", fullPath);
            return ResponseEntity.ok()
                    .contentType(MediaType.parseMediaType(found.contentType()))
                    .body(found.bytes());
        } else if (result instanceof ServiceResult.NotFound) {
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
