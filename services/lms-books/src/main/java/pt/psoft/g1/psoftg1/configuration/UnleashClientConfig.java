package pt.psoft.g1.psoftg1.configuration;

import io.getunleash.DefaultUnleash;
import io.getunleash.Unleash;
import io.getunleash.util.UnleashConfig;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

@Configuration
public class UnleashClientConfig {

    @Bean(destroyMethod = "shutdown")
    public Unleash unleash(
            @Value("${unleash.url}") String url,
            @Value("${unleash.api-token}") String apiToken,
            @Value("${spring.application.name}") String appName,
            @Value("${unleash.environment}") String environment,
            @Value("${unleash.refresh-seconds}") long refreshSeconds) {
        return new DefaultUnleash(
                UnleashConfig.builder()
                        .unleashAPI(url)
                        .apiKey(apiToken)
                        .appName(appName)
                        .environment(environment)
                        .fetchTogglesInterval(refreshSeconds)
                        .sendMetricsInterval(refreshSeconds)
                        .build());
    }
}
