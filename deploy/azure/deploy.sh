#!/usr/bin/env bash
# รันบน Mac: build backend แล้วส่งขึ้น Azure VM / อัปโหลด APK / ดู log
#
#   (ค่าเริ่มต้น AZ_HOST=smartexpiry@smartexpiry-kku.japaneast.cloudapp.azure.com)
#   ./deploy.sh backend           build jar + อัปโหลด + restart
#   ./deploy.sh apk <ไฟล์.apk>     อัปโหลด APK ไปหน้า /download/
#   ./deploy.sh logs              ดู log ของ backend
#   ./deploy.sh status            ดูสถานะ container และหน่วยความจำ
#   ./deploy.sh pull-backups      ดึงไฟล์ backup จาก VM มาเก็บที่ deploy/backups บน Mac
set -euo pipefail
cd "$(dirname "$0")"

AZ_HOST="${AZ_HOST:-smartexpiry@smartexpiry-kku.japaneast.cloudapp.azure.com}"
REMOTE_DIR="${REMOTE_DIR:-smartexpiry}"
PROJECT_ROOT="$(cd ../.. && pwd)"

case "${1:-}" in
  backend)
    echo ">> build jar (ข้ามเทสต์)"
    (cd "$PROJECT_ROOT" && ./mvnw -q -DskipTests package)
    cp "$PROJECT_ROOT/target/expiry-system-0.0.1-SNAPSHOT.jar" app.jar

    echo ">> อัปโหลดไป $AZ_HOST:$REMOTE_DIR"
    ssh "$AZ_HOST" "mkdir -p $REMOTE_DIR/download $REMOTE_DIR/backups"
    if ! ssh "$AZ_HOST" "test -f $REMOTE_DIR/.env"; then
      echo "!! ยังไม่มี $REMOTE_DIR/.env บน VM — สร้างจาก .env.example ก่อน (ดู README ขั้นที่ 4)" >&2
      rsync -az .env.example "$AZ_HOST:$REMOTE_DIR/"
      exit 1
    fi
    rsync -az docker-compose.yml Caddyfile Dockerfile app.jar backup.sh .env.example "$AZ_HOST:$REMOTE_DIR/"
    rsync -az ../download/index.html "$AZ_HOST:$REMOTE_DIR/download/"

    echo ">> restart"
    ssh "$AZ_HOST" "cd $REMOTE_DIR && docker compose up -d --build && docker image prune -f >/dev/null"
    echo ">> เสร็จ — รอ backend เริ่มทำงานราว 1 นาที แล้วดูด้วย ./deploy.sh logs"
    ;;
  apk)
    apk="${2:?ระบุไฟล์ APK เช่น ./deploy.sh apk ~/Downloads/app.apk}"
    ssh "$AZ_HOST" "mkdir -p $REMOTE_DIR/download"
    rsync -az --progress "$apk" "$AZ_HOST:$REMOTE_DIR/download/smart-expiry.apk"
    echo ">> อัปโหลดแล้ว: https://${AZ_HOST#*@}/download/"
    ;;
  logs)
    ssh -t "$AZ_HOST" "cd $REMOTE_DIR && docker compose logs -f --tail=200 backend"
    ;;
  status)
    ssh "$AZ_HOST" "cd $REMOTE_DIR && docker compose ps && echo && free -h && echo && docker stats --no-stream"
    ;;
  pull-backups)
    mkdir -p ../backups
    rsync -az "$AZ_HOST:$REMOTE_DIR/backups/" ../backups/
    echo ">> เก็บไว้ที่ $(cd ../backups && pwd)"
    ;;
  *)
    sed -n '2,10p' "$0"
    exit 1
    ;;
esac
