# ArtiFuse

A Maven-compatible repository proxy that fuses multiple upstream artifact sources into one intelligent cache.

ArtiFuse sits in front of your upstream repositories — Maven Central, internal Artifactory instances, Nexus servers — and presents them as a single Maven repository to your build tools. Artifacts are cached locally after the first fetch. Upstreams are tried in priority order with automatic failover, and transient failures or gone artifacts are tracked per-upstream with configurable TTLs so bad upstreams are skipped without hammering them on every request.

## Features

- Single Maven repository endpoint for multiple upstream sources
- Supports Maven-compatible repositories (Central, Nexus, Nexus OSS, Nexus 3) and JFrog Artifactory
- Local filesystem artifact cache with H2-backed index, survives restarts
- Ordered upstream failover — configured priority, tried in sequence
- Remembers which upstream last served each artifact and tries it first next time
- Per-artifact, per-upstream failure TTL — skips broken upstreams for a configurable window
- Per-artifact, per-upstream 410 Gone TTL — skips permanently-removed artifacts per upstream
- Artifactory version search API translated transparently into standard `maven-metadata.xml`
- Merged metadata — versions from all upstreams combined into one response
- Health endpoint via Spring Actuator

## Requirements

- Java 17+
- Maven 3.8+

## Quick start

```bash
git clone https://github.com/your-org/artifuse.git
cd artifuse
cp config/application-sample.yml application.yml   # edit as needed
mvn spring-boot:run
```

The server starts on port 8080 by default.

Point your Maven client at it:

```xml
<!-- ~/.m2/settings.xml or your project pom.xml -->
<repositories>
  <repository>
    <id>artifuse</id>
    <url>http://localhost:8080/repository/maven</url>
  </repository>
</repositories>
```

## Configuration

Configuration is standard Spring Boot YAML. The simplest approach is an `application.yml` in the working directory, which overrides the built-in defaults.

A sample configuration is provided at [`config/application-sample.yml`](config/application-sample.yml).

### Top-level properties

| Property | Description | Default |
|---|---|---|
| `artifuse.cache-dir` | Directory for cached artifact files | `./data/cache` |
| `artifuse.upstreams` | List of upstream repository configurations | — |

### Upstream properties

| Property | Description | Required |
|---|---|---|
| `id` | Unique identifier for this upstream (used in logs and cache records) | Yes |
| `type` | Repository type — see **Upstream types** below | Yes |
| `url` | Base URL of the upstream repository | Yes |
| `repository` | Repository name within the instance (Artifactory only) | Artifactory only |
| `order` | Priority — lower number is tried first | Yes |
| `failure-ttl` | How long to skip this upstream after a failure (ISO-8601 duration, e.g. `PT10M`) | Yes |
| `gone-ttl` | How long to skip this upstream after a 410 Gone response (ISO-8601 duration, e.g. `PT6H`) | Yes |

### Upstream types

| Type | Driver | Notes |
|---|---|---|
| `maven` | Maven HTTP | Standard Maven repository layout |
| `nexus` | Maven HTTP | Nexus Repository Manager (any version) |
| `nexus_oss` | Maven HTTP | Nexus OSS — same wire protocol as `maven` |
| `nexus3` | Maven HTTP | Nexus Repository Manager 3.x |
| `artifactory` | Artifactory API | Uses JFrog version search API for metadata; requires `repository` |

Nexus variants all use the standard Maven HTTP driver. The type field is a label — the driver is resolved automatically at startup and logged.

## Endpoints

| Endpoint | Description |
|---|---|
| `GET /repository/maven/**` | Maven repository — artifacts, POMs, metadata |
| `GET /actuator/health` | Health check |

### Response codes

| Code | Meaning |
|---|---|
| `200` | Artifact found (cache hit or upstream success) |
| `404` | Artifact not found on any upstream |
| `410` | All reachable upstreams returned 410 Gone for this artifact |
| `503` | All upstreams are currently suppressed by failure TTLs |

## How it works

### Artifact retrieval

1. Check the local cache. Return immediately on a hit.
2. Ask `UpstreamRouter` for an ordered list of upstreams to try. The upstream that last successfully served this artifact is moved to the front. Any upstream currently suppressed by a failure or gone TTL is excluded.
3. Try each upstream in order:
   - **200** — cache the bytes, record the source upstream, return the artifact.
   - **404** — continue to the next upstream.
   - **410** — record a gone entry for this artifact/upstream with the configured `gone-ttl`, continue.
   - **failure** (timeout, 5xx, connection error) — record a failure entry for this artifact/upstream with the configured `failure-ttl`, continue.
4. If no upstream provided the artifact, return 404, 410, or 503 depending on what was observed.

### Metadata retrieval

For paths ending in `maven-metadata.xml`, ArtiFuse queries all upstreams in parallel (sequentially in the current implementation), merges the version lists, deduplicates, and returns a single synthesised `maven-metadata.xml`.

For Artifactory upstreams, the JFrog versions search API (`/api/search/versions`) is called instead of trying to fetch `maven-metadata.xml` directly, and the result is converted to standard Maven metadata format.

### Upstream driver registry

Drivers are registered at startup. Each `UpstreamClient` implementation declares the upstream types it handles via `supports()`. A log line is printed for each registered mapping:

```
Registered driver [MavenUpstreamClient] for upstream type [MAVEN]
Registered driver [MavenUpstreamClient] for upstream type [NEXUS]
Registered driver [ArtifactoryUpstreamClient] for upstream type [ARTIFACTORY]
```

## Building

```bash
mvn package
```

Produces `target/artifuse-0.0.1-SNAPSHOT.jar`.

```bash
java -jar target/artifuse-0.0.1-SNAPSHOT.jar
```

Override config at runtime:

```bash
java -jar target/artifuse-0.0.1-SNAPSHOT.jar \
  --artifuse.cache-dir=/var/cache/artifuse \
  --server.port=9090
```

Or point to an external config file:

```bash
java -jar target/artifuse-0.0.1-SNAPSHOT.jar \
  --spring.config.location=file:/etc/artifuse/application.yml
```

## Running tests

```bash
mvn test
```

## Cache layout

```
~/.artifuse/
  cache/                  # artifact bytes — directory mirrors Maven path
    com/example/demo/
      1.0.0/
        demo-1.0.0.jar
        demo-1.0.0.pom
  db.mv.db                # H2 database — artifact index, failure/gone TTL records
```

The cache directory is safe to wipe. ArtiFuse will re-fetch everything from upstreams. The H2 database holds only index and suppression state, not artifact bytes — deleting it resets all TTL suppression and upstream-source memory.

## License

See [LICENSE](LICENSE).
