package ie.bitstep.artifuse;

import ie.bitstep.artifuse.config.ArtifuseProperties;
import ie.bitstep.artifuse.config.UpstreamConfig;
import ie.bitstep.artifuse.config.UpstreamType;
import ie.bitstep.artifuse.model.MavenMetadataWriter;
import ie.bitstep.artifuse.service.ArtifactService;
import ie.bitstep.artifuse.service.CacheService;
import ie.bitstep.artifuse.service.ServiceResult;
import ie.bitstep.artifuse.service.UpstreamRouter;
import ie.bitstep.artifuse.upstream.UpstreamClient;
import ie.bitstep.artifuse.upstream.UpstreamClientRegistry;
import ie.bitstep.artifuse.upstream.UpstreamResult;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.util.List;
import java.util.Optional;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.*;
import static org.mockito.Mockito.*;

@ExtendWith(MockitoExtension.class)
class ArtifactServiceTest {

    @Mock
    private CacheService cacheService;

    @Mock
    private UpstreamRouter upstreamRouter;

    @Mock
    private UpstreamClientRegistry clientRegistry;

    @Mock
    private UpstreamClient mavenClient;

    @Mock
    private UpstreamClient artifactoryClient;

    @Mock
    private MavenMetadataWriter metadataWriter;

    private ArtifactService artifactService;

    private UpstreamConfig centralUpstream;
    private UpstreamConfig internalUpstream;

    private static final String ARTIFACT_PATH = "com/example/demo/1.0.0/demo-1.0.0.jar";
    private static final byte[] ARTIFACT_BYTES = "fake-jar-content".getBytes(StandardCharsets.UTF_8);

    @BeforeEach
    void setUp() {
        ArtifuseProperties properties = new ArtifuseProperties();

        centralUpstream = new UpstreamConfig();
        centralUpstream.setId("central");
        centralUpstream.setType(UpstreamType.MAVEN);
        centralUpstream.setUrl("https://repo1.maven.org/maven2");
        centralUpstream.setOrder(10);
        centralUpstream.setFailureTtl(Duration.ofMinutes(10));
        centralUpstream.setGoneTtl(Duration.ofHours(6));

        internalUpstream = new UpstreamConfig();
        internalUpstream.setId("internal");
        internalUpstream.setType(UpstreamType.ARTIFACTORY);
        internalUpstream.setUrl("https://repo.company.com/artifactory");
        internalUpstream.setOrder(20);
        internalUpstream.setFailureTtl(Duration.ofMinutes(10));
        internalUpstream.setGoneTtl(Duration.ofHours(6));

        properties.setUpstreams(List.of(centralUpstream, internalUpstream));

        lenient().when(clientRegistry.clientFor(UpstreamType.MAVEN)).thenReturn(mavenClient);
        lenient().when(clientRegistry.clientFor(UpstreamType.ARTIFACTORY)).thenReturn(artifactoryClient);

        artifactService = new ArtifactService(
                properties, cacheService, upstreamRouter,
                clientRegistry, metadataWriter);
    }

    @Test
    void returnsCachedArtifact() {
        when(cacheService.isCached(ARTIFACT_PATH)).thenReturn(true);
        when(cacheService.readCached(ARTIFACT_PATH)).thenReturn(ARTIFACT_BYTES);

        ServiceResult result = artifactService.fetchArtifact(ARTIFACT_PATH);

        assertInstanceOf(ServiceResult.Found.class, result);
        ServiceResult.Found found = (ServiceResult.Found) result;
        assertArrayEquals(ARTIFACT_BYTES, found.bytes());
        assertEquals("application/java-archive", found.contentType());

        verifyNoInteractions(upstreamRouter, mavenClient, artifactoryClient);
    }

    @Test
    void fetchesFromUpstreamWhenUncached() {
        when(cacheService.isCached(ARTIFACT_PATH)).thenReturn(false);
        when(upstreamRouter.route(anyList(), eq(ARTIFACT_PATH), eq(cacheService)))
                .thenReturn(List.of(centralUpstream));
        when(mavenClient.fetchArtifact(centralUpstream, ARTIFACT_PATH))
                .thenReturn(new UpstreamResult.Success(ARTIFACT_BYTES, "application/java-archive"));

        ServiceResult result = artifactService.fetchArtifact(ARTIFACT_PATH);

        assertInstanceOf(ServiceResult.Found.class, result);
        verify(cacheService).writeCached(ARTIFACT_PATH, ARTIFACT_BYTES);
        verify(cacheService).recordSuccess(ARTIFACT_PATH, "central");
    }

    @Test
    void skipsFailureSuppressedUpstream() {
        // Router returns only internal (central is suppressed by router)
        when(cacheService.isCached(ARTIFACT_PATH)).thenReturn(false);
        when(upstreamRouter.route(anyList(), eq(ARTIFACT_PATH), eq(cacheService)))
                .thenReturn(List.of(internalUpstream));
        when(artifactoryClient.fetchArtifact(internalUpstream, ARTIFACT_PATH))
                .thenReturn(new UpstreamResult.Success(ARTIFACT_BYTES, "application/java-archive"));

        ServiceResult result = artifactService.fetchArtifact(ARTIFACT_PATH);

        assertInstanceOf(ServiceResult.Found.class, result);
        verify(mavenClient, never()).fetchArtifact(any(), any());
    }

