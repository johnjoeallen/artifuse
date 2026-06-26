package ie.bitstep.artifuse.config;

import java.time.Duration;

public class UpstreamConfig {

    private String id;
    private UpstreamType type;
    private String url;
    private String repository;
    private int order;
    private boolean releases = true;
    private boolean snapshots = true;
    private Duration failureTtl = Duration.ofMinutes(10);
    private Duration goneTtl = Duration.ofHours(6);

    public String getId() {
        return id;
    }

    public void setId(String id) {
        this.id = id;
    }

    public UpstreamType getType() {
        return type;
    }

    public void setType(UpstreamType type) {
        this.type = type;
    }

    public String getUrl() {
        return url;
    }

    public void setUrl(String url) {
        this.url = url;
    }

    public String getRepository() {
        return repository;
    }

    public void setRepository(String repository) {
        this.repository = repository;
    }

    public int getOrder() {
        return order;
    }

    public void setOrder(int order) {
        this.order = order;
    }

    public boolean isReleases() {
        return releases;
    }

    public void setReleases(boolean releases) {
        this.releases = releases;
    }

    public boolean isSnapshots() {
        return snapshots;
    }

    public void setSnapshots(boolean snapshots) {
        this.snapshots = snapshots;
    }

    public Duration getFailureTtl() {
        return failureTtl;
    }

    public void setFailureTtl(Duration failureTtl) {
        this.failureTtl = failureTtl;
    }

    public Duration getGoneTtl() {
        return goneTtl;
    }

    public void setGoneTtl(Duration goneTtl) {
        this.goneTtl = goneTtl;
    }

    @Override
    public String toString() {
        return "UpstreamConfig{id='" + id + "', type=" + type + ", url='" + url + "', order=" + order + "}";
    }
}
