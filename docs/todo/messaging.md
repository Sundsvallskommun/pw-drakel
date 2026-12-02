# Messaging work not done yet

## An incident without a municipality id is never alerted

`FailureHandler.sendIncidentAlert` posts to `/{municipalityId}/slack` with the step's `municipalityId` variable. The
incident "Process variable 'municipalityId' is missing" therefore posts to `/null/slack`, the call fails, and the
alert is only logged. Done when such an incident reaches Slack too, for example through a configured fallback
municipality.