    @Test
    void skipsGoneSuppressedUpstream() {
        when(cacheService.isCached(ARTIFACT_PATH)).thenReturn(false);
        // Router excludes gone-suppressed upstreams
        when(upstreamRouter.route(anyList(), eq(ARTIFACT_PATH), eq(cacheService)))
                .thenReturn(List.of(internalUpstream));
        when(artifactoryClient.fetchArtifact(internalUpstream, ARTIFACT_PATH))
                .thenReturn(new UpstreamResult.Success(ARTIFACT_BYTES, "application/octet-stream"));

        ServiceResult result = artifactService.fetchArtifact(ARTIFACT_PATH);

        assertInstanceOf(ServiceResult.Found.class, result);
        verify(mavenClient, never()).fetchArtifact(any(), any());
    }

    @Test
    void continuesAfter410FromOneUpstream() {
        when(cacheService.isCached(ARTIFACT_PATH)).thenReturn(false);
        when(upstreamRouter.route(anyList(), eq(ARTIFACT_PATH), eq(cacheService)))
                .thenReturn(List.of(centralUpstream, internalUpstream));
        when(mavenClient.fetchArtifact(centralUpstream, ARTIFACT_PATH))
                .thenReturn(new UpstreamResult.Gone());
        when(artifactoryClient.fetchArtifact(internalUpstream, ARTIFACT_PATH))
                .thenReturn(new UpstreamResult.Success(ARTIFACT_BYTES, "application/java-archive"));

        ServiceResult result = artifactService.fetchArtifact(ARTIFACT_PATH);

        assertInstanceOf(ServiceResult.Found.class, result);
        verify(cacheService).recordGone(eq(ARTIFACT_PATH), eq("central"), any(Duration.class));
    }

    @Test
    void returnsArtifactFromLaterUpstreamAfterEarlier410() {
        when(cacheService.isCached(ARTIFACT_PATH)).thenReturn(false);
        when(upstreamRouter.route(anyList(), eq(ARTIFACT_PATH), eq(cacheService)))
                .thenReturn(List.of(centralUpstream, internalUpstream));
        when(mavenClient.fetchArtifact(centralUpstream, ARTIFACT_PATH))
                .thenReturn(new UpstreamResult.Gone());
        when(artifactoryClient.fetchArtifact(internalUpstream, ARTIFACT_PATH))
                .thenReturn(new UpstreamResult.Success(ARTIFACT_BYTES, "application/java-archive"));

        ServiceResult result = artifactService.fetchArtifact(ARTIFACT_PATH);

        assertInstanceOf(ServiceResult.Found.class, result);
        ServiceResult.Found found = (ServiceResult.Found) result;
        assertArrayEquals(ARTIFACT_BYTES, found.bytes());
    }

    @Test
    void returns410WhenAllUpstreamsReturnGone() {
        when(cacheService.isCached(ARTIFACT_PATH)).thenReturn(false);
        when(upstreamRouter.route(anyList(), eq(ARTIFACT_PATH), eq(cacheService)))
                .thenReturn(List.of(centralUpstream, internalUpstream));
        when(mavenClient.fetchArtifact(centralUpstream, ARTIFACT_PATH))
                .thenReturn(new UpstreamResult.Gone());
        when(artifactoryClient.fetchArtifact(internalUpstream, ARTIFACT_PATH))
                .thenReturn(new UpstreamResult.Gone());

        ServiceResult result = artifactService.fetchArtifact(ARTIFACT_PATH);

        // All upstreams returned Gone -> service returns Gone (410)
        assertInstanceOf(ServiceResult.Gone.class, result);
    }

    @Test
    void returns404WhenAllUpstreamsMiss() {
        when(cacheService.isCached(ARTIFACT_PATH)).thenReturn(false);
        when(upstreamRouter.route(anyList(), eq(ARTIFACT_PATH), eq(cacheService)))
                .thenReturn(List.of(centralUpstream, internalUpstream));
        when(mavenClient.fetchArtifact(centralUpstream, ARTIFACT_PATH))
                .thenReturn(new UpstreamResult.NotFound());
        when(artifactoryClient.fetchArtifact(internalUpstream, ARTIFACT_PATH))
                .thenReturn(new UpstreamResult.NotFound());

        ServiceResult result = artifactService.fetchArtifact(ARTIFACT_PATH);

        assertInstanceOf(ServiceResult.NotFound.class, result);
    }

    @Test
    void policyMismatchDoesNotRecordTtlAndContinues() {
        when(cacheService.isCached(ARTIFACT_PATH)).thenReturn(false);
        when(upstreamRouter.route(anyList(), eq(ARTIFACT_PATH), eq(cacheService)))
                .thenReturn(List.of(centralUpstream, internalUpstream));
        when(mavenClient.fetchArtifact(centralUpstream, ARTIFACT_PATH))
                .thenReturn(new UpstreamResult.PolicyMismatch("policy mismatch"));
        when(artifactoryClient.fetchArtifact(internalUpstream, ARTIFACT_PATH))
                .thenReturn(new UpstreamResult.Success(ARTIFACT_BYTES, "application/java-archive"));

        ServiceResult result = artifactService.fetchArtifact(ARTIFACT_PATH);

        assertInstanceOf(ServiceResult.Found.class, result);
        verify(cacheService, never()).recordFailure(eq(ARTIFACT_PATH), eq("central"), any(), any());
        verify(cacheService, never()).recordGone(eq(ARTIFACT_PATH), eq("central"), any());
    }

    @Test
    void returns503WhenAllUpstreamsAreFailureSuppressed() {
        when(cacheService.isCached(ARTIFACT_PATH)).thenReturn(false);
        // Router returns empty list when all are suppressed
        when(upstreamRouter.route(anyList(), eq(ARTIFACT_PATH), eq(cacheService)))
                .thenReturn(List.of());

        ServiceResult result = artifactService.fetchArtifact(ARTIFACT_PATH);

        assertInstanceOf(ServiceResult.ServiceUnavailable.class, result);
        verifyNoInteractions(mavenClient, artifactoryClient);
    }
}
