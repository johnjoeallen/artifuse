package ie.bitstep.artifuse.model;

import java.util.List;

public record MavenMetadata(
        String groupId,
        String artifactId,
        String latest,
        String release,
        List<String> versions,
        String lastUpdated
) {}
