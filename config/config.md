# ArtiFuse — upstream configuration guide

This document is intended for use by AI agents and developers configuring ArtiFuse upstreams.
Read this file before generating or editing `application.yml`.

---

## Configuration file

ArtiFuse reads `application.yml` from the working directory at startup.
Copy `config/application-sample.yml` to `application.yml` and edit it.

The Spring datasource and management sections in the sample file should be left unchanged
unless the developer has a specific reason to change them.

---

## Upstream configuration reference

Each upstream is an entry in the `artifuse.upstreams` list.

```yaml
artifuse:
  upstreams:
    - id: <string>           # required — unique name, used in logs and cache records
      type: <type>           # required — see Upstream types below
      url: <url>             # required — base URL of the repository
      repository: <string>   # required for artifactory type only
      order: <integer>       # required — lower number = tried first
      releases: <boolean>    # default true  — serve release artifacts from this upstream
      snapshots: <boolean>   # default true  — serve snapshot artifacts from this upstream
      failure-ttl: <duration> # default PT10M — how long to skip after a failure
      gone-ttl: <duration>    # default PT6H  — how long to skip after a 410 Gone
```

### Duration format

Durations use ISO-8601: `PT10M` = 10 minutes, `PT1H` = 1 hour, `PT6H` = 6 hours, `P1D` = 1 day.

### releases and snapshots flags

These control which artifact types an upstream is eligible to serve.

| releases | snapshots | Effect |
|---|---|---|
| true | false | Release artifacts only — skip `-SNAPSHOT` versions |
| false | true | Snapshot artifacts only — skip release versions |
| true | true | All artifacts (default) |

A release artifact is any path that does not contain `-SNAPSHOT`.
A snapshot artifact is any path that contains `-SNAPSHOT`.

Metadata paths (`maven-metadata.xml`) are always sent to all non-suppressed upstreams
regardless of this flag, so that version lists from both release and snapshot repos are merged.

### order

Upstreams are tried in ascending order number. The upstream that last successfully served
a given artifact is promoted to the front of the queue for subsequent requests of that artifact.

---

## Upstream types

### `maven`

Standard Maven repository layout. Works with any server that follows the Maven repository
specification, including Maven Central and any plain HTTP file server hosting a Maven layout.

```yaml
- id: central
  type: maven
  url: https://repo1.maven.org/maven2
  order: 10
  releases: true
  snapshots: false
  failure-ttl: PT10M
  gone-ttl: PT6H
```

**Known public Maven repositories:**

| Name | URL |
|---|---|
| Maven Central | `https://repo1.maven.org/maven2` |
| Google Maven | `https://maven.google.com` |
| JCenter (read-only) | `https://jcenter.bintray.com` |

### `nexus`

Nexus Repository Manager — any version. Uses the same Maven HTTP driver as `maven`.
Point `url` at the repository group or hosted repository URL.

```yaml
- id: nexus
  type: nexus
  url: https://nexus.example.com/repository/maven-public
  order: 20
  releases: true
  snapshots: false
  failure-ttl: PT10M
  gone-ttl: PT6H
```

### `nexus_oss`

Nexus OSS. Identical wire protocol to `maven` and `nexus`.

```yaml
- id: nexus-oss
  type: nexus_oss
  url: https://nexus.example.com/repository/maven-public
  order: 20
  releases: true
  snapshots: true
  failure-ttl: PT10M
  gone-ttl: PT6H
```

### `nexus3`

Nexus Repository Manager 3.x. Identical wire protocol to `maven`.

```yaml
- id: nexus3
  type: nexus3
  url: https://nexus.example.com/repository/maven-public
  order: 20
  releases: true
  snapshots: false
  failure-ttl: PT10M
  gone-ttl: PT6H
```

### `artifactory`

JFrog Artifactory. Requires the `repository` field — the name of the local or virtual
repository within Artifactory.

ArtiFuse uses the Artifactory versions search API for metadata retrieval instead of
fetching `maven-metadata.xml` directly, then converts the result into standard Maven
metadata XML.

