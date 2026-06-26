package ie.bitstep.artifuse.service;

import ie.bitstep.artifuse.config.ArtifuseProperties;
import ie.bitstep.artifuse.config.UpstreamConfig;
import ie.bitstep.artifuse.model.MavenMetadata;
import ie.bitstep.artifuse.model.MavenMetadataWriter;
import ie.bitstep.artifuse.model.VersionComparator;
import ie.bitstep.artifuse.upstream.UpstreamClient;
import ie.bitstep.artifuse.upstream.UpstreamClientRegistry;
import ie.bitstep.artifuse.upstream.UpstreamResult;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Service;
import org.w3c.dom.Document;
import org.w3c.dom.NodeList;
import org.xml.sax.InputSource;

import javax.xml.parsers.DocumentBuilder;
import javax.xml.parsers.DocumentBuilderFactory;
import java.io.StringReader;
import java.nio.charset.StandardCharsets;
import java.time.LocalDateTime;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;

/**
 * Orchestrates artifact and metadata retrieval across upstreams with caching.
 */
@Service
public class ArtifactService {

    private static final Logger log = LoggerFactory.getLogger(ArtifactService.class);
    private static final DateTimeFormatter MAVEN_DATE_FORMAT = DateTimeFormatter.ofPattern("yyyyMMddHHmmss");

    private final ArtifuseProperties properties;
    private final CacheService cacheService;
    private final UpstreamRouter upstreamRouter;
    private final UpstreamClientRegistry clientRegistry;
    private final MavenMetadataWriter metadataWriter;

    public ArtifactService(
            ArtifuseProperties properties,
            CacheService cacheService,
            UpstreamRouter upstreamRouter,
            UpstreamClientRegistry clientRegistry,
            MavenMetadataWriter metadataWriter) {
        this.properties = properties;
        this.cacheService = cacheService;
        this.upstreamRouter = upstreamRouter;
        this.clientRegistry = clientRegistry;
        this.metadataWriter = metadataWriter;
    }

    /**
     * Fetch an artifact by its raw path. Checks cache first, then queries upstreams.
     */
    public ServiceResult fetchArtifact(String artifactPath) {
        log.info("Fetching artifact: {}", artifactPath);

        // 1. Check cache
        if (cacheService.isCached(artifactPath)) {
            log.debug("Cache hit for artifact: {}", artifactPath);
            byte[] bytes = cacheService.readCached(artifactPath);
            String contentType = detectContentType(artifactPath);
            log.info("Returning cached artifact: {} ({} bytes)", artifactPath, bytes.length);
            return new ServiceResult.Found(bytes, contentType);
        }
        log.debug("Cache miss for artifact: {}", artifactPath);

        // 2. Get ordered upstreams
        List<UpstreamConfig> upstreams = upstreamRouter.route(
                properties.getUpstreams(), artifactPath, cacheService);

        if (upstreams.isEmpty() && !properties.getUpstreams().isEmpty()) {
            // All upstreams are suppressed
            log.warn("All upstreams are suppressed for artifact: {}", artifactPath);
            return new ServiceResult.ServiceUnavailable();
        }

        // 3. Try each upstream
        // allGone tracks whether every tried upstream returned Gone (no NotFound or Failure)
        boolean allGone = true;
        boolean anyTried = false;

        for (UpstreamConfig upstream : upstreams) {
            anyTried = true;
            UpstreamClient client = getClient(upstream);
            log.info("Attempting upstream [{}] for artifact: {}", upstream.getId(), artifactPath);

            UpstreamResult result = client.fetchArtifact(upstream, artifactPath);

            if (result instanceof UpstreamResult.Success success) {
                log.info("Upstream [{}] success for artifact: {}", upstream.getId(), artifactPath);
                cacheService.writeCached(artifactPath, success.bytes());
                cacheService.recordSuccess(artifactPath, upstream.getId());
                String contentType = detectContentType(artifactPath);
                return new ServiceResult.Found(success.bytes(), contentType);
            } else if (result instanceof UpstreamResult.NotFound) {
                log.info("Upstream [{}] returned 404 for artifact: {}", upstream.getId(), artifactPath);
                allGone = false;
            } else if (result instanceof UpstreamResult.Gone) {
                log.info("Upstream [{}] returned 410 for artifact: {}", upstream.getId(), artifactPath);
                cacheService.recordGone(artifactPath, upstream.getId(), upstream.getGoneTtl());
                // allGone remains true — this upstream confirmed gone
            } else if (result instanceof UpstreamResult.Failure failure) {
                log.warn("Upstream [{}] failed for artifact {}: {}", upstream.getId(), artifactPath, failure.message());
                cacheService.recordFailure(artifactPath, upstream.getId(), upstream.getFailureTtl(), failure.message());
                allGone = false;
            } else if (result instanceof UpstreamResult.PolicyMismatch mismatch) {
                log.debug("Upstream [{}] policy mismatch for artifact {}: {}", upstream.getId(), artifactPath, mismatch.message());
                allGone = false;
            }
        }

        // 4. Determine final response
        if (!anyTried) {
            log.warn("No upstreams were tried for artifact: {} (all suppressed)", artifactPath);
            return new ServiceResult.ServiceUnavailable();
        }

        if (allGone) {
            log.info("All upstreams returned 410 for artifact: {}", artifactPath);
            return new ServiceResult.Gone();
        }

        log.info("Artifact not found across all upstreams: {}", artifactPath);
        return new ServiceResult.NotFound();
    }

