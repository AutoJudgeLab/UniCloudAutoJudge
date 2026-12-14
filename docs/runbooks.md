# Runbooks (дежурство)

Алармите в `infrastructure/monitoring/alerts.yml` сочат тук. Таблото е Grafana → „UniCloud Judge – преглед“.

## api-down
1. `docker compose … ps` на app VM. Ако само едната реплика е паднала, Caddy вече праща заявките към другата.
   Рестартирайте я: `docker compose … up -d judge-api-b`.
2. Ако и двете са паднали: `docker compose … logs --tail=200 judge-api`. Чести причини са недостъпен PostgreSQL или MinIO (readiness) или изчерпана памет.
3. Ако е причинено от деплой, върнете предишния image: `JUDGE_API_IMAGE=<предишен> infrastructure/deploy/rolling-deploy.sh`.

## error-budget
Бюджет за грешки: 0.5% от допустимите заявки на месец (`docs/slo-sla.md`). При бързо изгаряне или изчерпан бюджет:
спираме всички нови releases освен поправки за надеждност. Правим incident review до 48 ч (хронология, причина, действия).
Releases се възобновяват, когато темпът на изгаряне е под 1× за 24 ч. **По време на контролно не се деплойва ръчно.**
Само автоматичен rolling deploy на одобрена поправка.

## queue-backlog
1. Grafana: „Worker-и и заети слотове“. Ако всички слотове са заети, това е капацитетът. Проверете `AUTOSCALER_MAX`
   и дали A1 квотата позволява още един worker (4 OCPU общо).
2. Ако слотовете са свободни, но backlog-ът расте: `journalctl -u judge-autoscaler -u 'judge-worker@*'` на worker VM.
3. Предаванията **не се губят**, само чакат. Съобщете очакваното време на студентите (backlog ÷ оценявания/мин).

## outbox-stuck
Redis е недостъпен или е пълен. Проверете `docker compose … logs redis` и `redis-cli INFO memory`.
След възстановяване outbox-ът публикува сам. Ръчно: `infrastructure/operations/replay-outbox.sql`.

## no-worker
1. `systemctl status judge-autoscaler` на worker VM. Проверете и връзката до Redis (`APP_PRIVATE_IP:6379`, security list).
2. `systemctl start judge-worker@1` за ръчен старт.

## partner-down
Circuit breaker-ът към Екип 1/4 е отворен. **Нищо не се губи:** доставките чакат в `partner_deliveries`.
Уведомете PM-а на съответния екип. След възстановяването им доставките тръгват сами. Изоставените (abandoned) се пускат
наново с `infrastructure/operations/replay-partner-deliveries.sql`.
