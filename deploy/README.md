# Deploy บน Azure และสร้างไฟล์ APK

คู่มือนี้พาเอา backend ขึ้น Azure (ใช้สิทธิ์ Azure for Students) แล้วสร้างไฟล์ APK ให้คนดาวน์โหลดไปติดตั้ง
ใช้ได้จากทุกที่ผ่านอินเทอร์เน็ต ไม่ต้องต่อ VPN

> ถ้าจะรันบน VM ของคณะ (ใช้ภายในมหาวิทยาลัย / ผ่าน VPN) ดู [README-faculty-vm.md](README-faculty-vm.md) แทน

**ระบบที่ใช้งานอยู่ตอนนี้:** https://smartexpiry-kku.japaneast.cloudapp.azure.com
(VM `smartexpiry-vm` ใน resource group `rg-smartexpiry`, region Japan East, ผู้ใช้ SSH `smartexpiry`)

## ภาพรวม

```
มือถือ (APK) ──HTTPS──▶ Azure VM  B2pts v2 (ARM, 2 vCPU, RAM 1 GB) — ทุกอย่างอยู่ในเครื่องเดียว
                          ├─ Caddy     HTTPS อัตโนมัติ, /api → backend, /download → APK
                          ├─ Backend   Spring Boot ใน Docker
                          └─ Postgres  PostgreSQL 16 ใน Docker (ไม่เปิดพอร์ตออกนอกเครื่อง)

URL: https://smartexpiry-kku.japaneast.cloudapp.azure.com
     /api/...     ให้แอปเรียก
     /download/   หน้าดาวน์โหลด APK
```

| ไฟล์ใน `deploy/azure/` | หน้าที่ |
|---|---|
| `vm-template.json` | template สำหรับสร้าง VM ใน Azure Portal (วางครั้งเดียว ได้ทุกอย่างครบ) |
| `docker-compose.yml` | postgres + backend + Caddy |
| `Caddyfile` | reverse proxy + ขอใบรับรอง HTTPS จาก Let's Encrypt ให้เอง |
| `Dockerfile` | image ที่ใช้ไฟล์ jar ที่ build มาจาก Mac แล้ว |
| `.env.example` | ค่าที่ต้องตั้งบน VM |
| `deploy.sh` | รันบน Mac: build + อัปโหลด + restart, อัปโหลด APK, ดู log, ดึง backup |
| `backup.sh` | รันบน VM: backup ฐานข้อมูลรายวัน เก็บ 30 วัน |

## ค่าใช้จ่าย

| ทรัพยากร | ขนาด | ค่าใช้จ่าย |
|---|---|---|
| VM | Standard_B2pts_v2 (หรือ B2ats_v2 / B1s) | อยู่ในโควตาฟรีของ Azure for Students |
| ดิสก์ OS | 64 GB Premium SSD (P6) | อยู่ในโควตาฟรี |
| Public IP (Standard, static) | – | ~3–4 USD/เดือน หักจากเครดิต |

เครดิต 100 USD ใช้ได้ 1 ปี ไม่ได้ผูกบัตร — ถ้าเครดิตหมด เครื่องจะถูกหยุด ไม่มีการตัดเงิน
ดูเครดิตคงเหลือที่ Portal → ค้นหา **Education** → Overview (ควรดูสัปดาห์ละครั้งในเดือนแรก)

## สิ่งที่ต้องมีบน Mac

