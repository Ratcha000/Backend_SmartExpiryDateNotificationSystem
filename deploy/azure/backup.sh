#!/usr/bin/env bash
# รันบน VM: backup ฐานข้อมูล Azure PostgreSQL เก็บไว้ 30 วัน
# (Azure backup ให้อัตโนมัติ 7 วันอยู่แล้ว ไฟล์นี้เป็นสำเนาเพิ่มที่ดึงออกมาเก็บเองได้)
# ตั้ง cron:  0 3 * * * $HOME/smartexpiry/backup.sh >> $HOME/smartexpiry/backups/backup.log 2>&1
set -euo pipefail
cd "$(dirname "$0")"
set -a; source .env; set +a

mkdir -p backups
file="backups/expiry-$(date +%Y%m%d-%H%M).sql.gz"
docker run --rm -e PGPASSWORD="$DB_PASSWORD" postgres:16-alpine \
  pg_dump "host=$DB_HOST port=5432 dbname=${DB_NAME:-expiry} user=$DB_USER sslmode=require" | gzip > "$file"
find backups -name 'expiry-*.sql.gz' -mtime +30 -delete
echo "$(date '+%F %T') backup ok: $file ($(du -h "$file" | cut -f1))"
