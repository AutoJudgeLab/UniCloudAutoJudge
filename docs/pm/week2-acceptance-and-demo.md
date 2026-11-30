# Week 2 — PM приемане и демонстрация
**30.11.2026 | Статус:** план, всички сценарии NOT RUN; не е доказателство за изпълнение. [Spec](../product-spec-week2.md).

| ID | Сценарий | Критерий PASS / доказателство |
|---|---|---|
| W2-A01 | Durable restart | Предай валиден архив, оцени, запиши ID/hash/revision/points; принудителен рестарт на компоненти в тестова среда; сравни записите и продължи обработка. Няма липсващи потвърдени ID/оценки. |
| W2-A02 | Object storage | Архив, големи test assets и допустими compiler logs в private storage; metadata/points в DB; checksum, authorized access, отрицателен тест за чужди и hidden data; безопасно обработване на archive, лимити и retention. |
| W2-A03 | Public cache | Повторно отваряне на условия/шаблон/правила показва cache hit и намален origin load; обновена версия се вижда; private content не се кешира публично. |
| W2-A04 | Async receipt | Предаване на голям архив преди договорен deadline; трайно ID/timestamp преди оценяване; повторение със същия key не създава втори запис; измери upload и acceptance отдельно. |
| W2-A05 | On-demand compute | Празна опашка → 0 активни grader units след договорен idle window; нова задача → start → result → idle; незавършени задачи не се губят; отчет ресурс/разход. |
| W2-A06 | Team 1 live | Реална enrollment проверка и официална оценка в досие, с proof от двата модула; незаписан/невалиден достъп отказан. |
| W2-A07 | Team 2 live | Реален материал/условие и свързан Judge assignment; версия, ownership и cache invalidation проверени. |
| W2-A08 | Team 4 live | Успешен и неуспешен опит и резултат с време/точки получени от Analytics; proof и отрицателен privacy тест. |
| W2-A09 | Crisis 800 | Договорен профил за 800 arrivals в една минута около 23:59, отделни run за Portal/Analytics outage и по възможност комбиниран отказ; валидна идентичност, условно приемане при неизвестно enrollment, точни timestamps; съпоставка acknowledged IDs/DB/object hashes; latency/errors/queue age. |
| W2-A10 | Recovery & duplicate | Възстанови съседни системи, replay/duplicate delivery и worker restart; всяка допустима оценка отразена веднъж като бизнес ефект, всеки релевантен analytics event проследим; отказани enrollment не получават официална оценка; pending/DLQ видими. |
| W2-A11 | Portable packaging & budget | Стартиране на чиста договорена среда по инструкции, restart без loss, отчет free-tier quotas/реален разход 0.00 лв.; backup/restore доказателство отделно. |

## Демо
1. Покажи свързан материал от Team 2 и записан студент от Team 1.
2. Предай архив; покажи receipt, timestamp и queue, после реален verdict и private logs/резултат според ролята.
3. Покажи grade в Team 1 и events в Team 4.
4. Симулирай контролирано outage и restart в тестова среда; покажи pending, recovery, dedup и ID reconciliation.
5. Покажи on-demand grader lifecycle и резултати от отделен 800-student тест; ако няма доказателство, отбележи BLOCKED, не симулирай като реално.

## Протокол
За всеки A-ID запиши дата, среда, commit/digests, test profile, PASS/FAIL/BLOCKED/NOT RUN, evidence URL/ID, owner и ограничения. Използвай тестови акаунти, без secrets/source/hidden tests в презентация. PM приема след реални проверки с инженерите и съседните PM-и. Няма ново приемане при създаване на този файл.
