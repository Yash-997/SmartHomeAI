# SmartHomeAI — API Reference

**Scope:** every REST mapping in the backend (79 handler mappings), plus the MQTT message contract.
**Source of truth:** the controller and DTO classes under `backend/src/main/java/com/smarthome/`.

> All identifiers, timestamps and readings in the examples are **illustrative**. Field names and types come from the request and response classes. The examples are not captured traffic.

---

## 1. Conventions

### 1.1 Base URL

| Deployment | Base URL |
|---|---|
| Backend started with Maven or an IDE | `http://localhost:<SERVER_PORT>` (default `8080`) |
| Backend started with Docker Compose | `http://localhost:<BACKEND_HOST_PORT>` (default `8082`) |
| Through the web container (nginx proxies `/api/`) | `http://localhost:<FRONTEND_PORT>` (default `5174`) |

The supplied configuration serves plain HTTP. No TLS termination is included.

### 1.2 Authentication

| Class | How it is sent | Applies to |
|---|---|---|
| **Public** | Nothing | `GET /api/health`, `POST /api/auth/register`, `POST /api/auth/login` |
| **Pairing code** | In the request body | `POST /api/device/pair` |
| **Device credential** | `X-Device-Id` and `X-Device-Key` headers | Other `/api/device/**` paths |
| **User JWT** | `Authorization: Bearer <token>` | All other endpoints |

The two schemes use separate Spring Security filter chains. A user token is not accepted on `/api/device/**`, and device credentials are not accepted on user endpoints.

### 1.3 Ownership

The user is always identified by the JWT subject. No request body names an owner. A resource that belongs to another user returns **404 Not Found**, the same as a resource that does not exist.

