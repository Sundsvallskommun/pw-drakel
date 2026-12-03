package se.sundsvall.drakel.integration.operaton;

/** The catch event a process instance stands still at, and its name in the model; the name is null when it has none. */
public record WaitState(String activityId, String activityName) {}
