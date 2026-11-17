package pl.course.ascat.security;

import static org.assertj.core.api.Assertions.assertThat;
import org.junit.jupiter.api.Test;
import org.springframework.boot.context.properties.EnableConfigurationProperties;
import org.springframework.boot.test.context.ConfigDataApplicationContextInitializer;
import org.springframework.boot.test.context.runner.ApplicationContextRunner;
import org.springframework.context.annotation.Configuration;
import org.springframework.context.annotation.Import;
import pl.course.ascat.AscatProperties;

class SecurityDefaultsTest {
    private final ApplicationContextRunner runner = new ApplicationContextRunner()
            .withInitializer(new ConfigDataApplicationContextInitializer())
            .withUserConfiguration(Config.class);
    @Configuration(proxyBeanMethods = false)
    @EnableConfigurationProperties(AscatProperties.class)
    @Import(JwtService.class)
    static class Config {}

    @Test void missingSecretFailsStartup() {
        runner.withPropertyValues("ascat.jwt.secret=").run(context ->
                assertThat(context).hasFailed());
    }
    @Test void shortSecretFailsStartup() {
        runner.withPropertyValues("ascat.jwt.secret=too-short").run(context ->
                assertThat(context).hasFailed());
    }
    @Test void suppliedSecretStartsWithRestrictedActivityReport() {
        runner.withPropertyValues("ascat.jwt.secret=0123456789abcdef0123456789abcdef").run(context -> {
            assertThat(context).hasNotFailed();
            assertThat(context.getBean(AscatProperties.class).reports().activityAdminOnly()).isTrue();
        });
    }
    @Test void developmentProfileAllowsDevelopmentSecret() {
        runner.withPropertyValues("spring.profiles.active=dev").run(context ->
                assertThat(context).hasNotFailed());
    }
    @Test void developmentSecretIsRejectedWithoutDevelopmentProfile() {
        runner.withPropertyValues("ascat.jwt.secret=ascat-dev-jwt-secret-0123456789abcdef-0123456789abcdef")
                .run(context -> assertThat(context).hasFailed());
    }
}
