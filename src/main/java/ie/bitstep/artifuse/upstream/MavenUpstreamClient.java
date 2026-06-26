package ie.bitstep.artifuse.upstream;

import ie.bitstep.artifuse.config.UpstreamConfig;
import ie.bitstep.artifuse.config.UpstreamType;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Component;

import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.time.Duration;
import java.util.Set;

/**
 * UpstreamClient implementation for standard Maven repositories.
 */
@Component
public class MavenUpstreamClient implements UpstreamClient {

    private static final Logger log = LoggerFactory.getLogger(MavenUpstreamClient.class);

    private final HttpClient httpClient;

    public MavenUpstreamClient() {
        this.httpClient = HttpClient.newBuilder()
                .connectTimeout(Duration.ofSeconds(10))
                .followRedirects(HttpClient.Redirect.NORMAL)
                .build();
    }

    @Override
    public Set<UpstreamType> supports() {
        return Set.of(UpstreamType.MAVEN, UpstreamType.NEXUS, UpstreamType.NEXUS_OSS, UpstreamType.NEXUS3);
    }

    @Override
    public UpstreamResult fetchArtifact(UpstreamConfig upstream, String artifactPath) {
        String url = buildArtifactUrl(upstream, artifactPath);
        log.info("Fetching artifact from Maven upstream [{}]: {}", upstream.getId(), url);
        return fetch(upstream.getId(), url);
    }

    @Override
    public UpstreamResult fetchMetadata(UpstreamConfig upstream, String groupId, String artifactId) {
        String groupPath = groupId.replace('.', '/');
        String url = upstream.getUrl().stripTrailing() + "/" + groupPath + "/" + artifactId + "/maven-metadata.xml";
        log.info("Fetching metadata from Maven upstream [{}]: {}", upstream.getId(), url);
        return fetch(upstream.getId(), url);
    }

    private String buildArtifactUrl(UpstreamConfig upstream, String artifactPath) {
        String base = upstream.getUrl();
        if (!base.endsWith("/")) base = base + "/";
        String path = artifactPath.startsWith("/") ? artifactPath.substring(1) : artifactPath;
        return base + path;
    }

    private UpstreamResult fetch(String upstreamId, String url) {
        try {
            HttpRequest request = HttpRequest.newBuilder()
                    .uri(URI.create(url))
                    .timeout(Duration.ofSeconds(30))
                    .GET()
                    .build();

            HttpResponse<byte[]> response = httpClient.send(request, HttpResponse.BodyHandlers.ofByteArray());
            int status = response.statusCode();

            if (status == 200) {
                String contentType = response.headers()
                        .firstValue("Content-Type")
                        .orElse("application/octet-stream");
                log.info("Upstream [{}] returned 200 for {}", upstreamId, url);
                return new UpstreamResult.Success(response.body(), contentType);
            } else if (status == 404) {
                log.info("Upstream [{}] returned 404 for {}", upstreamId, url);
                return new UpstreamResult.NotFound();
            } else if (status == 409) {
                String message = "Upstream [" + upstreamId + "] returned 409 (policy mismatch) for " + url;
                log.debug("{}", message);
                return new UpstreamResult.PolicyMismatch(message);
            } else if (status == 410) {
                log.info("Upstream [{}] returned 410 for {}", upstreamId, url);
                return new UpstreamResult.Gone();
            } else {
                String message = "Upstream [" + upstreamId + "] returned HTTP " + status + " for " + url;
                log.warn("{}", message);
                return new UpstreamResult.Failure(message);
            }
        } catch (Exception e) {
            String message = "Upstream [" + upstreamId + "] request failed for " + url + ": " + e.getMessage();
            log.warn("{}", message);
            return new UpstreamResult.Failure(message);
        }
    }
}
