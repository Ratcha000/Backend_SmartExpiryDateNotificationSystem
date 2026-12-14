# Deploy บน VM คณะ (ทางเลือก: ใช้ภายในมหาวิทยาลัย / ผ่าน VPN)

> คู่มือหลักคือ [README.md](README.md) (Azure) — ไฟล์นี้สำหรับกรณีรันบน VM ของคณะซึ่งเข้าถึงได้เฉพาะในเครือข่ายมหาวิทยาลัย

ทุกอย่างรันด้วย Docker Compose บน VM เครื่องเดียว:

| service | หน้าที่ | พอร์ต |
|---|---|---|
| `nginx` | รับ request จากแอป, เสิร์ฟไฟล์ APK | 80 (เปิดบน VM) |
| `backend` | Spring Boot (profile `prod`) | 8080 (ภายใน Docker เท่านั้น) |
| `db` | PostgreSQL 16 ข้อมูลอยู่ใน volume `db-data` | ไม่เปิดออกนอกเครื่อง |

URL หลัง deploy (แทน `<VM_IP>` ด้วย IP ของ VM):

- API สำหรับแอป: `http://<VM_IP>/api`
- Swagger: `http://<VM_IP>/swagger-ui.html`
- หน้าดาวน์โหลดแอป: `http://<VM_IP>/download/`

ใช้ HTTP ได้เพราะเป็นเครือข่ายภายในมหาวิทยาลัย/VPN (แอปตั้ง `usesCleartextTraffic` ไว้แล้ว)

## ติดตั้งครั้งแรก

```bash
# 1) ติดตั้ง Docker (Ubuntu)
curl -fsSL https://get.docker.com | sudo sh
sudo usermod -aG docker $USER   # แล้ว logout/login ใหม่

# 2) เอาโค้ด backend ขึ้น VM (git clone หรือ rsync โฟลเดอร์ expiry-system)
cd expiry-system/deploy

# 3) ตั้งค่า
cp .env.example .env
nano .env          # ใส่ DB_PASSWORD, JWT_SECRET (openssl rand -base64 48), KKU_AI_API_KEY

# 4) รัน
docker compose up -d --build
docker compose logs -f backend   # รอจนเห็น "Started ExpirySystemApplication"

# 5) ตรวจ
curl -i http://localhost/api/auth/me   # ต้องได้ 401 = backend ทำงานแล้ว
```

ตารางในฐานข้อมูลถูกสร้างอัตโนมัติตอนเริ่มครั้งแรก (`SPRING_JPA_HIBERNATE_DDL_AUTO=update`)

## อัปเดตเวอร์ชัน backend

```bash
cd expiry-system && git pull
cd deploy && docker compose up -d --build backend
```

## แจก APK

วางไฟล์ที่ build ได้ไว้ที่ `deploy/download/smart-expiry.apk` (ไม่ต้อง restart) แล้วให้ผู้ใช้เปิด `http://<VM_IP>/download/`

## Backup

```bash
crontab -e
# เพิ่มบรรทัด (backup ทุกวันตี 3 เก็บ 30 วัน):
0 3 * * * /home/<user>/expiry-system/deploy/backup.sh >> /home/<user>/expiry-system/deploy/backups/backup.log 2>&1
```

VM นักศึกษาอาจถูกลบเมื่อหมดเทอม ควรดึงไฟล์ใน `deploy/backups/` ออกมาเก็บนอก VM เป็นระยะ:

```bash
scp '<user>@<VM_IP>:expiry-system/deploy/backups/*.sql.gz' ./
```

กู้คืน: `gunzip -c expiry-XXXX.sql.gz | docker compose exec -T db psql -U expiry -d expiry`

## คำสั่งที่ใช้บ่อย

```bash
docker compose ps                  # สถานะ
docker compose logs -f backend     # ดู log
docker compose restart backend     # restart
docker compose down                # หยุดทั้งหมด (ข้อมูลยังอยู่ใน volume)
```

ห้ามใช้ `docker compose down -v` เพราะ `-v` จะลบฐานข้อมูลทิ้ง
