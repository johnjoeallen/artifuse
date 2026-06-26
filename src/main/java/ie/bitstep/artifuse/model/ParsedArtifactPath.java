package ie.bitstep.artifuse.model;

public record ParsedArtifactPath(
        String rawPath,
        boolean metadata,
        String groupId,
        String artifactId
) {}
