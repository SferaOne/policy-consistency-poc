# policy-consistency-poc

Proof of concept, демонстрирующий согласованность write-модели полиса и read-проекции через transactional outbox, NATS JetStream и мост в Temporal. Проект показывает, как данные, принадлежащие внешним системам (Customer Profile Service, Insurance Object Service), выносятся из БД полиса, а проекция строится асинхронно и подтверждается сигналом в Temporal.

Репозиторий содержит два Spring Boot приложения и общий модуль:

| Модуль | Назначение | Порт |
|---|---|---|
| `shared` | Общие события, имена subjects и топология JetStream-стримов | — |
| `write-service` | Write-модель полиса, outbox, обработка внешних резолюций, мост projection-ready → Temporal | 8080 |
| `projector-service` | Построение read-проекции из write-модели, публикация `policy.projection.ready` | 8081 |

## Что демонстрирует проект

- Асинхронная проекция: полис создаётся в состоянии `TRANSIT` и становится `READY` только после успешного построения проекции.
- Transactional outbox: событие пишется в БД в одной транзакции с изменением состояния, а публикуется отдельным планировщиком.
- Разделение владения данными: неизменяемые значения полиса хранятся локально, а PII и мастер-данные объектов отправляются во внешние системы, в полисе остаётся только внешняя ссылка (`targetSystem` + `targetId`).
- Ожидание внешних резолюций: `policy.projection.requested` публикуется только когда все внешние запросы версии полиса перешли в `RESOLVED`.
- Мост в Temporal: переход в `READY` и постановка сигнала `policy_projection_ready` выполняются в одной транзакции, отправка сигнала — через отдельный outbox.
- Идемпотентность: дедупликация через `messageId` в JetStream, `dedupe_key` в `temporal_signal_outbox` и проверки статуса запроса.

## Архитектура

```mermaid
flowchart LR
    Client[Клиент] -->|POST /api/policies| W[write-service :8080]
    W -->|outbox: cps.party.create.requested| NATS[(NATS JetStream)]
    W -->|outbox: insurance-object.create.requested| NATS
    CPS[Customer Profile Service] -->|cps.party.resolved| NATS
    IOS[Insurance Object Service] -->|insurance-object.resolved| NATS
    NATS -->|resolved| W
    W -->|outbox: policy.projection.requested| NATS
    NATS -->|policy.projection.requested| P[projector-service :8081]
    P -->|read relations| WDB[(Write DB)]
    P -->|write projection| RDB[(Projection DB)]
    P -->|policy.projection.ready| NATS
    NATS -->|policy.projection.ready| W
    W -->|signal policy_projection_ready| T[Temporal]
    Client -->|GET /api/projections/{id}| P
```

Сервис `projector-service` читает write-модель напрямую из БД (`app.write-db.*`), а не через API write-service.

## Поток обработки

1. `POST /api/policies` или `POST /api/policies/resolved` создаёт запись `reason`, полис в состоянии `TRANSIT` и связи (`relation`).
2. Для внешних связей создаётся `external_relation_request` в статусе `PENDING` и событие в `outbox`.
3. `OutboxPublisher` раз в `app.outbox.poll-ms` публикует события из `outbox` в JetStream и помечает их `SENT`.
4. Консьюмеры `cps.party.resolved` и `insurance-object.resolved` создают внешнюю связь, помечают запрос `RESOLVED` и, если у версии полиса не осталось `PENDING`-запросов, кладут в `outbox` событие `policy.projection.requested`.
5. `ProjectionConsumer` в projector-service перестраивает проекцию из активных связей write-модели и публикует `policy.projection.ready`.
6. `ReadyConsumer` в write-service переводит полис в `READY` и вставляет запись в `temporal_signal_outbox`.
7. `TemporalSignalOutboxPublisher` отправляет сигнал `policy_projection_ready` в workflow с id `TEMPORAL_WORKFLOW_ID_PREFIX + policyId` и payload `{policy_id, version}`.
8. `Reconciler` в projector-service периодически повторно публикует `policy.projection.ready` для всех проекций (at-least-once).

