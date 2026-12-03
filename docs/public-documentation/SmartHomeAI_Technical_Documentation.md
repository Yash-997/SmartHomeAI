# SmartHomeAI
## AI-Powered Smart Home Automation and Intelligent Monitoring System

**Technical Documentation**

| Item | Detail |
|---|---|
| Document type | Engineering project report |
| Documented baseline | Committed source as of 29 November 2026 |
| Verification date | 29 November 2026 |
| User-interface brand | The web application is titled **VÉYRA**; the project and codebase are named SmartHomeAI |
| Intended readers | Examiners, faculty, technical reviewers, recruiters and developers |

> **How to read the claims in this document.** Statements about behaviour come from the source code, database migrations and configuration. Test figures come from runs made on the verification date. Machine-learning figures come from **synthetic data only**. No physical-hardware test result is recorded in the repository, and none is claimed here.

---

## Abstract

SmartHomeAI is a single-site smart-home monitoring and automation system. An ESP32 node reads a DHT22 temperature and humidity sensor, a PIR motion sensor and an MQ-2 gas sensor, and drives two indicator LEDs. It keeps motion indication and gas warning running locally, without a network. The node sends telemetry over authenticated MQTT to a Java 21 and Spring Boot backend, which validates and stores it in PostgreSQL. A React web application shows live readings and device presence, and sends acknowledged LED commands. The system also provides a rule engine, security modes, gas and anomaly alerts, and PDF reports.

The intelligence features are of three different kinds. Anomaly detection on live data uses deterministic rules and robust statistics, with an optional Isolation Forest that is disabled for real-data training by default. Occupancy prediction uses supervised classifiers written in Java and trained only on a generated synthetic dataset; a separate rule-based engine turns their probabilities into lighting decisions. An assistant combines SQL analytics, hybrid keyword and vector retrieval with pgvector, and an optional local language model served by Ollama.

On the verification date, 575 of 577 backend tests passed in the full run, all 99 frontend tests passed, the two firmware host test programs reported no failed checks, and the firmware compiled for both supported targets. The main limitations are the absence of recorded physical-hardware validation, the use of unencrypted HTTP and MQTT, the synthetic-only basis of occupancy prediction, and the restriction of actuation to two indicator LEDs: no relay or mains load is implemented.

---

## Table of contents

