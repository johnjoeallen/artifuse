package ie.bitstep.artifuse.service;

/**
 * Sealed interface representing the result of an artifact service operation.
 */
public sealed interface ServiceResult {

    /**
     * Artifact or metadata was found and is returned.
     */
    record Found(byte[] bytes, String contentType) implements ServiceResult {}

    /**
     * Artifact not found across all upstreams.
     */
    record NotFound() implements ServiceResult {}

    /**
     * Artifact is permanently gone across all upstreams (all upstreams returned 410).
     */
    record Gone() implements ServiceResult {}

    /**
     * All upstreams are currently suppressed due to previous failures.
     */
    record ServiceUnavailable() implements ServiceResult {}
}