```yaml
- id: artifactory-release
  type: artifactory
  url: https://artifactory.example.com/artifactory
  repository: libs-release-local
  order: 20
  releases: true
  snapshots: false
  failure-ttl: PT10M
  gone-ttl: PT6H
```

For Artifactory instances with separate release and snapshot repositories, declare each
as a separate upstream entry with the appropriate `repository` value and policy flags.

---

## Common patterns

### Maven Central only

```yaml
artifuse:
  cache-dir: ~/.artifuse/cache
  upstreams:
    - id: central
      type: maven
      url: https://repo1.maven.org/maven2
      order: 10
      releases: true
      snapshots: false
      failure-ttl: PT10M
      gone-ttl: PT6H
```

### Maven Central + internal Artifactory (releases and snapshots)

```yaml
artifuse:
  cache-dir: ~/.artifuse/cache
  upstreams:
    - id: central
      type: maven
      url: https://repo1.maven.org/maven2
      order: 10
      releases: true
      snapshots: false
      failure-ttl: PT10M
      gone-ttl: PT6H

    - id: artifactory-release
      type: artifactory
      url: https://artifactory.example.com/artifactory
      repository: libs-release-local
      order: 20
      releases: true
      snapshots: false
      failure-ttl: PT10M
      gone-ttl: PT6H

    - id: artifactory-snapshot
      type: artifactory
      url: https://artifactory.example.com/artifactory
      repository: libs-snapshot-local
      order: 30
      releases: false
      snapshots: true
      failure-ttl: PT10M
      gone-ttl: PT6H
```

### Maven Central + Nexus

```yaml
artifuse:
  cache-dir: ~/.artifuse/cache
  upstreams:
    - id: central
      type: maven
      url: https://repo1.maven.org/maven2
      order: 10
      releases: true
      snapshots: false
      failure-ttl: PT10M
      gone-ttl: PT6H

    - id: nexus
      type: nexus3
      url: https://nexus.example.com/repository/maven-releases
      order: 20
      releases: true
      snapshots: false
      failure-ttl: PT10M
      gone-ttl: PT6H

    - id: nexus-snapshots
      type: nexus3
      url: https://nexus.example.com/repository/maven-snapshots
      order: 30
      releases: false
      snapshots: true
      failure-ttl: PT10M
      gone-ttl: PT6H
```

### Internal Artifactory only (no Maven Central)

```yaml
artifuse:
  cache-dir: ~/.artifuse/cache
  upstreams:
    - id: artifactory-release
      type: artifactory
      url: https://artifactory.example.com/artifactory
      repository: libs-release-local
      order: 10
      releases: true
      snapshots: false
      failure-ttl: PT10M
      gone-ttl: PT6H

    - id: artifactory-snapshot
      type: artifactory
      url: https://artifactory.example.com/artifactory
      repository: libs-snapshot-local
      order: 20
      releases: false
      snapshots: true
      failure-ttl: PT10M
      gone-ttl: PT6H
```

---

## Asking the developer for information

When generating or editing `application.yml` for a developer, ask for:

1. **Which upstream repositories do they use?**
   Examples: Maven Central, a company Artifactory, a Nexus server, a custom Maven repo.

2. **For each Artifactory upstream:**
   - The base URL (e.g. `https://artifactory.example.com/artifactory`)
   - The repository name for releases (e.g. `libs-release-local`)
   - The repository name for snapshots, if they use snapshots (e.g. `libs-snapshot-local`)

3. **For each Nexus upstream:**
   - The full repository URL (e.g. `https://nexus.example.com/repository/maven-public`)
   - Whether it serves releases, snapshots, or both

4. **Do they need snapshot support?**
   If not, set `snapshots: false` on all upstreams to avoid unnecessary requests.

5. **Do they want Maven Central included?**
   Some organisations proxy everything through their internal repository and do not want
   ArtiFuse to contact Maven Central directly.

Do not invent URLs or repository names. If the developer has not provided them, ask.
