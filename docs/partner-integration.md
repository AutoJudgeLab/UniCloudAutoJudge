# Интеграция с Екип 1 (Портал) и Екип 4 (Аналитика) — изходящи събития

**Статус (14.12.2026):** реализирано в API-то, **изключено по подразбиране** (`PARTNERS_ENABLED=false`).
Адресите, форматът и автентикацията трябва да се потвърдят с PM-ите на Екип 1 и 4. Това е нашето предложение за договор.

## Как работи

1. Студентът предава решение. Приемането не зависи от Екип 1 или 4: решението се записва с точен часови печат (вижте `submissions.md`).
2. Worker-ът оценява решението и резултатът се записва в PostgreSQL.
3. `PartnerDeliveryJob` (на всеки 5 s) добавя по един ред в `partner_deliveries` за всеки партньор и всяко завършено предаване.
   Ключът `UNIQUE (partner, submission_id)` гарантира, че една оценка не се изпраща като две различни събития.
4. Редът се изпраща с `POST`. Ако партньорът не отговаря, бави се (timeout 5 s) или връща 5xx/429, редът остава в базата
   и се опитва отново с експоненциално отлагане (5 s → 30 min). След 5 поредни неуспеха **circuit breaker**-ът се отваря
   за 30 s и спира заявките към този партньор. След това една пробна заявка решава дали да се затвори.
5. Когато партньорът се възстанови, натрупаните оценки се изпращат автоматично. Нищо не се губи, защото всичко е в PostgreSQL.

| Партньор (`partners.endpoints.<име>`) | `kind` | Какво се изпраща |
|---|---|---|
| `portal-grades` (Екип 1) | `GRADE` | Официална оценка, само за студенти, влезли през Portal (`issuer` + `subject`) |
| `analytics` (Екип 4) | `ANALYTICS` | Всеки оценен опит (успешен и неуспешен) с език, тестове, време и точки |

## HTTP договор (предложение)

```
POST <url>
Content-Type: application/json
Idempotency-Key: <UUID на доставката — един и същ при всеки повторен опит>
X-Judge-Event-Type: judge.grade.recorded.v1 | judge.submission.evaluated.v1
X-Judge-Signature: sha256=<hex HMAC-SHA256 на тялото със споделения секрет>
Authorization: Bearer <токен от партньора>   (до въвеждане на Portal token exchange)
```

Пример за `judge.submission.evaluated.v1`:

```json
{
  "eventId": "5e0c…", "eventType": "judge.submission.evaluated.v1", "source": "unicloud-judge",
  "submissionId": "…", "assignmentId": "…", "assignmentRevisionId": "…",
  "student": {"judgeUserId": "…", "issuer": "https://portal…", "subject": "…", "username": "…"},
  "verdict": "WRONG_ANSWER", "score": "40", "maximumScore": "100",
  "completedAt": "2026-12-14T21:59:58Z", "programmingLanguage": "JAVA",
  "passedTests": 2, "totalTests": 5, "executionTimeMs": 812,
  "submittedAt": "2026-12-14T21:59:50Z", "evaluationAttempts": 1
}
```

`judge.grade.recorded.v1` има същите общи полета (без език, тестове, време и `username`).

### Какво трябва да направи получателят

| Отговор | Значение за нас |
|---|---|
| `2xx` | доставено |
| `409` | вече имате този `Idempotency-Key`; приемаме го като доставено |
| `401/403` | грешни credentials; опитваме отново, отваря circuit-а; операторът трябва да го оправи |
| `400/422` | payload-ът е неприемлив; редът се маркира `abandoned` (виж replay по-долу) |
| `408/425/429/5xx`, timeout | опитваме отново по-късно |

* **Дедупликация:** пазете `Idempotency-Key` поне 7 дни. Ако срив стане между вашия 2xx и нашия commit, ще получите същия ключ отново.
* **Проверка на подписа:** изчислете `HMAC-SHA256(secret, raw body)` и сравнете с constant-time сравнение.
* **Ред:** доставките са at-least-once и не са строго подредени; използвайте `completedAt`.

## Конфигурация

```sh
PARTNERS_ENABLED=true
PARTNERS_SEND_COMPLETED_FROM=2026-12-15T00:00:00Z      # не изпращай старата история
PARTNER_PORTAL_GRADES_ENABLED=true
PARTNER_PORTAL_GRADES_URL=https://<portal>/api/grades/judge-events
PARTNER_PORTAL_GRADES_TOKEN=…   PARTNER_PORTAL_GRADES_HMAC_SECRET=…
PARTNER_ANALYTICS_ENABLED=true
PARTNER_ANALYTICS_URL=https://<analytics>/api/events
PARTNER_ANALYTICS_TOKEN=…       PARTNER_ANALYTICS_HMAC_SECRET=…
```

Метрики: `judge_partner_circuit_open{partner}`, `judge_partner_deliveries_pending{partner}`,
`judge_partner_deliveries_total{partner,outcome}`, `judge_partner_request_seconds{partner,outcome}`.
Повторно изпращане на изоставени доставки: `infrastructure/operations/replay-partner-deliveries.sql`.

## Какво остава

* Потвърждение на договора от Екип 1 и 4 и тест на живо (W2-A06, W2-A08).
* Проверка на записване в курс (enrollment) преди официална оценка (PROD-01): днес оценка се изпраща за всеки Portal студент.
* Входящи заявки от други модули с Portal token exchange (INT-01).
* Екип 2 (материали): няма код. Нужно е поле за външно ID и версия на материала в заданието, след договор.
