package se.sundsvall.drakel.integration.lifecareintegrator.configuration;

import org.springframework.boot.context.properties.ConfigurationProperties;

@ConfigurationProperties("integration.lifecare-integrator")
public record LifecareIntegratorProperties(int connectTimeout, int readTimeout) {
}
