package pt.psoft.g1.psoftg1.configuration;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.health.contributor.Health;
import org.springframework.boot.health.contributor.HealthIndicator;
import org.springframework.stereotype.Component;

@Component
public class DemoHealthIndicator implements HealthIndicator {

    private final String environment;

    public DemoHealthIndicator(@Value("${LMS_ENVIRONMENT:local}") String environment) {
        this.environment = environment;
    }

    @Override
    public Health health() {
        if ("prod".equals(environment)) {
            return Health.down().withDetail("demo", "ci-fail-health").build();
        } else {
            return Health.up().build();
        }
    }
}