Состояния полиса: `TRANSIT` → `READY`. Корректировки разрешены только из `READY` и снова переводят полис в `TRANSIT` с новой версией.

## Требования

- JDK 21.
- PostgreSQL с двумя базами (write и projection).
- NATS Server с включённым JetStream.
- Temporal (опционально; без него запись в `temporal_signal_outbox` остаётся в статусе `NEW`).
- Python 3 и `faker`, `requests` — только для скриптов нагрузки.

Gradle поставляется через wrapper (Gradle 9.3.0).

## Конфигурация

### write-service

| Переменная | Значение по умолчанию | Назначение |
|---|---|---|
| `WRITE_DB_URL` | `jdbc:postgresql://172.18.0.1:7678/policy_v4_wm` | Подключение к write-БД |
| `WRITE_DB_USER` | `postgres` | Пользователь write-БД |
| `WRITE_DB_PASSWORD` | `postgres` | Пароль write-БД |
| `NATS_URL` | `nats://172.20.0.1:4222` | Подключение к NATS |
| `TEMPORAL_TARGET` | `127.0.0.1:7233` | Адрес Temporal frontend |
| `TEMPORAL_NAMESPACE` | `default` | Namespace Temporal |
| `TEMPORAL_WORKFLOW_ID_PREFIX` | пусто | Префикс workflow id |
| `TEMPORAL_SIGNAL_POLL_MS` | `500` | Интервал отправки сигналов из outbox |

### projector-service

| Переменная | Значение по умолчанию | Назначение |
|---|---|---|
| `PROJECTION_DB_URL` | `jdbc:postgresql://172.18.0.1:7678/policy_v4_rm` | Подключение к projection-БД |
| `PROJECTION_DB_USER` | `postgres` | Пользователь projection-БД |
| `PROJECTION_DB_PASSWORD` | `postgres` | Пароль projection-БД |
| `WRITE_DB_URL` / `WRITE_DB_USER` / `WRITE_DB_PASSWORD` | как у write-service | Чтение write-модели |
| `NATS_URL` | `nats://172.20.0.1:4222` | Подключение к NATS |

Интервал сверки проекций задаётся в `application.yml` ключом `app.reconcile-ms` (5000 мс).

## Сборка и запуск

Сборка всех модулей:

```bash
./gradlew build
```

Запуск сервисов (в отдельных терминалах):

```bash
./gradlew :write-service:bootRun
./gradlew :projector-service:bootRun
```

Swagger UI:

- write-service: `http://localhost:8080/swagger-ui/index.html`
- projector-service: `http://localhost:8081/swagger-ui/index.html`

### Миграции БД

Flyway в обоих сервисах отключён (`spring.flyway.enabled: false`), поэтому SQL из `src/main/resources/db/migration` нужно применять самостоятельно, например:

```bash
psql "$WRITE_DB_URL" -f write-service/src/main/resources/db/migration/V1__write_model.sql
psql "$WRITE_DB_URL" -f write-service/src/main/resources/db/migration/V2__external_relations.sql
psql "$WRITE_DB_URL" -f write-service/src/main/resources/db/migration/V3__insurance_object_relations.sql
psql "$WRITE_DB_URL" -f write-service/src/main/resources/db/migration/V4__temporal_signal_outbox.sql
psql "$PROJECTION_DB_URL" -f projector-service/src/main/resources/db/migration/V1__projection.sql
```

## API

### write-service

| Метод и путь | Назначение |
|---|---|
| `POST /api/policies` | Создание полиса из канонического драфта с декомпозицией внешних данных |
| `POST /api/policies/resolved` | Создание полиса из уже разрешённых ссылок (без вызова CPS/IOS) |
| `POST /api/policies/{id}/corrections` | Корректировка полиса в состоянии `READY` |
| `GET /api/policies/{id}/status` | Текущее состояние, версия и время обновления |