The predictive-model endpoints in [section 12](#12-predictive-occupancy) are the exception: they act on one installation-wide synthetic dataset and model.

### 1.4 Error format

Most errors use this JSON object (`fieldErrors` appears only when relevant):

```json
{
  "timestamp": "2026-01-15T10:00:00Z",
  "status": 400,
  "error": "Bad Request",
  "message": "Validation failed",
  "fieldErrors": { "password": "size must be between 8 and 72" }
}
```

The `/api/predictive/**` controller is different: invalid input returns `{ "message": "..." }` with status 400.

| Status | Typical meaning |
|---|---|
| 400 | Malformed body, failed validation, invalid command, rule or pairing code |
| 401 | Missing, invalid or expired token; wrong login; wrong device credential |
| 403 | Authenticated but not permitted |
| 404 | Not found, or owned by someone else |
| 409 | Conflict: duplicate registration, device offline, item already decided, model not ready |
| 429 | Rate or quota limit reached |
| 503 | MQTT broker or assistant data store unavailable |

### 1.5 Application limits

| Limit | Value |
|---|---|
| Failed pairing attempts per client address | 10 per 10 minutes |
| Pairing-code lifetime | 10 minutes, single use |
| Open commands per device | 5 |
| Command lifetime | 30 s (plus 10 s grace before `UNKNOWN`) |
| Automation rules per user | 50, with at most 10 conditions each |
| Chat requests | 15 per minute per user |
| Chat message length | 1000 characters |
| Assistant notes | 20 per user, 20 to 20 000 characters each |
| Reports | 6 per minute, 100 stored per user |
| Test email | 1 per minute |

The rate limiters are held in memory. They reset when the backend restarts. There is **no login rate limiter**.

---

## 2. Endpoint index

| # | Method | Path | Auth |
|---|---|---|---|
| 1 | GET | `/api/health` | Public |
| 2 | POST | `/api/auth/register` | Public |
| 3 | POST | `/api/auth/login` | Public |
| 4 | GET | `/api/auth/me` | JWT |
| 5 | POST | `/api/device/pair` | Pairing code |
| 6 | GET | `/api/device/me` | Device |
| 7 | POST | `/api/devices/pairing-codes` | JWT |
| 8 | GET | `/api/devices` | JWT |
| 9 | GET | `/api/devices/{id}` | JWT |
| 10 | GET | `/api/devices/{id}/telemetry` | JWT |
| 11 | PATCH | `/api/devices/{id}` | JWT |
| 12 | DELETE | `/api/devices/{id}` | JWT |
| 13 | POST | `/api/devices/{deviceId}/commands` | JWT |
| 14 | GET | `/api/devices/{deviceId}/commands` | JWT |
| 15 | GET | `/api/devices/{deviceId}/commands/{commandId}` | JWT |
| 16 | POST | `/api/automations` | JWT |
| 17 | GET | `/api/automations` | JWT |
| 18 | GET | `/api/automations/executions` | JWT |
| 19 | GET | `/api/automations/{id}` | JWT |
| 20 | PUT | `/api/automations/{id}` | JWT |
| 21 | PATCH | `/api/automations/{id}/enabled` | JWT |
| 22 | DELETE | `/api/automations/{id}` | JWT |
| 23 | GET | `/api/automations/{id}/executions` | JWT |
| 24 | GET | `/api/security/settings` | JWT |
| 25 | PUT | `/api/security/mode` | JWT |
| 26 | PUT | `/api/security/config` | JWT |
| 27 | GET | `/api/security/events` | JWT |
| 28 | POST | `/api/security/events/{id}/acknowledge` | JWT |
| 29 | POST | `/api/security/events/acknowledge-all` | JWT |
| 30 | GET | `/api/alerts/gas/config` | JWT |
| 31 | POST | `/api/alerts/gas/test-email` | JWT |
| 32 | GET | `/api/alerts/gas` | JWT |
| 33 | GET | `/api/alerts/anomaly/config` | JWT |
| 34 | GET | `/api/alerts/anomaly` | JWT |
| 35 | GET | `/api/twins` | JWT |
| 36 | GET | `/api/devices/{deviceId}/twin` | JWT |
| 37 | GET | `/api/recommendations` | JWT |
| 38 | POST | `/api/recommendations/refresh` | JWT |
| 39 | POST | `/api/recommendations/{id}/approve` | JWT |
| 40 | POST | `/api/recommendations/{id}/dismiss` | JWT |
| 41 | GET | `/api/system/status` | JWT |
| 42 | GET | `/api/devices/{deviceId}/ml/status` | JWT |
| 43 | GET | `/api/devices/{deviceId}/ml/connectivity` | JWT |
| 44 | GET | `/api/devices/{deviceId}/ml/anomalies` | JWT |
| 45 | PATCH | `/api/devices/{deviceId}/ml/anomalies/{anomalyId}` | JWT |
| 46 | GET | `/api/devices/{deviceId}/ml/anomaly-model` | JWT |
| 47 | POST | `/api/devices/{deviceId}/ml/anomaly-model/train` | JWT |
| 48 | POST | `/api/devices/{deviceId}/ml/anomalies/scan` | JWT |
| 49 | GET | `/api/devices/{deviceId}/ml/synthetic` | JWT |
| 50 | POST | `/api/devices/{deviceId}/ml/synthetic/generate` | JWT |
| 51 | POST | `/api/devices/{deviceId}/ml/synthetic/train` | JWT |
| 52 | GET | `/api/devices/{deviceId}/ml/synthetic/forecast` | JWT |
| 53 | GET | `/api/predictive/model` | JWT |
| 54 | POST | `/api/predictive/model/train` | JWT |
| 55 | POST | `/api/predictive/dataset/regenerate` | JWT |
| 56 | GET | `/api/predictive/now` | JWT |
| 57 | GET | `/api/predictive/evaluation` | JWT |
| 58 | GET | `/api/predictive/simulation` | JWT |
| 59 | POST | `/api/predictive/simulation` | JWT |
| 60 | POST | `/api/predictive/simulation/send-to-device` | JWT |
| 61 | GET | `/api/predictive/live/{deviceId}` | JWT |
| 62 | POST | `/api/predictive/live/{deviceId}` | JWT |
| 63 | GET | `/api/assistant/status` | JWT |
| 64 | POST | `/api/assistant/chat` | JWT |
| 65 | POST | `/api/assistant/chat/stream` | JWT |
| 66 | GET | `/api/assistant/conversations` | JWT |
| 67 | GET | `/api/assistant/conversations/{id}/messages` | JWT |
| 68 | DELETE | `/api/assistant/conversations/{id}` | JWT |
| 69 | GET | `/api/assistant/documents` | JWT |
| 70 | POST | `/api/assistant/documents` | JWT |
| 71 | DELETE | `/api/assistant/documents/{id}` | JWT |
| 72 | GET | `/api/assistant/suggestions` | JWT |
| 73 | POST | `/api/assistant/suggestions/{id}/approve` | JWT |
| 74 | POST | `/api/assistant/suggestions/{id}/reject` | JWT |
| 75 | POST | `/api/reports` | JWT |
| 76 | GET | `/api/reports` | JWT |
| 77 | GET | `/api/reports/{id}` | JWT |
| 78 | GET | `/api/reports/{id}/pdf` | JWT |
| 79 | DELETE | `/api/reports/{id}` | JWT |

In every `/api/devices/...` path, the path identifier is the backend's device **UUID**. It is not the hardware ID of the form `esp32-<mac>`.

---

## 3. Health and authentication

### GET `/api/health`

```json
{ "status": "UP", "service": "smarthome-backend", "timestamp": "2026-01-15T10:00:00Z" }
```

This is a liveness check only. It does not test the database or the broker; use `/api/system/status` for that.

### POST `/api/auth/register` → 201

| Field | Rule |
|---|---|
| `username` | 3–30 characters: letters, digits, `.`, `_`, `-` |
| `email` | Valid address, at most 254 characters; stored lower-case |
| `password` | 8–72 characters (BCrypt reads at most 72 bytes) |

```json
{ "username": "demo_user", "email": "demo@example.com", "password": "<password>" }
```

```json
{
  "token": "<jwt>",
  "tokenType": "Bearer",
  "expiresInSeconds": 3600,
  "user": {
    "id": "11111111-1111-1111-1111-111111111111",
    "username": "demo_user",
    "email": "demo@example.com",
    "createdAt": "2026-01-15T10:00:00Z"
  }
}
```

A username or email that is already in use returns 409.

### POST `/api/auth/login` → 200

```json
{ "username": "demo_user", "password": "<password>" }
```

The response has the same shape as registration. A wrong username and a wrong password both return 401 with the message `Invalid username or password`.

### GET `/api/auth/me` → 200

Returns the `user` object shown above.

---

## 4. Device pairing and management

### POST `/api/devices/pairing-codes` → 201

Creates a one-time code and replaces the user's earlier unused codes. The response is sent with `Cache-Control: no-store`.

```json
{ "name": "Living room node" }
```

```json
{ "code": "ABCD-2345", "name": "Living room node",
  "expiresAt": "2026-01-15T10:10:00Z", "expiresInSeconds": 600 }
```

### POST `/api/device/pair` → 200

Called by the device. `deviceId` must be 6–64 characters of letters, digits, `:`, `_` or `-`.

```json
{ "pairingCode": "ABCD-2345", "deviceId": "esp32-a1b2c3d4e5f6" }
```

```json
{ "deviceId": "esp32-a1b2c3d4e5f6", "name": "Living room node",
  "credential": "<credential, returned only once>" }
```

| Status | Cause |
|---|---|
| 400 | Invalid, used or expired code |
| 409 | The device is already paired |
| 429 | Too many failed attempts |
| 503 | Broker unreachable. The transaction rolls back, so the same code can be retried |

### GET `/api/device/me` → 200

Headers: `X-Device-Id`, `X-Device-Key`.

```json
{ "deviceId": "esp32-a1b2c3d4e5f6", "name": "Living room node", "status": "ACTIVE" }
```

The current firmware does not call this endpoint.

### GET `/api/devices` and GET `/api/devices/{id}`

The list endpoint returns an array of the following object.

```json
{
  "id": "22222222-2222-2222-2222-222222222222",
  "deviceId": "esp32-a1b2c3d4e5f6",
  "name": "Living room node",
  "status": "ACTIVE",
  "registeredAt": "2026-01-15T10:01:00Z",
  "connection": "ONLINE",
  "lastSeenAt": "2026-01-15T10:05:00Z",
  "lastSeenAgeSeconds": 4,
  "staleAfterSeconds": 90,
  "latestTelemetry": {
    "receivedAt": "2026-01-15T10:05:00Z",
    "deviceTimestamp": "2026-01-15T10:05:00Z",
    "temperatureC": 24.5,
    "humidityPct": 55.2,
    "motion": false,
    "gasRaw": 320,
    "ageSeconds": 4,
    "stale": false
  },
  "outputs": [
    { "action": "set_pir_led", "label": "PIR indicator LED", "values": ["auto", "on", "off"] },
    { "action": "set_gas_led", "label": "Gas warning LED", "values": ["auto", "on"] }
  ],
  "reportedState": {
    "pirLed": { "mode": "auto", "on": false },
    "gasLed": { "mode": "auto", "on": false },
    "gasWarning": false,
    "lastCommandId": null,
    "reportedAt": "2026-01-15T10:05:00Z",
    "ageSeconds": 4,
    "stale": false
  },
  "recentCommands": []
}
```

`connection` is derived from evidence and is one of `NEVER_CONNECTED`, `ONLINE` or `OFFLINE`. A `null` sensor field means "no reading"; it never means zero.

### GET `/api/devices/{id}/telemetry?limit=50`

Returns readings newest first, in the `latestTelemetry` shape. `limit` is clamped to 1–200.

### PATCH `/api/devices/{id}`

Body `{ "name": "Kitchen node" }` (at most 60 characters). Returns the device object.

### DELETE `/api/devices/{id}` → 204

Disowns the device. It revokes the broker account and credential and deletes the device's telemetry, commands, reported state, rules, ML records, indexed assistant text, security events, connectivity history and device-linked synthetic datasets. If the broker cannot be reached, the call returns 503 and nothing changes. Gas-incident records belong to the user account and are not part of this deletion.

---

## 5. Remote commands

### POST `/api/devices/{deviceId}/commands` → 202

| `action` | Allowed `value` |
|---|---|
| `set_pir_led` | `auto`, `on`, `off` |
| `set_gas_led` | `auto`, `on` (`off` is always refused) |

```json
{ "action": "set_pir_led", "value": "on" }
```

```json
{
  "id": "33333333-3333-3333-3333-333333333333",
  "action": "set_pir_led",
  "value": "on",
  "status": "SENT",
  "createdAt": "2026-01-15T10:06:00Z",
  "expiresAt": "2026-01-15T10:06:30Z",
  "sentAt": "2026-01-15T10:06:00Z",
  "completedAt": null,
  "detail": null,
  "origin": null
}
```

`origin` is `null` for a manual command. Other values begin with `automation:`, `security:` or `predictive:`.

| Status code | Cause |
|---|---|
| 400 | Action or value not on the allow-list |
| 409 | Device not `ONLINE`. Nothing is queued |
| 429 | Five commands are already open |
| 503 | Broker unavailable |

If an identical command is already open, it is returned and nothing new is sent.

| Command status | Meaning |
|---|---|
| `PENDING` | Saved, not yet given to the broker |
| `SENT` | Given to the broker; awaiting the device |
| `ACKNOWLEDGED` | The device applied it |
| `FAILED` | Rejected by the device, or not delivered |
| `EXPIRED` | Expired before it was sent, or the device reported that it arrived too late |
| `UNKNOWN` | No acknowledgement by expiry plus grace; it may or may not have run |

### GET `/api/devices/{deviceId}/commands?limit=20`

Command history, newest first; `limit` is clamped to 1–100.

### GET `/api/devices/{deviceId}/commands/{commandId}`

One command object.

---

## 6. Automation

### POST `/api/automations` → 201, PUT `/api/automations/{id}` → 200

```json
{
  "name": "Warm room indicator",
  "deviceId": "22222222-2222-2222-2222-222222222222",
  "targetDeviceId": null,
  "enabled": true,
  "trigger": { "type": "TELEMETRY" },
  "logic": "AND",
  "conditions": [
    { "sensor": "temperature", "operator": ">", "value": 30 },
    { "sensor": "motion", "operator": "==", "value": true }
  ],
  "action": { "action": "set_pir_led", "value": "on" },
  "priority": 20,
  "cooldownSeconds": 60
}
```

A schedule trigger has the form:

```json
{ "type": "SCHEDULE", "time": "22:30", "days": ["MON", "TUE"], "timeZone": "UTC" }
```

| Field | Rule |
|---|---|
| `sensor` | `temperature` (−40 to 125), `humidity` (0–100), `motion` (boolean), `gas` (raw 0–4095) |
| `operator` | `>`, `>=`, `<`, `<=`, `==`, `!=`; motion allows only `==` and `!=` |
| `logic` | `AND` (default) or `OR` |
| `priority` | 0–100, default 10 |
| `cooldownSeconds` | 5–86 400, default 60 |
| `targetDeviceId` | Defaults to `deviceId` |

The response contains `id`, `name`, `deviceId`, `targetDeviceId`, `enabled`, `trigger`, `logic`, `conditions`, `action`, `priority`, `cooldownSeconds`, `lastExecutedAt`, `createdAt` and `updatedAt`.

### Other rule operations

| Request | Result |
|---|---|
| `GET /api/automations` | The user's rules |
| `GET /api/automations/{id}` | One rule |
| `PATCH /api/automations/{id}/enabled` with `{ "enabled": false }` | Updated rule |
| `DELETE /api/automations/{id}` | 204 |
| `GET /api/automations/{id}/executions?limit=50` | Audit trail of one rule |
| `GET /api/automations/executions?limit=50` | Audit trail across all rules |

An execution entry contains `id`, `ruleId`, `ruleName`, `deviceId`, `triggerType`, `outcome`, `reason`, `action`, `value`, `triggerValues`, `evaluation`, `commandId`, `commandStatus`, `createdAt`, `lastAt` and `repeatCount`.

`outcome` is one of `EXECUTED`, `FAILED`, `SKIPPED_COOLDOWN`, `SKIPPED_OFFLINE`, `SKIPPED_NO_DATA`, `SKIPPED_STALE_DATA`, `SKIPPED_CONFLICT`, `SKIPPED_ALREADY_SET`, `SKIPPED_RATE_LIMITED`, `SKIPPED_BUSY`, `SKIPPED_NOT_OWNED`, `SKIPPED_UNSAFE`, `SKIPPED_CONDITIONS_FALSE` or `SKIPPED_MISSED`.

---

## 7. Security modes

### GET `/api/security/settings`

```json
{
  "mode": "HOME",
  "modeSince": "2026-01-15T09:00:00Z",
  "away":  { "motionAlerts": true, "cooldownSeconds": 60, "lightOnMotion": false },
  "night": { "motionAlerts": true, "cooldownSeconds": 60, "lightOnMotion": false },
  "unacknowledgedAlerts": 0,
  "pirLedForcedBySecurity": false,
  "notice": "<advisory text>"
}
```

### PUT `/api/security/mode`

Body `{ "mode": "AWAY" }` with `HOME`, `AWAY` or `NIGHT`. Returns the settings object.

### PUT `/api/security/config`

Either block may be omitted. `cooldownSeconds` is 10–3600. `lightOnMotion` requires `motionAlerts`.

```json
{ "away": { "motionAlerts": true, "cooldownSeconds": 120, "lightOnMotion": true } }
```

### Security events

| Request | Notes |
|---|---|
| `GET /api/security/events?limit=50&kind=MOTION_ALERT&unacknowledged=false` | `limit` 1–200. `unacknowledged=true` returns open non-INFO alerts |
| `POST /api/security/events/{id}/acknowledge` | Returns the event |
| `POST /api/security/events/acknowledge-all` | Returns a map containing the number acknowledged |

An event contains `id`, `deviceId`, `kind` (`MODE_CHANGED`, `SETTINGS_CHANGED`, `MOTION_ALERT`, `DEVICE_OFFLINE`, `ACTION_TAKEN`, `ACTION_FAILED`), `severity` (`INFO`, `WARNING`, `CRITICAL`), `mode`, `message`, `createdAt` and `acknowledgedAt`.

---

## 8. Alerts

### GET `/api/alerts/gas/config`

```json
{ "enabled": true, "mailConfigured": false, "threshold": 2500,
  "recoveryThreshold": 2125, "confirmReadings": 2, "recipient": "d***@example.com" }
```

### POST `/api/alerts/gas/test-email`

Sends a test message to the caller's own address. The response has `status`, `recipient` (masked) and `detail`. A second call within one minute returns 429 with status `RATE_LIMITED`.

### GET `/api/alerts/gas?limit=20`

Gas incidents, newest first (`limit` 1–100). Fields: `id`, `deviceId`, `deviceName`, `state` (`ACTIVE`, `RECOVERED`), `threshold`, `triggerGasRaw`, `peakGasRaw`, `lastGasRaw`, `startedAt`, `recoveredAt`, `alertEmailStatus`, `alertEmailSentAt`, `alertEmailError`, `recoveryEmailStatus`, `recoveryEmailSentAt`, `recoveryEmailError`. Email status is `PENDING`, `SENT`, `FAILED` or `SKIPPED`.

### GET `/api/alerts/anomaly/config`

Fields: `enabled`, `mailConfigured`, `minSeverity`, `cooldownMinutes`, `recipient`.

### GET `/api/alerts/anomaly?limit=20`

Fields per item: `id`, `deviceUuid`, `deviceName`, `deviceId`, `kind`, `sensor`, `severity`, `status`, `value`, `expected`, `description`, `detectedAt`, `emailStatus`, `emailAt`, `emailError`.

---

## 9. Digital twin

`GET /api/twins` returns an array; `GET /api/devices/{deviceId}/twin` returns one object.

| Field | Meaning |
|---|---|
| `deviceId`, `name`, `connection` | Identity and presence |
| `lastSeenAt`, `lastSeenAgeSeconds`, `lastReadingAt`, `lastReadingAgeSeconds`, `readingStale` | Freshness |
| `gasWarningActive` | As last reported by the device |
| `outputs[]` | `action`, `label`, `desired`, `desiredBy`, `desiredAt`, `requested`, `expected`, `reportedMode`, `reportedLit`, `reportedAt`, `reportedStale`, `sync`, `note` |
| `pendingCommands[]`, `problemCommands24h`, `summary`, `computedAt` | Command summary |

`sync` is `NO_DESIRED`, `IN_SYNC`, `PENDING`, `DRIFT`, `UNREPORTED` or `UNKNOWN`. Nothing in the twin is stored; it is computed on request.

---

## 10. Recommendations and system status

| Request | Result |
|---|---|
| `GET /api/recommendations` | `{ recommendations[], notes[], generatedAt }`; regenerated at most every 5 minutes |
| `POST /api/recommendations/refresh` | Regenerates; 429 if called again within 15 s |
| `POST /api/recommendations/{id}/approve` | Applies the change through the automation service; 409 if already decided |
| `POST /api/recommendations/{id}/dismiss` | Dismisses it |

A recommendation contains `id`, `deviceId`, `actionType` (`CREATE_RULE` or `DISABLE_RULE`), `title`, `rationale`, `evidence`, `description`, `rule`, `ruleId`, `status` (`PENDING`, `APPLIED`, `DISMISSED`, `STALE`), `createdAt`, `decidedAt` and `createdRuleId`.

### GET `/api/system/status`

Fields: `overall` (`OK`, `DEGRADED`, `DOWN`), `checkedAt`, `issues[]` (`level`, `area`, `message`), `database`, `mqtt`, `devices[]`, `commands` (`windowHours`, `total`, `byStatus`, `failureRate`, `recentProblems`), `sensors[]`, `ml[]` and `assistant`. The language model is not called, so a "configured" model is not proof that it is reachable.

---

## 11. Device ML: anomalies, connectivity and synthetic benchmark

All paths below start with `/api/devices/{deviceId}/ml`.

| Request | Description |
|---|---|
| `GET /status` | Shared predictive-model information and the device's anomaly summary |
| `GET /connectivity?limit=20` | `currentState`, `offlineEventsLast7Days`, `events[]` |
| `GET /anomalies?status=active&limit=50` | `status=all` includes closed anomalies |
| `PATCH /anomalies/{anomalyId}` | `{ "status": "ACKNOWLEDGED", "note": "checked" }`; also `RESOLVED` or `DISMISSED`; 409 for an invalid transition |
| `GET /anomaly-model` | Isolation Forest models (`real`, `synthetic`, `liveDetection`, `notice`) |
| `POST /anomaly-model/train` | Trains on real telemetry. **With the shipped default (`app.ml.forest.real-training-enabled=false`) the request is rejected with 400** |
| `POST /anomalies/scan` | Runs a check now; `{ scannedAt, findings, activeAnomalies }`; 429 if repeated too soon (default 10 s) |
| `GET /synthetic` | Synthetic dataset, demonstration model and evaluation |
| `POST /synthetic/generate?seed=42&days=30` | Creates a device-linked synthetic dataset; the same settings return the existing one |
| `POST /synthetic/train` | Trains and evaluates the demonstration models |
| `GET /synthetic/forecast?hours=24` | Forecast labelled `source: "SYNTHETIC"` |

An anomaly contains `id`, `kind`, `scope`, `severity` (`INFO`, `WARNING`, `CRITICAL`), `status` (`OPEN`, `ACKNOWLEDGED`, `RESOLVED`, `DISMISSED`, `AUTO_RESOLVED`), `explanation`, `details`, `detectedAt`, `lastSeenAt`, `occurrences`, `readingAt`, `resolvedAt`, `resolutionNote`, `emailStatus`, `emailAt`, `emailError`, `detector`, `detectedValue`, `expectedLow` and `expectedHigh`.

---

## 12. Predictive occupancy

> The model behind these endpoints is trained **only on synthetic data**. There is one dataset and one model for the whole installation. **Any authenticated user can retrain or regenerate it**, because the application has no administrator role.

| Request | Description |
|---|---|
| `GET /api/predictive/model` | `state`, `dataLabel`, `version`, `trainedAt`, `trainingRows`, `trainingDays`, `dataset`, `algorithms`, `message`. Never trains |
| `POST /api/predictive/model/train` | Trains a new version on the stored dataset |
| `POST /api/predictive/dataset/regenerate` | `{ "seed": 42 }`; replaces the dataset and retrains |
| `GET /api/predictive/now` | Presence prediction for the current time on a generated synthetic day |
| `GET /api/predictive/evaluation` | Synthetic-data evaluation and calibration |
| `GET /api/predictive/simulation` | The caller's simulation view |
| `POST /api/predictive/simulation` | Performs one simulation action |
| `POST /api/predictive/simulation/send-to-device` | `{ "deviceId": "<uuid>", "value": "on" }`; sends a real `set_pir_led` command |
| `GET /api/predictive/live/{deviceId}` | Inference on the device's stored readings |
| `POST /api/predictive/live/{deviceId}` | `{ "armed": true, "override": "NONE", "settings": { } }`; omitted fields are unchanged |

Simulation `action` values: `scenario`, `time`, `advance`, `motion`, `today`, `settings`, `override`, `reset`.

```json
{ "action": "scenario", "scenario": "PREDICTIVE_ARRIVAL" }
```

Scenarios: `NORMAL_WEEKDAY`, `PREDICTIVE_ARRIVAL`, `NIGHT_MODE`, `UNUSUAL_WAKE`, `DELAYED_RETURN`, `MANUAL_OVERRIDE`, `MISSED_ROUTINE`.

Decision types: `LIGHT_ON`, `LIGHT_OFF`, `NO_ACTION`, `SUPPRESSED_NIGHT_MODE`, `SUPPRESSED_LOW_CONFIDENCE`.

Live "armed" state and simulation sessions are held in memory and are lost on restart.

---

## 13. AI assistant

### GET `/api/assistant/status`

Returns `llm` and `embedding` (`configured`, `provider`, `model`, `note`), `index` (`yourChunks`, `sharedChunks`, `documents`), `limits` and `notice`. No keys are returned.

### POST `/api/assistant/chat`

```json
{ "message": "Was it warmer today than yesterday?", "conversationId": null, "timeZone": "UTC" }
```

Abridged response:

```json
{
  "conversationId": "44444444-4444-4444-4444-444444444444",
  "conversationTitle": "Was it warmer today than yesterday?",
  "userMessage": { "role": "user", "content": "Was it warmer today than yesterday?" },
  "assistantMessage": {
    "role": "assistant",
    "content": "<Markdown answer with [S1] citations>",
    "status": "ANSWERED",
    "sources": [ { "ref": "S1", "type": "LIVE_DATA", "title": "<title>", "snippet": "<text>",
                   "score": 1.0, "asOf": "2026-01-15T10:00:00Z", "deviceId": null, "cited": true } ],
    "warnings": [],
    "suggestions": [],
    "extras": { "visuals": [], "actions": [], "reports": [], "followUps": [], "safety": null,
                "tools": [ { "tool": "compare_periods", "arguments": "{...}", "ok": true, "error": null } ] }
  }
}
```

| `status` | Meaning |
|---|---|
| `ANSWERED` | The model answered from the supplied sources |
| `NO_CONTEXT` | Nothing relevant was found and no data query applied |
| `NOT_CONFIGURED` | No language model; the answer is built from database results |
| `LLM_UNAVAILABLE` | The model failed or timed out; database results are returned |
| `RETRIEVAL_UNAVAILABLE` | The embedding service failed and no other data applied |

### POST `/api/assistant/chat/stream`

Same body. The response is `text/event-stream` with `progress` events (`stage`, `detail`), followed by one `done` event (the full response) or one `error` event (`status`, `message`, `fieldErrors`). Answer tokens are not streamed; the answer is sent whole after the grounding check.

### Conversations, notes and suggestions

| Request | Result |
|---|---|
| `GET /api/assistant/conversations` | `id`, `title`, `createdAt`, `updatedAt` |
| `GET /api/assistant/conversations/{id}/messages` | Stored messages |
| `DELETE /api/assistant/conversations/{id}` | 204 |
| `GET /api/assistant/documents` | `id`, `title`, `addedAt`, `chunks` |
| `POST /api/assistant/documents` with `{ "title": "...", "text": "..." }` | 201 |
| `DELETE /api/assistant/documents/{id}` | 204 |
| `GET /api/assistant/suggestions` | Pending rule suggestions |
| `POST /api/assistant/suggestions/{id}/approve` | Creates the rule and returns it; 409 if not pending |
| `POST /api/assistant/suggestions/{id}/reject` | Rejects it |

---

## 14. Reports

### POST `/api/reports` → 201

```json
{ "kind": "weekly", "from": null, "to": null, "timeZone": "UTC", "deviceId": null }
```

`kind` is `daily`, `weekly`, `monthly` or `custom` (custom needs `from` and `to`, at most 366 days). The response contains `id`, `kind`, `title`, `periodFrom`, `periodTo`, `timeZone`, `deviceId`, `summary`, `createdAt` and `content` (`title`, `periodLabel`, `scope`, `generatedAt`, `sections[]`, `notes[]`, `kpis[]`).

| Request | Result |
|---|---|
| `GET /api/reports` | Summaries |
| `GET /api/reports/{id}` | Full report |
| `GET /api/reports/{id}/pdf` | `application/pdf`, rendered from the stored snapshot |
| `DELETE /api/reports/{id}` | 204 |

---

## 15. MQTT message contract

Topic root: `home/devices/{hardwareId}/`.

| Topic suffix | Direction | Retained | QoS published by the shipped firmware / backend | Payload |
|---|---|---|---|---|
| `telemetry` | Device → backend | No | 0 | Sensor readings |
| `status` | Device → backend | Yes | 0 (`online`); Last Will `offline` at QoS 1 | `{"state":"online"}` |
| `commands` | Backend → device | No | 1 | One command |
| `acks` | Device → backend | No | 0 | Command result |
| `state` | Device → backend | No | 0 | Actual LED state |

The firmware uses the PubSubClient library, which publishes at QoS 0. It subscribes to its command topic at QoS 1. The backend subscribes at QoS 1.

**Telemetry** (`seq` is required, at least one reading is required, maximum 1024 bytes):

```json
{ "seq": 12000004, "ts": 1792830977, "temperature": 24.5,
  "humidity": 55.2, "motion": true, "gasRaw": 320 }
```

| Field | Backend rule |
|---|---|
| `seq` | Integer ≥ 0 |
| `ts` | Optional epoch seconds; not before November 2023 and at most 5 minutes ahead |
| `temperature` | −40 to 125 |
| `humidity` | 0 to 100 |
| `motion` | Boolean |
| `gasRaw` | Integer 0–4095; raw ADC counts, **not ppm** |
| `deviceId` | Optional; if present it must match the topic |

One invalid field rejects the whole message. Identical payloads within 10 minutes are stored once. Retained telemetry is ignored.

**Command**

```json
{ "id": "33333333-3333-3333-3333-333333333333", "action": "set_pir_led",
  "value": "on", "expiresAt": 1792836030 }
```

**Acknowledgement**

```json
{ "id": "33333333-3333-3333-3333-333333333333", "status": "applied" }
```

`status` is `applied`, `rejected` or `expired` (the backend also accepts `error`). The optional `detail` is sanitised and limited to 120 characters.

**State**

```json
{ "pirLed": { "mode": "on", "on": true }, "gasLed": { "mode": "auto", "on": false },
  "gasWarning": false, "lastCommandId": "33333333-3333-3333-3333-333333333333" }
```
