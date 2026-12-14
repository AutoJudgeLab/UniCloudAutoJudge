# Втвърдяване на worker хоста (Security, седмица 3)

## Модел на заплахата
Worker-ът изпълнява недоверен код. Docker daemon-ът е равен на root на хоста. Затова: **отделна VM**
(`judge-worker` в Terraform), на която няма ключове за базата данни, MinIO или JWT. Там има само Redis паролата
и `JUDGE_WORKER_TOKEN`, които никога не влизат в sandbox контейнера.

## Какво вече е в кода
* Всеки compile/run е в нов контейнер: `--network none`, `--read-only`, `--cap-drop ALL`, `no-new-privileges`,
  непривилегирован потребител, лимити на памет, CPU и pids, `ulimit fsize/core`, tmpfs `noexec`.
* Очакваните изходи на скритите тестове **не се монтират** в контейнера. Входът минава през stdin, а сравнението става в worker JVM.
  Покрива се от `SandboxIsolationIT.hiddenExpectedOutputIsNotReadableFromTheSandbox`.
* Средата на контейнера не съдържа секретите на worker-а (`SandboxIsolationIT.environmentContainsNoWorkerSecrets`).
* Metadata адресът `169.254.169.254` е недостъпен (`SandboxIsolationIT.cloudMetadataEndpointIsUnreachable`).
* Worker-ът не може да запише оценка директно. API-то приема резултат само от текущия attempt с отделен
  `EVALUATION_WRITE` идентитет и проверява, че точките съвпадат с тестовете на запечатаната ревизия.

## Допълнителни стъпки (по избор, вече поддържани в конфигурацията)
1. **gVisor:** `apt install runsc` (по ръководството на gvisor.dev), `runsc install`, `systemctl restart docker`.
   После `WORKER_SANDBOX_RUNTIME=runsc` в `/etc/judge/worker.env`. Студентските syscalls минават през user-space ядро.
   Проверете времето за изпълнение: очаквайте 10–30% по-бавно.
2. **Собствен seccomp профил:** `WORKER_SANDBOX_SECCOMP_PROFILE=/etc/judge/seccomp-judge.json`
   (започнете от профила по подразбиране на Docker и махнете `ptrace`, `personality`, `keyctl`, `bpf`, `userfaultfd`).
3. **Rootless Docker** за потребителя `judge-worker`: намалява щетите при пробив на daemon-а.
4. **Firewall:** на worker VM входящ трафик само за SSH от `admin_cidr` (security list) и metrics от VCN.
5. **Тайни:** `/etc/judge/worker.env` да е `root:root 0600`. Токенът се сменя при всяко подозрение
   (нов `JUDGE_WORKER_TOKEN` в API и worker, после рестарт).

## Остатъчен риск
Пробив през ядрото на Linux (container escape) без gVisor. Смекчава се с отделна VM без секрети,
бърза подмяна на VM-а (Terraform) и редовни ъпдейти (`unattended-upgrades`).
