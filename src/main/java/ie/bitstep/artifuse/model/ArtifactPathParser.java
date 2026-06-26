package ie.bitstep.artifuse.model;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Component;

@Component
public class ArtifactPathParser {

    private static final Logger log = LoggerFactory.getLogger(ArtifactPathParser.class);
    private static final String METADATA_FILENAME = "maven-metadata.xml";

    /**
     * Parses a Maven repository path.
     *
     * For metadata paths like "com/example/demo/maven-metadata.xml":
     *   - groupId = "com.example" (all segments except the last two joined with dots)
     *   - artifactId = "demo" (second-to-last segment)
     *   - metadata = true
     *
     * For artifact paths like "com/example/demo/1.0.0/demo-1.0.0.jar":
     *   - rawPath = original path
     *   - metadata = false
     */
    public ParsedArtifactPath parse(String path) {
        // Normalize leading slashes
        String normalizedPath = path.startsWith("/") ? path.substring(1) : path;

        if (normalizedPath.endsWith(METADATA_FILENAME)) {
            return parseMetadataPath(normalizedPath);
        } else {
            log.debug("Parsed artifact path: {}", normalizedPath);
            return new ParsedArtifactPath(normalizedPath, false, null, null);
        }
    }

    /**
     * Returns true if the artifact path refers to a SNAPSHOT version.
     * Metadata paths are never considered snapshots — they may contain both.
     */
    public static boolean isSnapshot(String path) {
        return path.contains("-SNAPSHOT");
    }

    private ParsedArtifactPath parseMetadataPath(String path) {
        // Remove the "maven-metadata.xml" suffix
        String withoutFilename = path.substring(0, path.length() - METADATA_FILENAME.length());
        // Remove trailing slash
        if (withoutFilename.endsWith("/")) {
            withoutFilename = withoutFilename.substring(0, withoutFilename.length() - 1);
        }

        String[] segments = withoutFilename.split("/");
        if (segments.length < 2) {
            log.warn("Metadata path has too few segments: {}", path);
            return new ParsedArtifactPath(path, true, null, null);
        }

        String artifactId = segments[segments.length - 1];
        String[] groupSegments = new String[segments.length - 1];
        System.arraycopy(segments, 0, groupSegments, 0, segments.length - 1);
        String groupId = String.join(".", groupSegments);

        log.debug("Parsed metadata path: {} -> groupId={}, artifactId={}", path, groupId, artifactId);
        return new ParsedArtifactPath(path, true, groupId, artifactId);
    }
}
