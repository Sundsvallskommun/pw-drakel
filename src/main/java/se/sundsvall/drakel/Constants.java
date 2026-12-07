package se.sundsvall.drakel;

public final class Constants {

	public static final String PROCESS_SERVICE = "pw-drakel";
	public static final String SENT_BY = PROCESS_SERVICE + "; type=processEngine";

	// Must match process-engine.deployment.processes[].tenant in application.yaml.
	public static final String TENANT_ID_DRAKEL = "DRAKEL";

	public static final String PROCESS_VARIABLE_ERRAND_ID = "errandId";
	public static final String PROCESS_VARIABLE_MUNICIPALITY_ID = "municipalityId";
	public static final String PROCESS_VARIABLE_NAMESPACE = "namespace";
	public static final String PROCESS_VARIABLE_REQUEST_ID = "requestId";
	public static final String PROCESS_VARIABLE_APPLICANT = "applicant";
	public static final String PROCESS_VARIABLE_APPLICATION_MONTH = "applicationMonth";
	public static final String PROCESS_VARIABLE_CO_APPLICANT = "coApplicant";
	public static final String PROCESS_VARIABLE_FROM_DATE = "fromDate";
	public static final String PROCESS_VARIABLE_TO_DATE = "toDate";
	public static final String PROCESS_VARIABLE_NOTIFICATION_SUB_TYPE = "notificationSubType";
	public static final String PROCESS_VARIABLE_PAYMENT_DECISION = "paymentDecision";
	public static final String PROCESS_VARIABLE_ACTUALISATION_ID = "actualisationId";
	public static final String PROCESS_VARIABLE_ACTUALISATION_CREATED = "actualisationCreated";
	public static final String PROCESS_VARIABLE_LIFECARE_SERVICE_ID = "lifecareServiceId";
	public static final String PROCESS_VARIABLE_CASEWORKER_USER_ID = "caseworkerUserId";

	// Must match the message names in the models under processmodels/.
	public static final String MESSAGE_PAYMENT_DECISION_RECEIVED = "PaymentDecisionReceived";
	public static final String MESSAGE_ERRAND_WITHDRAWN = "ErrandWithdrawn";

	public static final String LOG_TASK_GONE = "Task {} of process instance {} is gone (cancelled, deleted or completed elsewhere)";

	private Constants() {}
}
