# SmartHomeAI — Public Documentation

**AI-Powered Smart Home Automation and Intelligent Monitoring System**

This folder documents the project for examiners, faculty, technical reviewers, recruiters and developers. It describes the committed source as verified on **29 November 2026**.

## Documents

| Document | Read it for |
|---|---|
| [Executive Summary](SmartHomeAI_Executive_Summary.md) | A short overview, evidence and limitations |
| [Technical Documentation](SmartHomeAI_Technical_Documentation.md) | The complete 16-chapter report, glossary, references and appendices |
| [Architecture](SmartHomeAI_Architecture.md) | Structural views, data flows and design decisions |
| [API Reference](SmartHomeAI_API_Reference.md) | All REST endpoints and the MQTT contract |
| [Setup Guide](SmartHomeAI_Setup_Guide.md) | Installation, execution, flashing and troubleshooting |
| [Technical Documentation (PDF)](SmartHomeAI_Technical_Documentation.pdf) | Printable copy of the report |

## Suggested reading order

| Reader | Order |
|---|---|
| Examiner or faculty | Executive Summary → Technical Documentation (Chapters 9, 11, 12 and 14 in particular) |
| Technical reviewer | Architecture → Technical Documentation → API Reference |
| Recruiter | Executive Summary |
| Developer | Setup Guide → API Reference → Architecture |

## Reading notes

- Diagrams in the Markdown files use **Mermaid**. View them in a Markdown viewer that supports it. The PDF contains the rendered diagrams.
- All API values and configuration values in these files are illustrative or placeholders.
- Machine-learning results come from **synthetic data**.
- **No physical-hardware validation is claimed.**
- The documented board is the classic ESP32 DevKit; ESP32-S3 is a supported alternative build.
- Only two indicator LEDs are controllable. There is no relay support.
- Application source code, firmware, migrations and configuration were not changed to produce this documentation.

## Maintaining these documents

Update the documents when the code changes. In particular, re-check pins and thresholds (`firmware/smarthome_esp32s3/config.h`), controllers, Flyway migrations, dependency versions and test results. The PDF is generated from the Markdown file and must be regenerated after edits.

The repository's ignore rules exclude `*.pdf`, so the PDF is not tracked by version control unless it is added explicitly.
