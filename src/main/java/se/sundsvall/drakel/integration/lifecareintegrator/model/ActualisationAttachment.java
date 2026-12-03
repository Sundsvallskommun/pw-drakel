package se.sundsvall.drakel.integration.lifecareintegrator.model;

/** A document to bind to an actualisation, with lifecare-integrator's type and sender codes. */
public record ActualisationAttachment(String documentType, String senderType, String title, String senderName, String fileName, byte[] content) {
}
