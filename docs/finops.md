# FinOps: цена на едно оценяване (Екип 3)

**Статус:** формулите, лимитите и таблото са готови. **Числата в таблица 2 са оценка от конфигурацията**,
не измерване. Трябва да се заменят с реални стойности от Grafana след load test на OCI (панел
„FinOps: CPU-секунди на оценяване“ и `judge_worker_evaluation_seconds`).

## 1. Строги лимити (вече в кода/конфигурацията)

| Ресурс | Лимит | Къде |
|---|---|---|
| Време за изпълнение на тест | 5 s (wall clock) | `WORKER_TIME_LIMIT` |
| Памет при изпълнение / компилация | 256 MB / 512 MB, без swap | `WORKER_MEMORY_MB`, `WORKER_COMPILE_MEMORY_MB` |
| Време за компилация | 30 s | `WORKER_COMPILE_TIME_LIMIT` |
| CPU на контейнер | 1 vCPU | `WORKER_SANDBOX_CPUS` |
| Процеси/нишки | 128 | `WORKER_SANDBOX_PIDS` |
| Изход | 1 MB (пази се 16 KB) | `WORKER_MAX_OUTPUT_BYTES` |
| Диск при компилация | 512 MB / 10 000 файла; tmpfs 64 MB | `WORKER_WORKSPACE_*`, `WORKER_SANDBOX_TMPFS_MB` |
| Мрежа | няма (`--network none`) | sandbox |
| Размер на качения файл | 1 MB | `S3_MAX_UPLOAD_SIZE` |
| Предавания от един студент | 6 в минута → 429 | `SUBMISSION_RATE_LIMIT_PER_STUDENT` |
| Login / регистрация | 5 / 3 в минута на IP | `AUTH_*_LIMIT` |
| Брой worker-и | максимум 2 (A1 квота) | `AUTOSCALER_MAX` |
| Паралелни оценявания на worker | 2 | `WORKER_CONCURRENCY` |

## 2. Цена на едно оценяване — оценка

Типично Java решение с 5 теста: компилация ≈ 2–4 CPU-s, 5 × ≤ 0.5 s изпълнение и ≈ 1 s старт на контейнери.

| Показател | Оценка | Горна граница (по лимитите) |
|---|---|---|
| CPU време | ≈ 4–6 CPU-s | 30 s компилация + 5 теста × 5 s = 55 CPU-s |
| Пикова памет | ≈ 300–500 MB за ≤ 30 s | 512 MB |
| Трафик | ≤ 1 MB вход + ≈ 5 KB резултат; вътрешно MinIO→worker ≤ 1 MB | 2 MB |
| Съхранение | код ≤ 1 MB в MinIO + ≈ 2 KB в PostgreSQL | |

**Капацитет на безплатния worker** (2 OCPU A1, 2 слота): ≈ 2 ÷ 5 CPU-s ≈ 0.4 оценявания/s ≈ **24/мин ≈ 1 400/час**.
При 800 предавания в една минута: приемането става веднага, а опашката се изчиства за ≈ 30–35 мин.
Това трябва да се каже честно на Ректората: оценката не е „мигновена“, но нищо не се губи.

## 3. Защо сметката остава 0.00 лв.

| OCI Always Free ресурс | Квота | Ползваме |
|---|---|---|
| Ampere A1 compute | 4 OCPU, 24 GB | 2+2 OCPU, 12+12 GB (`terraform`) |
| Block volume | 200 GB | 2 × 50 GB |
| Object Storage | 20 GB | backups, 14 дни retention (lifecycle policy) |
| Изходящ трафик | 10 TB/месец | ≪ 1 GB/месец при 1 500 студенти |
| Cloudflare Free (CDN/WAF) | безплатно | кеш на статичните файлове и правило за rate limit |

* Няма платени услуги в Terraform. Autoscaler-ът не стартира повече от `AUTOSCALER_MAX` worker-а,
  а размерът на VM е фиксиран, така че натоварването не може да създаде нови ресурси, които се таксуват.
* В OCI конзолата: **Budgets → лимит 0.01 USD с известие** (ръчна стъпка, не е в Terraform).
* Idle разход: worker JVM спира след 2 мин без работа (scale-to-zero). VM-ът остава, защото е Always Free.

## 4. Как да се измери реално (за отчета)

1. Пуснете `infrastructure/load/submissions.js` (k6) с кризисния профил (800 за 1 мин) срещу OCI.
2. В Grafana вземете за прозореца: средно `judge_worker_evaluation_seconds`, CPU лимита, `container memory` (Docker stats)
   и трафика от OCI Monitoring (VNIC bytes).
3. Попълнете таблица 2 с измерените стойности и добавете дата, commit и профил.
