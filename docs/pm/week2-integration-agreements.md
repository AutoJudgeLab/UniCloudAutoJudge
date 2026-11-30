# Week 2 — междуекипни договорки (PM)
**Статус:** предложени интерфейси и въпроси, не договорени API. 30.11.2026. Свързано #7. 
Бизнес източник: 02-week.html; [Week 2 spec](../product-spec-week2.md), [Week 1 agreements](week1-integration-agreements.md).

| Екип | Source of truth (предложение) | Обмен / минимални данни за договаряне | Статус |
|---|---|---|---|
| 1 Portal | Identity, enrollment, академично досие | Проверка на studentId + courseOfferingId, enrollment status/effectiveAt/version; официална оценка: gradeKey, studentId, courseOfferingId, assignmentId, score/maxScore, official grade или mapping, gradedAt, revision/version, eventId | SSO staging има; enrollment и grade write не са потвърдени |
| 2 Courseware | Публични условия, templates, учебни материали | courseOfferingId, externalAssignment/materialId, version, public URL, publication status, deadline ownership; mapping към Judge assignment/revision | Чака договор |
| 4 Analytics | Аналитика и ранно предупреждение; Judge е източник на attempt/result facts | eventId, schemaVersion, occurredAt UTC, attemptId, submissionId при наличност, pseudonymous student ref, course/assignment ID, outcome/reason, duration definition, points/maxPoints при наличност | Чака договор |

## Предложени правила
- Реални endpoints, schema и transport се определят от съответните SE; няма измислени URL. Съгласуваме version, ownership, authentication, authorization, error codes, acknowledgements, retry, дедупликация, retention и тестови акаунти.
- Portal: текущият Judge OIDC audience/SSO не е service-to-service договор; не споделяме session cookie, client secret или worker token. Сигурна идентичност и enrollment cache freshness, conditional acceptance при outage, reconciliation и отказ при незаписване; академично досие получава само одобрени официални резултати. Да се уточни избор на официална оценка при многократни опити, скала, correction version и права.
- Courseware: да се уточнят source of truth за deadline и test assets, публикация/отмяна, неизменни ревизии и cache invalidation; публично съдържание отделно от скрити тестове.
- Analytics: да се договори обхват на всеки опит (вкл. валидно идентифициран отказ, compile/runtime/timeout), кои данни могат да се изпращат за неавтентикирани опити без лични данни, и дали „време на работа“ означава execution/elapsed/learning time. Не измисляме измерена учебна активност от worker runtime. Липсващ score се маркира null, не 0. Никакъв source или hidden test payload.
- Delivery: стабилен eventId за retry, idempotent business effect и versioning при корекция, durable per-destination status, retry/DLQ/replay, наблюдение и съпоставка. Отказ на Analytics не блокира приемането. При отказ на Portal enrollment — условен запис само при валидна идентичност, без финална оценка до проверката. При recovery повторение и проверка за дубликати.

## Съвместни тестове за договаряне
T1: реален записан студент → submission → grade → видим запис в досие; незаписан студент отказан; Portal outage → conditional receipt → recovery и потвърждение/отказ; duplicate grade delivery.
T2: реално публикуван материал от Екип 2 → свързан assignment → cache hit → нова версия без изменение на стара оценка.
T4: успешен и неуспешен опит → реално получени analytics events; outage → durable pending → replay → dedup.
За всеки: owner от двете страни, URL/среда, schema version, тестови идентичности, дата, evidence. Всички са чакащи съгласуване. Live тестове не са изпълнени.

## Текст за изпращане до PM-ите
PM1: Моля потвърдете enrollment lookup, идентификатори, grade write/ack, service auth, правила при outage и duplicate/regrade; предложете технически контакт и общ тест.
PM2: Моля потвърдете идентификатори на course/material/assignment, версии, публикация, deadline ownership и публични URL/cache policy; предложете общо задание за тест.
PM4: Моля потвърдете attempt/result event schema, дефиниция на duration, privacy, delivery/ack/dedup и тестова среда; предложете общ outage/replay тест.
