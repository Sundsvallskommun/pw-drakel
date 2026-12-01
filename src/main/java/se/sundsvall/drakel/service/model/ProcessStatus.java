package se.sundsvall.drakel.service.model;

/** The states care-management keeps a process in. */
public enum ProcessStatus {
	RUNNING,
	WAITING,
	RETRYING,
	COMPLETED,
	FAILED
}
