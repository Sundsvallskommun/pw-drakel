# Changelog

Every change to the service, newest date first. One short line per change.

## 2026-11-30

- Update the errand in api-service-caremanagement from the process, topic UpdateErrandTask.
- Fetch external tasks only in tenant DRAKEL, with an OAuth2 token on every request.
- Deploy the BPMN models under processmodels/ to Operaton under tenant DRAKEL at startup.
- Turn the template-camunda copy into pw-drakel, with an external task client against Operaton and a base for workers.

