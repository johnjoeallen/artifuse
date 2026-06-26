package ie.bitstep.artifuse;

import ie.bitstep.artifuse.model.MavenMetadata;
import ie.bitstep.artifuse.model.MavenMetadataWriter;
import org.junit.jupiter.api.Test;

import java.util.List;

import static org.junit.jupiter.api.Assertions.*;

class MavenMetadataWriterTest {

    private final MavenMetadataWriter writer = new MavenMetadataWriter();

    @Test
    void producesValidXmlDeclaration() {
        MavenMetadata metadata = new MavenMetadata(
                "com.example", "demo", "1.2.0", "1.2.0",
                List.of("1.0.0", "1.1.0", "1.2.0"), "20240101120000");

        String xml = writer.write(metadata);

        assertTrue(xml.startsWith("<?xml"), "XML should start with declaration");
    }

    @Test
    void containsGroupIdAndArtifactId() {
        MavenMetadata metadata = new MavenMetadata(
                "com.example", "my-artifact", "2.0.0", "2.0.0",
                List.of("1.0.0", "2.0.0"), "20240101120000");

        String xml = writer.write(metadata);

        assertTrue(xml.contains("<groupId>com.example</groupId>"));
        assertTrue(xml.contains("<artifactId>my-artifact</artifactId>"));
    }

    @Test
    void containsVersioningElements() {
        MavenMetadata metadata = new MavenMetadata(
                "com.example", "demo", "1.2.0-SNAPSHOT", "1.1.0",
                List.of("1.0.0", "1.1.0", "1.2.0-SNAPSHOT"), "20240601000000");

        String xml = writer.write(metadata);

        assertTrue(xml.contains("<latest>1.2.0-SNAPSHOT</latest>"));
        assertTrue(xml.contains("<release>1.1.0</release>"));
        assertTrue(xml.contains("<lastUpdated>20240601000000</lastUpdated>"));
    }

    @Test
    void containsAllVersions() {
        MavenMetadata metadata = new MavenMetadata(
                "com.example", "demo", "3.0.0", "3.0.0",
                List.of("1.0.0", "2.0.0", "3.0.0"), "20240101120000");

        String xml = writer.write(metadata);

        assertTrue(xml.contains("<version>1.0.0</version>"));
        assertTrue(xml.contains("<version>2.0.0</version>"));
        assertTrue(xml.contains("<version>3.0.0</version>"));
    }

    @Test
    void handlesEmptyVersionList() {
        MavenMetadata metadata = new MavenMetadata(
                "com.example", "demo", null, null,
                List.of(), "20240101120000");

        String xml = writer.write(metadata);

        assertNotNull(xml);
        assertTrue(xml.contains("<groupId>com.example</groupId>"));
        assertFalse(xml.contains("<version>"), "Should not contain version elements for empty list");
    }

    @Test
    void containsRootMetadataElement() {
        MavenMetadata metadata = new MavenMetadata(
                "org.example", "artifact", "1.0.0", "1.0.0",
                List.of("1.0.0"), "20240101120000");

        String xml = writer.write(metadata);

        assertTrue(xml.contains("<metadata>"));
        assertTrue(xml.contains("</metadata>"));
        assertTrue(xml.contains("<versioning>"));
        assertTrue(xml.contains("</versioning>"));
    }
}