- [Abstract](#abstract)
- [List of figures](#list-of-figures)
- [List of tables](#list-of-tables)
- [Chapter 1: Introduction](#chapter-1-introduction)
- [Chapter 2: Existing System and Proposed Solution](#chapter-2-existing-system-and-proposed-solution)
- [Chapter 3: System Architecture](#chapter-3-system-architecture)
- [Chapter 4: Hardware Components](#chapter-4-hardware-components)
- [Chapter 5: Software Technology Stack](#chapter-5-software-technology-stack)
- [Chapter 6: Embedded Firmware](#chapter-6-embedded-firmware)
- [Chapter 7: Backend Implementation](#chapter-7-backend-implementation)
- [Chapter 8: Database Design](#chapter-8-database-design)
- [Chapter 9: AI and Machine Learning](#chapter-9-ai-and-machine-learning)
- [Chapter 10: Frontend Implementation](#chapter-10-frontend-implementation)
- [Chapter 11: Security](#chapter-11-security)
- [Chapter 12: Testing and Validation](#chapter-12-testing-and-validation)
- [Chapter 13: Deployment and Execution](#chapter-13-deployment-and-execution)
- [Chapter 14: Results and Discussion](#chapter-14-results-and-discussion)
- [Chapter 15: Future Scope](#chapter-15-future-scope)
- [Chapter 16: Conclusion](#chapter-16-conclusion)
- [Glossary](#glossary)
- [References](#references)
- [Appendix A: Important APIs](#appendix-a-important-apis)
- [Appendix B: Configuration examples](#appendix-b-configuration-examples)
- [Appendix C: Project structure](#appendix-c-project-structure)

---

## List of figures

| Figure | Title |
|---|---|
| 1 | Overall system architecture |
| 2 | Hardware architecture |
| 3 | Software architecture |
| 4 | Component interaction when telemetry arrives |
| 5 | Sensor-to-dashboard data flow |
| 6 | MQTT communication |
| 7 | Device control flow |
| 8 | AI and ML processing flow |
| 9 | Firmware network task |
| 10 | Entity-relationship diagram: identity, devices and automation |
| 11 | Entity-relationship diagram: assistant, alerts and reports |
| 12 | Entity-relationship diagram: machine learning, synthetic data and retrieval links |
| 13 | RAG retrieval and response flow |
| 14 | User authentication flow |
| 15 | Device pairing and authentication flow |

## List of tables

| Table | Title |
|---|---|
| 1 | Intended users |
| 2 | Comparison of home-automation approaches |
| 3 | Functional requirements |
| 4 | Non-functional requirements |
| 5 | Communication protocols |
| 6 | Hardware components |
| 7 | Hardware connections |
| 8 | Technology versions |
| 9 | Firmware timing and threshold constants |
| 10 | Backend packages |
| 11 | REST API groups |
| 12 | Database tables |
| 13 | Principal indexes |
| 14 | Flyway migrations |
| 15 | Classification of intelligence features |
| 16 | Occupancy evaluation on synthetic data |
| 17 | Live anomaly rules |
| 18 | Anomaly benchmark on synthetic data |
| 19 | Frontend routes |
| 20 | Verified security controls |
| 21 | Security limitations |
| 22 | Verification results |
| 23 | Backend tests by functional area |
| 24 | Types of validation evidence |
| 25 | Capability status |

---

# Chapter 1: Introduction

## 1.1 Project overview

SmartHomeAI has four parts:

1. **Sensor node** — ESP32 firmware written in C++ with the Arduino framework.
2. **Message broker** — Eclipse Mosquitto with per-device accounts.
3. **Application server** — a Spring Boot REST application with PostgreSQL and pgvector.
4. **Web application** — a React single-page application.

## 1.2 Background

Home monitoring systems combine low-cost microcontrollers, environmental sensors and a network service. A practical system must do more than display readings. It must know whether a device is really connected, whether a command was really executed, and what to do when data is missing. These concerns shaped much of this implementation.

## 1.3 Problem statement

A small home-monitoring system should:

- collect temperature, humidity, motion and gas-sensor data;
- keep safety-relevant local indication working when the network or server fails;
- ensure that only the owner can read or control a device;
- report stale, missing or unconfirmed information honestly;
- automate simple responses without allowing automation to hide a warning;
- help the user understand the stored data without presenting invented values as facts.

## 1.4 Motivation

Many introductory IoT projects stop at publishing sensor values to a dashboard. This project also addresses device ownership, credential revocation, command acknowledgement, duplicate messages, data staleness, audit history, and the difference between rules, statistics, machine learning and language-model output.

## 1.5 Objectives

1. Build a sensor node with network-independent local behaviour.
2. Provide secure-by-design device ownership through one-time pairing.
3. Validate, de-duplicate and store telemetry per owner.
4. Provide remote commands with a visible, acknowledged lifecycle.
5. Provide a rule engine with cooldowns, priorities and an audit trail.
6. Detect sensor anomalies with explainable output.
7. Demonstrate predictive occupancy on clearly labelled synthetic data.
8. Provide a retrieval-based assistant that takes its numbers from database queries.

## 1.6 Scope

**In scope:** one sensor-node type, a web interface, a self-hosted backend on a trusted local network, two indicator LEDs as outputs, and email alerts as an optional service.

**Out of scope in the current implementation:** relay or mains-load control, a native mobile application, room or home grouping, shared access between several users, certified safety or alarm functions, encrypted device transport, and cloud-hosted production operation.

## 1.7 Intended users

**Table 1. Intended users**

| User | Use of the system |
|---|---|
| Resident or device owner | Monitor readings, control indicator LEDs, define rules, review alerts and reports |
| Developer or student | Study and extend an end-to-end IoT architecture |
| Examiner or reviewer | Assess the design, implementation, testing and limitations |

The application has a single user role. It has no administrator account in the web application.

## 1.8 Expected outcomes

- A working software pipeline from telemetry message to dashboard.
- Per-owner isolation of devices and data.
- Reproducible automated tests.
- A demonstration of ML-based prediction that is clearly separated from real-world claims.

---

# Chapter 2: Existing System and Proposed Solution

## 2.1 Existing home-automation approaches

**Table 2. Comparison of home-automation approaches**

| Approach | Typical strengths | Typical limitations |
|---|---|---|
| Manual switches | Simple and reliable | No monitoring or automation |
| Timers and standalone sensor switches | Cheap, local | Fixed behaviour, no history |
| Proprietary cloud ecosystems | Easy setup, many products | Cloud dependency, limited transparency |
| Self-hosted hubs (for example Home Assistant or openHAB) | Mature, extensible, local control | Broad platforms with their own learning curve |
| Basic microcontroller dashboards | Good for learning | Often lack ownership, acknowledgement and validation |

This table describes general categories. It is not a measured comparison of products. Established platforms are far more capable than this project in device coverage and maturity.

## 2.2 Limitations addressed

The project targets weaknesses often found in simple prototypes:

- a hardware identifier is treated as proof of ownership;
- "command sent" is displayed as "command done";
- a missing sensor value is stored as zero;
- an old reading is shown as current;
- remote control can disable a local warning;
- predictions are shown without stating what data trained them.

## 2.3 Proposed solution

SmartHomeAI uses a layered design. Local safety indication stays on the node. The broker confines each device to its own topics. The backend is the single authority for ownership and commands. Intelligence features are advisory, except where the user explicitly arms or approves an action.

## 2.4 Key design improvements

1. One-time pairing codes and per-device credentials.
2. Presence derived from recent evidence rather than a stored flag.
3. Command states that include an explicit `UNKNOWN` outcome.
4. Three-valued rule evaluation for missing data.
5. A gas LED that remote control cannot switch off.
6. A lighting decision engine that is separate from the prediction model.
7. Assistant statistics computed by SQL, not by the language model.
8. User confirmation or approval for assistant-proposed actions and recommended rules.

## 2.5 Functional requirements

**Table 3. Functional requirements**

| ID | Requirement | Status |
|---|---|---|
| FR1 | Register and sign in users | Implemented |
| FR2 | Pair, rename and disown devices | Implemented |
| FR3 | Publish and store temperature, humidity, motion and raw gas values | Implemented in software; no recorded hardware result |
| FR4 | Show presence and flag stale readings | Implemented |
| FR5 | Send LED commands and track acknowledgement | Implemented |
| FR6 | Telemetry-triggered and scheduled rules | Implemented |
| FR7 | Home, Away and Night security modes | Implemented |
| FR8 | Gas, motion and anomaly email alerts | Implemented; real mail delivery not verified in this review |
| FR9 | Sensor anomaly detection | Implemented |
| FR10 | Occupancy prediction and predictive lighting | Implemented; trained on synthetic data only |
| FR11 | Retrieval-based assistant | Implemented; language model optional |
| FR12 | Reports with PDF download | Implemented |
| FR13 | Relay or appliance control | **Not implemented** |
| FR14 | Voice input | **Not implemented** (read-aloud of answers only) |

## 2.6 Non-functional requirements

**Table 4. Non-functional requirements**

| Attribute | Design response | Evidence and limits |
|---|---|---|
| Local resilience | Sensing and gas warning run on a separate core without network access | Design and host tests; no recorded fault-injection on hardware |
| Isolation | Owner-scoped queries; broker ACLs | Backend tests cover cross-user access; live broker ACL not retested in this review |
| Data integrity | Range checks, de-duplication, Flyway, schema validation | Automated tests |
| Security | Chapter 11 | No transport encryption |
| Performance | Bounded queues, limits, indexes | **No load or latency benchmark was performed** |
| Availability | Container restart policies and health checks | Single instance; no redundancy |
| Maintainability | Feature-based packages and tests | — |
| Usability | Loading, empty and error states | No formal usability study |

---

# Chapter 3: System Architecture

Additional views are given in *SmartHomeAI_Architecture.md*.

## 3.1 High-level architecture

**Figure 1. Overall system architecture**

```mermaid
flowchart TB
    subgraph node["ESP32 sensor node"]
        sensors["DHT22, PIR, MQ-2"]
        local["Local logic and 2 LEDs"]
        net["Wi-Fi and MQTT task"]
        sensors --> local
        local --> net
    end
    broker["Mosquitto<br/>Dynamic Security"]
    subgraph server["Spring Boot backend"]
        ingest["MQTT ingest"]
        services["Domain services"]
        intelligence["Rules, ML and assistant"]
        rest["REST API"]
        ingest --> services
        services --> intelligence
        rest --> services
        rest --> intelligence
    end
    db[("PostgreSQL and pgvector")]
    ui["React web application"]
    ollama["Ollama, optional"]

    net <--> broker
    broker <--> ingest
    net -- "HTTP pairing" --> rest
    services --> db
    intelligence --> db
    intelligence --> ollama
    ui -- "HTTP and SSE" --> rest
```

## 3.2 Hardware architecture

**Figure 2. Hardware architecture**

```mermaid
flowchart LR
    dht["DHT22"] -- "GPIO14, single-wire data" --> mcu["Classic ESP32 DevKit"]
    pir["PIR module"] -- "GPIO26, digital" --> mcu
    mq2["MQ-2 module"] -- "analog output to GPIO35, ADC1<br/>level-limited to 3.3 V" --> mcu
    mcu -- "GPIO12" --> led1["PIR indicator LED"]
    mcu -- "GPIO13" --> led2["Gas warning LED"]
    mcu -- "USB serial" --> pc["Serial console"]
    mcu -- "2.4 GHz Wi-Fi" --> ap["Access point"]
```

## 3.3 Software architecture

**Figure 3. Software architecture**

```mermaid
flowchart TB
    subgraph presentation["Presentation"]
        pages["React pages and components"]
        client["Typed API client"]
        pages --> client
    end
    subgraph application["Application"]
        sec["Spring Security filter chains"]
        ctl["Controllers and DTOs"]
        svc["Services and engines"]
        sec --> ctl --> svc
    end
    subgraph integration["Integration"]
        mqttc["Eclipse Paho client"]
        mailer["Mail transports"]
        modelc["Ollama and embedding clients"]
    end
    subgraph persistence["Persistence"]
        jpa["JPA repositories"]
        jdbc["JDBC queries"]
        pg[("PostgreSQL")]
        jpa --> pg
        jdbc --> pg
    end
    client --> sec
    svc --> jpa
    svc --> jdbc
    svc --> mqttc
    svc --> mailer
    svc --> modelc
```

## 3.4 Component interaction

**Figure 4. Component interaction when telemetry arrives**

```mermaid
sequenceDiagram
    participant I as MQTT ingest
    participant T as TelemetryIngestService
    participant D as PostgreSQL
    participant A as Automation
    participant S as Security
    participant G as Gas alerts
    participant C as CommandService

    I->>T: handle topic and payload
    T->>D: store reading in a transaction
    T-->>A: TelemetryStoredEvent after commit
    T-->>S: TelemetryStoredEvent after commit
    T-->>G: TelemetryStoredEvent after commit
    A->>C: matching rule requests an LED action
    S->>C: armed mode may request PIR LED on
    G->>D: open, update or close a gas incident
```

## 3.5 Data flow

Readings flow from sensors to the node, through the broker to the backend, into PostgreSQL, and to the browser by periodic HTTP requests (Figure 5). Commands flow in the opposite direction (Figure 7).

**Figure 5. Sensor-to-dashboard data flow**

```mermaid
flowchart TB
    a["Sensor sampling<br/>PIR 20 ms, MQ-2 250 ms, DHT22 2.5 s"] --> b["Filtering and validity checks"]
    b --> c["Telemetry JSON<br/>missing values omitted"]
    c --> d["Mosquitto<br/>device ACL"]
    d --> e["Validation and de-duplication"]
    e --> f[("telemetry_readings")]
    f --> g["REST API with age and stale flag"]
    g --> h["Dashboard polls every 5 s"]
```

## 3.6 Communication protocols

**Table 5. Communication protocols**

| Link | Protocol | Authentication | Encrypted in supplied setup |
|---|---|---|---|
| Browser ↔ web server and API | HTTP, JSON | JWT bearer token | No |
| Browser ← API (assistant progress) | Server-sent events over HTTP | JWT | No |
| Node → API (pairing) | HTTP, JSON | One-time pairing code | No |
| Node ↔ broker | MQTT over TCP | Device ID and credential | No |
| Backend ↔ broker | MQTT over TCP | Broker accounts | No |
| Backend → PostgreSQL | PostgreSQL protocol (JDBC) | Database password | Not configured |
| Backend → Ollama | HTTP | None | No |
| Backend → SMTP | SMTP with required STARTTLS | Account credential | Yes |
| Backend → Brevo | HTTPS | API key | Yes |
| Node → time servers | NTP | None | No |

**Figure 6. MQTT communication**

```mermaid
sequenceDiagram
    participant E as ESP32
    participant M as Mosquitto
    participant B as Backend

    B->>M: connect and subscribe to telemetry, status, acks, state
    E->>M: connect with credential and Last Will offline
    E->>M: status online, retained
    E->>M: subscribe to own commands, QoS 1
    M->>B: status online
    loop every 30 s and on important changes
        E->>M: telemetry
        E->>M: state
        M->>B: forward
    end
    B->>M: command, QoS 1, not retained
    M->>E: deliver
    E->>M: acknowledgement
    M->>B: forward
    Note over E,M: if the connection is lost without a clean disconnect
    M->>B: Last Will, status offline
```

**Figure 7. Device control flow**

```mermaid
flowchart TB
    src["Manual button, automation rule,<br/>security mode or armed predictive control"] --> svc["CommandService"]
    svc --> own{"Caller owns the device?"}
    own -- no --> nf["404 Not Found"]
    own -- yes --> allow{"Action and value allowed?"}
    allow -- no --> bad["400 rejected"]
    allow -- yes --> online{"Device ONLINE?"}
    online -- no --> off["409, nothing queued"]
    online -- yes --> save["Save PENDING"]
    save --> pub["Publish with 30 s expiry"]
    pub --> check["Firmware validates id, action, value, clock, expiry"]
    check --> apply["Change LED drive mode"]
    apply --> ack["Acknowledgement and state report"]
    ack --> done["Backend marks the final status"]
```

## 3.7 Backend architecture

The backend is a modular monolith. Controllers handle HTTP concerns, services enforce ownership and business rules, and repositories or JDBC queries access PostgreSQL. Telemetry reactions are decoupled through Spring application events. Chapter 7 describes the packages.

## 3.8 AI and ML architecture

**Figure 8. AI and ML processing flow**

```mermaid
flowchart TB
    real[("Real telemetry")]
    gen["Synthetic generator"] --> sdata[("Synthetic tables")]

    real --> stats["Rules and robust statistics"] --> anomalies["Anomaly records"]
    real -. "optional, off by default" .-> iforest["Isolation Forest"] -.-> anomalies
    sdata --> select["Train LR, random forest, gradient boosting<br/>select by validation log loss"]
    select --> saved["Saved occupancy model"]
    saved --> prob["Presence and return probabilities"]
    real -- "inference only, live mode" --> prob
    prob --> engine["Rule-based lighting decision engine"]
    engine --> virtual["Simulation: virtual LED"]
    engine --> armed["Armed live mode: PIR LED command"]
    real --> sql["SQL analytics tools"] --> assistant["Assistant"]
    corpus[("Vector and keyword index")] --> assistant
    assistant -. "optional" .-> llm["Local language model"]
```

The retrieval flow is shown in Figure 13 (Chapter 9), and authentication in Figure 14 and Figure 15 (Chapter 11).

---

# Chapter 4: Hardware Components

> **Board identification.** The default and documented target is a **classic ESP32 DevKit** (Arduino board "ESP32 Dev Module"). An **ESP32-S3** build is also supported in the source, with two different pins. The firmware folder is named `smarthome_esp32s3` for historical reasons. Both targets compiled on the verification date.

## 4.1 Component summary

**Table 6. Hardware components**

| Component | Role | In firmware |
|---|---|---|
| ESP32 DevKit | Sensing, local logic, Wi-Fi, MQTT | Yes |
| ESP32-S3 | Optional alternative target | Compile-time option |
| DHT22 | Temperature and relative humidity | Yes |
| PIR motion module (the source refers to the HC-SR501) | Motion indication | Yes |
| MQ-2 gas sensor module | Uncalibrated gas/smoke-sensitive analog signal | Yes |
| LED × 2 with series resistors | PIR indicator and gas warning | Yes |
| Relay module | — | **No. No relay code, pin or command exists** |

## 4.2 ESP32

The ESP32 provides two processor cores, 2.4 GHz Wi-Fi, analog-to-digital converters and non-volatile storage. The firmware runs sensing on one core and networking on the other.

On the classic ESP32, ADC2 cannot be read while Wi-Fi is active. The MQ-2 is therefore placed on ADC1. The configuration header rejects unsuitable pins at compile time with `static_assert`.

## 4.3 DHT22

The DHT22 returns temperature and humidity in a 40-bit single-wire frame. The firmware reads it every 2.5 s with its own bounded-time driver and verifies the checksum. A value older than 15 s is treated as "no reading". The source comments record that an earlier library-based read could trigger the interrupt watchdog, which led to this custom driver.

## 4.4 PIR motion sensor

The PIR output is a digital input with the internal pull-down enabled. The firmware applies a 150 ms debounce, a 5 s motion hold and a 30 s warm-up after a power-on or brownout reset. A PIR detects changes in infrared radiation. It cannot reliably detect a person who is still, so motion is not the same as occupancy.

## 4.5 MQ-2 gas sensor

The firmware reads the module's analog output as a 12-bit raw value from 0 to 4095.

- **Values are not in ppm.** The system performs no calibration and does not identify any gas.
- Each sample is the median of 16 conversions, followed by an 8-sample moving average.
- Readings during the 60 s warm-up are not published and do not raise a warning.
- **This is not a certified gas detector and must not be used for life safety.**

## 4.6 Relay module

**Not implemented.** The only outputs are two low-power indicator LEDs. Adding a relay would need firmware, backend allow-list, user-interface and electrical-safety work.

## 4.7 Power requirements

The repository does not include a power budget or measured current values. The following precautions are recorded in the source and project notes. Confirm them against the datasheets of the exact modules used.

- ESP32 GPIO pins are **3.3 V** pins.
- An MQ-2 module powered from 5 V can drive its analog output up to 5 V. Use a voltage divider (the project notes suggest about 10 kΩ and 20 kΩ), or power the module so that its output stays within 3.3 V. Check that the sensor heater still operates within its specification.
- The firmware notes that an HC-SR501 module needs a 5 V supply; check that its output level is 3.3 V.
- Use a resistor of about 220–330 Ω in series with each LED.
- A bare DHT22 needs an external pull-up of about 10 kΩ on its data line.
- The MQ-2 heater and Wi-Fi together can overload a weak USB supply. The firmware prints the reset reason, including brownout.

## 4.8 GPIO connections

**Table 7. Hardware connections**

| Signal | Classic ESP32 (default) | ESP32-S3 (option) | Direction | Notes |
|---|---|---|---|---|
| DHT22 data | GPIO14 | GPIO14 | Open-drain I/O | Pull-up required |
| PIR output | GPIO26 | GPIO5 | Input, pull-down | 3.3 V level |
| PIR indicator LED | GPIO12 | GPIO12 | Output, active high | Boot-strapping pin on classic ESP32: keep low at reset |
| MQ-2 analog output | GPIO35 (ADC1 channel 7) | GPIO4 (ADC1 channel 3) | Analog input | Limit to 3.3 V |
| Gas warning LED | GPIO13 | GPIO13 | Output, active high | — |

The repository contains a `wokwi.toml` file, but `diagram.json` is **empty**. No usable Wokwi circuit simulation or wiring schematic is included, and no hardware photographs were found.

---

# Chapter 5: Software Technology Stack

The "reason for selection" entries below give the engineering suitability of each choice. Where the repository states a reason, it is reflected here. They are not a record of a formal technology evaluation.

## 5.1 Versions

**Table 8. Technology versions**

| Technology | Version | How determined |
|---|---|---|
| Java (build target / container runtime) | 21 / Temurin 21 | `pom.xml`, container |
| Spring Boot | 4.1.1 | `pom.xml` |
| Hibernate ORM | 7.4.5 | Test log |
| Eclipse Paho MQTT v3 client | 1.2.5 | `pom.xml` |
| PostgreSQL | 17 (observed 17.11) | Image tag, running instance |
| pgvector | Observed 0.8.7 | Running instance |
| Eclipse Mosquitto | Image tag `2` (observed 2.1.2) | Compose, running instance |
| React | 19.3.1 | Installed package |
| React Router | 7.18.4 | Installed package |
| TypeScript | 6.0.3 | Installed package |
| Vite | 8.3.5 | Installed package |
| Tailwind CSS | 4.3.3 | Installed package |
| Motion (animation library) | 14.6.0 | Installed package |
| Vitest / jsdom / oxlint | 5.0.5 / 29.1.1 / 1.89.0 | Installed packages |
| nginx | Image 1.27 (observed 1.27.5) | Dockerfile, container |
| ESP32 Arduino core | 3.3.12 | Installed toolchain used for compile check |
| PubSubClient / ArduinoJson | 2.8 / 7.4.3 | Installed libraries used for compile check |

Image tags such as `eclipse-mosquitto:2` and `pg17` can resolve to newer releases over time.

## 5.2 Java

- **Purpose and use:** language of the backend, including all ML code.
- **Reason and advantages:** static typing, a mature ecosystem, virtual threads (used for chat requests and model warm-up).
- **Alternatives:** Kotlin, Python, TypeScript with Node.js, Go.

## 5.3 Spring Boot

- **Purpose and use:** REST API, security, scheduling, mail, persistence and configuration.
- **Reason and advantages:** integrated security, validation, transaction management and test support.
- **Alternatives:** Quarkus, Micronaut, FastAPI, NestJS.

## 5.4 PostgreSQL

- **Purpose and use:** all persistent data.
- **Reason and advantages:** relational integrity, transactions, aggregate queries for analytics, extension support.
- **Alternatives:** MySQL or MariaDB; a time-series database such as TimescaleDB or InfluxDB for telemetry.

## 5.5 pgvector

- **Purpose and use:** vector column in `rag_chunks` with cosine-distance search.
- **Reason and advantages:** vectors stay in the same database and ownership filter as the text.
- **Alternatives:** Qdrant, Weaviate, Milvus, or an in-memory index.

## 5.6 MQTT and Eclipse Mosquitto

- **Purpose and use:** telemetry, presence, commands and acknowledgements.
- **Reason and advantages:** small protocol suited to microcontrollers; Last Will; per-topic access control with the Dynamic Security plugin.
- **Alternatives:** HTTP polling, WebSocket, CoAP; EMQX or HiveMQ brokers.

## 5.7 JSON Web Tokens

- **Purpose and use:** stateless user authentication, signed with HMAC-SHA-256, using Spring Security's resource-server support.
- **Reason and advantages:** no server-side session store.
- **Alternatives:** server sessions with secure cookies; OAuth 2.0 / OpenID Connect with an identity provider.

## 5.8 React, TypeScript, Vite and Tailwind CSS

- **Purpose and use:** the single-page web application and its build.
- **Reason and advantages:** component model, static types, fast development server, utility-based styling.
- **Alternatives:** Vue, Angular, Svelte; plain CSS or component libraries.

## 5.9 Docker and Docker Compose

- **Purpose and use:** database, broker, backend and web containers with health checks.
- **Reason and advantages:** repeatable setup.
- **Alternatives:** manual installation, Podman, Kubernetes.

## 5.10 Ollama

- **Purpose and use:** optional local language model through the native `/api/chat` endpoint. The example configuration names `qwen3.5:4b`.
- **Reason and advantages:** data stays on the host; no per-request fee; configurable context size.
- **Alternatives:** hosted model APIs, llama.cpp, vLLM. The current backend has **no cloud chat provider and no cloud fallback**.

## 5.11 Embedded libraries

- **Arduino framework for ESP32:** hardware and Wi-Fi access. Alternative: ESP-IDF alone.
- **PubSubClient:** compact MQTT client. Its publish operation supports QoS 0 only. Alternative: the ESP-IDF MQTT client.
- **ArduinoJson:** JSON parsing for pairing replies and commands.

## 5.12 Other dependencies

- **Flyway:** versioned schema migrations. Alternative: Liquibase.
- **Spring Mail and the Brevo HTTPS API:** alert delivery.
- **H2:** test database only.
- **Browser speech synthesis:** reads assistant answers aloud.

## 5.13 Technologies that are not used

| Technology | Status |
|---|---|
| **Redis** | Not implemented. Rate limiters, caches and live state are held in application memory |
| **FastAPI or any Python ML service** | Not implemented. ML is written in Java. Python appears only in end-to-end test scripts |
| **ML libraries (TensorFlow, ONNX, scikit-learn)** | Not used |
| **WebSocket** | Not used |

---

# Chapter 6: Embedded Firmware

## 6.1 Source layout

| File | Content |
|---|---|
| `smarthome_esp32s3.ino` | `setup()` and `loop()`; boot reset reason |
| `config.h` | Pins, timings, thresholds and compile-time pin checks |
| `Sensors.h`, `Sensors.cpp` | Sensor drivers, filtering and LED outputs |
| `Logic.h` | Hardware-independent logic, testable on a computer |
| `NetLink.h`, `NetLink.cpp` | Wi-Fi, pairing, MQTT, telemetry, commands and serial console |
| `CommandParser.h` | Command JSON parsing |
| `secrets.example.h` | Template for the untracked `secrets.h` |

## 6.2 Pin configuration

```cpp
#if CONFIG_IDF_TARGET_ESP32
constexpr uint8_t PIN_DHT22   = 14;  // DHT22 data
constexpr uint8_t PIN_PIR     = 26;  // PIR motion sensor output (digital input; ADC2 is not used)
constexpr uint8_t PIN_PIR_LED = 12;  // lights while motion is detected
constexpr uint8_t PIN_MQ2     = 35;  // MQ-2 analog output (AO), ADC1 channel 7, input only
constexpr uint8_t PIN_MQ2_LED = 13;  // gas warning LED, active-high
#elif CONFIG_IDF_TARGET_ESP32S3
```

*Source: `config.h` (excerpt).*

## 6.3 Initialisation

Sensors are initialised **before** networking, so that local monitoring never depends on the network.

```cpp
  sensorsBegin();   // local monitoring first, so it never depends on the network
  networkBegin();
}

void loop() {
  sensorsUpdate();
  delay(5);
}
```

*Source: `smarthome_esp32s3.ino` (excerpt).*

`setup()` first prints the previous reset reason. `sensorsBegin()` configures the pins, the ADC and the DHT22 line. `networkBegin()` derives the hardware ID from the Wi-Fi MAC address, builds the topics, loads the stored credential, increments a boot counter and starts the network task.

## 6.4 Sensor data collection

**Table 9. Firmware timing and threshold constants**

| Constant | Value | Meaning |
|---|---|---|
| `PIR_POLL_MS` | 20 ms | PIR polling |
| `PIR_DEBOUNCE_MS` / `PIR_HOLD_MS` | 150 ms / 5 s | Motion filtering |
| `PIR_WARMUP_MS` | 30 s | PIR settling |
| `PIR_LED_HOLD_MS` | 10 s | LED stays on after motion stops |
| `DHT_INTERVAL_MS` / `DHT_VALID_MS` | 2.5 s / 15 s | Read interval / validity |
| `MQ2_SAMPLE_MS` / `MQ2_AVG_SAMPLES` | 250 ms / 8 | Sampling and averaging |
| `MQ2_BURST_READS` | 16 | Conversions per median |
| `MQ2_WARMUP_MS` | 60 s | Heater warm-up |
| `GAS_WARN_RAW` / `GAS_CLEAR_RAW` | 600 / 510 | LED warning on / off (raw ADC) |
| `GAS_CONFIRM_SAMPLES` | 2 | Consecutive samples to change state |
| `PUBLISH_INTERVAL_MS` | 30 s | Regular telemetry |
| `WIFI_CONNECT_TIMEOUT_MS` | 20 s | Wi-Fi attempt limit |
| Wi-Fi back-off | 1 s to 60 s | ±20 % jitter |
| MQTT back-off | 2 s to 120 s | ±20 % jitter |
| `MQTT_KEEPALIVE_S` | 30 s | Keep-alive |
| `PIR_LED_REMOTE_ON_MS` | 120 s | Maximum forced PIR LED "on" |
| `OVERRIDE_MAX_MS` | 1 h | Maximum forced mode |

The gas thresholds are starting values for one raw signal. They must be calibrated for each sensor, supply and environment.

## 6.5 Wi-Fi connection

Wi-Fi is a non-blocking state machine: `Idle`, `Connecting`, `Connected` and `Waiting`. The library's automatic reconnect is disabled so that the firmware's back-off controls timing. Serial diagnostics report the stage and reason of a failure. NTP starts after the connection is established.

**Figure 9. Firmware network task**

```mermaid
stateDiagram-v2
    [*] --> WifiConnecting
    WifiConnecting --> WifiWaiting: timeout
    WifiWaiting --> WifiConnecting: back-off elapsed
    WifiConnecting --> Unpaired: connected, no credential
    WifiConnecting --> MqttConnecting: connected, credential stored
    Unpaired --> MqttConnecting: pairing succeeds
    MqttConnecting --> Online: broker accepts
    MqttConnecting --> MqttConnecting: retry with back-off
    Online --> MqttConnecting: MQTT lost
    Online --> WifiWaiting: Wi-Fi lost
```

*The diagram is a simplified view of the Wi-Fi state machine and the MQTT retry logic.*

## 6.6 Device pairing

The owner types the one-time code into the serial console. The firmware normalises it, then sends `POST /api/device/pair` with the code and its hardware ID. On success it stores the returned credential in NVS flash. It never prints the credential. If the TCP connection fails, it probes the port and reports whether the failure looks like a timeout or a refusal.

The hardware ID (`esp32-` followed by the MAC address) only **names** the device. It does not prove ownership.

## 6.7 Authentication

The node connects to MQTT with its hardware ID as the username and the issued credential as the password. After three consecutive "bad credentials" or "not authorised" replies, the console advises the user to reset and pair again.

## 6.8 Reconnection with exponential back-off

```cpp
  /** rnd is any 32-bit random number (esp_random() on the device). */
  uint32_t nextDelay(uint32_t rnd) {
    uint32_t base = cur_;
    cur_ = (cur_ > max_ / 2) ? max_ : cur_ * 2;
    uint32_t span = base / 5;                      // 20%
    if (span == 0) return base;
    int64_t jitter = (int64_t)(rnd % (2 * span + 1)) - (int64_t)span;
    return (uint32_t)((int64_t)base + jitter);
  }
```

*Source: `Logic.h`, class `Backoff`. The delay doubles up to a maximum and resets after success.*

## 6.9 Last Will and Testament

```cpp
  const char* will = "{\"state\":\"offline\"}";
  // cleanSession=false: the broker keeps our subscription and holds QoS 1 commands while we are briefly away (Wi-Fi
  // dropouts). Stale commands are still refused: every command carries an expiry.
  Serial.printf("[net] MQTT: connecting to %s:%d as %s\n", MQTT_HOST, MQTT_BROKER_PORT, deviceId);
  bool ok = mqtt.connect(deviceId, deviceId, credential.c_str(), statusTopic, 1, true, will, false);
```

*Source: `NetLink.cpp`, `connectMqtt()`.*

The will is registered with QoS 1 and the retain flag. After connecting, the node publishes a retained `online` status. The broker sends the will only when the connection ends without a clean disconnect. The backend does not rely on the will alone: a device that is silent for 90 s is also shown as offline.

## 6.10 MQTT publishing

Telemetry is sent every 30 s, immediately after connection, when the gas warning changes, and when motion starts (at most once every 2 s for motion). Unavailable readings are **omitted**. The sequence number is `bootCount × 1 000 000 + counter`, so it increases across restarts under normal operation. A timestamp is included only after the clock has been set.

The `motion` field is true if motion occurred **at any time** since the previous report. Publishing uses QoS 0. The firmware does not keep an offline queue of telemetry, so readings taken while disconnected are not sent later.

## 6.11 MQTT subscription and command handling

The node subscribes only to its own command topic at QoS 1. For each message it:

1. checks the topic, JSON and UUID;
2. repeats the earlier answer if the ID is among the last 16 handled, without applying it again;
3. validates the action, value, clock state and expiry (at most 600 s in the future);
4. changes only the LED drive mode;
5. publishes an acknowledgement and then the resulting state.

```cpp
  if (!f.hasExpiry) { r.verdict = CmdVerdict::BadExpiry; return r; }
  if (!clockSet) { r.verdict = CmdVerdict::ClockNotSet; return r; }   // cannot judge expiry, so do not act
  if (nowEpoch > f.expiresAt) { r.verdict = CmdVerdict::Expired; return r; }
  if (f.expiresAt - nowEpoch > maxLifetimeSeconds) { r.verdict = CmdVerdict::ExpiryTooFar; return r; }
```

*Source: `Logic.h`, `validateCommand()`.*

## 6.12 Local safety behaviour

```cpp
inline bool gasLedOutput(LedMode mode, bool gasWarning) {
  if (gasWarning) return true;          // local safety logic is never overridden
  return mode == LedMode::On;           // "off" (and auto) show nothing extra when there is no warning
}
```

*Source: `Logic.h`.*

- The gas warning uses hysteresis and does not read any remote setting.
- Missing ADC samples do not clear an active warning.
- The PIR LED follows motion locally and stays on for 10 s after motion stops.
- A forced PIR "on" ends after 2 minutes; other forced modes end after 1 hour or at restart.
- A repeated "on" does not extend an existing override.
- A forced PIR "off" is allowed. It affects only the indicator LED, not sensing.

The only local alarm output is an LED. There is no buzzer, relay, gas shut-off or other actuator.

## 6.13 Relay control

Not implemented (Section 4.6).

## 6.14 Error handling and diagnostics

| Condition | Behaviour |
|---|---|
| DHT22 timeout, checksum error, out of range or all-zero frame | Counted; previous value expires after 15 s |
| ADC initialisation or conversion failure | No gas value; failed conversions are never counted as zero |
| MQ-2 stuck at zero after warm-up | Console wiring hint |
| PIR high for 10 minutes or more | Console hint |
| Telemetry publish failure | Logged; a new message is built at the next interval |
| Invalid command | Rejected with a reason, when it has a valid ID |
| Crash or brownout | Reset reason printed at the next start |

Serial commands are `status`, `gas`, `ledtest` (simulated values), `pir`, `reset`, `help` and a pairing code. They are available over USB only.

---

# Chapter 7: Backend Implementation

## 7.1 Application structure

**Table 10. Backend packages**

| Package | Main classes |
|---|---|
| `auth`, `user` | `AuthController`, `AuthService`, `JwtService`, `User` |
| `config` | `SecurityConfig`, `DeviceAuthFilter`, `GlobalExceptionHandler` |
| `device` | `PairingService`, `DeviceService`, `DeviceAuthService`, `Secrets` |
| `mqtt` | `MqttIngestClient`, `DynsecBrokerAccess` |
| `telemetry` | `TelemetryIngestService`, `TelemetryReading` |
| `command` | `CommandService`, `CommandIngestService`, `CommandActions`, `CommandMaintenance` |
| `automation` | `AutomationEngine`, `ConditionEvaluator`, `AutomationValidator` |
| `security` | `SecurityService` |
| `alert` | `GasAlertService`, `AnomalyEmailService`, `MotionEmailService`, mail transports |
| `ml` | `AnomalyScanner`, `AnomalyDetectors`, `IsolationForest`, `AnomalyModelService`, `SyntheticGenerator` |
| `predict` | `PredictiveModel`, `Learner`, `PredictiveModelService`, `LightingDecisionEngine`, `LivePredictionService`, `SimulationSession` |
| `assistant` | `AssistantService`, `RagIndexer`, `HybridRetriever`, `PromptBuilder`, `GroundingCheck`, `ToolRegistry` |
| `analytics`, `report` | `AnalyticsRepository`, `ReportBuilder`, `PdfRenderer` |
| `recommendation`, `twin`, `health` | `RecommendationService`, `TwinService`, `SystemStatusService` |

## 7.2 Controllers, services, repositories, entities and DTOs

- **Controllers** are thin. They read the user ID from the JWT subject and call services.
- **Services** enforce ownership, validation and state transitions.
- **Repositories** are Spring Data JPA interfaces. Vector search and the synthetic and predictive stores use JDBC with bound parameters.
- **Entities** map tables such as `users`, `devices` and `telemetry_readings`. Hibernate validates the mapping and does not alter the schema.
- **DTOs** are mostly Java records. Responses do not include password or credential hashes.

## 7.3 Security configuration

```java
		return http
				.securityMatcher("/api/device/**")
				.csrf(AbstractHttpConfigurer::disable)
				.sessionManagement(s -> s.sessionCreationPolicy(SessionCreationPolicy.STATELESS))
				.addFilterBefore(new DeviceAuthFilter(deviceAuth), AuthorizationFilter.class)
				.authorizeHttpRequests(a -> a
						.requestMatchers(HttpMethod.POST, "/api/device/pair").permitAll()
						.anyRequest().hasRole("DEVICE"))
```

*Source: `SecurityConfig.deviceFilterChain` (excerpt). A second chain protects all other paths with JWT.*

## 7.4 JWT authentication

`JwtService` issues an HS256 token with issuer, subject (user UUID), issue time and expiry. The decoder checks the signature, time claims and issuer. The default lifetime is 60 minutes. There is no refresh token and no server-side revocation.

## 7.5 Device management

`PairingService.createCode` stores only the hash of a new code. `PairingService.redeem` consumes the code with one conditional update, creates or re-activates the device, creates a random 256-bit credential, stores its SHA-256 hash and provisions the broker account **last**. If the broker is unavailable, the transaction rolls back.

```java
		String hash = Secrets.sha256Hex(Secrets.normalizeCode(rawCode));
		if (codes.consume(hash, now) != 1) {
			throw new InvalidPairingCodeException();
		}
```

*Source: `PairingService.redeem`.*

`DeviceService.connectionOf` reports `ONLINE` only if the device reported online **and** a live message arrived within 90 s. Disowning revokes the broker account and removes device-linked data in one transaction.

## 7.6 MQTT integration

`MqttIngestClient` first makes the broker roles consistent, then connects with a persistent session and subscribes to four wildcard topics. Telemetry and status go to `TelemetryIngestService`; acknowledgements and state go to `CommandIngestService`. Exceptions do not escape the callback. `DynsecBrokerAccess` manages roles and accounts through the Mosquitto control topic.

## 7.7 Telemetry processing

1. Match the topic pattern.
2. Require an active, owned device.
3. Limit the payload to 1024 bytes and require a JSON object.
4. Reject a payload device ID that differs from the topic.
5. Require `seq`; validate timestamp, ranges and types.
6. Ignore retained telemetry.
7. Update the last-seen time.
8. Drop a byte-identical payload received within 10 minutes (SHA-256 key).
9. Store the row and publish `TelemetryStoredEvent`.

Rejected messages are logged by reason, without the payload. An out-of-range sensor value also raises an anomaly record. There is **no automatic telemetry retention or deletion policy**.

## 7.8 Rule execution

Rules contain a trigger, up to 10 comparisons joined by one `AND` or `OR`, and one allow-listed LED action. Conditions evaluate to true, false or **unknown**; a rule acts only on true.

Before it acts, the engine:

- resolves competing rules for the same output by priority, then age, then ID;
- refuses unsafe actions and re-checks ownership;
- checks cooldown and online state;
- limits automation to 6 commands per device per minute and 10 actions per event;
- skips the action if a fresh state report already shows the requested mode;
- claims the cooldown atomically in the database.

Scheduled rules use an IANA time zone, run once per local day, and are recorded as missed if more than 5 minutes late. Outcomes are written to `automation_executions`; up to 200 rows are kept per rule.

## 7.9 Decision engine

`LightingDecisionEngine` is a pure function that is used by both the simulation and live modes. Its priority order is:

1. Device offline: no action.
2. Manual override.
3. Night Mode: suppress automatic lighting.
4. Safe fallback (no, expired or stale prediction data): return to device automatic mode.
5. Recent actual motion: light on.
6. Pre-arrival timeout.
7. Prediction with hysteresis and a confidence requirement.

| Default setting | Value |
|---|---|
| Night window | 22:00 to 06:00 |
| On / off threshold | 0.75 / 0.35 |
| Arrival threshold | 0.65 |
| Confidence requirement | 0.6 |
| Pre-arrival horizon / timeout | 60 min / 45 min |
| Motion hold | 2 min |
| Command cooldown | 60 s |

The engine controls only the PIR LED. Live control sends nothing unless the user arms it for a device. The engine does not arbitrate with automation or security modes that use the same LED.

## 7.10 Security modes, alerts, twin and recommendations

- **Security modes:** `HOME` records nothing. `AWAY` and `NIGHT` create one motion alert per motion episode, record devices that drop offline, and can request the PIR LED. Away mode can send a motion email.
- **Gas incidents:** with the defaults, two consecutive readings of at least 2500 open an incident, and two below 2125 close it. At most one alert and one recovery email are attempted per incident. A failed email is not retried automatically.
- **Anomaly email:** warnings and critical anomalies, with a 60-minute cooldown per repeated problem.
- **Digital twin:** a computed comparison of confirmed requests and reported state.
- **Recommendations:** two deterministic generators — a high-temperature indicator rule (after at least 3 unusual readings and with at least 200 samples in 7 days) and disabling a mostly failing rule (at least 5 runs, 70 % failed or offline). Nothing changes without approval.

## 7.11 Reports

`ReportBuilder` computes report content from SQL results; no language model writes it. `PdfRenderer` is a custom Java PDF writer. Each report is stored as a snapshot, and the PDF is rendered from that snapshot.

## 7.12 Exception handling

`GlobalExceptionHandler` maps domain exceptions to status codes and a common JSON error. Broker errors return a general message so that internal host details are not exposed. The predictive and report controllers have their own handlers for some errors.

## 7.13 Database interactions

Transactions are used for pairing, disowning and ingest. Rule cooldowns, scheduled-day claims and suggestion decisions use conditional updates to avoid double execution.

## 7.14 API endpoints

**Table 11. REST API groups**

| Group | Base path | Mappings |
|---|---|---|
| Health | `/api/health` | 1 |
| Authentication | `/api/auth` | 3 |
| Device-side | `/api/device` | 2 |
| Device management | `/api/devices` | 6 |
| Commands | `/api/devices/{id}/commands` | 3 |
| Automation | `/api/automations` | 8 |
| Security modes | `/api/security` | 6 |
| Alerts | `/api/alerts` | 5 |
| Digital twin | `/api/twins`, `/api/devices/{id}/twin` | 2 |
| Recommendations | `/api/recommendations` | 4 |
| System status | `/api/system/status` | 1 |
| Device ML | `/api/devices/{id}/ml` | 7 |
| Synthetic benchmark | `/api/devices/{id}/ml/synthetic` | 4 |
| Predictive | `/api/predictive` | 10 |
| Assistant | `/api/assistant` | 12 |
| Reports | `/api/reports` | 5 |
| **Total** | | **79** |

The complete list, with request and response examples, is in *SmartHomeAI_API_Reference.md*. Three examples follow (values are illustrative).

**Sign in** — `POST /api/auth/login`

```json
{ "username": "demo_user", "password": "<password>" }
```

```json
{ "token": "<jwt>", "tokenType": "Bearer", "expiresInSeconds": 3600,
  "user": { "id": "<uuid>", "username": "demo_user", "email": "demo@example.com",
            "createdAt": "2026-01-15T10:00:00Z" } }
```

**Send a command** — `POST /api/devices/{deviceId}/commands` → 202

```json
{ "action": "set_pir_led", "value": "on" }
```

```json
{ "id": "<uuid>", "action": "set_pir_led", "value": "on", "status": "SENT",
  "createdAt": "2026-01-15T10:06:00Z", "expiresAt": "2026-01-15T10:06:30Z",
  "sentAt": "2026-01-15T10:06:00Z", "completedAt": null, "detail": null, "origin": null }
```

**Change security mode** — `PUT /api/security/mode`

```json
{ "mode": "AWAY" }
```

The response is the full settings object.

---

# Chapter 8: Database Design

## 8.1 PostgreSQL architecture

One database holds all application data. Flyway manages 16 migrations. Locations are `classpath:db/migration` and `classpath:db/vendor/{vendor}`; version 8 has a PostgreSQL form (pgvector) and an H2 form used by tests. On the verification date, a read-only inspection of a local PostgreSQL 17 instance showed all 16 migrations successful and the **27 application tables** listed below, in addition to Flyway's history table.

## 8.2 Tables

**Table 12. Database tables**

| Table | Purpose | Important columns |
|---|---|---|
| `users` | Accounts | `id`, `username` (unique), `email` (unique), `password_hash` |
| `devices` | Devices | `device_id` (unique), `owner_user_id`, `status`, `credential_hash`, `last_seen_at`, `reported_state` |
| `pairing_codes` | One-time codes | `user_id`, `code_hash` (unique), `expires_at`, `used_at` |
| `telemetry_readings` | Readings | `device_uuid`, `received_at`, `device_timestamp`, `seq`, `temperature_c`, `humidity_pct`, `motion`, `gas_raw`, `dedupe_key` |
| `device_commands` | Command history | `device_uuid`, `requested_by`, `action`, `action_value`, `status`, `expires_at`, `detail`, `origin` |
| `device_reported_state` | Latest LED state | `device_uuid` (key), LED modes, `gas_warning`, `last_command_id` |
| `device_status_events` | Connectivity history | `device_uuid`, `state`, `reason`, `changed_at` |
| `automation_rules` | Rules | owner, source and target device, trigger, logic, action, `priority`, `cooldown_seconds`, schedule, claim columns |
| `automation_conditions` | Rule conditions | `rule_id` + `cond_order` (key), `sensor`, `comparison_op`, values |
| `automation_executions` | Rule audit trail | `rule_id`, `outcome`, `reason`, snapshots, `command_id`, `repeat_count` |
| `security_settings` | Mode per user | `owner_user_id` (key), `mode`, Away and Night settings |
| `security_events` | Security history | owner, `device_uuid`, `kind`, `severity`, `acknowledged_at` |
| `gas_alerts` | Gas incidents | owner, device, thresholds, peak, `state`, email status |
| `ml_models` | Device ML models | `device_uuid` + `model_type` (unique), `status`, `version`, model and metric JSON |
| `ml_training_runs` | Training history | `device_uuid`, `model_type`, `data_source`, `dataset_id`, `duration_ms` |
| `ml_anomalies` | Anomalies | `kind`, `scope`, `severity`, `status`, `explanation`, expected range, email status |
| `synthetic_datasets` | Synthetic dataset metadata | `seed`, `days`, `data_source`, `is_primary`, `device_uuid` (nullable) |
| `synthetic_readings` | Synthetic minutes | `dataset_id`, readings, `occupancy`, `scenario` |
| `synthetic_events` | Synthetic arrivals and departures | `dataset_id`, `occurred_at`, `kind` |
| `synthetic_connectivity_events` | Synthetic outages | `dataset_id`, `changed_at`, `state` |
| `predictive_models` | Saved occupancy model | `version` (key), `dataset_id`, `training_rows`, `model_json` |
| `rag_chunks` | Retrieval index | `owner_user_id` (null = shared help), `device_uuid`, `source_type`, `content`, `embedding_model`, `embedding` |
| `chat_conversations` | Conversations | `owner_user_id`, `title`, `context_json` |
| `chat_messages` | Messages | `conversation_id`, `role`, `content`, `sources_json`, `warnings_json`, `extras_json` |
| `assistant_suggestions` | Proposed rules | owner, `rule_json`, `status`, `expires_at` |
| `recommendations` | System proposals | owner, `fingerprint`, `evidence`, `payload`, `status` |
| `reports` | Report snapshots | owner, `kind`, period, `content_json` |

## 8.3 Relationships

Some references are deliberately or practically **not** foreign keys: `device_uuid` in `security_events`, `recommendations`, `gas_alerts`, `automation_executions` and `reports`; `command_id` and `created_rule_id` references; `message_id` in `assistant_suggestions`; and `dataset_id` in `ml_training_runs`. The application manages their consistency.

**Figure 10. Entity-relationship diagram: identity, devices and automation**

```mermaid
erDiagram
    direction LR
    users |o--o{ devices : owns
    users ||--o{ pairing_codes : creates
    devices ||--o{ telemetry_readings : produces
    devices ||--o{ device_commands : receives
    users ||--o{ device_commands : requests
    devices ||--o| device_reported_state : reports
    devices ||--o{ device_status_events : records
    users ||--o{ automation_rules : owns
    devices ||--o{ automation_rules : "is source of"
    devices ||--o{ automation_rules : "is target of"
    automation_rules ||--o{ automation_conditions : has
    automation_rules ||--o{ automation_executions : logs
    users ||--o{ automation_executions : owns

    users {
        uuid id PK
        varchar username UK
        varchar email UK
        varchar password_hash
    }
    devices {
        uuid id PK
        varchar device_id UK
        uuid owner_user_id FK
        varchar credential_hash
    }
    telemetry_readings {
        bigint id PK
        uuid device_uuid FK
        timestamptz received_at
        int gas_raw
    }
    device_commands {
        uuid id PK
        uuid device_uuid FK
        uuid requested_by FK
        varchar status
    }
    automation_rules {
        uuid id PK
        uuid owner_user_id FK
        uuid device_uuid FK
        uuid target_device_uuid FK
    }
```

**Figure 11. Entity-relationship diagram: assistant, alerts and reports**

```mermaid
erDiagram
    direction LR
    users ||--o| security_settings : configures
    users ||--o{ security_events : has
    users ||--o{ gas_alerts : receives
    users ||--o{ recommendations : reviews
    users ||--o{ reports : generates
    users ||--o{ chat_conversations : holds
    chat_conversations ||--o{ chat_messages : contains
    users ||--o{ assistant_suggestions : reviews
    chat_conversations |o--o{ assistant_suggestions : proposes
    users |o--o{ rag_chunks : owns

    rag_chunks {
        uuid id PK
        uuid owner_user_id FK
        uuid device_uuid FK
        vector embedding
    }
```

**Figure 12. Entity-relationship diagram: machine learning, synthetic data and retrieval links**

```mermaid
erDiagram
    direction LR
    devices |o--o{ rag_chunks : describes
    devices ||--o{ ml_models : has
    devices ||--o{ ml_anomalies : has
    devices ||--o{ ml_training_runs : has
    devices |o--o{ synthetic_datasets : "may own"
    synthetic_datasets ||--o{ synthetic_readings : contains
    synthetic_datasets ||--o{ synthetic_events : contains
    synthetic_datasets ||--o{ synthetic_connectivity_events : contains
    synthetic_datasets ||--o{ predictive_models : trains

    predictive_models {
        int version PK
        uuid dataset_id FK
        text model_json
    }
```

*Figures 10, 11 and 12 show enforced foreign keys. Only selected columns are listed.*

## 8.4 Indexes

**Table 13. Principal indexes**

| Table | Indexed columns | Supports |
|---|---|---|
| `devices` | `owner_user_id` | Owner listing |
| `telemetry_readings` | (`device_uuid`, `received_at`) | History and analytics |
| `telemetry_readings` | (`device_uuid`, `dedupe_key`) | De-duplication |
| `device_commands` | (`device_uuid`, `created_at`); (`status`, `expires_at`) | History and expiry sweep |
| `automation_rules` | owner; (`device_uuid`, `trigger_type`, `enabled`); target; (`trigger_type`, `enabled`) | Evaluation and scheduling |
| `automation_executions` | (`rule_id`, `last_at`); (`owner_user_id`, `last_at`); (`device_uuid`, `outcome`, `created_at`) | Audit and rate limit |
| `ml_anomalies` | (`device_uuid`, `status`, `last_seen_at`); key and email indexes | Listing and folding |
| `rag_chunks` | (`owner_user_id`, `source_type`); (`owner_user_id`, `source_key`); `device_uuid` | Owner filtering |
| `security_events` | (`owner_user_id`, `created_at`); (`device_uuid`, `kind`, `created_at`) | History |

Primary keys and unique constraints add further indexes. The inspected instance had 70 indexes in the public schema, including those of Flyway's table.

## 8.5 Flyway migrations

**Table 14. Flyway migrations**

| Version | Content |
|---|---|
| V1 | Users |
| V2 | Devices and pairing codes |
| V3 | Presence and telemetry |
| V4 | Commands and reported state |
| V5 | Automation |
| V6 | ML models and anomalies |
| V7 | Assistant tables |
| V8 | Vector column (vendor-specific) |
| V9 | Security modes and recommendations |
| V10 | Gas incidents |
| V11 | Connectivity and training history |
| V12 | Synthetic datasets |
| V13 | Assistant extensions and reports |
| V14 | Anomaly email status |
| V15 | Isolation Forest storage |
| V16 | Primary synthetic dataset and predictive models |

## 8.6 pgvector implementation

```sql
CREATE EXTENSION IF NOT EXISTS vector;
ALTER TABLE rag_chunks ADD COLUMN embedding vector;
```

The column has **no fixed dimension**. Each row records its embedding model and dimension, and a search compares only matching rows. There is **no approximate nearest-neighbour index** (no HNSW or IVFFlat), so search is exact.

## 8.7 Similarity search

```java
		return jdbc.query("select id, owner_user_id, device_uuid, source_type, source_key, chunk_index, title, content, as_of, "
				+ "1 - (embedding <=> ?::vector) as score from rag_chunks "
				+ "where (owner_user_id = ? or owner_user_id is null) and embedding_model = ? and embedding_dims = ? and embedding is not null "
				+ "order by embedding <=> ?::vector limit ?",
```

*Source: `RagChunkStore.searchPostgres`. `<=>` is cosine distance. The owner filter is part of the query.*

With H2 in tests, the same cosine similarity is computed in Java. The native pgvector operator is therefore **not exercised by the automated tests**.

---

# Chapter 9: AI and Machine Learning

## 9.1 What is and is not machine learning

**Table 15. Classification of intelligence features**

| Feature | Category | Learns from data? |
|---|---|---|
| Automation rules | Deterministic logic | No |
| Lighting decision engine | Deterministic logic | No (uses ML probabilities as input) |
| Security modes, gas incidents, recommendations | Deterministic logic | No |
| Plausibility, stuck, missing and stale checks | Deterministic rules | No |
| Robust z-score outliers and sudden changes | Statistics with a per-device baseline | Statistical baseline only |
| Isolation Forest | Unsupervised ML | Yes |
| Occupancy and return classifiers | Supervised ML | Yes, synthetic data only |
| Query planner, grounding check | Deterministic text logic | No |
| Local hashing embedding | Deterministic lexical vectorisation | No |
| Language model | Pretrained generative model | Not trained by this project |

## 9.2 Occupancy prediction

**Problem.** Estimate whether a resident is home now and, if away, whether they will return within 15, 30, 60 or 120 minutes.

**Input data.** A generated 30-day dataset with one row per online simulated minute: temperature, humidity, raw gas, motion and a ground-truth occupancy label. The default seed is 42. The dataset ends on the day before it is generated, so its calendar alignment depends on the generation date.

**Processing.**

1. Convert readings to one trace per day.
2. Sample every 5 minutes and skip minutes without data.
3. Build features: time of day, weekday and weekend; recent motion counts; time since motion; recency-weighted historical shares (14-day half-life); activity pattern; temperature, humidity and gas changes; and missing-data share. Arrival models use a smaller feature set. Gas, temperature and humidity are inputs to the presence model only.
4. Split by day, in time order: 60 % training, 20 % validation, 20 % test (18, 6 and 6 days).
5. For each of five targets, fit logistic regression, random forest (40 trees, depth 8) and gradient boosting (60 trees, depth 3).
6. Select by lowest **validation** log loss, evaluate once on test, then refit on all days.

**Algorithms** are implemented in plain Java (`Learner`, `LogisticRegression`). No external ML library is used.

**Output.** A presence probability and state (`LIKELY_OCCUPIED` at 0.7 or more, `LIKELY_EMPTY` at 0.3 or less, otherwise `UNCERTAIN`), return probabilities forced to be non-decreasing with horizon, and an estimated arrival window from historical quartiles. "Confidence" is a heuristic (`max(p, 1−p)`, scaled by historical support for arrivals). It is not a statistical confidence interval.

**Backend integration.** `PredictiveModelService` generates, trains, stores and loads one model for the installation. `SimulationSession` runs demonstration scenarios. `LivePredictionService` applies the model to a real device's readings of the current day, **for inference only**. Real readings are never used for training in this path.

**Results.** The following figures were read from the stored evaluation of the model on the local installation (trained 27 November 2026; 8570 final training rows for the presence target). **They describe synthetic data only. They are not real-world accuracy.**

**Table 16. Occupancy evaluation on synthetic data** (test days, threshold 0.5)

| Target | Predictor | Chosen algorithm | Precision | Recall | F1 | ROC-AUC | Brier |
|---|---|---|---|---|---|---|---|
| Home now | Model | Logistic regression | 0.996 | 0.997 | 0.996 | 1.000 | 0.004 |
| Home now | Baseline | — | 0.997 | 0.964 | 0.981 | 0.999 | 0.041 |
| Return ≤15 min | Model | Random forest | none predicted | 0.000 | — | 0.956 | 0.017 |
| Return ≤15 min | Baseline | — | 0.727 | 0.533 | 0.615 | 0.960 | 0.030 |
| Return ≤30 min | Model | Random forest | 0.929 | 0.433 | 0.591 | 0.970 | 0.025 |
| Return ≤30 min | Baseline | — | 0.864 | 0.633 | 0.731 | 0.978 | 0.037 |
| Return ≤60 min | Model | Gradient boosting | 1.000 | 0.550 | 0.710 | 0.966 | 0.040 |
| Return ≤60 min | Baseline | — | 0.935 | 0.717 | 0.811 | 0.988 | 0.045 |
| Return ≤120 min | Model | Gradient boosting | 0.949 | 0.775 | 0.853 | 0.962 | 0.051 |
| Return ≤120 min | Baseline | — | 0.972 | 0.858 | 0.912 | 0.993 | 0.046 |

The baseline is a recency-weighted historical share for the same quarter hour and day type, with no trained model. Arrival time, judged at 16:00 on 5 test days, had a mean error of 21.4 minutes in the median estimate, and the actual return was inside the predicted window on 3 of the 5 days.

**Interpretation.** "Home now" exceeded the baseline in this test. A generated routine is far more regular than a real person, so both are very high. **For arrival prediction, the trained models did not outperform the simple baseline overall**: F1 and ROC-AUC are lower at all four horizons. Brier score is better at 15, 30 and 60 minutes and worse at 120.

**Limitations.** One simulated resident; 6 validation and 6 test days with correlated samples; no holidays or visitors; PIR cannot see a still person; no real-world validation.

**Testing.** `LightingDecisionEngineTests`, `PredictiveSimulationTests` and `PredictiveApiTests`. One predictive API test failed on the verification date (Section 12.2).

### 9.2.1 Per-device synthetic demonstration model

The ML Insights benchmark panel can also generate a device-linked synthetic dataset and train a second, simpler logistic-regression model (`SyntheticTrainer`) that forecasts **motion** in 15-minute slots, with a chronological 70/15/15 split and one-hour embargoes. It is labelled `SYNTHETIC` and does not describe the user's home. The class `OccupancyTrainer` can build a model from real motion samples and has unit tests, but **no current application path trains an occupancy model from real telemetry**.

## 9.3 Sensor anomaly detection

**Problem.** Report implausible, unusual, frozen, missing or absent sensor data.

**Input data.** Stored readings per device.

**Processing and scheduling.** A scan runs about every 60 s, outside the ingest path, and can be requested manually. Repeated findings are folded into one record with an occurrence count.

### 9.3.1 Rules and robust statistics (active on live data)

**Table 17. Live anomaly rules**

| Check | Condition (default) | Severity |
|---|---|---|
| Statistical outlier | Robust z-score ≥ 4; ≥ 6 | Warning; critical |
| Sudden change | Robust z-score of consecutive change ≥ 6; ≥ 10 (gap ≤ 300 s) | Warning; critical |
| Temperature outside sensor range | Below −40 °C or above 80 °C | Critical |
| ADC saturation | Gas value 4095 | Warning |
| Rejected reading | Value rejected by ingest | Warning; critical from the fifth occurrence (as for other out-of-range findings) |
| Stuck value | 60 identical temperature or humidity; 20 identical gas readings | Info; warning for gas |
| Missing value | 10 messages without temperature or humidity; 20 without gas | Warning |
| Stale device | No reading for 10 minutes (stops after 7 days) | Warning |

The robust score is `(value − median) / max(1.4826 × MAD, floor)`. The baseline uses 7 days, excludes the latest 30 minutes, needs 200 samples, and uses an hour-of-day baseline (UTC) where at least 30 samples exist. Without enough history, the system makes no statistical judgement.

> **Unusual-activity detector.** The function `unusualActivity` and the anomaly kind `UNUSUAL_ACTIVITY` exist, and the **synthetic evaluator** uses them. The **live scanner does not call this detector**. It must not be presented as a live feature.

### 9.3.2 Isolation Forest

**Algorithm.** A Java implementation of Isolation Forest (Liu, Ting and Zhou, 2008), with a fixed seed for reproducibility.

**Features.** Readings are resampled to minute frames and turned into 30 engineered features: seven per temperature, humidity and gas (deviation from the hourly normal and recent mean, rolling variation, rate of change, rolling-median deviation, repeated values and missing share), plus reporting gap, motion, time features and two sensor relationships. There is one forest for each of four feature groups.

**Real-data training.** It needs at least 2880 usable minutes over 3 days, uses a chronological 70/15/15 split with one-hour embargoes, and selects a threshold within an alarm budget (default 1 alarm per day). Real data has no labels, so **precision and recall are not claimed for real data**. A model whose later alarm rate is too high is marked low quality and not used.

> **Default state.** `app.ml.forest.real-training-enabled` is **false**. In a default installation without a previously trained model, the Isolation Forest therefore does **not** score live data. A manual training request is rejected. The test configuration enables it to exercise the pipeline.

**Output.** A `MULTIVARIATE_OUTLIER` anomaly with score, threshold, most unusual features and, where applicable, an expected range. It can add findings but cannot remove rule findings.

### 9.3.3 Evaluation on labelled synthetic data

The repository's benchmark tool (`AnomalyBenchmarkCli`) was run on the verification date with its default arguments (generator `synth-2`, dataset seed 42, forest seed 42, 30 days). Settings were selected on validation from 80 candidates (100 trees, subsample 256, 0.99 quantile, 2 consecutive minutes), and the test period was scored once.

**Table 18. Anomaly benchmark on synthetic data** (test period)

| Detector | Precision | Recall | F1 | False alarms per hour | Anomaly windows detected |
|---|---|---|---|---|---|
| Rules | 0.640 | 0.688 | 0.663 | 0.153 | 9 of 9 |
| Isolation Forest alone | 0.844 | 0.098 | 0.176 | 0.077 | 7 of 9 |
| Rules and Isolation Forest combined | 0.639 | 0.688 | 0.662 | 0.164 | 9 of 9 |

**Interpretation.** In this run, **adding the Isolation Forest did not improve detection**. Recall was unchanged, and the combination had one more false-positive minute and one more false-alarm episode than the rules alone. Used alone, the forest found only a small share of anomalous minutes. In addition, the benchmark's rule set includes the unusual-activity detector that the live scanner does not run, so the "rules" figures **overstate** live coverage for unusual motion. Each anomaly type has only one test window.

**Backend integration.** Findings are stored in `ml_anomalies`, shown in the web application, usable by the assistant, reports and recommendations, and optionally emailed.

**Testing.** `AnomalyDetectorsTest`, `AnomalyFeaturesTest`, `IsolationForestTest`, `AnomalyBenchmarkTest`, `MlAnomalyTests` and `IsolationForestPipelineTests`. One pipeline test failed once and passed on rerun (Section 12.2).

## 9.4 Retrieval-augmented assistant

**Problem.** Answer questions about the user's own devices and history.

**Design principle.** Numerical results come from SQL queries. Explanatory text comes from retrieval.

**Input data.** The user's question, up to 6 earlier answered turns, tool results and retrieved chunks.

**Figure 13. RAG retrieval and response flow**

```mermaid
flowchart TB
    q["User question"] --> v["Validate and rate limit"]
    v --> g["Check active gas incidents<br/>fixed safety notice"]
    g --> p["QueryPlanner selects obvious tools"]
    p --> t["Owner-scoped SQL tools"]
    t --> idx["Refresh help text and live facts"]
    idx --> vs["Vector search"]
    idx --> ks["Keyword candidates and BM25"]
    vs --> f["Reciprocal-rank fusion and boosts, top 6"]
    ks --> f
    f --> ctx["Numbered, delimited context<br/>about 10 000 characters"]
    t --> ctx
    ctx --> has{"Model configured and reachable?"}
    has -- yes --> m["Ollama with allow-listed tools"]
    m --> chk["Citation and number check"]
    chk --> a["Answer with sources and warnings"]
    has -- no --> d["Answer built from query results"]
```

### 9.4.1 Document ingestion

| Source | Content | When |
|---|---|---|
| Shared help | Six Markdown files in `assistant/knowledge` | First use and after an embedding-model change |
| Live facts | Device status, sensor history, anomalies, automation and ML facts built from the database | Before an answer, at most every 10 s per user; unchanged text is not embedded again |
| User notes | Plain text added by the user | When added |

The system does not import PDF or other document files.

### 9.4.2 Preprocessing and chunking

Text is cleaned. Help files are split by heading. All text is then split into chunks of about 600 characters with about 80 characters of overlap, preferring paragraph, line and sentence boundaries.

### 9.4.3 Embeddings

- **Default `local-hash-256-v1`:** feature hashing of words and word pairs into 256 dimensions, with simple stemming and a small synonym table, normalised to unit length. It matches **vocabulary, not meaning**.
- **Optional:** an OpenAI-compatible `/embeddings` service. The setting is named `openai`, but the address can point to a local server.

### 9.4.4 Vector storage and retrieval

Chunks are stored in `rag_chunks` (Section 8.6). Retrieval combines vector search with a minimum cosine score of 0.12, and keyword candidates ranked with BM25 (k1 = 1.2, b = 0.75). The lists are merged with reciprocal-rank fusion (k = 60), with small boosts for a named device. Questions about readings place device-status chunks first. Every search is restricted to the user's chunks and shared help.

### 9.4.5 Tools

Fifteen tools are on the allow-list: `get_current_readings`, `get_sensor_statistics`, `get_sensor_trend`, `compare_periods`, `get_motion_activity`, `get_device_status`, `get_anomalies`, `get_automation_history`, `get_security_events`, `get_gas_incidents`, `get_command_history`, `get_system_health`, `search_knowledge`, `create_report` and `propose_device_command`.

Arguments are validated, and devices resolve only among the user's devices. There is no free SQL tool. `create_report` stores a report; `propose_device_command` sends nothing. The model can use at most 3 tool rounds and 6 calls.

### 9.4.6 Context construction and generation

Fixed instructions form the system message. Retrieved text and tool results are numbered data inside delimiters that include a random per-request token; characters that could close the block are neutralised. The Ollama request disables token streaming and "thinking", and sets context size, output limit (700 tokens) and temperature (0.2). Chat work has a 100 s model deadline within a 110 s response limit.

### 9.4.7 Output and safeguards

- The grounding check removes citations to non-existent sources and warns about numbers that do not appear in the sources.
- An active gas incident produces a fixed notice that the model does not write.
- Proposed device commands need confirmation; proposed rules need approval and are validated again.
- Without a model, or after model failure, the answer is built from query results and labelled.

**Limitations.** The grounding check cannot prove that a statement is true; for example, it cannot detect a correct number with the wrong label. The prompt-injection defences reduce risk but are not a guarantee. The query planner understands limited English. The quality of the local model has **not been systematically evaluated**, and no live model call was made during this documentation review.

**Testing.** Unit and integration tests cover chunking, the local embedder, ranking, prompts, tools, the grounding check, the Ollama client (against a stub server), ownership, history, fallbacks and the confirmation flow. Chat tests use a scripted fake model, so they verify application behaviour, **not model quality**.

---

# Chapter 10: Frontend Implementation

## 10.1 Application structure

| Location | Content |
|---|---|
| `src/App.tsx` | Routing and the authentication guard |
| `src/api.ts`, `src/predictive.ts` | Typed API clients |
| `src/auth.tsx` | Authentication context |
| `src/pages/` | Route pages |
| `src/components/` | Feature panels and polling hooks |
| `src/ui/` | Charts, toasts, theme, Markdown rendering |
| `src/voice/` | Typed command recognition and read-aloud |

**Table 19. Frontend routes**

| Route | Page | Main content |
|---|---|---|
| `/login`, `/register` | Authentication | Forms with field errors |
| `/` | Dashboard | Presence, metric cards, trends, devices, security overview |
| `/devices` | Devices | Pairing, rename, disown, readings, LED controls, command status |
| `/automation` | Automation | Rule builder, templates, rule history |
| `/security` | Security | Modes, settings, alerts and history |
| `/insights` | ML Insights | Anomalies, connectivity, recommendations, model and benchmark panels |
| `/predictive` | Predictive Demo | Simulation, live mode, evaluation, decision log |
| `/assistant` | Assistant | Chat, sources, charts, notes, confirmation cards |
| `/reports` | Reports | Create, view, download and delete reports |
| `/diagnostics` | System Diagnostics | System status, sensor readings, twins, gas and anomaly email panels |

## 10.2 Authentication interface

The token is stored in `localStorage`. At start-up the application verifies it with `/api/auth/me`. A 401 response on a protected request signs the user out.

## 10.3 Dashboard and sensor monitoring

Device data is polled every 5 s, or every 1 s while a command is open. Ages are updated every second between requests. Missing values are shown as "no reading", not zero, and old values are marked stale. Trend charts show gaps.

## 10.4 Device management and controls

Controls are built from the server's output list. The manual device page **hides the gas LED control**; the API still permits `auto` and `on` for it. Controls are disabled for offline devices. Success is shown only after acknowledgement.

## 10.5 Automation, analytics and assistant

- The rule builder mirrors server validation and shows server field errors.
- Charts are custom React and SVG components.
- The assistant shows progress through server-sent events and falls back to a normal request only if streaming is unavailable.
- Recognised typed LED commands become confirmation cards.
- **Read aloud** uses the browser's speech synthesis. **There is no speech-recognition (voice input) code.**

## 10.6 API integration, loading and error states

One request helper adds the token and converts error responses to a typed error. A polling hook keeps the last good data when a refresh fails. A panel error boundary stops one failed panel from blanking the page. Pages include loading, empty and error states. A light and a dark theme are provided.

## 10.7 Screenshots

The repository contains **no application screenshots**; its image assets are logos and icons. No screenshots are therefore included.

---

# Chapter 11: Security

## 11.1 Authentication flows

**Figure 14. User authentication flow**

```mermaid
sequenceDiagram
    participant B as Browser
    participant A as Auth API
    participant D as PostgreSQL

    B->>A: POST login with username and password
    A->>D: find user
    A->>A: BCrypt comparison, dummy hash if user unknown
    alt credentials valid
        A-->>B: signed JWT with expiry
        B->>A: request with Authorization Bearer token
        A->>A: verify signature, time claims and issuer
        A->>D: owner-scoped query
        A-->>B: data
    else invalid
        A-->>B: 401 with a general message
    end
```

**Figure 15. Device pairing and authentication flow**

```mermaid
sequenceDiagram
    participant U as Owner
    participant W as Web app
    participant A as Backend
    participant M as Mosquitto
    participant E as ESP32

    U->>W: add device
    W->>A: request pairing code with user JWT
    A-->>W: one-time code, 10 minutes
    U->>E: type code on the serial console
    E->>A: POST pair with code and hardware ID
    A->>A: consume code and create credential
    A->>M: create device account and role
    A-->>E: credential, once
    E->>E: store in flash
    E->>M: MQTT connect with ID and credential
    M-->>E: accepted, limited to own topics
```

## 11.2 Verified controls

"Verified" here means confirmed by reading the code and configuration; many controls also have automated tests. It does **not** mean that a security audit or penetration test was performed.

**Table 20. Verified security controls**

| Area | Control |
|---|---|
| Passwords | BCrypt hashing; 8–72 characters; same error and a dummy comparison for unknown users |
| User tokens | HS256; secret of at least 32 characters enforced; expiry and issuer checked; stateless |
| Pairing codes | 8 characters from a 31-character alphabet (about 39.6 bits) with a secure random generator; SHA-256 hash stored; single use; 10 minutes; failed-attempt limit |
| Device credentials | 256-bit random; SHA-256 hash stored; constant-time comparison for HTTP device authentication; returned once |
| Separation | Separate security chains for users and devices |
| Authorisation | Owner from token; ownership checks in services; foreign resources return 404 |
| MQTT | Anonymous access disabled; per-device accounts; publish and subscribe ACLs limited to own topics; only the backend publishes commands |
| Revocation | Disown disables and deletes the broker account |
| Input validation | Bean validation, telemetry range checks, allow-listed commands and rules, bounded sizes |
| Injection | Parameterised queries; rules contain no code or expressions |
| Assistant | Owner-scoped retrieval, delimited untrusted data, tool allow-list, confirmation for actions |
| Secrets | `.env` and `secrets.h` are git-ignored; placeholders in examples; mail errors are stored without raw secrets |
| Containers | Backend container runs as a non-root user |

Cross-site request forgery protection is disabled because the API uses bearer tokens in headers and no authentication cookies.

## 11.3 Secure communication

**The supplied deployment does not encrypt browser, API, pairing or MQTT traffic.** Passwords, tokens, the pairing code, the issued device credential and all telemetry can be read by an observer on the same network path. Only the optional SMTP (STARTTLS) and Brevo (HTTPS) connections are encrypted.

## 11.4 Limitations

**Table 21. Security limitations**

| Limitation | Consequence | Recommended improvement |
|---|---|---|
| No TLS for HTTP or MQTT | Interception and modification | HTTPS and MQTTS with certificate validation |
| Token in `localStorage` | Exposed to injected scripts | Secure, HTTP-only cookie design with CSRF protection |
| No refresh or server-side revocation | A stolen token works until expiry | Short tokens with revocable refresh |
| No login rate limit or lockout | Password guessing | Add throttling |
| No email verification, password reset or multi-factor authentication | Weak account assurance; alerts can go to an unverified address | Add these flows |
| Open registration and no roles | Anyone who can reach the API can register; **any user can retrain or regenerate the shared predictive model** | Add roles and restrict registration |
| In-memory rate limits | Reset on restart; not shared between instances | Shared limiter |
| Pairing limiter uses the connection's remote address | Behind a proxy or container gateway, clients may share one limit | Trusted forwarded-address handling |
| Database and broker ports published | Reachable according to host firewall rules | Bind to loopback or remove the database port |
| NVS flash not encrypted; no secure boot configured | Physical access can expose the Wi-Fi password and device credential | ESP32 flash encryption and secure boot |
| Hardware ID is not proof of possession | A disowned ID can be registered again by any holder of a valid code | Per-device manufacturing key |
| No documented security audit, penetration test or dependency scan | Unknown vulnerabilities | Perform and record them |

## 11.5 Privacy

Motion and environmental history can reveal household routines. Telemetry has no automatic retention limit. Data stays on the host with the default local embedder and Ollama. An external embedding service or email provider receives the text sent to it. Alert emails contain home-event information. The web page requests fonts from a public font service.

---

# Chapter 12: Testing and Validation

## 12.1 Results on the verification date

**Table 22. Verification results** (29 November 2026, Windows development computer)

| Check | Result |
|---|---|
| Backend `mvnw test`, full run | **577 tests in 58 classes: 575 passed, 2 failed, 0 errors, 0 skipped** (build failed because of the 2 failures) |
| Rerun of the two affected classes (10 tests) | 9 passed, 1 failed |
| Frontend `npm test` (Vitest) | **99 of 99 passed** in 16 files |
| Frontend type check (`tsc -b`) and production build | Passed |
| Frontend lint (oxlint) | Completed with 1 warning (a fast-refresh export rule in `auth.tsx`) |
| Firmware `logic_test.cpp` | **10 647 checks, 0 failures** (g++ 15.2.0, Linux container) |
| Firmware `command_test.cpp` | **312 checks, 0 failures** (same environment) |
| Firmware compile, classic ESP32 | Succeeded: 979 376 bytes of program storage (74 %), 50 304 bytes of global variables (15 %) |
| Firmware compile, ESP32-S3 | Succeeded: 965 233 bytes (73 %), 48 256 bytes (14 %) |
| Live database schema inspection (read-only) | 16 migrations successful; 27 application tables |

A "check" is one assertion; several are executed inside loops, so these counts are not numbers of test cases. The firmware compile used the committed source with the placeholder secrets file. It was not uploaded to a board.

## 12.2 Failing tests

**Test 1: reproducible on this date**

`PredictiveApiTests.simulationNeedsAuthenticationAndNeverPublishesACommand`

The test expected the decision `LIGHT_ON` and received `NO_ACTION`. It failed in both runs. It stops at that assertion, so its later checks did not run. The synthetic dataset and the simulated day depend on the current date. This is a *possible* cause that **has not been confirmed**.

**Test 2: intermittent**

`IsolationForestPipelineTests.detectionIsStoredShownReportedAndEmailedOnce`

The test expected one anomaly row and found two. It passed on rerun. It builds its data from the current time. The cause was not investigated.

No source or test code was changed.

## 12.3 Unit and integration testing

The 58 backend classes include 28 in the root test package (349 tests, mostly Spring Boot integration tests) and 30 in feature sub-packages (228 tests, mostly unit tests).

**Table 23. Backend tests by functional area**

| Area | Tests |
|---|---|
| Authentication, devices, telemetry, commands, twin and broker error handling | 92 |
| Automation engine, API, scheduling and condition evaluation | 59 |
| Security modes, alerts and email | 67 |
| Assistant and retrieval | 174 |
| ML, anomalies and synthetic data | 119 |
| Predictive occupancy and lighting engine | 29 |
| Reports and analytics | 16 |
| Recommendations, system status and application start-up | 21 |
| **Total** | **577** |

## 12.4 API testing

API behaviour is tested with Spring's mock MVC support, including authentication failures and cross-user access. Python scripts in `tests/e2e/` can test a disposable running stack with **simulated** devices over real MQTT. **They were not run in this review.** The 50-question assistant benchmark describes a cloud model provider that the current chat implementation no longer supports, so its past results do not describe the current system.

## 12.5 Database testing

Automated tests run the Flyway migrations on in-memory H2 in PostgreSQL mode, with Hibernate validation. **H2 is not PostgreSQL**: pgvector operators are not exercised by these tests.

## 12.6 ML testing

Tests cover logistic regression, metrics, trainers, detectors, features, the Isolation Forest, synthetic pipelines and the decision engine. These tests check software behaviour and results on generated data. They are **not evidence of accuracy in a real home**.

## 12.7 Frontend testing

Vitest runs in a simulated browser environment (jsdom) with mocked speech interfaces. No end-to-end browser test was run, and no cross-browser or accessibility audit is recorded.

## 12.8 Firmware validation

Host tests exercise telemetry JSON, pairing-code parsing, back-off, gas hysteresis, filtering, DHT22 decoding, LED safety, command validation and parsing. They do not exercise GPIO, ADC, Wi-Fi or MQTT on hardware.

## 12.9 Types of evidence

**Table 24. Types of validation evidence**

| Type | What was done | What it shows | What it does not show |
|---|---|---|---|
| Automated tests | Backend, frontend and firmware-logic tests | Logic behaves as tested | Behaviour on real hardware or networks |
| Software simulation | Synthetic data, simulation code and fake devices exercised by automated tests (the serial `ledtest` command was not run) | Pipeline behaviour with artificial input | Real sensor behaviour or real accuracy |
| Build verification | Firmware compile for two targets | The code builds | That it runs correctly on a board |
| Manual tests | Project documents describe manual live-stack checks from earlier development stages | Historical author-reported checks | **Not repeated or verified in this review** |
| Physical hardware validation | **No recorded results** | — | Sensor accuracy, wiring, power, Wi-Fi reliability, timing, end-to-end operation |

The project README states that the firmware had not been verified end to end on the physical board. Some source comments and a demonstration guide refer to board behaviour or live hardware use, but the repository holds **no test log, measurement or photograph** that confirms physical validation. This document therefore claims none. The README provides a hardware verification checklist that can be used to record such evidence.

---

# Chapter 13: Deployment and Execution

The complete procedure is in *SmartHomeAI_Setup_Guide.md*. This is a summary.

## 13.1 Prerequisites

Docker with Compose; JDK 21 or newer; Node.js 20 or newer; Arduino CLI with the ESP32 core, PubSubClient and ArduinoJson; optionally Ollama.

## 13.2 Repository setup and environment variables

```bash
git clone <repository-url> SmartHomeAI
cd SmartHomeAI
cp .env.example .env
```

Replace every placeholder password and the JWT secret (Appendix B).

## 13.3 Docker, database and broker setup

```bash
docker compose up -d --build
docker compose ps -a
```

Flyway creates the schema at backend start-up. A one-shot service initialises broker security. `docker compose down -v` **deletes all data and broker accounts**.

## 13.4 Backend and frontend execution (development)

```bash
docker compose up -d postgres mosquitto
cd backend  && ./mvnw spring-boot:run
cd frontend && npm install && npm run dev     # in a second terminal
```

## 13.5 Firmware configuration and flashing

```bash
cp firmware/smarthome_esp32s3/secrets.example.h firmware/smarthome_esp32s3/secrets.h
arduino-cli compile --fqbn esp32:esp32:esp32 firmware/smarthome_esp32s3
arduino-cli upload  --fqbn esp32:esp32:esp32 -p <SERIAL_PORT> firmware/smarthome_esp32s3
arduino-cli monitor -p <SERIAL_PORT> -c baudrate=115200
```

Then pair the device through the serial console.

## 13.6 Troubleshooting

| Symptom | Check |
|---|---|
| Backend cannot reach the broker | Container state; broker passwords against the existing volume |
| Pairing fails | Code expiry; backend address and port; firewall |
| MQTT authentication fails | Reset the node and pair again |
| Device offline | Wi-Fi, broker address, backend log for rejected messages |
| No gas reading | Wait 60 s; check analog wiring and power |

## 13.7 Deployment scope

The supplied Compose file is suitable for development and demonstration on a trusted network. It does **not** include TLS, a reverse proxy for public use, backups, monitoring, secret-management services or high availability. It should not be exposed to the internet without that work.

---

# Chapter 14: Results and Discussion

## 14.1 Implemented capabilities

**Table 25. Capability status**

| Capability | Software | Automated test evidence | Physical validation |
|---|---|---|---|
| Local sensing and LED logic | Implemented | Pure logic only | Not recorded |
| Pairing and ownership | Implemented | Yes | Not recorded |
| Telemetry ingest and presence | Implemented | Yes | Not recorded |
| LED commands and acknowledgement | Implemented | Yes | Not recorded |
| Automation | Implemented | Yes | Not recorded |
| Security modes and alerts | Implemented | Yes, with fake mail | Not recorded; real delivery not verified |
| Rule and statistical anomalies | Implemented | Yes | Not applicable to accuracy claims |
| Isolation Forest | Implemented; real training off by default | Yes, one intermittent failure | — |
| Occupancy prediction | Implemented; synthetic only | Yes, one failing API test | No real-world validation |
| Assistant | Implemented; model optional | Yes, scripted model and stubs | Model quality not evaluated |
| Reports | Implemented | Yes | — |
| Relay control | **Not implemented** | — | — |
| Voice input | **Not implemented** | — | — |

## 14.2 Observed behaviour and verified outcomes

The verified outcomes of this review are the build and test results in Chapter 12, the database inspection and the synthetic evaluations in Chapter 9. No physical-sensor behaviour, live broker end-to-end run, live language-model answer or email delivery was observed during this review.

## 14.3 Discussion

**Strengths of the design**

- Local gas indication is independent of the server and of remote commands.
- The command model separates "sent" from "confirmed" and records uncertainty.
- Missing data is carried as missing through telemetry, rules, anomaly checks and the interface.
- ML output cannot directly operate hardware: a separate engine decides, and live control must be armed.
- Evaluations report results that are unfavourable to the ML models, which supports honest assessment.

**Weaknesses shown by the evidence**

- Arrival models did not beat a simple baseline on synthetic data.
- The Isolation Forest added no measurable benefit in the benchmark run.
- Two tests are date- or time-sensitive or otherwise unstable.
- Hardware behaviour is not evidenced.
- The firmware LED gas threshold (600) and the backend email threshold (2500) differ by default.
- Parts of the repository README are outdated; for example, it contains conflicting statements about implemented features and older test counts. This document follows the source code.

## 14.4 Performance considerations

**No latency, throughput, load, memory-over-time or power benchmark was performed, and no figure is claimed.** Design factors that affect performance are: a 30 s telemetry interval with event-triggered messages; 5 s dashboard polling; exact vector search whose cost grows with corpus size; a single-threaded automation worker with a bounded queue; per-device periodic anomaly scans; and a local language model whose speed depends on the host.

## 14.5 Current limitations

1. Only two indicator LEDs can be controlled.
2. No recorded physical-hardware validation.
3. MQ-2 values are uncalibrated and not certified for safety.
4. No transport encryption and other gaps in Table 21.
5. Occupancy ML is synthetic only.
6. The live unusual-activity detector is not connected.
7. The default configuration does not train the Isolation Forest on real data.
8. In-memory live state limits the backend to a single instance.
9. No telemetry retention policy and no offline buffering on the node.
10. PIR motion is not proof of occupancy.
11. Telemetry is published at QoS 0, so individual messages can be lost.

---

# Chapter 15: Future Scope

**None of the items in this chapter is implemented.** Items that build on existing features say so.

| Area | Possible work |
|---|---|
| Hardware validation | Execute and record the verification checklist; calibrate sensors; add schematic and photographs |
| Additional sensors | Light level, door contact, air quality, energy metering |
| Actuators | Relay or smart-plug control, only with isolation, rated parts, safe default states and qualified electrical design |
| Automation | Nested condition groups, multi-device conditions, more actions (current engine: one flat AND/OR list) |
| ML quality | Consented, labelled real data; compare against baselines; calibration; drift monitoring; reconsider the baseline for arrivals; evaluate whether the Isolation Forest is worth keeping |
| Energy optimisation | Usage measurement and savings analysis, after actuators and metering exist |
| Mobile | Native or progressive web application and push notifications (the current application is a web interface) |
| Edge AI | Small on-device models after measuring memory and accuracy |
| Multi-home support | Homes, rooms, shared membership and roles |
| Security | TLS, MQTTS, roles, login throttling, flash encryption, secure boot, security testing |
| Cloud deployment | Managed database, secrets, backups, monitoring |
| Scalability | Shared state and limiters, message-consumer scaling, telemetry partitioning, ANN vector index when justified |
| Fault tolerance | Node-side buffering, QoS 1 publishing with another client library, broker and database redundancy, email retry policy |
| Testing | Fix date-sensitive tests with a controlled clock; PostgreSQL integration tests; browser and hardware-in-the-loop tests; continuous integration |

---

# Chapter 16: Conclusion

SmartHomeAI implements an end-to-end smart-home software stack: ESP32 firmware, an authenticated MQTT broker, a Spring Boot backend, PostgreSQL with pgvector and a React interface. Its practical value lies mainly in careful system behaviour: ownership through one-time pairing, per-device topic isolation, honest presence and command states, treatment of missing data, an audited rule engine and a gas indicator that remote control cannot disable.

The intelligence layer combines deterministic rules, robust statistics, classical machine learning implemented in Java and retrieval-assisted answers from an optional local model. These are clearly different techniques with different levels of evidence. Occupancy results apply to synthetic data only, arrival models did not outperform the baseline, and the Isolation Forest did not improve on rules in the benchmark run.

The automated evidence is substantial but not complete: 575 of 577 backend tests passed, with the exceptions described in Chapter 12; all frontend tests and firmware logic checks passed; and the firmware compiled. The system should be presented as an **engineering prototype**. It lacks recorded physical validation, transport encryption, appliance actuation and safety certification. Closing these gaps is the necessary next stage.

---

# Glossary

| Term | Meaning |
|---|---|
| ACL | Access control list; here, topic permissions in the broker |
| ADC | Analog-to-digital converter |
| BCrypt | Adaptive password-hashing function |
| BM25 | Keyword relevance ranking function |
| Brier score | Mean squared error of predicted probabilities; lower is better |
| Chunk | A short text segment stored for retrieval |
| DTO | Data transfer object |
| Embedding | Numeric vector that represents text |
| Embargo | A time gap between data splits that reduces leakage |
| F1 | Harmonic mean of precision and recall |
| Hysteresis | Different on and off thresholds that prevent rapid switching |
| Isolation Forest | Unsupervised method that isolates unusual points with random trees |
| JWT | JSON Web Token |
| LWT | Last Will and Testament; a message the broker sends if a client disappears |
| MAD | Median absolute deviation |
| MQTT | Lightweight publish/subscribe messaging protocol |
| NVS | Non-volatile storage on the ESP32 |
| PIR | Passive infrared |
| ppm | Parts per million; **not** produced by this system |
| QoS | MQTT delivery quality-of-service level |
| RAG | Retrieval-augmented generation |
| ROC-AUC | Area under the receiver operating characteristic curve |
| SSE | Server-sent events |
| Telemetry | Measurements sent by a device |

---

# References

Official technology documentation and one primary research paper. Links should be checked at the time of reading, because documentation moves and may describe newer versions than those used here.

1. Espressif Systems, ESP-IDF Programming Guide — <https://docs.espressif.com/projects/esp-idf/>
2. Espressif Systems, Arduino core for ESP32 — <https://docs.espressif.com/projects/arduino-esp32/>
3. Arduino CLI documentation — <https://arduino.github.io/arduino-cli/>
4. PubSubClient library — <https://pubsubclient.knolleary.net/>
5. ArduinoJson documentation — <https://arduinojson.org/>
6. OASIS, MQTT Version 3.1.1 — <https://docs.oasis-open.org/mqtt/mqtt/v3.1.1/mqtt-v3.1.1.html>
7. Eclipse Mosquitto documentation, including Dynamic Security — <https://mosquitto.org/documentation/>
8. Eclipse Paho Java client — <https://eclipse.dev/paho/>
9. Spring Boot reference — <https://docs.spring.io/spring-boot/>
10. Spring Security reference — <https://docs.spring.io/spring-security/reference/>
11. IETF RFC 7519, JSON Web Token — <https://www.rfc-editor.org/rfc/rfc7519>
12. PostgreSQL documentation — <https://www.postgresql.org/docs/>
13. pgvector — <https://github.com/pgvector/pgvector>
14. Flyway documentation — <https://documentation.red-gate.com/flyway>
15. React documentation — <https://react.dev/>
16. TypeScript documentation — <https://www.typescriptlang.org/docs/>
17. Vite documentation — <https://vite.dev/>
18. Tailwind CSS documentation — <https://tailwindcss.com/docs>
19. Docker Compose documentation — <https://docs.docker.com/compose/>
20. Ollama API documentation — <https://github.com/ollama/ollama/blob/main/docs/api.md>
21. F. T. Liu, K. M. Ting and Z.-H. Zhou, "Isolation Forest," *Proc. 8th IEEE International Conference on Data Mining*, 2008.

---

# Appendix A: Important APIs

| Purpose | Request |
|---|---|
| Health | `GET /api/health` |
| Register / sign in | `POST /api/auth/register`, `POST /api/auth/login` |
| Create pairing code | `POST /api/devices/pairing-codes` |
| Device pairing | `POST /api/device/pair` |
| Devices and readings | `GET /api/devices`, `GET /api/devices/{id}/telemetry` |
| Commands | `POST /api/devices/{id}/commands` |
| Rules | `GET`, `POST /api/automations` |
| Security mode | `PUT /api/security/mode` |
| Anomalies | `GET /api/devices/{id}/ml/anomalies` |
| Prediction simulation | `GET`, `POST /api/predictive/simulation` |
| Assistant | `POST /api/assistant/chat`, `POST /api/assistant/chat/stream` |
| Reports | `POST /api/reports`, `GET /api/reports/{id}/pdf` |
| System status | `GET /api/system/status` |

# Appendix B: Configuration examples

All values are placeholders.

```dotenv
POSTGRES_DB=smarthome
POSTGRES_USER=smarthome
POSTGRES_PASSWORD=<strong-database-password>
MQTT_ADMIN_USER=smarthome-admin
MQTT_ADMIN_PASSWORD=<strong-broker-admin-password>
MQTT_BACKEND_USER=smarthome-backend
MQTT_BACKEND_PASSWORD=<strong-broker-backend-password>
JWT_SECRET=<random-string-of-at-least-32-characters>
JWT_EXPIRATION_MINUTES=60
CORS_ALLOWED_ORIGINS=http://localhost:5173
LLM_PROVIDER=ollama
OLLAMA_MODEL=<model-tag>
EMBEDDING_PROVIDER=local
```

```cpp
#define WIFI_SSID        "<wifi-name>"
#define WIFI_PASSWORD    "<wifi-password>"
#define API_BASE_URL     "http://<HOST_LAN_IP>:<BACKEND_PORT>"
#define MQTT_HOST        "<HOST_LAN_IP>"
#define MQTT_BROKER_PORT 1883
```

# Appendix C: Project structure

```text
SmartHomeAI/
├── backend/                    Spring Boot application (Maven)
│   ├── src/main/java/com/smarthome/
│   ├── src/main/resources/     configuration, help text, Flyway migrations
│   └── src/test/               automated tests
├── frontend/                   React, TypeScript, Vite
│   └── src/                    pages, components, ui, voice, tests
├── firmware/
│   ├── smarthome_esp32s3/      Arduino sketch (default: classic ESP32)
│   └── tests/                  host-side C++ tests
├── infra/
│   ├── mosquitto/              broker configuration
│   └── postgres/init/          pgvector initialisation
├── tests/e2e/                  live-stack scripts (simulated devices)
├── docs/public-documentation/  this documentation set
├── docker-compose.yml
├── .env.example
└── README.md
```
