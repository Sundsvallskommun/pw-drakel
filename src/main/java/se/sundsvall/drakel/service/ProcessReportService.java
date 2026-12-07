package se.sundsvall.drakel.service;

import generated.se.sundsvall.caremanagement.ProcessActivity;
import java.util.List;
import java.util.Optional;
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
import static se.sundsvall.drakel.service.model.ProcessStatus.WAITING;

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

	/** WAITING at the message a new instance waits for. One that went on to a step reports nothing, the step reports. */
	public void reportStarted(final ReportTarget target, final String processDefinitionId) {
		try {
			operatonIntegration.findWaitState(target.processInstanceId(), processDefinitionId)
				.map(waitState -> ProcessStateReport.waiting(waitState.activityId(), waitState.activityName()))
				.ifPresent(report -> sendReport(target, report));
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
			sendReport(toReportTarget(externalTask), new ProcessStateReport(report.status(), activityId, activityName, report.error(), report.activities()));
		} catch (final Exception e) {
			logDroppedReport(externalTask.getProcessInstanceId(), e);
		}
	}

	/**
	 * After the task was completed: COMPLETED, the wait state, or RUNNING at the task once more when the instance runs on.
	 * care-management holds a step as working until its task reports a second time, and takes the next step's report for
	 * a concurrent task otherwise. The step's activities go with it.
	 */
	public void reportStepCompleted(final ExternalTask externalTask, final List<ProcessActivity> activities) {
		try {
			final var target = toReportTarget(externalTask);
			findCompletedOrWaitState(target.processInstanceId(), externalTask.getProcessDefinitionId())
				.ifPresentOrElse(report -> sendCompletedOrWaitState(target, report.withActivities(activities)),
					() -> report(externalTask, ProcessStateReport.running(null, null).withActivities(activities)));
		} catch (final Exception e) {
			logDroppedReport(externalTask.getProcessInstanceId(), e);
		}
	}

	/** After a message was correlated to the instance. One that runs on to a step reports nothing, the step reports. */
	public void reportCompletedOrWaitState(final ReportTarget target, final String processDefinitionId) {
		try {
			findCompletedOrWaitState(target.processInstanceId(), processDefinitionId)
				.ifPresent(report -> sendCompletedOrWaitState(target, report));
		} catch (final Exception e) {
			logDroppedReport(target.processInstanceId(), e);
		}
	}

	/** After the engine answered that the task is gone, so care-management is not left on the step's RUNNING. */
	public void reportTaskGone(final ExternalTask externalTask) {
		try {
			final var target = toReportTarget(externalTask);
			findCompletedOrWaitState(target.processInstanceId(), externalTask.getProcessDefinitionId())
				.ifPresent(report -> sendCompletedOrWaitState(target, report));
		} catch (final Exception e) {
			logDroppedReport(externalTask.getProcessInstanceId(), e);
		}
	}

	/** The engine keeps no runtime row for an instance that ended, so one that is gone has completed. */
	private Optional<ProcessStateReport> findCompletedOrWaitState(final String processInstanceId, final String processDefinitionId) {
		if (operatonIntegration.findProcessInstance(processInstanceId).isEmpty()) {
			return Optional.of(ProcessStateReport.completed());
		}
		return operatonIntegration.findWaitState(processInstanceId, processDefinitionId)
			.map(waitState -> ProcessStateReport.waiting(waitState.activityId(), waitState.activityName()));
	}

	/** A wait state belongs to no task. */
	private void sendCompletedOrWaitState(final ReportTarget target, final ProcessStateReport report) {
		if (report.status() == WAITING) {
			sendReport(toTargetWithoutTask(target), report);
			return;
		}
		sendReport(target, report);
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
