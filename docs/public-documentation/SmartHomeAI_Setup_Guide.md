# SmartHomeAI — Developer Setup and Execution Guide

This guide runs the system on one development computer, with an optional ESP32 board on the same local network. Every value shown as `<...>` is a placeholder.

> **Security warning.** The supplied configuration uses unencrypted HTTP and unencrypted MQTT. Use it only on a trusted private network. Do not expose any of its ports to the internet.

---

## 1. Prerequisites

| Tool | Version used by the project | Needed for |
|---|---|---|
| Docker with Docker Compose | Current release | Database, broker and optional full stack |
| JDK | 21 or newer | Running the backend outside Docker |
| Node.js and npm | 20 or newer (the Docker build uses Node 22) | Frontend development |
| Arduino CLI or Arduino IDE 2 | ESP32 core `esp32:esp32` 3.3.12 | Firmware |
| Arduino libraries | PubSubClient 2.8, ArduinoJson 7.4.3 | Firmware |
| C++17 compiler (optional) | Any | Firmware host tests |
| Ollama (optional) | Current release | Local language model for the assistant |

Maven is not required because the Maven wrapper (`mvnw`) is included. The ESP32 toolchain needs several gigabytes of disk space. On Windows, install it in a short path.

The firmware contains its own DHT22 driver, so no DHT sensor library is required.

---

## 2. Obtain the source and create the environment file

```bash
git clone <repository-url> SmartHomeAI
cd SmartHomeAI
cp .env.example .env          # Windows PowerShell: copy .env.example .env
```

`.env` and `firmware/**/secrets.h` are excluded from version control. Never commit them.

---

## 3. Environment variables

### 3.1 Required

```dotenv
POSTGRES_DB=smarthome
POSTGRES_USER=smarthome
POSTGRES_PASSWORD=<strong-database-password>

MQTT_ADMIN_USER=smarthome-admin
MQTT_ADMIN_PASSWORD=<strong-broker-admin-password>
MQTT_BACKEND_USER=smarthome-backend
MQTT_BACKEND_PASSWORD=<strong-broker-backend-password>

JWT_SECRET=<random-string-of-at-least-32-characters>
```

Generate a secret with one of these commands:

```bash
openssl rand -base64 48
```

```powershell
$b = New-Object byte[] 48
[Security.Cryptography.RandomNumberGenerator]::Create().GetBytes($b)
[Convert]::ToBase64String($b)
```

The backend refuses to start if `JWT_SECRET` is shorter than 32 characters.

### 3.2 Common optional settings

| Variable | Default | Purpose |
|---|---|---|
| `JWT_EXPIRATION_MINUTES` | `60` | Token lifetime |
| `CORS_ALLOWED_ORIGINS` | `http://localhost:5173` | Allowed browser origins |
| `POSTGRES_PORT` | `5432` | Published database port |
| `MQTT_PORT` | `1883` | Published broker port |
| `SERVER_PORT` | `8080` | Backend port when run outside Docker |
| `BACKEND_HOST_PORT` | `8082` | Published backend port under Compose |
| `FRONTEND_PORT` | `5174` | Published web port under Compose |
| `MQTT_ENABLED` | `true` | Run the API without a broker when `false` |
| `TELEMETRY_STALE_AFTER_SECONDS` | `90` | Silence after which a device is offline |
| `ML_TIME_ZONE` | `Asia/Kolkata` | Local time zone used by ML and the assistant |
| `LLM_PROVIDER` | `ollama` | `ollama` or `none` |
| `OLLAMA_MODEL` | blank in the application; `.env.example` sets `qwen3.5:4b` | Model tag shown by `ollama list` |
| `OLLAMA_BASE_URL` | `http://localhost:11434` | Ollama address (outside Docker) |
| `OLLAMA_DOCKER_BASE_URL` | `http://host.docker.internal:11434` | Ollama address seen from the backend container |
| `OLLAMA_TIMEOUT` | `120000` | Per-call limit in milliseconds |
| `OLLAMA_NUM_CTX` | `16384` | Context window in tokens |
| `EMBEDDING_PROVIDER` | `local` | `local` or `openai` (any compatible `/embeddings` endpoint) |

With `EMBEDDING_PROVIDER=openai` and no base URL, text is sent to the public OpenAI API. Set `EMBEDDING_BASE_URL` to keep data on your own host.

### 3.3 Optional email alerts

