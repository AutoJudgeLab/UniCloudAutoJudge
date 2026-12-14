# Репорт: оставащата инженерна работа (седмици 1–3), 14.12.2026

**Екип 3 / UniCloud AutoJudge.** Изпълнител: Claude, по задачите от „Оставаща работа за инженерите - Екип 3“.
Промените са записани директно в папката `D:\TU_Sofia\OIT\UniCloudAutoJudge-main`: 64 нови и 20 променени файла.
Изключение са 4-те файла в `.github`, които са защитени от отдалечен запис: `workflows/backend.yml`, `workflows/deploy.yml`,
`workflows/security-scan.yml` и `dependabot.yml`. Те са в архива `github-workflows.zip`. Разархивирайте го в корена на репото.
Няма commit, push или PR. Това остава за екипа (REL-01).

## 1. Накратко

* **Направено:** circuit breaker и надеждна доставка към Екип 1 и 4; лимит на предаванията (429);
  scale-to-zero на worker-ите (автоматично спиране и autoscaler); метрики на worker-а; Docker image за worker-а;
  две API реплики зад Caddy с деплой без престой; Terraform за OCI Always Free; backup/restore към OCI;
  Prometheus/Grafana/аларми; CI/CD и сканиране за сигурност; тестове със „злонамерен“ код;
  опция за gVisor/seccomp; документи за FinOps, DR, runbooks, интеграции и втвърдяване.
* **Не е направено:** архиви (zip) и многофайлови проекти; реално публично пускане на OCI; load test;
  истински връзки с Екип 1/2/4 (няма потвърдени договори); enrollment проверка; учение за DR с измерено време.
* **Обновено 14.12, 20:30:** след разрешаване на домейните кодът е компилиран и тестван (раздел 2).
  Не са пуснати само тестовете, които искат MinIO (трябва `proxy.golang.org`), и тестът за всичките 10 езика.
  Новите Spring компоненти (rate limit, доставка към партньори, metrics token) не са покрити от integration тест.

## 2. Как беше проверено

| Проверка | Резултат |
|---|---|
| Flyway V1–V13 на истински PostgreSQL 17 | ✅ всички миграции минават |
| SQL за enqueue/доставка към партньори с тестови данни | ✅ без дубликати при повторно пускане; GRADE само за Portal потребители; PENDING се изключват |
| `verify-restore.sql` | ✅ |
| CircuitBreaker и HMAC (javac + JDK 25, отделно от Spring) | ✅ 11/11 проверки, включително RFC 4231 тестов вектор |
| Autoscaler (Python unittest) | ✅ 5/5 |
| `docker compose config` за prod, split-hosts и worker | ✅ |
| `caddy validate` на `Caddyfile.ha` (2 upstream-а + health checks) | ✅ |
| `actionlint` на всички GitHub workflows | ✅ без грешки |
| Terraform: синтаксис (HCL2 парсер) | ✅ (`tofu validate/plan` не е пускан) |
| Frontend: lint, prettier, `api:check`, `vite build` | ✅ |
| Java компилация и unit тестове (`mvn verify`, 64 теста) | ✅ BUILD SUCCESS (обновено 14.12, 20:30) |
| Integration тестове (`-Pintegration-tests`) | ✅ 122 минават, включително новите `SandboxIsolationIT` (4/4) и `DockerSandboxRunnerIT` (12/12). Трите теста, които броят миграциите, са поправени за V13 |
| Integration тестове с MinIO (`ObjectStorageIT`, `SubmissionManagementIT`, `WorkerTransportIT`, `OutboxIntegrationIT`) | ❌ не са пуснати: MinIO image-ът се компилира от Go код, а `proxy.golang.org` не е разрешен |
| `LanguageSandboxIT` (всички 10 езика) | ❌ изисква image-и за всички езици (`pull-images.sh`); не е свързан с промените |
| Frontend Playwright (`npm test`) | ✅ 66/66 (desktop + mobile) |

## 3. По задачи

Легенда: ✅ готово и проверено · 🟡 готово, но не е изпълнено/компилирано · ⚠️ частично · ❌ не е направено

### DevOps