    /**
     * Fetch merged metadata from all upstreams for a given groupId/artifactId.
     */
    public ServiceResult fetchMetadata(String groupId, String artifactId) {
        log.info("Fetching metadata: {}:{}", groupId, artifactId);

        String metadataPath = groupId.replace('.', '/') + "/" + artifactId + "/maven-metadata.xml";

        if (cacheService.isCached(metadataPath)) {
            log.debug("Cache hit for metadata: {}", metadataPath);
            byte[] bytes = cacheService.readCached(metadataPath);
            log.info("Returning cached metadata: {} ({} bytes)", metadataPath, bytes.length);
            return new ServiceResult.Found(bytes, "application/xml");
        }
        log.debug("Cache miss for metadata: {}", metadataPath);

        List<UpstreamConfig> upstreams = upstreamRouter.route(
                properties.getUpstreams(), metadataPath, cacheService);

        if (upstreams.isEmpty() && !properties.getUpstreams().isEmpty()) {
            log.warn("All upstreams are suppressed for metadata: {}:{}", groupId, artifactId);
            return new ServiceResult.ServiceUnavailable();
        }

        // Collect versions from all upstreams and merge
        List<String> allVersions = new ArrayList<>();
        boolean anyTried = false;
        boolean allGone = true;

        for (UpstreamConfig upstream : upstreams) {
            anyTried = true;
            UpstreamClient client = getClient(upstream);
            log.info("Attempting upstream [{}] for metadata: {}:{}", upstream.getId(), groupId, artifactId);

            UpstreamResult result = client.fetchMetadata(upstream, groupId, artifactId);

            if (result instanceof UpstreamResult.Success success) {
                log.info("Upstream [{}] returned metadata for {}:{}", upstream.getId(), groupId, artifactId);
                allGone = false;
                List<String> versions = extractVersionsFromXml(success.bytes());
                log.debug("Upstream [{}] provided {} versions for {}:{}", upstream.getId(), versions.size(), groupId, artifactId);
                allVersions.addAll(versions);
                cacheService.recordSuccess(metadataPath, upstream.getId());
            } else if (result instanceof UpstreamResult.NotFound) {
                log.info("Upstream [{}] returned 404 for metadata {}:{}", upstream.getId(), groupId, artifactId);
                allGone = false;
            } else if (result instanceof UpstreamResult.Gone) {
                log.info("Upstream [{}] returned 410 for metadata {}:{}", upstream.getId(), groupId, artifactId);
                cacheService.recordGone(metadataPath, upstream.getId(), upstream.getGoneTtl());
            } else if (result instanceof UpstreamResult.Failure failure) {
                log.warn("Upstream [{}] failed for metadata {}:{}: {}", upstream.getId(), groupId, artifactId, failure.message());
                cacheService.recordFailure(metadataPath, upstream.getId(), upstream.getFailureTtl(), failure.message());
                allGone = false;
            } else if (result instanceof UpstreamResult.PolicyMismatch mismatch) {
                log.debug("Upstream [{}] policy mismatch for metadata {}:{}: {}", upstream.getId(), groupId, artifactId, mismatch.message());
                allGone = false;
            }
        }

        if (!anyTried) {
            return new ServiceResult.ServiceUnavailable();
        }

        if (allVersions.isEmpty()) {
            if (allGone && anyTried) {
                return new ServiceResult.Gone();
            }
            return new ServiceResult.NotFound();
        }

        // Deduplicate and sort versions
        List<String> uniqueVersions = allVersions.stream().distinct().sorted(VersionComparator.INSTANCE).toList();

        VersionComparator comparator = VersionComparator.INSTANCE;
        String latest = uniqueVersions.stream().max(comparator).orElse(null);
        String release = uniqueVersions.stream()
                .filter(comparator::isRelease)
                .max(comparator)
                .orElse(null);

        String lastUpdated = LocalDateTime.now().format(MAVEN_DATE_FORMAT);

        MavenMetadata metadata = new MavenMetadata(groupId, artifactId, latest, release, uniqueVersions, lastUpdated);
        String xml = metadataWriter.write(metadata);
        byte[] bytes = xml.getBytes(StandardCharsets.UTF_8);

        cacheService.writeCached(metadataPath, bytes);
        log.info("Returning merged metadata for {}:{} with {} versions", groupId, artifactId, uniqueVersions.size());
        return new ServiceResult.Found(bytes, "application/xml");
    }

    private UpstreamClient getClient(UpstreamConfig upstream) {
        return clientRegistry.clientFor(upstream.getType());
    }

    private String detectContentType(String path) {
        if (path.endsWith(".jar")) return "application/java-archive";
        if (path.endsWith(".pom")) return "application/xml";
        if (path.endsWith(".xml")) return "application/xml";
        if (path.endsWith(".sha1")) return "text/plain";
        if (path.endsWith(".md5")) return "text/plain";
        return "application/octet-stream";
    }

    /**
     * Parse a maven-metadata.xml byte array and extract version strings.
     */
    private List<String> extractVersionsFromXml(byte[] bytes) {
        List<String> versions = new ArrayList<>();
        try {
            String xml = new String(bytes, StandardCharsets.UTF_8);
            DocumentBuilderFactory factory = DocumentBuilderFactory.newInstance();
            factory.setFeature("http://apache.org/xml/features/disallow-doctype-decl", true);
            DocumentBuilder builder = factory.newDocumentBuilder();
            Document doc = builder.parse(new InputSource(new StringReader(xml)));
            NodeList versionNodes = doc.getElementsByTagName("version");
            for (int i = 0; i < versionNodes.getLength(); i++) {
                String version = versionNodes.item(i).getTextContent().trim();
                if (!version.isEmpty()) {
                    versions.add(version);
                }
            }
        } catch (Exception e) {
            log.warn("Failed to parse maven-metadata.xml from upstream: {}", e.getMessage());
        }
        return versions;
    }
}