- บัญชี [Azure for Students](https://azure.microsoft.com/free/students/) (สมัครด้วยอีเมลมหาวิทยาลัย)
- SSH key: `~/.ssh/id_ed25519.pub` (ถ้าไม่มี สร้างด้วย `ssh-keygen -t ed25519`)
- Java 21 (ใช้ build backend)
- Node.js + โปรเจกต์ frontend (ใช้สร้าง APK)
- บัญชี [Expo](https://expo.dev/signup) (ฟรี, ใช้ build APK บนคลาวด์)

> `az login` และ Cloud Shell ใช้กับบัญชีมหาวิทยาลัยไม่ได้ (ขึ้น *"does not meet the criteria to access this resource"*
> เพราะนโยบาย Conditional Access ของมหาวิทยาลัย) คู่มือนี้จึงทำผ่าน **Azure Portal ในเบราว์เซอร์** + `ssh` จาก Mac เท่านั้น

---

## ส่วนที่ 1: เอา backend ขึ้น Azure

### ขั้นที่ 1: ดู region ที่บัญชีใช้ได้

Azure for Students จำกัด region ต่อบัญชี (ถ้าเลือกผิดจะขึ้น `RequestDisallowedByAzure`)

Portal → ค้นหา **Policy** → **Assignments** → **Allowed resource deployment regions** → แท็บ **Parameters**
จะเห็นรายการ เช่น `["japaneast","koreacentral","indiasouthcentral",...]` — เลือกตัวที่ใกล้ไทย (บัญชีนี้ใช้ `japaneast`)

### ขั้นที่ 2: สร้าง VM ด้วย template

1. ถ้า public key ของคุณไม่ใช่ตัวที่อยู่ใน `azure/vm-template.json` (ค่า `sshPublicKey`) ให้แก้เป็นผลของ `cat ~/.ssh/id_ed25519.pub` ก่อน
2. คัดลอก template: `pbcopy < deploy/azure/vm-template.json`
3. Portal → ค้นหา **Deploy a custom template** → **Build your own template in the editor**
4. **Cmd+A** → **Cmd+V** → **Save**
5. กรอก:

   | ช่อง | ค่า |
   |---|---|
   | Subscription | Azure for Students |
   | Resource group | Create new → `rg-smartexpiry` |
   | Location | region จากขั้นที่ 1 เช่น `japaneast` |
   | Vm Size | `Standard_B2ats_v2` (ถ้าเต็ม ลอง `Standard_B1s` แล้ว `Standard_B2pts_v2`) |
   | ช่องอื่น | ค่าเริ่มต้น |

6. **Review + create** → **Create** (ราว 2–3 นาที) → เมนู **Outputs** จะได้ `publicIp` และ `dnsName`

ถ้าขึ้น `SkuNotAvailable` (ขนาดนั้นเต็ม): หน้า deployment ที่ Failed → **Redeploy** → เปลี่ยน Vm Size → Create
ถ้าจะเปลี่ยน Location หลังสร้างไม่สำเร็จ ต้องลบ resource group `rg-smartexpiry` ก่อน (ของที่สร้างค้างไว้อยู่คนละ region)

template สร้างให้: VM Ubuntu 24.04, ดิสก์ 64 GB Premium SSD, Public IP แบบ static พร้อมชื่อ DNS,
เปิดพอร์ต 22/80/443, เข้าด้วย SSH key เท่านั้น (ปิดการใช้รหัสผ่าน) และไม่มีการปิดเครื่องอัตโนมัติ

### ขั้นที่ 3: ตั้งค่า VM (ครั้งแรกครั้งเดียว)

```bash
H=smartexpiry-kku.japaneast.cloudapp.azure.com     # ค่า dnsName จาก Outputs
ssh smartexpiry@$H
```

บน VM:

```bash
# swap 2 GB (RAM มีแค่ 1 GB)
sudo fallocate -l 2G /swapfile && sudo chmod 600 /swapfile
sudo mkswap /swapfile && sudo swapon /swapfile
echo '/swapfile none swap sw 0 0' | sudo tee -a /etc/fstab
echo 'vm.swappiness=10' | sudo tee /etc/sysctl.d/99-swap.conf && sudo sysctl -p /etc/sysctl.d/99-swap.conf

# Docker + เวลาไทย
sudo apt-get update && sudo apt-get install -y docker.io docker-compose-v2
sudo usermod -aG docker $USER
sudo timedatectl set-timezone Asia/Bangkok

# สร้าง .env (รหัสฐานข้อมูลและ JWT สุ่มให้ในเครื่อง ไม่ต้องจดออกมา)
mkdir -p ~/smartexpiry && cd ~/smartexpiry && umask 077
cat > .env <<EOF
DOMAIN=smartexpiry-kku.japaneast.cloudapp.azure.com
DB_NAME=expiry
DB_USER=expiry
DB_PASSWORD=$(openssl rand -hex 24)
JWT_SECRET=$(openssl rand -base64 48 | tr -d '\n')
KKU_AI_API_KEY=
KKU_AI_MODEL=gemini-3.5-flash-lite
EXPO_ACCESS_TOKEN=
EOF
nano .env      # ใส่ KKU_AI_API_KEY (key ของ gen.ai.kku.ac.th) ถ้าไม่ใส่ ฟีเจอร์ AI จะใช้ไม่ได้

exit           # ออกแล้วเข้าใหม่ เพื่อให้สิทธิ์ docker มีผล
```

**ห้ามเปลี่ยน `DB_PASSWORD` หลังเปิดใช้ครั้งแรก** — PostgreSQL ตั้งรหัสตอนสร้างฐานข้อมูลครั้งแรกเท่านั้น

### ขั้นที่ 4: deploy

บน Mac (ในโฟลเดอร์ `expiry-system`):

```bash
./deploy/azure/deploy.sh backend      # build jar → อัปโหลด → restart (ครั้งแรกราว 3–5 นาที)
./deploy/azure/deploy.sh logs         # รอจนเห็น "Started ExpirySystemApplication" แล้วกด Ctrl+C
```

`deploy.sh` ใช้ `smartexpiry@smartexpiry-kku.japaneast.cloudapp.azure.com` เป็นค่าเริ่มต้น
ถ้าเครื่องเปลี่ยน ให้ `export AZ_HOST=<user>@<dnsName>` ก่อน

ตรวจ:

```bash
curl -i https://smartexpiry-kku.japaneast.cloudapp.azure.com/api/auth/me
# ต้องได้ HTTP/2 401 = backend ทำงานและ HTTPS ใช้ได้
```

ตารางในฐานข้อมูลถูกสร้างอัตโนมัติตอนเริ่มครั้งแรก ใบรับรอง HTTPS ต่ออายุเองทุก ~60 วัน

### ขั้นที่ 5: backup รายวัน

```bash
ssh smartexpiry@smartexpiry-kku.japaneast.cloudapp.azure.com
crontab -e
# เพิ่มบรรทัด (03:00 เวลาไทย):
0 3 * * * $HOME/smartexpiry/backup.sh >> $HOME/smartexpiry/backups/backup.log 2>&1
```

ดึง backup กลับมาเก็บที่ Mac เป็นระยะ (ถ้า VM หรือบัญชีหาย ข้อมูลจะเหลือแค่ที่นี่):

```bash
./deploy/azure/deploy.sh pull-backups     # เก็บไว้ที่ deploy/backups/ (ไม่ถูก commit)
```

---

## ส่วนที่ 2: สร้างไฟล์ APK

ทำในโฟลเดอร์ **frontend** (โปรเจกต์ React Native)

### ขั้นที่ 1: ผูกโปรเจกต์กับ Expo (ทำครั้งแรกครั้งเดียว)

```bash
npx eas-cli login
npx eas-cli init        # เพิ่ม extra.eas.projectId ลง app.json
```

### ขั้นที่ 2: ชี้แอปไปที่ backend บน Azure

ตั้งไว้แล้วใน `eas.json` ทั้ง profile `preview` และ `development`:

```json
"EXPO_PUBLIC_API_URL": "https://smartexpiry-kku.japaneast.cloudapp.azure.com/api"
```

และ `app.json` ตั้ง `usesCleartextTraffic` เป็น `false` แล้ว (บน Azure ใช้ HTTPS ไม่ต้องอนุญาต HTTP)

ค่าเหล่านี้ถูกฝังตอน build — เปลี่ยน URL ทีหลังต้อง build ใหม่

### ขั้นที่ 3: build

```bash
npx eas-cli build -p android --profile preview
```

build บนคลาวด์ของ Expo ใช้เวลาราว 10–20 นาที เสร็จแล้วจะได้ลิงก์ดาวน์โหลดไฟล์ `.apk`
(ครั้งแรก EAS จะถามว่าจะให้สร้าง keystore ให้ไหม ตอบ Yes — EAS เก็บไว้ให้ ใช้เซ็นทุกเวอร์ชันต่อไป)

### ขั้นที่ 4: แจกไฟล์

```bash
# ในโฟลเดอร์ expiry-system
./deploy/azure/deploy.sh apk ~/Downloads/<ไฟล์ที่ได้>.apk
```

ส่งลิงก์ `https://smartexpiry-kku.japaneast.cloudapp.azure.com/download/` ให้ผู้ใช้
หน้านั้นมีปุ่มดาวน์โหลดและวิธีติดตั้ง (ต้องอนุญาต "ติดตั้งแอปที่ไม่รู้จัก")

### ออกเวอร์ชันใหม่

1. เพิ่ม `android.versionCode` ใน `app.json` ทุกครั้ง (ไม่งั้นติดตั้งทับเวอร์ชันเดิมไม่ได้) และปรับ `version` ตามต้องการ
2. build และอัปโหลดตามขั้นที่ 3–4

### (ไม่บังคับ) Push notification

APK รับแจ้งเตือนวัตถุดิบใกล้หมดอายุได้เมื่อตั้ง Firebase แล้ว:

1. สร้างโปรเจกต์ที่ [Firebase Console](https://console.firebase.google.com) → Add app → Android
   ใส่ package `th.ac.kku.smartexpiry` (ต้องตรงกับ `android.package` ใน `app.json`)
2. ดาวน์โหลด `google-services.json` ไปวางที่ root ของ frontend และเพิ่มใน `app.json`:
   `"android": { "googleServicesFile": "./google-services.json", ... }`
3. Firebase → Project settings → Service accounts → Generate new private key
   แล้วอัปโหลดด้วย `npx eas-cli credentials` → Android → Google Service Account Key for Push Notifications (FCM V1)
4. build APK ใหม่

---

## งานประจำ

| ต้องการ | คำสั่ง (บน Mac ในโฟลเดอร์ `expiry-system`) |
|---|---|
| อัปเดต backend | `./deploy/azure/deploy.sh backend` |
| ดู log | `./deploy/azure/deploy.sh logs` |
| ดูสถานะ/หน่วยความจำ | `./deploy/azure/deploy.sh status` |
| อัปโหลด APK ใหม่ | `./deploy/azure/deploy.sh apk <ไฟล์>` |
| ดึง backup มาเก็บที่ Mac | `./deploy/azure/deploy.sh pull-backups` |
| ดูเครดิตคงเหลือ | Portal → ค้นหา **Education** → Overview |
| เลิกใช้ทั้งหมด (ลบทุกอย่าง) | Portal → Resource groups → `rg-smartexpiry` → **Delete resource group** |

กู้คืนฐานข้อมูลจาก backup (บน VM, ข้อมูลเดิมในตารางจะถูกเขียนทับ — backup ก่อนเสมอ):

```bash
cd ~/smartexpiry
docker compose stop backend
gunzip -c backups/expiry-XXXX.sql.gz | docker compose exec -T postgres psql -U expiry expiry
docker compose start backend
```

## แก้ปัญหา

| อาการ | สาเหตุ / วิธีแก้ |
|---|---|
| สร้าง VM ขึ้น `RequestDisallowedByAzure` | region ไม่อยู่ในรายการที่บัญชีอนุญาต — ดูขั้นที่ 1 |
| สร้าง VM ขึ้น `SkuNotAvailable` | ขนาดนั้นเต็มใน region นั้น — Redeploy แล้วเปลี่ยน Vm Size |
| `curl` ได้ error เรื่องใบรับรอง | Caddy ยังขอใบรับรองไม่สำเร็จ: ตรวจว่าเปิดพอร์ต 80/443 และ `DOMAIN` ใน `.env` ตรงกับ dnsName — ดู `docker compose logs caddy` |
| backend หยุดเอง / หน่วยความจำไม่พอ | `./deploy/azure/deploy.sh status` ตรวจว่ามี swap (`free -h`) |
| ฟีเจอร์ AI ใช้ไม่ได้ | ไม่ได้ใส่ `KKU_AI_API_KEY` ใน `.env` บน VM (แก้แล้วรัน `docker compose up -d` ใน `~/smartexpiry`) |
| SSH เข้าไม่ได้ | ตรวจว่า VM เปิดอยู่ (Portal → Virtual machines) และใช้ key ที่ตรงกับ `sshPublicKey` ใน template |
| แอปขึ้น "เชื่อมต่อเซิร์ฟเวอร์ไม่ได้" | URL ใน `eas.json` ผิด — แก้แล้ว build ใหม่ |