| # | Задача | Статус | Какво има |
|---|---|---|---|
| D1 | Публично внедряване на OCI | ⚠️ | Terraform + cloud-init + `bootstrap-app.sh` + prod compose. Не е пуснато: трябват OCI акаунт, домейн и production Portal client |
| D2 | Контейнер и deploy на worker | 🟡 | `infrastructure/docker/judge-worker/Dockerfile`, услуга `judge-worker` (профил `worker`), `compose.split-hosts.yml`, `pull-images.sh` |
| D3 | Worker при поискване (scale-to-zero) | 🟡 | `IdleShutdown` (изход след `WORKER_IDLE_SHUTDOWN`), `judge_autoscaler.py` (✅ тестове), `judge-worker@.service`, `judge-autoscaler.service` |
| D4 | Edge cache (Cloudflare) | ⚠️ | `docs/edge-cache.md` с правилата. Cloudflare настройката е ръчна и не е направена |
| D5 | Infrastructure as Code | 🟡 | `infrastructure/terraform/oci` (VCN, firewall, 2× A1, bucket с lifecycle, IAM policy) + compose/systemd. Не е валидирано срещу OCI |
| D6 | CI/CD, деплой без престой | 🟡 | `backend.yml` (unit → integration → multi-arch images в GHCR), `deploy.yml` (SSH + rolling), `rolling-deploy.sh`, 2 API реплики, `Caddyfile.ha` (✅ validate) |
| D7 | Backup/restore, RTO/RPO | 🟡 | `judge-backup.sh` + timer (15 мин), `judge-restore.sh`, `verify-restore.sql` (✅), `docs/disaster-recovery.md`. Учението не е правено |
| D8 | Наблюдение и аларми | 🟡 | `infrastructure/monitoring`: Prometheus, 12 правила за аларми, Alertmanager (трябва webhook), Grafana табло с 12 панела; `docs/runbooks.md` |
| D9 | Load test | ❌ | Изисква публичната среда. Профилите са описани в PM документите |
| D10 | FinOps отчет | ⚠️ | `docs/finops.md`: лимити, формули, квоти, оценка ≈ 24 оценявания/мин. Реалните числа трябва да се измерят |
| D11 | Падащи workflows | ⚠️ | Нови `security-scan.yml` и `dependabot.yml` на `main`. Старият security клон не е наличен в архива и не е сравнен |

### Security

| # | Задача | Статус | Какво има |
|---|---|---|---|
| S1 | Пренасяне на security commit-а | ❌ | Клонът не е в архива. Новите файлове на `main` може да се застъпят с него, затова прегледайте при merge |
| S2 | Негативни sandbox тестове | 🟡 | `SandboxIsolationIT`: скрити изходи, секрети в env, metadata адрес, следващ студент след безкраен цикъл. Плюс съществуващите в `DockerSandboxRunnerIT` |
| S3 | Втвърдяване на worker хоста | 🟡 | Отделна VM в Terraform; `WORKER_SANDBOX_RUNTIME` (gVisor) и `WORKER_SANDBOX_SECCOMP_PROFILE`; `docs/security/worker-host-hardening.md` |
| S4 | Rate limiting и защита на входа | 🟡 | `SubmissionRateLimiter`: 6/мин на студент → 429 + Retry-After, по избор и на IP; fail-open при недостъпен Redis; Cloudflare WAF правило в документа |
| S5 | Zero trust между модулите | ⚠️ | Изходящите събития се подписват с HMAC + Idempotency-Key; metrics с токен (`MetricsScrapeSecurity`); NetworkPolicy. Входящият token exchange (INT-01) **не** е направен |
| S6 | Безопасни архиви | ❌ | Архивите не са реализирани |
| S7 | Тайни | ⚠️ | Нищо секретно в Terraform state или Git; `.env.example` е допълнен; `monitoring/secrets` е в .gitignore. Липсва OCI Vault |
| S8 | Лимити за FinOps | ✅ | Таблицата в `docs/finops.md` (стойностите са от реалната конфигурация) |
| S9 | Threat model | ✅ | Раздел „Week 3 scenarios“ в `docs/security/threat-model.md` |

### Software Engineer 1

| # | Задача | Статус | Какво има |
|---|---|---|---|
| E1-1 | REL-01 PR | ❌ | Трябва `mvn verify` и PR от екипа |
| E1-2 | Архиви и големи тестови файлове в MinIO | ❌ | Не е направено: голяма промяна в API, storage и worker, трябва договор |
| E1-3 | Екип 1: enrollment и оценка в досието | ⚠️ | Изпращането на оценки е готово (`portal-grades`). Enrollment проверката не е |
| E1-4 | Екип 2: материали | ❌ | Няма договор, няма код |
| E1-5 | Екип 4: събития | 🟡 | `analytics` partner: всеки оценен опит |
| E1-6 | Надеждна доставка към партньорите | 🟡/✅ SQL | V13 `partner_deliveries`, повторни опити с backoff, abandon + replay SQL, Idempotency-Key |
| E1-7 | Circuit breakers | ✅ логика / 🟡 Spring | `CircuitBreaker` + тестове |
| E1-8 | Междумодулни заявки (INT-01) | ❌ | Зависи от Portal |
| E1-9 | Rate limit на предаванията | 🟡 | виж S4 |
| E1-10 | Метрики за зависимостите | 🟡 | `judge_partner_*` метрики и панел в Grafana |
| E1-11 | UI | ⚠️ | Съобщение при 429, обща защита от срив (UI-02 ErrorBoundary). Качване на архив — не |

