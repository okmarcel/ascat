package pl.course.ascat;

import org.springframework.boot.SpringApplication;
import org.springframework.boot.autoconfigure.SpringBootApplication;
import org.springframework.boot.context.properties.EnableConfigurationProperties;

@SpringBootApplication
@EnableConfigurationProperties(AscatProperties.class)
public class AscatApplication {

    public static void main(String[] args) {
        SpringApplication.run(AscatApplication.class, args);
    }
}