Все `POST` возвращают `202 Accepted` с телом `{policyId, version, state}`.

#### `POST /api/policies`

Требует обязательный массив `__relations`. Каждый элемент задаёт тип связи и владельца данных:

```json
{
  "__relations": [
    {
      "type": "POLICY_HOLDER",
      "targetType": "CUSTOMER_PROFILE",
      "partyType": "PERSON",
      "value": {"fullName": "Иванов Иван Иванович", "birthDate": "1987-02-27"}
    },
    {
      "type": "INSURED_OBJECT",
      "targetType": "INSURANCE_OBJECT",
      "objectType": "VEHICLE",
      "value": {"vin": "3FA6P0HRXDR131487"}
    },
    {
      "type": "POLICY_TERMS",
      "value": {"premiumAmount": 10039.2}
    }
  ]
}
```

- `targetType=CUSTOMER_PROFILE` — payload отправляется в CPS, в полисе сохраняется внешняя ссылка.
- `targetType=INSURANCE_OBJECT` — payload отправляется в Insurance Object Service, в полисе сохраняется внешняя ссылка.
- `targetType` отсутствует или `IMMUTABLE_VALUE` — значение сохраняется локально как неизменяемое.

Внешние payload'ы вырезаются из аудита (`reason.payload`), чтобы PII и мастер-данные не попадали в БД полиса.

#### `POST /api/policies/resolved`

Строгий вариант: допускаются только `EXTERNAL` и `IMMUTABLE_VALUE`, внешние связи обязаны содержать `targetSystem` и `targetId` и не могут содержать `value`.

```json
{
  "policyId": "0199f8f8-4c5b-7a21-8b10-9b4c410ff001",
  "__relations": [
    {
      "type": "POLICY_HOLDER",
      "targetType": "EXTERNAL",
      "targetSystem": "CUSTOMER_PROFILE",
      "targetId": "0199f8f8-4c5b-7a21-8b10-9b4c410ff101"
    },
    {
      "type": "POLICY_TERMS",
      "targetType": "IMMUTABLE_VALUE",
      "value": {"premiumAmount": 10039.2}
    }
  ]
}
```

`policyId` опционален; для Temporal-оркестрации его следует передавать заранее, чтобы `workflowId == policyId`.

#### `POST /api/policies/{id}/corrections`

Тело — объект, где ключ — тип связи, значение — новое неизменяемое значение:

```json
{
  "POLICY_TERMS": {"premiumAmount": 12000.0}
}
```

Для каждого ключа текущая связь закрывается (`valid_to`), создаётся новая `IMMUTABLE_VALUE`-связь, версия увеличивается, полис переходит в `TRANSIT`. Если полис не в `READY`, возвращается `409 Conflict`.

### projector-service

| Метод и путь | Назначение |
|---|---|
| `GET /api/projections/{id}` | Проекция полиса (`policy_id`, `version`, `document`, `updated_at`) |

Документ проекции имеет вид:

```json
{
  "policyId": "0199f8f8-4c5b-7a21-8b10-9b4c410ff001",
  "version": 1,
  "POLICY_HOLDER": {
    "targetType": "EXTERNAL",
    "targetSystem": "CUSTOMER_PROFILE",
    "targetId": "0199f8f8-4c5b-7a21-8b10-9b4c410ff101"
  },
  "POLICY_TERMS": {"premiumAmount": 10039.2}
}
```

Если по типу связи несколько значений, вместо объекта будет массив.

## События и стримы

События описаны в `shared/.../Events.java`, subjects — в `NatsSubjects.java`, стримы создаются автоматически при старте сервисов (`NatsTopology.java`).

