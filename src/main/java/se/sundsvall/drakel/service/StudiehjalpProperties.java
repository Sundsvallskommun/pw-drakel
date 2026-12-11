package se.sundsvall.drakel.service;

import org.springframework.boot.context.properties.ConfigurationProperties;

/** The text of the studiehjälp warning in an October application, set by verksamheten. */
@ConfigurationProperties("studiehjalp")
public record StudiehjalpProperties(String warning) {
}