| Variable | Default | Purpose |
|---|---|---|
| `MAIL_PROVIDER` | `smtp` | `smtp` or `brevo` (HTTPS API) |
| `MAIL_USERNAME`, `MAIL_PASSWORD` | blank | SMTP account and application password |
| `BREVO_API_KEY` | blank | Brevo API key |
| `ALERT_MAIL_FROM` | blank | Sender address (required with Brevo) |
| `ALERT_GAS_THRESHOLD` | `2500` | Raw MQ-2 value that opens a gas incident |
| `ALERT_GAS_RECOVERY_MARGIN_PERCENT` | `15` | Hysteresis below the threshold |
| `ALERT_GAS_CONFIRM_READINGS` | `2` | Consecutive readings to open or close |
| `ALERT_DASHBOARD_URL` | `http://localhost:5174` | Link used in emails |

> **Threshold notice.** The backend email threshold (`2500`) is independent of the firmware LED threshold (`GAS_WARN_RAW = 600`). With the defaults, the LED can warn while no email is sent. Calibrate **both** values for your sensor.

Without mail settings, incidents are still recorded and are marked `SKIPPED`.

---

## 4. Option A — run the whole stack with Docker Compose

```bash
docker compose up -d --build
docker compose ps -a
```

Expected services: `postgres`, `mosquitto`, `backend` and `frontend` healthy, and `mosquitto-init` shown as `Exited (0)`.

| Component | Address (defaults) |
|---|---|
| Web application | `http://localhost:5174` |
| Backend health | `http://localhost:8082/api/health` |

