package ie.bitstep.artifuse;

import ie.bitstep.artifuse.config.UpstreamConfig;
import ie.bitstep.artifuse.config.UpstreamType;
import ie.bitstep.artifuse.service.CacheService;
import ie.bitstep.artifuse.service.UpstreamRouter;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import java.util.List;
import java.util.Optional;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class UpstreamRouterTest {

    @Mock
    private CacheService cacheService;

    private UpstreamRouter router;

    private UpstreamConfig central;
    private UpstreamConfig internal;

    @BeforeEach
    void setUp() {
        router = new UpstreamRouter();

        central = new UpstreamConfig();
        central.setId("central");
        central.setType(UpstreamType.MAVEN);
        central.setUrl("https://repo1.maven.org/maven2");
        central.setOrder(10);
        central.setReleases(true);
        central.setSnapshots(false);

        internal = new UpstreamConfig();
        internal.setId("internal");
        internal.setType(UpstreamType.ARTIFACTORY);
        internal.setUrl("https://repo.company.com/artifactory");
        internal.setOrder(20);
        internal.setReleases(false);
        internal.setSnapshots(true);
    }

    @Test
    void noKnownSource_returnsInConfiguredOrder() {
        when(cacheService.getKnownSource(anyString())).thenReturn(Optional.empty());
        when(cacheService.isFailureSuppressed(anyString(), anyString())).thenReturn(false);
        when(cacheService.isGoneSuppressed(anyString(), anyString())).thenReturn(false);

        // Release artifact — only central (releases=true) is eligible
        List<UpstreamConfig> result = router.route(List.of(internal, central), "com/example/demo/1.0.0/demo.jar", cacheService);

        assertEquals(1, result.size());
        assertEquals("central", result.get(0).getId(), "Only release-compatible upstream should be returned");
    }

    @Test
    void knownSource_goesFirst() {
        // Both upstreams accept snapshots for this test
        internal.setReleases(true);
        central.setSnapshots(true);

        when(cacheService.getKnownSource(anyString())).thenReturn(Optional.of("internal"));
        when(cacheService.isFailureSuppressed(anyString(), anyString())).thenReturn(false);
        when(cacheService.isGoneSuppressed(anyString(), anyString())).thenReturn(false);

        List<UpstreamConfig> result = router.route(List.of(central, internal), "com/example/demo/1.0.0/demo.jar", cacheService);

        assertEquals(2, result.size());
        assertEquals("internal", result.get(0).getId(), "Known source should go first");
        assertEquals("central", result.get(1).getId());
    }

    @Test
    void suppressedKnownSource_isSkipped() {
        // Both accept releases so suppression is the only filter
        internal.setReleases(true);

        when(cacheService.getKnownSource(anyString())).thenReturn(Optional.of("internal"));
        when(cacheService.isFailureSuppressed(anyString(), anyString())).thenAnswer(inv ->
                "internal".equals(inv.getArgument(1)));
        when(cacheService.isGoneSuppressed(anyString(), anyString())).thenReturn(false);

        List<UpstreamConfig> result = router.route(List.of(central, internal), "com/example/demo/1.0.0/demo.jar", cacheService);

        assertEquals(1, result.size());
        assertEquals("central", result.get(0).getId(), "Only non-suppressed upstream should be returned");
    }

    @Test
    void allSuppressed_returnsEmptyList() {
        when(cacheService.getKnownSource(anyString())).thenReturn(Optional.empty());
        when(cacheService.isFailureSuppressed(anyString(), anyString())).thenReturn(true);

        // Release artifact — only central is policy-compatible, and it's suppressed
        List<UpstreamConfig> result = router.route(List.of(central, internal), "com/example/demo/1.0.0/demo.jar", cacheService);

        assertTrue(result.isEmpty(), "All suppressed upstreams should result in empty list");
    }

    @Test
    void goneSuppressedUpstream_isExcluded() {
        when(cacheService.getKnownSource(anyString())).thenReturn(Optional.empty());
        when(cacheService.isFailureSuppressed(anyString(), anyString())).thenReturn(false);
        when(cacheService.isGoneSuppressed(anyString(), anyString())).thenAnswer(inv ->
                "central".equals(inv.getArgument(1)));

        // Release artifact — central is policy-compatible but gone-suppressed; internal is snapshot-only
        List<UpstreamConfig> result = router.route(List.of(central, internal), "com/example/demo/1.0.0/demo.jar", cacheService);

        assertTrue(result.isEmpty(), "Policy-incompatible and gone-suppressed upstreams both excluded");
    }

    @Test
    void snapshotArtifact_skipsReleaseOnlyUpstream() {
        when(cacheService.getKnownSource(anyString())).thenReturn(Optional.empty());
        when(cacheService.isFailureSuppressed(anyString(), anyString())).thenReturn(false);
        when(cacheService.isGoneSuppressed(anyString(), anyString())).thenReturn(false);

        List<UpstreamConfig> result = router.route(List.of(central, internal),
                "com/example/demo/1.0.0-SNAPSHOT/demo-1.0.0-SNAPSHOT.jar", cacheService);

        assertEquals(1, result.size());
        assertEquals("internal", result.get(0).getId(), "Only snapshot-compatible upstream should be returned");
    }

    @Test
    void metadataPath_triesAllUpstreams() {
        when(cacheService.getKnownSource(anyString())).thenReturn(Optional.empty());
        when(cacheService.isFailureSuppressed(anyString(), anyString())).thenReturn(false);
        when(cacheService.isGoneSuppressed(anyString(), anyString())).thenReturn(false);

        List<UpstreamConfig> result = router.route(List.of(central, internal),
                "com/example/demo/maven-metadata.xml", cacheService);

        assertEquals(2, result.size(), "Metadata requests should try all upstreams regardless of policy");
    }
}
