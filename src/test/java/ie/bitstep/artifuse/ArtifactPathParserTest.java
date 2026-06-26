package ie.bitstep.artifuse;

import ie.bitstep.artifuse.model.ArtifactPathParser;
import ie.bitstep.artifuse.model.ParsedArtifactPath;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.*;

class ArtifactPathParserTest {

    private final ArtifactPathParser parser = new ArtifactPathParser();

    @Test
    void parsesMetadataPath() {
        ParsedArtifactPath result = parser.parse("com/example/demo/maven-metadata.xml");

        assertTrue(result.metadata());
        assertEquals("com.example", result.groupId());
        assertEquals("demo", result.artifactId());
    }

    @Test
    void parsesMetadataPathWithLeadingSlash() {
        ParsedArtifactPath result = parser.parse("/com/example/demo/maven-metadata.xml");

        assertTrue(result.metadata());
        assertEquals("com.example", result.groupId());
        assertEquals("demo", result.artifactId());
    }

    @Test
    void parsesDeepGroupMetadataPath() {
        ParsedArtifactPath result = parser.parse("org/springframework/boot/spring-boot-starter/maven-metadata.xml");

        assertTrue(result.metadata());
        assertEquals("org.springframework.boot", result.groupId());
        assertEquals("spring-boot-starter", result.artifactId());
    }

    @Test
    void parsesArtifactPath() {
        ParsedArtifactPath result = parser.parse("com/example/demo/1.0.0/demo-1.0.0.jar");

        assertFalse(result.metadata());
        assertEquals("com/example/demo/1.0.0/demo-1.0.0.jar", result.rawPath());
        assertNull(result.groupId());
        assertNull(result.artifactId());
    }

    @Test
    void parsesArtifactPathWithLeadingSlash() {
        ParsedArtifactPath result = parser.parse("/com/example/demo/1.0.0/demo-1.0.0.pom");

        assertFalse(result.metadata());
        assertEquals("com/example/demo/1.0.0/demo-1.0.0.pom", result.rawPath());
        assertNull(result.groupId());
    }

    @Test
    void parsesSimpleTwoSegmentMetadata() {
        ParsedArtifactPath result = parser.parse("com/demo/maven-metadata.xml");

        assertTrue(result.metadata());
        assertEquals("com", result.groupId());
        assertEquals("demo", result.artifactId());
    }
}
