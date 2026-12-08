# HTTP API

## SDK endpoints (used by the client)

All take `Authorization: Bearer <environment SDK key>`.

| Method | Path | Notes |
|---|---|---|
| GET | `/sdk/v1/snapshot` | Full snapshot JSON. Sends `ETag: "<version>"`; answers `304` to a matching `If-None-Match`. |
| GET | `/sdk/v1/stream` | `text/event-stream`. Sends `event: snapshot` with the full snapshot at once and after every change; `: ping` comments every 15 s. |
| POST | `/sdk/v1/events` | `{"exposures":[{flagKey,variation,userKey,flagVersion,timestamp}], "goals":[{goalKey,userKey,value,timestamp}], "evaluations":{"flag-key": count}}` → `202` |

## Admin REST API

HTTP Basic with an admin-app user. Errors: `400 {"error","details":[...]}`, `403`, `404`.

| Method | Path | Role |
|---|---|---|
| GET / POST | `/api/projects` | any / system admin |
| GET | `/api/projects/{p}/environments` | viewer (SDK keys shown to editors+) |
| GET | `/api/projects/{p}/members`, PUT `/api/projects/{p}/members/{user}` `{"role"}` | viewer / admin |
| GET / POST | `/api/projects/{p}/flags` `{"key","type","variations"?,"name"?,"owner"?}` | viewer / editor |
| GET / PATCH | `/api/projects/{p}/flags/{f}` | viewer / editor |
| POST | `/api/projects/{p}/flags/{f}/archive` | admin |
| GET / PUT | `/api/projects/{p}/environments/{e}/flags/{f}/config` `{"config","reason","scheduledAt"?}` | viewer / editor |
| POST | `.../flags/{f}/kill` `{"reason"}`, `.../unkill` | editor |
| POST | `.../flags/{f}/rollout` `{"percent","reason","scheduledAt"?}` or `{"rollout":{weights...}}` | editor |
| POST | `.../flags/{f}/preview` `{"userKey","attributes"}` | viewer |
| POST | `.../flags/{f}/preview/digest` `{"prefix","count"}` | viewer |
| GET | `.../flags/{f}/versions`, POST `.../versions/{v}/restore` | viewer / editor |
| GET | `.../flags/{f}/experiment?goal=purchase` | viewer |
| GET | `/api/projects/{p}/stale-flags` | viewer |
| GET / POST / PUT | `/api/projects/{p}/segments[/{s}]?reason=` | viewer / editor |
| GET | `/api/projects/{p}/changes?status=PENDING_APPROVAL` | viewer |
| POST | `/api/changes/{id}/approve` · `/reject` · `/cancel` · `/rollback` | approver (not the author) / approver / author or admin / editor |

Change endpoints return the change request; its `status` is `APPLIED`, `PENDING_APPROVAL`,
`SCHEDULED` or `CONFLICT`.

Example:

```bash
curl -u alice:alice123 -H 'Content-Type: application/json' \
  -d '{"percent": 20, "reason": "error rate flat at 10%"}' \
  localhost:8080/api/projects/demo/environments/production/flags/new-checkout/rollout
# {"id":7,"status":"PENDING_APPROVAL",...}
curl -u bob:bob123 -X POST localhost:8080/api/changes/7/approve
```
