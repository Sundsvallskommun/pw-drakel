package se.sundsvall.drakel.integration.operaton.configuration;

import jakarta.validation.constraints.NotNull;
import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.validation.annotation.Validated;

@Validated
@ConfigurationProperties("camunda.bpm.client.backoff")
public record BackoffProperties(@NotNull Long initTime, @NotNull Float factor, @NotNull Long maxTime) {
}
