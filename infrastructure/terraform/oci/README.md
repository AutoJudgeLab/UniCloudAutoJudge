# OCI Always Free environment (Terraform / OpenTofu)

Recreates the whole cloud side from nothing: VCN, subnet, firewall rules, two Ampere A1 VMs
(app + worker, 2 OCPU / 12 GB each = the full Always Free allowance) and a private bucket with
14-day retention for backups. Cost: 0.00 лв. as long as the tenancy stays inside Always Free
(4 OCPU / 24 GB A1, 200 GB block volume, 20 GB Object Storage, 10 TB egress per month).

```sh
cp terraform.tfvars.example terraform.tfvars   # fill in; never commit it
tofu init        # or: terraform init
tofu plan
tofu apply       # ~5 min; prints app_public_ip, private IPs and the S3-compatible endpoint
```

After `apply` (one-time, about 15 min in total):

1. Point DNS (or a free subdomain, e.g. Cloudflare/DuckDNS) at `app_public_ip`.
2. App VM: copy `infrastructure/docker/.env` (all secrets, `JUDGE_PUBLIC_DOMAIN`, `APP_PRIVATE_IP`,
   `METRICS_SCRAPE_TOKEN`, `OCI_S3_*`, `OCI_BACKUP_BUCKET`) to `/opt/judge/src/infrastructure/docker/.env`, then
   `SPLIT_HOSTS=1 APP_PRIVATE_IP=<app_private_ip> infrastructure/deploy/bootstrap-app.sh`
   and enable `infrastructure/backup/judge-backup.timer`.
3. Worker VM: copy `/etc/judge/worker.env` (Redis = app private IP:6379, `JUDGE_API_BASE_URL=http://<app_private_ip>:8081`,
   `JUDGE_WORKER_TOKEN`, `WORKER_METRICS_HOST=<worker_private_ip>`) and the worker jar to `/opt/judge/judge-worker.jar`,
   then `systemctl enable --now judge-autoscaler.service`.
4. Put `<worker_private_ip>:9461/9462` into `infrastructure/monitoring/targets/workers.json`.

S3 keys for backups: create a *Customer Secret Key* for your user in the OCI console
(Identity → Users → Customer secret keys). It is deliberately not managed here, so the secret
never lands in Terraform state.

Status: syntax checked with an HCL parser; `tofu validate/plan` against a real tenancy has **not** been run yet.
