package ie.bitstep.artifuse.upstream;

/**
 * Sealed interface representing the result of an upstream fetch operation.
 */
public sealed interface UpstreamResult {

    /**
     * Successful fetch with response bytes and content type.
     */
    record Success(byte[] bytes, String contentType) implements UpstreamResult {}

    /**
     * Artifact not found at this upstream (HTTP 404).
     */
    record NotFound() implements UpstreamResult {}

    /**
     * Artifact permanently gone at this upstream (HTTP 410).
     */
    record Gone() implements UpstreamResult {}

    /**
     * Upstream returned an error or was unreachable.
     */
    record Failure(String message) implements UpstreamResult {}
}
