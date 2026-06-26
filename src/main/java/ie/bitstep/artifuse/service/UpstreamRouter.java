package ie.bitstep.artifuse.service;

import ie.bitstep.artifuse.config.UpstreamConfig;
import ie.bitstep.artifuse.model.ArtifactPathParser;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Component;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Optional;

/**
 * Determines the ordered list of upstreams to try for a given artifact path.
 *
 * Ordering rules:
 * 1. If a known source exists and is not suppressed, try it first.
 * 2. Then try remaining upstreams in configured order, skipping suppressed ones.
 */
@Component
public class UpstreamRouter {

    private static final Logger log = LoggerFactory.getLogger(UpstreamRouter.class);

    /**
     * Produces an ordered list of upstreams to try.
     *
     * @param upstreams     all configured upstreams
     * @param artifactPath  the artifact path being requested
     * @param cacheService  the cache service to query suppression state
     * @return ordered list of upstreams to try (may be empty if all are suppressed)
     */
    public List<UpstreamConfig> route(List<UpstreamConfig> upstreams, String artifactPath, CacheService cacheService) {
        Optional<String> knownSourceId = cacheService.getKnownSource(artifactPath);

        List<UpstreamConfig> result = new ArrayList<>();
        List<UpstreamConfig> remaining = new ArrayList<>();

        // Sort all upstreams by configured order, then apply policy filtering
        List<UpstreamConfig> sorted = upstreams.stream()
                .sorted(Comparator.comparingInt(UpstreamConfig::getOrder))
                .filter(u -> isPolicyCompatible(u, artifactPath))
                .toList();

        // If there's a known source that isn't suppressed, try it first
        if (knownSourceId.isPresent()) {
            String sourceId = knownSourceId.get();
            Optional<UpstreamConfig> knownSource = sorted.stream()
                    .filter(u -> u.getId().equals(sourceId))
                    .findFirst();

            if (knownSource.isPresent()) {
                UpstreamConfig src = knownSource.get();
                if (!isSuppressed(src, artifactPath, cacheService)) {
                    log.debug("Known source {} goes first for {}", sourceId, artifactPath);
                    result.add(src);
                    // Add remaining (not the known source) in order, excluding suppressed
                    for (UpstreamConfig u : sorted) {
                        if (!u.getId().equals(sourceId)) {
                            if (!isSuppressed(u, artifactPath, cacheService)) {
                                remaining.add(u);
                            } else {
                                log.debug("Skipping suppressed upstream {} for {}", u.getId(), artifactPath);
                            }
                        }
                    }
                } else {
                    log.debug("Known source {} is suppressed for {}, falling back to normal ordering", sourceId, artifactPath);
                    for (UpstreamConfig u : sorted) {
                        if (!isSuppressed(u, artifactPath, cacheService)) {
                            remaining.add(u);
                        } else {
                            log.debug("Skipping suppressed upstream {} for {}", u.getId(), artifactPath);
                        }
                    }
                }
            } else {
                log.debug("Known source {} not found in upstream list, using normal ordering", sourceId);
                for (UpstreamConfig u : sorted) {
                    if (!isSuppressed(u, artifactPath, cacheService)) {
                        remaining.add(u);
                    } else {
                        log.debug("Skipping suppressed upstream {} for {}", u.getId(), artifactPath);
                    }
                }
            }
        } else {
            // No known source — try all in configured order, excluding suppressed
            for (UpstreamConfig u : sorted) {
                if (!isSuppressed(u, artifactPath, cacheService)) {
                    remaining.add(u);
                } else {
                    log.debug("Skipping suppressed upstream {} for {}", u.getId(), artifactPath);
                }
            }
        }

        result.addAll(remaining);
        log.debug("Routing order for {}: {}", artifactPath,
                result.stream().map(UpstreamConfig::getId).toList());
        return result;
    }

    private boolean isSuppressed(UpstreamConfig upstream, String artifactPath, CacheService cacheService) {
        return cacheService.isFailureSuppressed(artifactPath, upstream.getId())
                || cacheService.isGoneSuppressed(artifactPath, upstream.getId());
    }

    /**
     * Returns true if the upstream's release/snapshot policy is compatible with the artifact path.
     * Metadata paths are never filtered — they may aggregate versions from both policies.
     */
    private boolean isPolicyCompatible(UpstreamConfig upstream, String artifactPath) {
        if (artifactPath.endsWith("maven-metadata.xml")) {
            return true;
        }
        if (ArtifactPathParser.isSnapshot(artifactPath)) {
            if (!upstream.isSnapshots()) {
                log.debug("Skipping release-only upstream [{}] for snapshot artifact: {}", upstream.getId(), artifactPath);
                return false;
            }
        } else {
            if (!upstream.isReleases()) {
                log.debug("Skipping snapshot-only upstream [{}] for release artifact: {}", upstream.getId(), artifactPath);
                return false;
            }
        }
        return true;
    }
}
