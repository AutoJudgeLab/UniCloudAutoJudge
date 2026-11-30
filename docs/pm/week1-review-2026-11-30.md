# PM преглед и решения за приемане — 30.11.2026

**Екип 3 / UniCloud AutoJudge | Статус: предложение за екипен review, не формално приемане.**  
Обхват: #2 (PM-01), #9 (PM-03), #12 (PM-05). База: main a3e7b72b, [продуктова спецификация](../product-spec-week1.md), [backlog](week1-backlog-and-decisions.md), [приемателна матрица](week1-acceptance-and-demo.md), [SLO](../slo-sla.md), [release backlog](../remaining-work.md).

## 1. PM-01 — MVP и отговорности (#2)

Предложен минимален демонстрационен обхват: преподавател създава и публикува задание и тестове; студент влиза през Portal staging, предава Java файл, получава уникален submissionId и PENDING; Redis/Worker изпълнява кода в Docker и записва реален verdict; студент вижда резултат, история и класация; администратор управлява достъпа. Java е минималният език за приемане, а не твърдение, че останалите девет езика липсват: README описва десет, но браузърният staging сценарий е доказан за Java. За всеки допълнителен активиран език се изисква проверка на целевия хост.

| Поток / Issue | Предложен водещ owner по роля | Необходимо доказателство |
| --- | --- | --- |
| #2 MVP | PM + всички | Писмено потвърден обхват и имена |
| #3 Worker | SE2, SE1 | Реален submission → verdict, повторен E2E |
| #4 Sandbox | Security + SE2 | Негативни тестове, остатъчен риск и писмен sign-off |
| #5 Worker/API/storage | SE1 + SE2 + Security | Автентикация, повторения, dedup и recovery |
| #6 Публична среда | DevOps | Външен HTTPS smoke, production Portal callback |
| #7 Интеграции | PM + SE1 + другите PM-и | Съгласувани договори и тестове |
| #8 Натоварване | DevOps + SE | Представителен профил за 1500 студенти, отчет и съпоставка на ID |
| #9 SLO | PM + DevOps + SE | Одобрени цели и методика |
| #10 Бюджет/restore | DevOps + PM | Квоти, сметка 0.00 лв., проверен restore |
| #11 Демо | PM + всички | PASS/FAIL/BLOCKED протокол A-01–A-10 |
| #12 Workflow | PM + maintainer | Одобрена процедура и права |

**Извън минималното локално демо, но не извън бизнес изискванията:** публично HTTPS внедряване, постоянен Worker, пик 23:59, измерено SLO, backup/restore и нулев бюджет остават P0 преди публично приемане. Разширения като AI обратна връзка и допълнителни UX функции се разглеждат отделно.

Предложена последователност: 01.12 — потвърждение на owners и обхват; след това CI и security review; след тях deployment и recovery; след това натоварване и формално приемане. Това са предложени етапи, не поети срокове. Имената се вписват след съгласие; не са назначени автоматично.

## 2. PM-03 — SLO и error budget (#9)

Единствен източник на техническите цели остава [slo-sla.md](../slo-sla.md). PM предлага приемане на съществуващите цели за review:

| SLI | Предложена цел | Метод |
| --- | --- | --- |
| API availability | 99.5% за календарен месец | Успешни допустими заявки / всички допустими заявки на външната граница; synthetic probes при липса на трафик |
| Acceptance latency | p95 ≤ 500 ms | k6 от начало до пълен отговор; валидни успешно приети заявки, отделен error rate |
| Burst acceptance | p99 ≤ 2 s | Същата методика в предварително договорен burst window |
| Загуба на потвърдени решения | 0 — reliability objective | Съпоставка на приети ID, source, DB, outbox и възстановени записи |
| Evaluation latency | Предложение за пилот: p95 ≤ 60 s при нормален товар | От трайно приемане до записан терминален резултат; отделни queue wait и execution time |

Последната цел е **нова PM хипотеза за обсъждане**, не одобрено SLO. Преди приемане SE/DevOps да определят нормалния arrival rate, езиков/файлов микс, брой тестове, worker concurrency и ресурси. При пиков товар да се измерва backlog и време за изчистване, без непроверена гаранция. Незавършените оценки се отчитат отделно като backlog/timeout, не се изключват мълчаливо от отчета.

