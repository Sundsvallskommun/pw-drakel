package se.sundsvall.drakel.integration.caremanagement.configuration;

import org.springframework.boot.context.properties.ConfigurationProperties;

@ConfigurationProperties("integration.care-management")
public record CareManagementProperties(int connectTimeout, int readTimeout) {
}
