# SmartHomeAI — Architecture

This document gives the structural views of the system. Detailed behaviour is in the *Technical Documentation*. Diagrams use Mermaid.

## Contents

1. [System context](#1-system-context)
2. [Deployment view](#2-deployment-view)
3. [Backend modules](#3-backend-modules)
4. [Runtime concurrency](#4-runtime-concurrency)
5. [Telemetry data flow](#5-telemetry-data-flow)
6. [MQTT communication](#6-mqtt-communication)
7. [Device control](#7-device-control)
8. [AI and ML processing](#8-ai-and-ml-processing)
9. [Retrieval-augmented assistant](#9-retrieval-augmented-assistant)
10. [Identity and trust boundaries](#10-identity-and-trust-boundaries)
11. [Architectural decisions](#11-architectural-decisions)

---

## 1. System context

**Figure A-1. System context**

```mermaid
flowchart LR
    user["User with a web browser"]
    subgraph home["Trusted local network"]
        node["ESP32 sensor node<br/>DHT22, PIR, MQ-2, 2 LEDs"]
        subgraph host["Application host"]
            web["Web application<br/>React, served by nginx"]
            api["Spring Boot backend"]
            broker["Eclipse Mosquitto"]
            db[("PostgreSQL 17<br/>with pgvector")]
            llm["Ollama<br/>local language model, optional"]
        end
    end
    mail["Email service<br/>SMTP or Brevo, optional"]

    user -- "HTTP" --> web
    web -- "REST and SSE under /api" --> api
    node -- "HTTP, pairing only" --> api
    node <-- "MQTT" --> broker
    broker <-- "MQTT" --> api
    api -- "JDBC" --> db
    api -- "HTTP" --> llm
    api -. "SMTP or HTTPS" .-> mail
```

The only components outside the local network are optional ones: the email provider, and an external embedding service if one is configured. The default embedder runs inside the backend. The web page also loads two fonts from a public font service, and the ESP32 uses public NTP servers for time.

---

## 2. Deployment view

**Figure A-2. Docker Compose deployment**

```mermaid
flowchart TB
    subgraph compose["Docker Compose project"]
        init["mosquitto-init<br/>one-shot"]
        mq["mosquitto<br/>container port 1883"]
        pg["postgres<br/>pgvector:pg17, port 5432"]
        be["backend<br/>Temurin 21 JRE, port 8081"]
        fe["frontend<br/>nginx 1.27, port 80"]
        v1[("postgres_data")]
        v2[("mosquitto_data")]
    end
    ollama["Ollama on the host, optional"]

    init --> v2
    mq --> v2
    pg --> v1
    init -- "must complete first" --> mq
    pg -- "healthy before start" --> be
    mq -- "healthy before start" --> be
    be -- "healthy before start" --> fe
    fe -- "/api proxy" --> be
    be --> pg
    be --> mq
    be --> ollama
```

| Service | Default published port | Health check |
|---|---|---|
| `postgres` | 5432 | `pg_isready` |
| `mosquitto` | 1883 | TCP connect |
| `backend` | 8082 → 8081 | `GET /api/health` |
| `frontend` | 5174 → 80 | HTTP GET `/` |

Compose publishes these ports on the host's network interfaces. The host firewall controls who can reach them.

There is **no Redis service and no separate Python or FastAPI service**. All machine-learning code runs inside the Java backend.

---

## 3. Backend modules

The backend is a single Spring Boot application, organised by feature package under `com.smarthome`.

**Figure A-3. Main backend module dependencies**

```mermaid
flowchart LR
    subgraph edge["Entry points"]
        rest["REST controllers"]
        ingest["MQTT ingest client"]
    end
    subgraph core["Core domain"]
        auth["auth, user"]
        device["device"]
        telemetry["telemetry"]
        command["command"]
    end
    subgraph react["Reactions to telemetry"]
        automation["automation"]
        security["security"]
        alert["alert"]
    end
    subgraph intel["Intelligence"]
        ml["ml"]
        predict["predict"]
        reco["recommendation"]
        assistant["assistant"]
        analytics["analytics"]
        report["report"]
    end
    db[("PostgreSQL")]

    rest --> core
    rest --> react
    rest --> intel
    ingest --> telemetry
    ingest --> command
    telemetry -- "event after commit" --> automation
    telemetry -- "event after commit" --> security
    telemetry -- "event after commit" --> alert
    automation --> command
    security --> command
    predict --> command
    reco --> automation
    assistant --> analytics
    assistant --> report
    assistant -- "only after approval" --> automation
    report --> analytics
    core --> db
    react --> db
    intel --> db
```

| Package | Responsibility |
|---|---|
| `auth`, `user` | Registration, login, JWT issue |
| `device` | Pairing, ownership, credentials, presence |
| `telemetry` | Validation, de-duplication and storage of readings |
| `command` | Command allow-list, lifecycle and acknowledgements |
| `mqtt` | Broker connection and Dynamic Security administration |
| `automation` | Rule validation, evaluation, scheduling and audit trail |
| `security` | Home, Away and Night modes and their events |
| `alert` | Gas incidents and alert emails |
| `ml` | Anomaly detection, Isolation Forest, synthetic benchmark |
| `predict` | Synthetic occupancy model and lighting decision engine |
| `recommendation` | Approval-gated suggestions |
| `assistant` | Retrieval, tools, prompts, grounding check |
| `analytics`, `report` | SQL aggregates and PDF reports |
| `twin`, `health` | Computed device twin and system status |
| `config` | Security chains, error handling, shared beans |

Every command, whether manual or automatic, is created and published through `CommandService`.

---

## 4. Runtime concurrency

### 4.1 ESP32

| Execution context | Responsibilities |
|---|---|
| Arduino `loop()` (core 1) | PIR, DHT22, MQ-2, gas warning and LEDs |
| FreeRTOS task `net` (core 0) | Wi-Fi, NTP, pairing, MQTT, telemetry, commands, serial console |

A shared `Snapshot` structure protected by a critical section passes data between them. A slow network connection therefore does not block the local gas warning.

### 4.2 Backend

The MQTT callback only validates and stores the message. `TelemetryStoredEvent` is published to listeners **after the database transaction commits**. Automation, security, gas alerting and ML each use a dispatcher or listener, so their work runs away from the broker callback. The automation dispatcher is a single thread with a bounded queue (1000 entries); when it is full, new evaluations are dropped and logged.

| Periodic job | Default interval |
|---|---|
| Command expiry sweep | 2 s |
| Live predictive lighting (armed devices) | 5 s |
| Automation schedule tick | 15 s |
| Security offline sweep | 30 s |
| Connectivity history and anomaly scan | 60 s |
| Anomaly model auto-training check | 1 h (does nothing while real-data training is disabled) |

---

## 5. Telemetry data flow

**Figure A-4. Sensor-to-dashboard data flow**

```mermaid
sequenceDiagram
    participant S as Sensors
    participant E as ESP32
    participant M as Mosquitto
    participant B as Backend
    participant D as PostgreSQL
    participant W as Web dashboard

    S->>E: DHT22 frame, PIR level, MQ-2 voltage
    E->>E: Debounce, median and moving average
    E->>M: telemetry every 30 s, or at once on motion or gas change
    M->>B: Deliver to ingest subscriber
    B->>B: Check topic, device, size, JSON, ranges
    B->>D: Insert reading unless duplicate
    B-->>B: After commit, notify automation, security, gas alerts
    loop Every 5 s on the Dashboard and Devices pages
        W->>B: GET /api/devices
        B->>D: Latest reading and state
        B-->>W: Values with age and stale flags
    end
```

The dashboard uses **HTTP polling**. There is no WebSocket channel. Server-sent events are used only for assistant progress messages.

---

## 6. MQTT communication

**Figure A-5. Topics and permissions**

```mermaid
flowchart LR
    dev["Device account<br/>username = hardware ID"]
    mq["Mosquitto with Dynamic Security"]
    be["Backend account"]

    dev -- "publish: own telemetry, status, acks, state" --> mq
    mq -- "subscribe: all telemetry, status, acks, state" --> be
    be -- "publish: commands, QoS 1, not retained" --> mq
    mq -- "subscribe: own commands only" --> dev
```

| Property | Firmware | Backend ingest |
|---|---|---|
| Client ID | Hardware ID | Fixed ingest ID |
| Session | Persistent (`cleanSession=false`) | Persistent |
| Keep-alive | 30 s | 30 s |
| Publish QoS | 0 (library limit) | 1 for commands |
| Subscribe QoS | 1 | 1 |
| Last Will | `status` = offline, retained, QoS 1 | None |
| Reconnect | Exponential back-off with jitter | Retry every 5 s at start; Paho automatic reconnect afterwards |
| Transport | Plain TCP | Plain TCP |

---

## 7. Device control

**Figure A-6. Command lifecycle**

```mermaid
stateDiagram-v2
    [*] --> PENDING
    PENDING --> SENT: published
    PENDING --> FAILED: publish error
    PENDING --> EXPIRED: expired unsent
    SENT --> ACKNOWLEDGED: applied
    SENT --> FAILED: rejected
    SENT --> EXPIRED: arrived too late
    SENT --> UNKNOWN: no reply in time
    UNKNOWN --> ACKNOWLEDGED: late confirmation
    UNKNOWN --> FAILED: late rejection
    ACKNOWLEDGED --> [*]
    FAILED --> [*]
    EXPIRED --> [*]
```

The only controllable outputs are two indicator LEDs. **No relay or mains load is implemented.** The gas LED cannot be turned off remotely: this is enforced by the API allow-list, the rule validator, the automation engine, the firmware validator and the firmware output function.

---

## 8. AI and ML processing

**Figure A-7. AI and ML processing paths**

```mermaid
flowchart TB
    live[("telemetry_readings<br/>real device data")]
    synth[("synthetic tables<br/>generated data")]

    subgraph anomaly["Anomaly detection"]
        rules["Rules and robust statistics<br/>active on live data"]
        forest["Isolation Forest<br/>real-data training off by default"]
        findings["ml_anomalies"]
    end

    subgraph occupancy["Predictive occupancy"]
        train["Train and select<br/>LR, random forest, gradient boosting"]
        model["Saved model"]
        engine["LightingDecisionEngine<br/>deterministic rules"]
        sim["Virtual LED in simulation"]
        cmd["CommandService<br/>PIR LED, only when armed"]
    end

    live --> rules --> findings
    live -. "only if enabled" .-> forest -. "adds findings" .-> findings
    synth --> train --> model
    model -- "probabilities" --> engine
    live -- "today's readings, inference only" --> model
    engine --> sim
    engine --> cmd
```

| Path | Nature | Data |
|---|---|---|
| Anomaly rules and robust z-scores | Deterministic rules and statistics | Real device data |
| Isolation Forest | Unsupervised machine learning | Real data if enabled; synthetic for evaluation |
| Occupancy classifiers | Supervised machine learning | Trained on synthetic data only |
| Lighting decision engine | Deterministic rules | Model output and live context |
| Automation engine | Deterministic rules | Real device data |
| Recommendations | Deterministic rules | Stored anomalies and rule history |
| Assistant | Language model with retrieval and SQL tools | User's stored data |

---

## 9. Retrieval-augmented assistant

**Figure A-8. Retrieval and response flow**

```mermaid
flowchart TB
    subgraph ingestion["Ingestion"]
        help["Bundled help text"]
        facts["Facts rebuilt from the user's records"]
        notes["User notes"]
        chunk["Chunk: about 600 characters, 80 overlap"]
        embed["Embed: local 256-dimension hashing<br/>or external service"]
        store[("rag_chunks with vector column")]
        help --> chunk
        facts --> chunk
        notes --> chunk
        chunk --> embed --> store
    end

    q["Question"] --> safety["Active gas incident check"]
    safety --> plan["QueryPlanner runs obvious SQL tools"]
    plan --> kw["Keyword search, BM25"]
    plan --> vec["Vector search, cosine"]
    store --> kw
    store --> vec
    kw --> fuse["Reciprocal-rank fusion and boosts"]
    vec --> fuse
    fuse --> prompt["Numbered, fenced context"]
    plan --> prompt
    prompt --> model["Local model with allow-listed tools<br/>at most 3 rounds and 6 calls"]
    model --> ground["Grounding check:<br/>citations and numbers"]
    ground --> out["Answer, sources, warnings, charts"]
    prompt -. "no model or model failure" .-> fallback["Answer assembled from query results"]
```

---

## 10. Identity and trust boundaries

**Figure A-9. Identities and what each may do**

```mermaid
flowchart LR
    u["User<br/>JWT, HS256"]
    d["Device<br/>256-bit random credential"]
    a["Broker administrator"]
    s["Backend broker account"]

    u -- "own resources only" --> api["User API"]
    d -- "pairing and self-check" --> dapi["Device API"]
    d -- "own topics only" --> mq["Mosquitto"]
    a -- "manage accounts" --> mq
    s -- "ingest and command publish" --> mq
```

| Boundary | Control | Gap |
|---|---|---|
| Browser → backend | JWT, per-owner queries, CORS | No TLS in the supplied deployment |
| Device → backend (pairing) | One-time code, attempt limit | Credential returned over plain HTTP |
| Device ↔ broker | Per-device account and topic ACL | No MQTT TLS |
| Backend → model | Fenced data, allow-listed tools, user confirmation for actions | Model output can still be wrong |

---

## 11. Architectural decisions

| Decision | Reason given in the code or configuration | Trade-off |
|---|---|---|
| Single backend (modular monolith) | One deployable unit and one transaction boundary | Scaling is per whole application |
| MQTT for device traffic | Lightweight publish/subscribe with Last Will | A broker must be operated |
| Dynamic Security accounts per device | A device is confined to its own topics | Backend depends on broker administration |
| Three-valued rule evaluation | Missing data must not count as zero | Some rules are skipped as "no data" |
| ML written in plain Java | No Python service or native library; models stored as JSON | Fewer algorithms and tools than ML libraries |
| pgvector without a fixed dimension or ANN index | Embedding model can change without a schema change; exact search | Search time grows with corpus size |
| Numbers from SQL, text from retrieval | Statistics are not left to the model | Planner understands limited English phrasing |
| In-memory limiters and live state | Simplicity for one instance | State is lost on restart; not suitable for several instances |
