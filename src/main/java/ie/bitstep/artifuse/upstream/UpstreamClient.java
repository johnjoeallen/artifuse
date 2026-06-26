package ie.bitstep.artifuse.upstream;

import ie.bitstep.artifuse.config.UpstreamConfig;
import ie.bitstep.artifuse.config.UpstreamType;

import java.util.Set;

public interface UpstreamClient {

    /** The upstream types this driver handles. */
    Set<UpstreamType> supports();

    UpstreamResult fetchArtifact(UpstreamConfig upstream, String artifactPath);

    UpstreamResult fetchMetadata(UpstreamConfig upstream, String groupId, String artifactId);
}
