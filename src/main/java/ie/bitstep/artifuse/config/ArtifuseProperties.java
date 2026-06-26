package ie.bitstep.artifuse.config;

import org.springframework.boot.context.properties.ConfigurationProperties;

import java.util.ArrayList;
import java.util.List;

@ConfigurationProperties("artifuse")
public class ArtifuseProperties {

    private String cacheDir = "./data/cache";
    private List<UpstreamConfig> upstreams = new ArrayList<>();

    public String getCacheDir() {
        return cacheDir;
    }

    public void setCacheDir(String cacheDir) {
        this.cacheDir = cacheDir;
    }

    public List<UpstreamConfig> getUpstreams() {
        return upstreams;
    }

    public void setUpstreams(List<UpstreamConfig> upstreams) {
        this.upstreams = upstreams;
    }
}
