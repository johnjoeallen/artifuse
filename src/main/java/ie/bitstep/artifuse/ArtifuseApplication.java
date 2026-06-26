package ie.bitstep.artifuse;

import org.springframework.boot.SpringApplication;
import org.springframework.boot.autoconfigure.SpringBootApplication;
import org.springframework.boot.context.properties.EnableConfigurationProperties;

import ie.bitstep.artifuse.config.ArtifuseProperties;

@SpringBootApplication
@EnableConfigurationProperties(ArtifuseProperties.class)
public class ArtifuseApplication {

    public static void main(String[] args) {
        SpringApplication.run(ArtifuseApplication.class, args);
    }
}
