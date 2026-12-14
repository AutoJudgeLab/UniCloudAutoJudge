# Кеш пред системата (Cloudflare Free) — седмица 2

**Статус:** правилата са описани и Caddy вече връща правилните `Cache-Control` заглавия. Настройката в Cloudflare
е ръчна, защото изисква акаунт и домейн. **Не е направена.**

| Път | Заглавие от Caddy | Cloudflare правило |
|---|---|---|
| `/assets/*` (JS/CSS с hash в името) | `public, max-age=31536000, immutable` | Cache Everything, Edge TTL 1 година |
| HTML страници (SPA) | `no-cache` | Cache Everything + Edge TTL 1 мин или само revalidate |
| `/api/*`, `/auth/*`, `/oauth2/*` | `no-store` | **Bypass cache** (частни данни, никога в кеша) |

1. Добавете домейна в Cloudflare (Free) и сменете name servers. Proxy status: Proxied (оранжев облак).
2. SSL/TLS: **Full (strict)**. Caddy вече има Let's Encrypt сертификат.
3. Cache Rules: трите правила от таблицата.
4. Security → WAF → Rate limiting rule (Free: 1 правило): `POST` към `/api/assignments/*/submissions`, 20 заявки / 10 s на IP → Block 1 мин.
   Това спира наводнения още преди OCI. Лимитът на студент (6/мин) остава в API-то.
5. Когато API-то е зад Cloudflare + Caddy, реалният IP е в `CF-Connecting-IP`. Ако искате лимит по IP в API-то,
   конфигурирайте trusted proxies и чак тогава задайте `SUBMISSION_RATE_LIMIT_PER_ADDRESS`.

**Ограничение:** условията на заданията днес се връщат само от API-то (`/api/assignments/{id}`) след вход,
затова не се кешират публично. Публичен кеширан endpoint за условия и шаблони (или статични файлове от Екип 2) остава задача на SE1 и Екип 2.
