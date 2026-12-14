#!/usr/bin/env bash
# Backup ฐานข้อมูลรายวัน เก็บไว้ 30 วัน
# ตั้ง cron บน VM:  0 3 * * * /path/to/deploy/backup.sh >> /path/to/deploy/backups/backup.log 2>&1
# ควรดึงไฟล์ใน backups/ ออกไปเก็บนอก VM เป็นระยะ (VM นักศึกษาอาจถูกลบเมื่อหมดเทอม)
set -euo pipefail
cd "$(dirname "$0")"
set -a; source .env; set +a

mkdir -p backups
file="backups/expiry-$(date +%Y%m%d-%H%M).sql.gz"
docker compose exec -T db pg_dump -U "${DB_USER:-expiry}" -d "${DB_NAME:-expiry}" | gzip > "$file"
find backups -name 'expiry-*.sql.gz' -mtime +30 -delete
echo "$(date '+%F %T') backup ok: $file ($(du -h "$file" | cut -f1))"