| Стрим | Subjects | Назначение |
|---|---|---|
| `POLICY_CONSISTENCY` | `policy.projection.requested`, `policy.projection.ready` | Проекция и подтверждение готовности |
| `CUSTOMER_PROFILE_INTEGRATION` | `cps.party.create.requested`, `cps.party.resolved` | Интеграция с CPS |
| `INSURANCE_OBJECT_INTEGRATION` | `insurance-object.create.requested`, `insurance-object.resolved` | Интеграция с Insurance Object Service |

Основные события:

- `ProjectionRequested {eventId, policyId, version, occurredAt}`
- `ProjectionReady {eventId, policyId, version, occurredAt}`
- `PartyCreateRequested {requestId, policyId, relationType, partyType, attributes, occurredAt}`
- `PartyResolved {requestId, policyId, relationType, partyId, status, occurredAt}`
- `InsuranceObjectCreateRequested {requestId, policyId, relationType, objectType, data, occurredAt}`
- `InsuranceObjectResolved {requestId, policyId, relationType, objectId, status, occurredAt}`

## Модель данных

Write-БД:

- `reason` — аудит причин изменений.
- `policy` — текущая версия и состояние (`READY`/`TRANSIT`).
- `relation` — связи полиса; `valid_to is null` означает активную связь.
- `immutable_value` — неизменяемые значения, принадлежащие полису.
- `external_relation_request` — ожидающие/разрешённые внешние запросы.
- `outbox` — исходящие события.
- `temporal_signal_outbox` — сигналы Temporal.

Projection-БД:

- `policy_projection` — готовый JSON-документ проекции по `policy_id`.

## Скрипты нагрузки

Скрипты в `scripts/` обращаются к `http://localhost:8080` (write) и `http://localhost:8081` (projector).

| Скрипт | Назначение |
|---|---|
| `load_test_policies.py` | Генерирует 20 полисов разных линий (ОСАГО, КАСКО, ипотека, имущество, НС, КНС), ждёт `READY` и сверяет проекцию |
| `load_policy_with_cps.py` | Один полис ДМС с внешними связями в CPS |
| `load_policy_full_decomposition.py` | Один полис с полной декомпозицией (CPS + Insurance Object) |
| `load_collective_dms.py` | Коллективный ДМС с проверкой рисков по возрасту застрахованных |

Пример запуска:

```bash
pip install faker requests
python3 scripts/load_test_policies.py
```

Результаты сохраняются рядом со скриптами: `generated-policies.json`, `load-report.json`, `collective-dms.report.json`.

Замечание: часть скриптов (`load_policy_with_cps.py`, `load_collective_dms.py`) запрашивает `GET /api/policies/{id}`, тогда как сервис предоставляет `GET /api/policies/{id}/status`.

## Известные ограничения

- `PolicyCommandService.create()` — переходная реализация: оркестрация декомпозиции всё ещё выполняется в «толстом» методе, а не в Temporal.
- `CreatePolicyWorkflow` и его activities в репозитории отсутствуют. Не реализованы activities извлечения данных из драфта, разрешения ссылок и мост статуса оплаты в Temporal.
- `projector-service` читает write-БД напрямую, что связывает сервисы общей схемой БД.
- При расхождении версии события и текущей версии в write-БД проекция не строится, сообщение переотправляется до `maxDeliver`.
- Без доступного Temporal сигналы остаются в `temporal_signal_outbox` со статусом `NEW` и повторяются планировщиком.

## Дополнительные документы

- [`BUSINESS_SCENARIO_INVENTORY.md`](BUSINESS_SCENARIO_INVENTORY.md) — готовность шагов `CreatePolicyWorkflow`.
- [`FULL_DRAFT_DECOMPOSITION.md`](FULL_DRAFT_DECOMPOSITION.md) — правила владения данными при декомпозиции драфта.
- [`RESOLVED_POLICY_AND_TEMPORAL_BRIDGE.md`](RESOLVED_POLICY_AND_TEMPORAL_BRIDGE.md) — контракт `/api/policies/resolved` и мост projection-ready → Temporal.
