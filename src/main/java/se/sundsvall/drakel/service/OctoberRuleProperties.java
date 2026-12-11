package se.sundsvall.drakel.service;

import jakarta.validation.constraints.NotBlank;
import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.validation.annotation.Validated;

/** The text of the October rule's warning, set by the business. */
@Validated
@ConfigurationProperties("october-rule")
public record OctoberRuleProperties(@NotBlank String warning) {
}