### Software Engineer 2

| # | Задача | Статус | Какво има |
|---|---|---|---|
| E2-1 | Worker image и deploy | 🟡 | виж D2. Езиците на ARM не са проверени |
| E2-2 | Многофайлови решения | ❌ | заедно с E1-2 |
| E2-3 | Скритите изходи не влизат в sandbox-а | ✅ анализ / 🟡 тест | Кодът вече ги сравнява в JVM-а (вход през stdin). Добавен е негативен IT |
| E2-4 | Scale-to-zero режим | 🟡 | `IdleShutdown`, `ScalingProperties`. Cold start не е измерен |
| E2-5 | Самовъзстановяване | ✅ съществуващо / 🟡 тест | lease, reclaim и DLQ вече ги има; systemd `Restart=on-failure`; нов IT „следващ студент след безкраен цикъл“ |
| E2-6 | Негативни sandbox тестове | 🟡 | виж S2 |
| E2-7 | Лимити по задание (PROD-03) | ❌ | Изисква миграция, API и UI |
| E2-8 | Метрики на worker-а | 🟡 | `WorkerMetrics`: време за оценяване по verdict/език, чакане в опашката, заети слотове, JVM. Endpoint `:946N/metrics` |
| E2-9 | Graceful shutdown при деплой | ✅ съществуващо | `WorkerLoop.stop()` + `shutdown-grace`; незавършеното остава pending в Redis |

## 4. Какво не можах и какво ми трябва

| Блокер | Защо | Какво трябва |
|---|---|---|
| Компилация и тестове на Java | Maven Central (`repo.maven.apache.org`) е блокиран | Разрешете домейна в claude.ai → Settings → Capabilities или пуснете `mvn clean verify -Pintegration-tests` локално |
| Docker images, sandbox IT | Docker Hub (`registry-1.docker.io`) е блокиран | същото за `registry-1.docker.io` или локален Docker |
| Работа директно на твоя компютър | Shell-ът на устройството не тръгна: няма място на диска (трябват до 17 GB) | Освободете място, ако искате да пускам команди при теб |
| `tofu validate` / `promtool` | Свалянето на бинарни файлове беше блокирано от проверката за сигурност в средата | Пуснете `tofu init && tofu validate` и `promtool check rules alerts.yml` локално |
| Playwright | `cdn.playwright.dev` е блокиран | `npm test` локално или в CI |
| Публично пускане, load test, DR учение | Трябват OCI акаунт, домейн, production Portal client и секрети | DevOps: `terraform.tfvars` + `.env`; PM: Portal регистрация |
| Екип 1/2/4 | Няма потвърдени URL-и и договори | PM: да одобрят `docs/partner-integration.md` или да дадат своя формат |
| Архиви/zip | Решение за лимити и формат (S6) + голяма промяна | Решение на екипа; препоръчвам да е следващата задача на SE1+SE2 |

## 5. Първи стъпки за екипа (в този ред)

1. `mvn clean verify` → после `mvn clean verify -Pintegration-tests` (с Docker и `eclipse-temurin:21-jdk`).
   Възможни дребни компилационни грешки са в новите класове: `partner/*`, `SubmissionRateLimiter`, `MetricsScrapeSecurity`,
   `WorkerMetrics`, `IdleShutdown` и промените в `WorkerProperties.Sandbox`.
2. `cd apps/judge-web && npm ci && npm test`.
3. `cd infrastructure/autoscaler && python3 -m unittest`.
4. PR от клон `feature/week3-engineering` с прегледа по роли (SE за `services/`, DevOps за `infrastructure/` и `.github/`, Security за sandbox и security).
5. `tofu plan` в OCI → `bootstrap-app.sh` → Cloudflare → load test → DR учение → попълване на FinOps числата.

## 6. Нови настройки (всички имат безопасни стойности по подразбиране)

| Променлива | По подразбиране | Ефект |
|---|---|---|
| `SUBMISSION_RATE_LIMIT_ENABLED` / `_PER_STUDENT` | `true` / `6` | **Включено по подразбиране** — нова 429 грешка |
| `PARTNERS_ENABLED` | `false` | изходящи събития към Екип 1/4 |
| `METRICS_SCRAPE_TOKEN` | празно | празно = само ADMIN JWT (както досега) |
| `WORKER_IDLE_SHUTDOWN` | `0s` | 0 = worker-ът работи постоянно (както досега) |
| `WORKER_METRICS_ENABLED` | `false` | Prometheus endpoint на worker-а |
| `WORKER_SANDBOX_RUNTIME` / `_SECCOMP_PROFILE` | празно | gVisor / собствен seccomp |
