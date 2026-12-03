package se.sundsvall.drakel.service.model;

/**
 * Which process of which errand in care-management a report is about. externalTaskId is set for a report from a step.
 */
public record ReportTarget(
	String municipalityId,
	String namespace,
	String errandId,
	String processInstanceId,
	String processKey,
	String externalTaskId) {}
