# SmartHomeAI — Executive Summary

**AI-Powered Smart Home Automation and Intelligent Monitoring System**
For external reviewers · Verified against the source code on 29 November 2026

## Purpose

SmartHomeAI monitors a home environment, lets its owner control indicator outputs and automate responses, and helps the owner understand the stored data. It is designed to be honest about uncertainty: an old reading is marked stale, an unconfirmed command is not reported as done, and a missing value is never treated as zero.

## What was built

| Layer | Implementation |
|---|---|
| Sensor node | Classic ESP32 DevKit (optional ESP32-S3 build): DHT22, PIR, MQ-2, two indicator LEDs; C++ with Arduino and FreeRTOS |
| Messaging | MQTT (Eclipse Mosquitto) with one account and topic permissions per device |
| Backend | Java 21, Spring Boot 4.1.1, 79 REST mappings |
| Data | PostgreSQL 17, pgvector, 27 application tables, 16 Flyway migrations |
| Web application | React 19, TypeScript, Vite, Tailwind CSS |
| Deployment | Docker Compose; optional local language model through Ollama |

## Key engineering features

- **Local safety indication:** the gas warning LED works without any network, and remote control cannot turn it off.
- **Ownership:** one-time pairing codes and per-device credentials; stored only as hashes.
- **Reliable control:** commands expire, are acknowledged, ignore duplicates and can end as `UNKNOWN`.
- **Automation:** rules with priorities, cooldowns, schedules and an audit trail.
- **Monitoring:** security modes, gas incidents, optional email alerts, reports with PDF download.

## Intelligence: what kind, and how well supported

| Feature | Technique | Evidence and honest status |
|---|---|---|
| Anomaly detection | Rules and robust statistics on live data | Synthetic benchmark: precision 0.640, recall 0.688, all 9 test anomaly windows detected |
| Isolation Forest | Unsupervised ML, written in Java | **Did not improve on the rules** in that benchmark. Training on real data is disabled by default |
| Occupancy prediction | Logistic regression, random forest, gradient boosting | **Synthetic data only.** Presence beat a simple baseline (F1 0.996 vs 0.981); **arrival prediction did not beat the baseline overall** |
| Lighting decisions | Deterministic rule engine using the ML probabilities | Rules, not ML; live control must be armed by the user |
| Assistant | SQL tools, hybrid retrieval with pgvector, optional local model | Numbers come from the database; **model answer quality not systematically evaluated** |

The synthetic benchmark includes an unusual-motion detector that the live scanner does not run. No figure above is a claim of real-world accuracy.

## Verification performed on 29 November 2026

| Check | Result |
|---|---|
| Backend tests | **575 of 577 passed** in the full run. On rerun, one failure passed (intermittent) and one failed again (predictive simulation API test) |
| Frontend tests | 99 of 99 passed; type check and production build passed |
| Firmware logic tests (run on a computer) | 10 647 and 312 checks, no failures |
| Firmware compilation | Succeeded for classic ESP32 and ESP32-S3 |
| Physical hardware validation | **No recorded results.** Nothing is claimed |

## Limitations that matter

1. The system is an engineering prototype, **not a certified safety or alarm system**. MQ-2 readings are raw and uncalibrated (not ppm).
2. There is **no relay or appliance control**; the only outputs are two LEDs.
3. HTTP and MQTT are **not encrypted**; it is suitable only for a trusted local network.
4. There is no login throttling, no user roles and no token revocation; any signed-in user can retrain the shared predictive model.
5. With default settings, the LED gas threshold (raw 600) differs from the email threshold (raw 2500).
6. There is no Redis, FastAPI service, mobile application or voice input (answers can be read aloud).
7. No performance or load measurements were made.

## Recommended next steps

Record physical-hardware validation and sensor calibration; add TLS for HTTP and MQTT; reconcile the two gas thresholds; fix the unstable tests; and evaluate the ML features on consented real data against simple baselines.

## Practical value

The project demonstrates a complete IoT software stack and a disciplined approach to ownership, device-state truthfulness, safety boundaries and evaluation reporting. Its strongest results are in system engineering. Its predictive claims are deliberately limited to what synthetic evidence supports.

*Full detail: `SmartHomeAI_Technical_Documentation.md`.*
