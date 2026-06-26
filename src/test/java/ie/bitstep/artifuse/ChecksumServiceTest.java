package ie.bitstep.artifuse;

import ie.bitstep.artifuse.service.ChecksumService;
import org.junit.jupiter.api.Test;

import java.nio.charset.StandardCharsets;

import static org.junit.jupiter.api.Assertions.*;

class ChecksumServiceTest {

    private final ChecksumService service = new ChecksumService();

    @Test
    void detectsChecksumPaths() {
        assertTrue(service.isChecksumPath("com/example/demo/maven-metadata.xml.sha1"));
        assertTrue(service.isChecksumPath("com/example/demo/maven-metadata.xml.md5"));
        assertTrue(service.isChecksumPath("com/example/demo/maven-metadata.xml.sha256"));
        assertTrue(service.isChecksumPath("com/example/demo/maven-metadata.xml.sha512"));
        assertFalse(service.isChecksumPath("com/example/demo/maven-metadata.xml"));
        assertFalse(service.isChecksumPath("com/example/demo/1.0.0/demo-1.0.0.jar"));
    }

    @Test
    void stripsChecksumExtension() {
        assertEquals("com/example/demo/maven-metadata.xml",
                service.stripExtension("com/example/demo/maven-metadata.xml.sha1"));
        assertEquals("com/example/demo/maven-metadata.xml",
                service.stripExtension("com/example/demo/maven-metadata.xml.md5"));
        assertEquals("com/example/demo/maven-metadata.xml",
                service.stripExtension("com/example/demo/maven-metadata.xml.sha256"));
        assertEquals("com/example/demo/maven-metadata.xml",
                service.stripExtension("com/example/demo/maven-metadata.xml.sha512"));
    }

    @Test
    void resolvesAlgorithm() {
        assertEquals("SHA-1",   service.algorithm("foo.sha1"));
        assertEquals("MD5",     service.algorithm("foo.md5"));
        assertEquals("SHA-256", service.algorithm("foo.sha256"));
        assertEquals("SHA-512", service.algorithm("foo.sha512"));
    }

    @Test
    void computesSha1() {
        byte[] bytes = "hello".getBytes(StandardCharsets.UTF_8);
        // well-known SHA-1 of "hello"
        assertEquals("aaf4c61ddcc5e8a2dabede0f3b482cd9aea9434d", service.hex(bytes, "SHA-1"));
    }

    @Test
    void computesMd5() {
        byte[] bytes = "hello".getBytes(StandardCharsets.UTF_8);
        assertEquals("5d41402abc4b2a76b9719d911017c592", service.hex(bytes, "MD5"));
    }

    @Test
    void hexIsLowercaseWithNoNewline() {
        byte[] bytes = "test".getBytes(StandardCharsets.UTF_8);
        String result = service.hex(bytes, "SHA-1");
        assertEquals(result, result.toLowerCase(), "hex should be lowercase");
        assertFalse(result.endsWith("\n"), "hex should not have trailing newline");
        assertFalse(result.contains(" "), "hex should have no spaces");
    }
}
