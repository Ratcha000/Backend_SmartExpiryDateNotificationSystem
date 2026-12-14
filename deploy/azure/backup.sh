#!/usr/bin/env bash
# รันบน VM: backup ฐานข้อมูล (container postgres) เก็บไว้ 30 วัน
# ควรดึงไฟล์กลับมาเก็บที่ Mac เป็นระยะด้วย: ./deploy.sh pull-backups
# ตั้ง cron:  0 3 * * * $HOME/smartexpiry/backup.sh >> $HOME/smartexpiry/backups/backup.log 2>&1
set -euo pipefail
cd "$(dirname "$0")"
set -a; source .env; set +a

mkdir -p backups
file="backups/expiry-$(date +%Y%m%d-%H%M).sql.gz"
docker compose exec -T postgres pg_dump -U "${DB_USER:-expiry}" "${DB_NAME:-expiry}" | gzip > "$file"
find backups -name 'expiry-*.sql.gz' -mtime +30 -delete
echo "$(date '+%F %T') backup ok: $file ($(du -h "$file" | cut -f1))"
