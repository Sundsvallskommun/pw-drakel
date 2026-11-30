package se.sundsvall.drakel;

public final class Constants {

	// Must match process-engine.deployment.processes[].tenant in application.yaml.
	public static final String TENANT_ID_DRAKEL = "DRAKEL";

	public static final String PROCESS_VARIABLE_ERRAND_ID = "errandId";
	public static final String PROCESS_VARIABLE_MUNICIPALITY_ID = "municipalityId";
	public static final String PROCESS_VARIABLE_NAMESPACE = "namespace";
	public static final String PROCESS_VARIABLE_REQUEST_ID = "requestId";

	public static final String LOG_TASK_GONE = "Task {} of process instance {} is gone (cancelled, deleted or completed elsewhere)";

	private Constants() {}
}
