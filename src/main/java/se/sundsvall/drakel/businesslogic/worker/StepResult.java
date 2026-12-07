package se.sundsvall.drakel.businesslogic.worker;

import generated.se.sundsvall.caremanagement.ProcessActivity;
import java.util.List;
import java.util.Map;

/** The variables a step completes its task with, and the activities its report carries. */
public record StepResult(Map<String, Object> variables, List<ProcessActivity> activities) {
}
