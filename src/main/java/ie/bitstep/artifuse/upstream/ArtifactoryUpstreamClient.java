package ie.bitstep.artifuse.upstream;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import ie.bitstep.artifuse.config.UpstreamConfig;
import ie.bitstep.artifuse.config.UpstreamType;
import ie.bitstep.artifuse.model.MavenMetadata;
import ie.bitstep.artifuse.model.MavenMetadataWriter;
import ie.bitstep.artifuse.model.VersionComparator;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Component;

import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.time.LocalDateTime;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.List;
import java.util.Set;

/**
 * UpstreamClient implementation for JFrog Artifactory repositories.
 */
@Component
public class ArtifactoryUpstreamClient implements UpstreamClient {

    private static final Logger log = LoggerFactory.getLogger(ArtifactoryUpstreamClient.class);
    private static final DateTimeFormatter MAVEN_DATE_FORMAT = DateTimeFormatter.ofPattern("yyyyMMddHHmmss");

    private final HttpClient httpClient;
    private final ObjectMapper objectMapper;
    private final MavenMetadataWriter metadataWriter;

    public ArtifactoryUpstreamClient(MavenMetadataWriter metadataWriter) {
        this.metadataWriter = metadataWriter;
        this.httpClient = HttpClient.newBuilder()
                .connectTimeout(Duration.ofSeconds(10))
                .followRedirects(HttpClient.Redirect.NORMAL)
                .build();
        this.objectMapper = new ObjectMapper();
    }

    @Override
    public Set<UpstreamType> supports() {
        return Set.of(UpstreamType.ARTIFACTORY);
    }

    @Override
    public UpstreamResult fetchArtifact(UpstreamConfig upstream, String artifactPath) {
        String repository = upstream.getRepository() != null ? upstream.getRepository() : "";
        String base = upstream.getUrl().stripTrailing();
        String path = artifactPath.startsWith("/") ? artifactPath.substring(1) : artifactPath;
        String url = base + "/" + repository + "/" + path;

        log.info("Fetching artifact from Artifactory upstream [{}]: {}", upstream.getId(), url);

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
                log.info("Artifactory upstream [{}] returned 200 for {}", upstream.getId(), url);
                return new UpstreamResult.Success(response.body(), contentType);
            } else if (status == 404) {
                log.info("Artifactory upstream [{}] returned 404 for {}", upstream.getId(), url);
                return new UpstreamResult.NotFound();
            } else if (status == 409) {
                String message = "Artifactory upstream [" + upstream.getId() + "] returned 409 (policy mismatch) for " + url;
                log.debug("{}", message);
                return new UpstreamResult.PolicyMismatch(message);
            } else if (status == 410) {
                log.info("Artifactory upstream [{}] returned 410 for {}", upstream.getId(), url);
                return new UpstreamResult.Gone();
            } else {
                String message = "Artifactory upstream [" + upstream.getId() + "] returned HTTP " + status;
                log.warn("{}", message);
                return new UpstreamResult.Failure(message);
            }
        } catch (Exception e) {
            String message = "Artifactory upstream [" + upstream.getId() + "] request failed: " + e.getMessage();
            log.warn("{}", message);
            return new UpstreamResult.Failure(message);
        }
    }

    @Override
    public UpstreamResult fetchMetadata(UpstreamConfig upstream, String groupId, String artifactId) {
        // Use Artifactory versions search API
        String repository = upstream.getRepository() != null ? upstream.getRepository() : "";
        String base = upstream.getUrl().stripTrailing();
        String searchUrl = base + "/api/search/versions?g=" + groupId + "&a=" + artifactId + "&repos=" + repository;

        log.info("Fetching metadata from Artifactory upstream [{}]: {}", upstream.getId(), searchUrl);

        try {
            HttpRequest request = HttpRequest.newBuilder()
                    .uri(URI.create(searchUrl))
                    .timeout(Duration.ofSeconds(30))
                    .header("Accept", "application/json")
                    .GET()
                    .build();

            HttpResponse<String> response = httpClient.send(request, HttpResponse.BodyHandlers.ofString(StandardCharsets.UTF_8));
            int status = response.statusCode();

            if (status == 404) {
                log.info("Artifactory upstream [{}] returned 404 for metadata {}/{}", upstream.getId(), groupId, artifactId);
                return new UpstreamResult.NotFound();
            }

            if (status != 200) {
                String message = "Artifactory upstream [" + upstream.getId() + "] returned HTTP " + status + " for versions search";
                log.warn("{}", message);
                return new UpstreamResult.Failure(message);
            }

            List<String> versions = parseVersionsFromJson(response.body());
            if (versions.isEmpty()) {
                log.info("Artifactory upstream [{}] returned no versions for {}/{}", upstream.getId(), groupId, artifactId);
                return new UpstreamResult.NotFound();
            }

            VersionComparator comparator = VersionComparator.INSTANCE;
            versions.sort(comparator);

            String latest = versions.stream().max(comparator).orElse(null);
            String release = versions.stream()
                    .filter(comparator::isRelease)
                    .max(comparator)
                    .orElse(null);

            String lastUpdated = LocalDateTime.now().format(MAVEN_DATE_FORMAT);

            MavenMetadata metadata = new MavenMetadata(groupId, artifactId, latest, release, versions, lastUpdated);
            log.debug("Artifactory metadata for {}/{}: {} versions, latest={}, release={}",
                    groupId, artifactId, versions.size(), latest, release);

            String xml = metadataWriter.write(metadata);
            return new UpstreamResult.Success(xml.getBytes(StandardCharsets.UTF_8), "application/xml");

        } catch (Exception e) {
            String message = "Artifactory upstream [" + upstream.getId() + "] metadata fetch failed: " + e.getMessage();
            log.warn("{}", message);
            return new UpstreamResult.Failure(message);
        }
    }

    private List<String> parseVersionsFromJson(String json) {
        List<String> versions = new ArrayList<>();
        try {
            JsonNode root = objectMapper.readTree(json);
            JsonNode results = root.get("results");
            if (results == null) {
                // Try direct array format
                if (root.isArray()) {
                    results = root;
                } else {
                    log.debug("Artifactory response has no 'results' field and is not an array");
                    return versions;
                }
            }
            if (results.isArray()) {
                for (JsonNode item : results) {
                    JsonNode versionNode = item.get("version");
                    if (versionNode != null && !versionNode.isNull()) {
                        versions.add(versionNode.asText());
                    }
                }
            }
        } catch (Exception e) {
            log.warn("Failed to parse Artifactory versions JSON: {}", e.getMessage());
        }
        return versions;
    }
}
