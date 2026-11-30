# Week 2 — PM backlog, решения и зависимости
**30.11.2026 | За review.** [Спецификация](../product-spec-week2.md) · [Интеграции](week2-integration-agreements.md) · [Приемане](week2-acceptance-and-demo.md).

## Нови задачи (създадени в GitHub)
| Issue | Обхват | Водещи роли (предложение) |
| --- | --- | --- |
| [#24](https://github.com/AutoJudgeLab/UniCloudAutoJudge/issues/24) | Архиви/test assets/logs | SE + Security |
| [#25](https://github.com/AutoJudgeLab/UniCloudAutoJudge/issues/25) | Edge cache | DevOps + SE + Security |
| [#26](https://github.com/AutoJudgeLab/UniCloudAutoJudge/issues/26) | On-demand grader | DevOps + SE |
| [#27](https://github.com/AutoJudgeLab/UniCloudAutoJudge/issues/27) | Enrollment + grade Team 1 | PM + SE + Security + Team 1 |
| [#28](https://github.com/AutoJudgeLab/UniCloudAutoJudge/issues/28) | Courseware Team 2 | PM + SE + Team 2 |
| [#29](https://github.com/AutoJudgeLab/UniCloudAutoJudge/issues/29) | Analytics Team 4 | PM + SE + Security + Team 4 |
| [#30](https://github.com/AutoJudgeLab/UniCloudAutoJudge/issues/30) | Durable cross-module delivery | SE + Security |

## Разширени съществуващи задачи (без дублиране)
#7 — PM координация на трите договора; #8 — добавя се кризисен профил 800 arrivals/min при отказ на Team 1/4, отделно от предишния 1500-student capacity test; #9 — SLO review за архиви и cold start, без непроверени гаранции; #10 — restart/restore и реален разход при idle; #11 — Week 2 acceptance A01–A11 и live demo; #6 — portable deployment. #3–#5, #21–#23 остават технически зависимости. PR #20 е merged, но това не доказва одобрение на всички критерии по #2/#9/#12.

## Приоритет и решения
P0: нови задачи и разширени acceptance критерии. Успоредно: PM договори с трите екипа; SE/Security специфицират archive, enrollment и delivery; DevOps специфицира cache, lifecycle, persistence и бюджет. След това съвместна реализация и contract tests; накрая outage/restart/load demo и приемане. CI/security регресиите се решават преди публично приемане. Конкретни хора, срокове, cloud services, API URLs, grade mapping, event schema, archive limits, deadline/grace policy и SLO за large uploads/cold starts са за потвърждение, не едностранно решение на PM.

## PM action log
- Изготвени FR01–FR10, acceptance A01–A11 и предложени cross-team contracts.
- Създадени #24–#30.
- Предложено durable conditional receipt при недостъпна enrollment проверка, само за валидно идентифициран потребител; официална оценка след потвърдено право.
- Предстои review от екипа, реален контакт с PM1/2/4, потвърждение на owners, технически спецификации и изпълнение. Няма нови тестове или подписани договори.
