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

        internal = new UpstreamConfig();
        internal.setId("internal");
        internal.setType(UpstreamType.ARTIFACTORY);
        internal.setUrl("https://repo.company.com/artifactory");
        internal.setOrder(20);
    }

    @Test
    void noKnownSource_returnsInConfiguredOrder() {
        when(cacheService.getKnownSource(anyString())).thenReturn(Optional.empty());
        when(cacheService.isFailureSuppressed(anyString(), anyString())).thenReturn(false);
        when(cacheService.isGoneSuppressed(anyString(), anyString())).thenReturn(false);

        List<UpstreamConfig> result = router.route(List.of(internal, central), "com/example/demo/1.0.0/demo.jar", cacheService);

        assertEquals(2, result.size());
        assertEquals("central", result.get(0).getId(), "Lower order (10) should be first");
        assertEquals("internal", result.get(1).getId());
    }

    @Test
    void knownSource_goesFirst() {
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
        when(cacheService.getKnownSource(anyString())).thenReturn(Optional.of("internal"));
        // internal is failure-suppressed
        when(cacheService.isFailureSuppressed(anyString(), anyString())).thenAnswer(inv -> {
            String upstreamId = inv.getArgument(1);
            return "internal".equals(upstreamId);
        });
        when(cacheService.isGoneSuppressed(anyString(), anyString())).thenReturn(false);

        List<UpstreamConfig> result = router.route(List.of(central, internal), "com/example/demo/1.0.0/demo.jar", cacheService);

        assertEquals(1, result.size());
        assertEquals("central", result.get(0).getId(), "Only non-suppressed upstream should be returned");
    }

    @Test
    void allSuppressed_returnsEmptyList() {
        when(cacheService.getKnownSource(anyString())).thenReturn(Optional.empty());
        // isFailureSuppressed returns true, short-circuits isGoneSuppressed — no need to stub gone
        when(cacheService.isFailureSuppressed(anyString(), anyString())).thenReturn(true);

        List<UpstreamConfig> result = router.route(List.of(central, internal), "com/example/demo/1.0.0/demo.jar", cacheService);

        assertTrue(result.isEmpty(), "All suppressed upstreams should result in empty list");
    }

    @Test
    void goneSuppressedUpstream_isExcluded() {
        when(cacheService.getKnownSource(anyString())).thenReturn(Optional.empty());
        when(cacheService.isFailureSuppressed(anyString(), anyString())).thenReturn(false);
        when(cacheService.isGoneSuppressed(anyString(), anyString())).thenAnswer(inv -> {
            String upstreamId = inv.getArgument(1);
            return "central".equals(upstreamId);
        });

        List<UpstreamConfig> result = router.route(List.of(central, internal), "com/example/demo/1.0.0/demo.jar", cacheService);

        assertEquals(1, result.size());
        assertEquals("internal", result.get(0).getId());
    }
}