The backend image is built with tests skipped. Run the tests separately ([section 9](#9-run-the-tests)).

---

## 5. Option B — development mode

### 5.1 Database and broker

```bash
docker compose up -d postgres mosquitto
```

**Database.** The image is `pgvector/pgvector:pg17`. On the first start of an empty volume, `infra/postgres/init/01-pgvector.sql` enables the `vector` extension. Flyway applies all migrations when the backend starts. Hibernate runs in `validate` mode and does not change the schema.

**Broker.** `mosquitto-init` creates the Dynamic Security file once. Anonymous access is disabled. At start-up the backend creates the `device` and `backend` roles and its own broker account. Device accounts are created during pairing.

### 5.2 Backend

```bash
cd backend
./mvnw spring-boot:run        # Windows: .\mvnw.cmd spring-boot:run
```

The backend reads `../.env`. Wait for the log message `MQTT ingest connected`.

### 5.3 Frontend

```bash
cd frontend
npm install
npm run dev
```

Open the address that Vite prints (usually `http://localhost:5173`). Vite proxies `/api` to a running backend on `SERVER_PORT` or `BACKEND_HOST_PORT`. Set `VITE_API_TARGET` to override this.

---

## 6. Local language model (optional)

```bash
ollama pull <model-tag>
ollama list
```

Set `OLLAMA_MODEL=<model-tag>` and restart the backend. The first reply after an idle period is slower while the model loads. With `LLM_PROVIDER=none`, the assistant returns answers assembled from database queries and labels them as such.

---

## 7. Firmware configuration and flashing

### 7.1 Wiring (classic ESP32 DevKit — default target)

| Signal | GPIO | ESP32-S3 alternative build |
|---|---|---|
| DHT22 data | 14 | 14 |
| PIR digital output | 26 | 5 |
| PIR indicator LED | 12 | 12 |
| MQ-2 analog output | 35 (ADC1) | 4 (ADC1) |
| Gas warning LED | 13 | 13 |

Read the electrical precautions in the *Technical Documentation*, Chapter 4, **before** you apply power. In particular, a 5 V MQ-2 analog output must not be connected directly to the ESP32.

GPIO12 is a boot-strapping pin on the classic ESP32. It must be low at reset, so do not add a pull-up to it.

### 7.2 Toolchain

```bash
arduino-cli config init
arduino-cli config add board_manager.additional_urls https://espressif.github.io/arduino-esp32/package_esp32_index.json
arduino-cli core update-index
arduino-cli core install esp32:esp32
arduino-cli lib install "PubSubClient" "ArduinoJson"
```

### 7.3 Secrets file

```bash
cp firmware/smarthome_esp32s3/secrets.example.h firmware/smarthome_esp32s3/secrets.h
```

```cpp
#define WIFI_SSID        "<wifi-name>"
#define WIFI_PASSWORD    "<wifi-password>"
#define API_BASE_URL     "http://<HOST_LAN_IP>:<BACKEND_PORT>"
#define MQTT_HOST        "<HOST_LAN_IP>"
#define MQTT_BROKER_PORT 1883
```

- Use the computer's local network address, not `localhost`.
- `<BACKEND_PORT>` is `8082` for the Compose backend and `8080` for a Maven or IDE backend (unless you changed them).
- The ESP32 supports 2.4 GHz Wi-Fi only.
- Allow inbound TCP for the backend and broker ports in the host firewall, for the private network profile only.
- The firmware file contains no MQTT password. The device receives its credential when it is paired.

### 7.4 Compile, upload and monitor

```bash
arduino-cli compile --fqbn esp32:esp32:esp32 firmware/smarthome_esp32s3
arduino-cli upload  --fqbn esp32:esp32:esp32 -p <SERIAL_PORT> firmware/smarthome_esp32s3
arduino-cli monitor -p <SERIAL_PORT> -c baudrate=115200
```

For an ESP32-S3, use `esp32:esp32:esp32s3` and the S3 pins. The folder name `smarthome_esp32s3` is historical; the default pin map targets the classic ESP32.

### 7.5 Pair the device

1. In the web application, open **Devices**, choose to add a device and give it a name.
2. Type the displayed code into the serial monitor (line ending: newline) within 10 minutes.
3. Look for `[pair] Success` and then `MQTT connected; announced online`.

| Serial command | Purpose |
|---|---|
| `<pairing code>` | Pair the device |
| `status` | Show sensor, network and output state |
| `reset` | Erase the stored credential |
| `gas` | Print real MQ-2 readings for 60 s |
| `ledtest` | Drive the warning logic with **simulated** gas values |
| `pir` | Log the PIR pin for 10 minutes |
| `help` | List commands |

---

## 8. Try the pipeline without hardware

Pair a virtual device with `POST /api/device/pair`, using a code from the web application. Then publish as that device from inside the broker container:

```bash
docker exec smarthome-mosquitto mosquitto_pub -q 1 -r -u <DEVICE_ID> -P <CREDENTIAL> \
  -t home/devices/<DEVICE_ID>/status -m '{"state":"online"}'

docker exec smarthome-mosquitto mosquitto_pub -q 1 -u <DEVICE_ID> -P <CREDENTIAL> \
  -t home/devices/<DEVICE_ID>/telemetry \
  -m '{"seq":1,"temperature":24.5,"humidity":55.2,"motion":true,"gasRaw":320}'
```

PowerShell needs different quoting for JSON passed to a native program (for example `'{\"state\":\"online\"}'` in Windows PowerShell 5.1).

A command-line password can remain in the shell history. Use disposable test devices and disown them afterwards. Results obtained this way are **software simulation**, not hardware validation.

---

## 9. Run the tests

```bash
cd backend  && ./mvnw test
cd frontend && npm test && npm run build && npm run lint
```

The backend tests use an in-memory H2 database and test doubles for the broker, mail and language model. They need no Docker services and no API key.

Firmware host tests:

```bash
cd firmware/tests
g++ -std=c++17 -I../smarthome_esp32s3 logic_test.cpp -o logic_test && ./logic_test
g++ -std=c++17 -I../smarthome_esp32s3 -I<ARDUINO_LIBRARIES>/ArduinoJson/src command_test.cpp -o command_test && ./command_test
```

The Python scripts in `tests/e2e/` target a **disposable** stack. Do not point them at data you want to keep. `assistant_benchmark.py` describes a cloud language model that the current backend no longer supports for chat.

Known test results, including a failing test, are listed in the *Technical Documentation*, Chapter 12.

---

## 10. Troubleshooting

| Symptom | Likely cause | Action |
|---|---|---|
| Compose stops with "Set ... in .env" | Required variable missing | Complete `.env` |
| Backend logs `MQTT not ready ... retrying` | Broker down, or password differs from the stored broker data | Check `docker compose ps -a` and the broker log |
| Changed broker admin password has no effect | The security file is created only once | See the volume warning below |
| `password authentication failed` | Another PostgreSQL uses the same port, or credentials changed after first start | Change `POSTGRES_PORT`, or restore the original credentials |
| Port already in use | Another service holds 5432, 8080 or 5173 | Change the port in `.env` |
| Pairing returns 503 | Broker unreachable | Start the broker; retry the same code |
| Serial shows HTTP code −1 during pairing | TCP connection to the backend failed | Read the probe message; check address, port, firewall and Wi-Fi client isolation |
| MQTT `rc=-2` | TCP connection to the broker failed | Check `MQTT_HOST`, the firewall and the published port |
| MQTT `rc=4` or `rc=5` | Credential rejected | Type `reset`, then pair again |
| Device stays "Never connected" | No valid live message received | Look for `Rejected MQTT message` in the backend log |
| No gas value for the first minute | MQ-2 warm-up (60 s) | Wait |
| Gas reads 0 continuously | MQ-2 analog output not connected or module unpowered | Check wiring and power |
| PIR ignored after power-on | PIR settling time (30 s) | Wait |
| Repeated `BROWNOUT` reset reason | Supply voltage sags | Use a better USB port, cable or supply |
| Assistant says no model is set | `OLLAMA_MODEL` blank or `LLM_PROVIDER=none` | Set the model and restart |
| Anomaly model training returns 400 | Real-data training is disabled by default | This is expected |

> **Volume warning.** `docker compose down -v` permanently deletes the database **and** all broker accounts. Every device must then be paired again. Back up any data you need first.
