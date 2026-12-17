# Security

## Reporting a vulnerability

Please don't open a public issue. Use GitHub's private vulnerability reporting on this repository, with steps to reproduce. You'll get a reply within a week.

## Secrets

* No secrets in the repository, ever. The only credentials in the code are the local development defaults in `docker-compose.yml` and `application.yml`, which only work against the local containers.
* In deployed environments, database and Kafka credentials come from environment variables injected from the cloud provider's secret manager (GCP Secret Manager or AWS Secrets Manager). They are never baked into the Docker image.
* Release signing keys for the Android app are kept out of the repository and out of CI logs.

## Data we hold

| Data | Where | Why |
|---|---|---|
| Random device id | Phone, server | Count each phone once and drop duplicates |
| Area code (about 1 km) | Phone, server | Group outages by area |
| Event times and types | Server | Detect outages |

We don't collect names, phone numbers, IMEIs, exact locations or anything else that identifies a person. The app never asks for background location.

## OWASP Top 10 notes

| Risk | How GridPulse handles it |
|---|---|
| Injection | All SQL uses bound parameters through `JdbcClient`. No string-built queries with user input. |
| Broken access control | There are no user accounts. The write API accepts only device events, and the read API exposes only aggregated outages. |
| Insecure design | Every request is validated at the edge (Bean Validation) before anything is published to Kafka. Timestamps from the future are clamped. |
| Security misconfiguration | Only `health`, `info` and `metrics` actuator endpoints are exposed. Release builds of the app refuse plain HTTP. |
| Vulnerable components | Dependency versions are managed by the Spring Boot and Compose BOMs and kept current. |
| Identification and authentication failures | Not applicable yet; see known gaps. |
| Software and data integrity | Events are deduplicated by id and applied in time order, so replayed or late data cannot corrupt state. |
| Logging and monitoring | Malformed messages, duplicates and processing counts are exposed as metrics. Logs never contain request bodies. |

## Known gaps

* The event API is unauthenticated, so anyone can submit fake events. Before a public launch it needs per-install tokens (issued on first launch and bound to the device id) and rate limiting per device and per IP. The detection rules already limit the damage, since one device can only ever add one to an area's score.
* There is no retention job for the raw event log yet.
