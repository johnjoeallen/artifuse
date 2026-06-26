# ArtiFuse — developer guide

## Building

```bash
mvn package -DskipTests
```

Produces `target/artifuse-<version>.jar`. Run with:

```bash
java -jar target/artifuse-*.jar
```

Or via the Maven plugin during development (auto-reloads on recompile):

```bash
mvn spring-boot:run
```

## Running tests

```bash
mvn test
```

The unit tests use Mockito and do not start a server or contact any upstream. They run in a few seconds.

---

## Testing ArtiFuse end-to-end

### The Maven local cache trap

Maven caches artifacts in `~/.m2/repository`. Once an artifact exists there, Maven does **not**
contact any repository to re-download it — even with `mvn -U`. `-U` only forces update checks
for snapshot metadata, not release artifacts already present locally.

This means: if you have run a build before, a second build will appear to succeed without
ArtiFuse being contacted at all. You will see no requests in the ArtiFuse logs.

### Always use a throwaway local repository

The cleanest way to force Maven to go through ArtiFuse on every run:

```bash
rm -rf /tmp/artifuse-m2
mvn -Dmaven.repo.local=/tmp/artifuse-m2 clean verify
```

Every invocation starts from an empty local repository. ArtiFuse will be contacted for every
artifact. You can watch the ArtiFuse log to confirm each request and its outcome.

A helper alias for development:

```bash
alias mvna='mvn -Dmaven.repo.local=/tmp/artifuse-m2'
```

Then:

```bash
rm -rf /tmp/artifuse-m2 && mvna clean verify
```

### Verifying cache hit behaviour

On first run:

```
ArtiFuse log: cache miss → upstream attempt → 200 → cached
Maven: downloads artifact
```

On second run (same `/tmp/artifuse-m2`):

```
ArtiFuse log: cache hit → 200 (no upstream contact)
Maven: downloads artifact from ArtiFuse
```

On third run (after `rm -rf /tmp/artifuse-m2`, but ArtiFuse cache intact):

```
ArtiFuse log: cache hit → 200 (no upstream contact)
Maven: downloads artifact from ArtiFuse
```

### Clearing the ArtiFuse cache between runs

```bash
./artifuse.sh --clean
```

This deletes `~/.artifuse/cache/` and the H2 database, then starts the server.
Combined with a fresh Maven local repo:

```bash
./artifuse.sh --clean &
rm -rf /tmp/artifuse-m2
mvn -Dmaven.repo.local=/tmp/artifuse-m2 clean verify
```

---

## Verifying checksum behaviour

Maven downloads `maven-metadata.xml` and then immediately fetches `maven-metadata.xml.sha1`.
If the checksums do not match, Maven logs a warning and may mark the artifact as broken
(creating `.lastUpdated` files that suppress further downloads).

ArtiFuse generates all checksums from its own cached bytes — it never proxies upstream
checksum files. To confirm this is working:

```bash
# Fetch metadata and its sha1
curl -s http://localhost:9600/repository/maven/org/ow2/asm/asm/maven-metadata.xml > /tmp/meta.xml
curl -s http://localhost:9600/repository/maven/org/ow2/asm/asm/maven-metadata.xml.sha1

# Compute expected sha1 from the fetched bytes
sha1sum /tmp/meta.xml
```

The `sha1sum` output and the ArtiFuse `.sha1` response should be identical (ignoring the
filename suffix that `sha1sum` appends).

### Cleaning up Maven `.lastUpdated` markers

If a checksum mismatch occurred before this fix, Maven may have cached failure markers:

```bash
find ~/.m2/repository -name "*.lastUpdated" | head -20
```

Delete them to allow Maven to retry:

```bash
find ~/.m2/repository -name "*.lastUpdated" -delete
```

Or use the throwaway repo approach to avoid the problem entirely.

---

## Testing release vs snapshot policy

ArtiFuse skips upstreams that are incompatible with the artifact type.
To verify routing, watch the log during a request.

**Release artifact routed to release-only upstream:**

```
DEBUG Skipping snapshot-only upstream [artifactory-snapshot] for release artifact: org/ow2/asm/asm/9.7.1/asm-9.7.1.pom
INFO  Attempting upstream [central] for artifact: org/ow2/asm/asm/9.7.1/asm-9.7.1.pom
```

**Snapshot artifact routed to snapshot-only upstream:**

```
DEBUG Skipping release-only upstream [central] for snapshot artifact: com/example/demo/1.0.0-SNAPSHOT/demo-1.0.0-SNAPSHOT.jar
INFO  Attempting upstream [artifactory-snapshot] for artifact: com/example/demo/1.0.0-SNAPSHOT/demo-1.0.0-SNAPSHOT.jar
```

**409 from Artifactory (policy mismatch, not a failure):**

```
DEBUG Artifactory upstream [artifactory-snapshot] returned 409 (policy mismatch) for ...
```

No failure TTL is recorded for 409 responses.

---

## Reading ArtiFuse logs

Logging is at DEBUG level by default (configured in `application.yml`).

| Log pattern | Meaning |
|---|---|
| `Cache hit for artifact` | Returned from local filesystem — no upstream contacted |
| `Cache miss for artifact` | Not cached — will attempt upstreams |
| `Attempting upstream [id]` | About to contact this upstream |
| `Upstream [id] success` | Got 200, bytes cached, source recorded |
| `Upstream [id] returned 404` | Not found on this upstream, continuing |
| `Upstream [id] returned 410` | Gone on this upstream, gone TTL recorded |
| `Upstream [id] returned 409 (policy mismatch)` | Wrong repo type, no TTL recorded |
| `Upstream [id] failed` | Timeout or 5xx, failure TTL recorded |
| `Skipping suppressed upstream` | TTL still active, upstream skipped |
| `Skipping release-only upstream` | Snapshot artifact sent to release-only repo |
| `Skipping snapshot-only upstream` | Release artifact sent to snapshot-only repo |
| `Returning merged metadata` | Metadata assembled from all upstreams |

Set logging to INFO to reduce noise in production:

```yaml
logging:
  level:
    ie.bitstep.artifuse: INFO
```

---

## H2 database

ArtiFuse stores its cache index and TTL suppression state in an H2 file database at
`~/.artifuse/db.mv.db`.

To inspect it during development, enable the H2 console:

```yaml
spring:
  h2:
    console:
      enabled: true
```

Then browse to `http://localhost:9600/h2-console` and connect with JDBC URL
`jdbc:h2:file:~/.artifuse/db`.

Useful queries:

```sql
-- Which upstream last served each artifact
SELECT * FROM artifact_source ORDER BY updated_at DESC;

-- Active TTL suppression records
SELECT * FROM upstream_result_cache WHERE expires_at > NOW() ORDER BY expires_at;

-- Expired records
SELECT * FROM upstream_result_cache WHERE expires_at <= NOW();
```

---

## Adding a new upstream type

1. Add the new value to `UpstreamType` enum.
2. Add `supports()` to the appropriate `UpstreamClient` implementation (or create a new one).
3. `UpstreamClientRegistry` picks it up automatically at startup.
4. Document it in `config/config.md`.

No changes to `ArtifactService` or `UpstreamRouter` are needed.
