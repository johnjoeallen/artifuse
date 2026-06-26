package ie.bitstep.artifuse.upstream;

import ie.bitstep.artifuse.config.UpstreamType;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Component;

import java.util.EnumMap;
import java.util.List;
import java.util.Map;

@Component
public class UpstreamClientRegistry {

    private static final Logger log = LoggerFactory.getLogger(UpstreamClientRegistry.class);

    private final Map<UpstreamType, UpstreamClient> registry = new EnumMap<>(UpstreamType.class);

    public UpstreamClientRegistry(List<UpstreamClient> clients) {
        for (UpstreamClient client : clients) {
            for (UpstreamType type : client.supports()) {
                UpstreamClient previous = registry.put(type, client);
                if (previous != null) {
                    log.warn("Multiple drivers claim support for type [{}]; {} overrides {}",
                            type, client.getClass().getSimpleName(), previous.getClass().getSimpleName());
                }
                log.info("Registered driver [{}] for upstream type [{}]",
                        client.getClass().getSimpleName(), type);
            }
        }
    }

    public UpstreamClient clientFor(UpstreamType type) {
        UpstreamClient client = registry.get(type);
        if (client == null) {
            throw new IllegalStateException("No upstream driver registered for type: " + type);
        }
        return client;
    }
}