Допустими заявки: валидни и разрешени; 5xx, timeout, недостъпност и overload на валидни заявки са грешки. Невалидни credentials/формат, ownership denials и изтекъл deadline се изключват според техническия документ. Изключенията се договарят предварително.

Error budget: 0.5% от допустимите заявки; при 10 000 допустими заявки примерният бюджет е 50 грешки. Времевата илюстрация за 30 дни е 216 min (3h36m), не взаимозаменяема с request-based budget. Отделно p95 допуска до 5% над 500 ms, p99 до 1% над 2 s. При изчерпване: пауза на дискреционните releases, incident review, възстановяване на service/backlog, reliability fixes и възобновяване при доказано овладян burn rate.

План за тест: предварително договорени steady/burst прозорци, профил за 1500 студенти (не 1500 едновременни заявки без уточнение), файлови размери, DB обем, инфраструктура; отчет p50/p95/p99, errors, backlog, oldest age, CPU/memory, terminal verdicts и ID reconciliation. Локалният smoke 4 заявки не е доказателство за капацитет. Няма измерени production SLO или договорна SLA.

## 3. PM-05 — GitHub workflow (#12)

Наблюдавани факти: main е защитен според GitHub branch metadata; PM документация е слета чрез #1 и #19; всички #2–#12 са open и без assignees при проверката. Точните protection rules и одобрени review изисквания не са удостоверени.

Предложени правила:
1. Branch от актуален main: feature/<issue>-<topic>, fix/<issue>-<topic>, docs/pm-<topic>-<date>.
2. Малки commits с ясна цел; PR към main с issue reference, scope, доказателства, рискове и rollback при нужда.
3. Поне един колега reviewer, различен от автора; PM review за продуктови критерии, SE за код, Security за sandbox/secrets, DevOps за deployment. Не се заобикаля защита; при failing checks се поправя или изрично се документира неприложимост по одобрен процес, без да се твърди зелен CI.
4. Merge от упълномощен maintainer след review и приложими проверки; без директни непроверени промени в main.
5. Issue labels (предложение): priority:P0/P1/P2, role:pm/se/devops/security, blocked, needs-review; Projects колони Backlog, Ready, In progress, In review, Done; blocked като label. Assignee се назначава след съгласие. Done след доказателство и приемане; PR merge сам по себе си не затваря непокрит DoD.
6. PM е собственик на продуктовата документация; предложен приемателен reviewer е maintainer или колега, определен от екипа. Достъпът за работа чрез PR е потвърден; процедурата още не е одобрена.

## 4. Нови рискове към 30.11

- [Security commit от 23.11](https://github.com/AutoJudgeLab/UniCloudAutoJudge/commit/a86a859f10c38f49e1461b2bd70d84bb48b0d0a7) е в отделен клон, не в main. GitHub compare връща no common ancestor; нужен е безопасен преглед и пренасяне на конкретните промени върху актуален main, не blind merge.
- [Security workflow failure](https://github.com/AutoJudgeLab/UniCloudAutoJudge/actions/runs/45163526381): security-scan.yml в този клон съдържа Dependabot конфигурация. Предлага се корекция от Security/DevOps и повторен run; точният runtime failure log не е проверен.
- [Judge Web main failure](https://github.com/AutoJudgeLab/UniCloudAutoJudge/actions/runs/44949202236) остава непотвърден като решен.
- Не е изпълнен нов PM приемателен тест, load test или production deployment с тази редакция.

## 5. Протокол за екипно потвърждение

| Решение | Кой потвърждава | Статус |
| --- | --- | --- |
| MVP, Java минимум и отложени функции | PM + SE + DevOps + Security | Чака |
| Конкретни owners и срокове | Всички | Чака |
| SLO дефиниции, evaluation baseline и burst профил | PM + DevOps + SE | Чака |
| GitHub review, merge, labels/Projects и reviewer на PM docs | PM + maintainer | Чака |

При потвърждение: запис на дата, участници, решение и линк към доказателство в съответното Issue; чак тогава преценка за затваряне на #2/#9/#12. Настоящият документ изпълнява подготвителната PM работа, не удостоверява екипно съгласие.
