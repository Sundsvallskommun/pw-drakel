package se.sundsvall.drakel.service;

import org.camunda.bpm.client.task.ExternalTask;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Service;
import se.sundsvall.drakel.integration.caremanagement.CareManagementIntegration;
import se.sundsvall.drakel.integration.operaton.OperatonIntegration;
import se.sundsvall.drakel.service.model.ProcessStateReport;
import se.sundsvall.drakel.service.model.ReportTarget;

import static se.sundsvall.dept44.util.LogUtils.sanitizeForLogging;
import static se.sundsvall.drakel.integration.caremanagement.mapper.CareManagementMapper.toErrandProcessReport;
import static se.sundsvall.drakel.integration.caremanagement.mapper.CareManagementMapper.toReportTarget;

/**
 * Tells care-management the state of a process. A report that fails is logged and dropped: whatever it reports has
 * already happened, and the next report replaces it.
 */
@Service
public class ProcessReportService {

	private static final Logger LOG = LoggerFactory.getLogger(ProcessReportService.class);

	private final CareManagementIntegration careManagementIntegration;
	private final OperatonIntegration operatonIntegration;

	ProcessReportService(final CareManagementIntegration careManagementIntegration, final OperatonIntegration operatonIntegration) {
		this.careManagementIntegration = careManagementIntegration;
		this.operatonIntegration = operatonIntegration;
	}

	/** WAITING at the message a new instance waits for, RUNNING when it went on to a step or a timer. */
	public void reportStarted(final ReportTarget target, final String processDefinitionId) {
		try {
			final var report = operatonIntegration.findWaitState(target.processInstanceId(), processDefinitionId)
				.map(waitState -> ProcessStateReport.waiting(waitState.activityId(), waitState.activityName()))
				.orElseGet(() -> ProcessStateReport.running(null, null));
			sendReport(target, report);
		} catch (final Exception e) {
			logDroppedReport(target.processInstanceId(), e);
		}
	}

	public void reportRunning(final ExternalTask externalTask) {
		report(externalTask, ProcessStateReport.running(null, null));
	}

	/** Places the report at the task's activity, under the name the model gives it. */
	public void report(final ExternalTask externalTask, final ProcessStateReport report) {
		try {
			final var activityId = externalTask.getActivityId();
			final var activityName = operatonIntegration.getActivityName(externalTask.getProcessDefinitionId(), activityId);
			sendReport(toReportTarget(externalTask), new ProcessStateReport(report.status(), activityId, activityName, report.error()));
		} catch (final Exception e) {
			logDroppedReport(externalTask.getProcessInstanceId(), e);
		}
	}

	/** After the task was completed. */
	public void reportCompletedOrWaitState(final ExternalTask externalTask) {
		try {
			sendCompletedOrWaitState(toReportTarget(externalTask), externalTask.getProcessDefinitionId());
		} catch (final Exception e) {
			logDroppedReport(externalTask.getProcessInstanceId(), e);
		}
	}

	/** After a message was correlated to the instance. */
	public void reportCompletedOrWaitState(final ReportTarget target, final String processDefinitionId) {
		try {
			sendCompletedOrWaitState(target, processDefinitionId);
		} catch (final Exception e) {
			logDroppedReport(target.processInstanceId(), e);
		}
	}

	/**
	 * The engine keeps no runtime row for an instance that ended, so one that is gone has completed. One that runs on to a
	 * step reports nothing here, since the step reports for itself.
	 */
	private void sendCompletedOrWaitState(final ReportTarget target, final String processDefinitionId) {
		if (operatonIntegration.findProcessInstance(target.processInstanceId()).isEmpty()) {
			sendReport(target, ProcessStateReport.completed());
			return;
		}
		operatonIntegration.findWaitState(target.processInstanceId(), processDefinitionId)
			.ifPresent(waitState -> sendReport(toTargetWithoutTask(target), ProcessStateReport.waiting(waitState.activityId(), waitState.activityName())));
	}

	private void sendReport(final ReportTarget target, final ProcessStateReport report) {
		LOG.info("Process instance {} of errand {} reports {} at activity {}", sanitizeForLogging(target.processInstanceId()), sanitizeForLogging(target.errandId()),
			report.status(), sanitizeForLogging(report.currentActivityId()));

		careManagementIntegration.reportProcess(target.municipalityId(), target.namespace(), target.errandId(), target.processInstanceId(),
			toErrandProcessReport(target, report));
	}

	private static ReportTarget toTargetWithoutTask(final ReportTarget target) {
		return new ReportTarget(target.municipalityId(), target.namespace(), target.errandId(), target.processInstanceId(), target.processKey(), null);
	}

	private static void logDroppedReport(final String processInstanceId, final Exception e) {
		LOG.error("Could not report the state of process instance {}, the report is dropped", sanitizeForLogging(processInstanceId), e);
	}
}
