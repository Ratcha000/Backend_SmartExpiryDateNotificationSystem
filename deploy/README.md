# Deploy บน Azure และสร้างไฟล์ APK

คู่มือนี้พาเอา backend ขึ้น Azure (ใช้สิทธิ์ Azure for Students) แล้วสร้างไฟล์ APK ให้คนดาวน์โหลดไปติดตั้ง
ใช้ได้จากทุกที่ผ่านอินเทอร์เน็ต ไม่ต้องต่อ VPN

> ถ้าจะรันบน VM ของคณะ (ใช้ภายในมหาวิทยาลัย / ผ่าน VPN) ดู [README-faculty-vm.md](README-faculty-vm.md) แทน

## ภาพรวม

```
มือถือ (APK) ──HTTPS──▶ Azure VM  B2ats v2 (2 vCPU, RAM 1 GB)
                          ├─ Caddy    HTTPS อัตโนมัติ, /api → backend, /download → APK
                          └─ Backend  Spring Boot ใน Docker
                                  │ SSL
                                  ▼
                     Azure Database for PostgreSQL  B1ms (32 GB, backup อัตโนมัติ 7 วัน)

URL: https://<ชื่อ DNS>.southeastasia.cloudapp.azure.com
     /api/...     ให้แอปเรียก
     /download/   หน้าดาวน์โหลด APK
```

| ไฟล์ใน `deploy/azure/` | หน้าที่ |
|---|---|
| `docker-compose.yml` | backend + Caddy (ฐานข้อมูลใช้ของ Azure ไม่ได้รันบน VM) |
| `Caddyfile` | reverse proxy + ขอใบรับรอง HTTPS จาก Let's Encrypt ให้เอง |
| `Dockerfile` | image ที่ใช้ไฟล์ jar ที่ build มาจาก Mac แล้ว |
| `.env.example` | ค่าที่ต้องตั้งบน VM |
| `deploy.sh` | รันบน Mac: build + อัปโหลด + restart, อัปโหลด APK, ดู log |
| `backup.sh` | รันบน VM: backup ฐานข้อมูลรายวัน |

## ค่าใช้จ่าย

ใช้เฉพาะขนาดที่ Azure for Students ให้ฟรีรายเดือน (ตรวจเงื่อนไขล่าสุดที่หน้า Free services ในบัญชีของคุณ):

| ทรัพยากร | ขนาด | ค่าใช้จ่าย |
|---|---|---|
| VM | Standard_B2ats_v2 | ฟรี 750 ชม./เดือน (เปิดได้ทั้งเดือน) |
| ดิสก์ OS | 64 GB Premium SSD (P6) | อยู่ในโควตาฟรี |
| PostgreSQL Flexible Server | Burstable B1ms, 32 GB | ฟรี 750 ชม./เดือน |
| Public IP (Standard, static) | – | ~3–4 USD/เดือน หักจากเครดิต |

**สร้างผิดขนาดเพียงตัวเดียวก็เริ่มหักเครดิตทันที** — ตั้ง budget alert ก่อน (ขั้นที่ 1) และอย่าสร้าง Bastion, Load Balancer หรือดิสก์เสริม

## สิ่งที่ต้องมีบน Mac

- บัญชี [Azure for Students](https://azure.microsoft.com/free/students/) (สมัครด้วยอีเมลมหาวิทยาลัย ไม่ต้องใช้บัตรเครดิต)
- SSH key: `~/.ssh/id_ed25519.pub` (ถ้าไม่มี สร้างด้วย `ssh-keygen -t ed25519`)
- Java 21 (ใช้ build backend)
- Node.js + โปรเจกต์ frontend (ใช้สร้าง APK)
- บัญชี [Expo](https://expo.dev/signup) (ฟรี, ใช้ build APK บนคลาวด์)

---

## ส่วนที่ 1: เอา backend ขึ้น Azure

### ขั้นที่ 1: เปิดเทอร์มินัล Azure และตั้ง budget alert

**แนะนำ: ใช้ Azure Cloud Shell** (เทอร์มินัลในเบราว์เซอร์ มี `az` ล็อกอินไว้แล้ว)

1. เข้า [portal.azure.com](https://portal.azure.com) → กดไอคอน `>_` (Cloud Shell) แถบบนขวา
2. เลือก **Bash** → **No storage account required** (ไม่สร้าง storage ไม่เสียเงิน) → เลือก subscription "Azure for Students" → Apply

> `az login` บน Mac ใช้ไม่ได้กับบัญชีมหาวิทยาลัย: ขึ้น *"Your sign-in was successful but does not meet the criteria
> to access this resource"* เพราะนโยบาย Conditional Access ของมหาวิทยาลัยอนุญาตแค่ Portal ในเบราว์เซอร์
> Cloud Shell ใช้สิทธิ์เดียวกับ Portal จึงใช้ได้
> (ถ้าบัญชีของคุณไม่ติดนโยบายนี้ จะใช้ `brew install azure-cli` + `az login` บน Mac ก็ได้ คำสั่งเหมือนกัน)

ตรวจบัญชี:

```bash
az account show -o table     # ต้องเห็น subscription "Azure for Students"
```

ตั้ง budget alert ใน Azure Portal: **Cost Management → Budgets → Add** ตั้งงบ 10 USD/เดือน
และให้ส่งอีเมลเมื่อใช้ถึง 50% และ 100%

### ขั้นที่ 2: สร้าง VM

หาค่า 2 อย่างจาก **Mac** ก่อน (Cloud Shell ไม่มีไฟล์ key ของ Mac และ `ifconfig.me` ใน Cloud Shell จะได้ IP ของ Cloud Shell ไม่ใช่ของคุณ):

```bash
# รันบน Mac
cat ~/.ssh/id_ed25519.pub        # public key (เปิดเผยได้ ไม่ใช่ความลับ)
curl -s https://ifconfig.me      # IP ปัจจุบันของ Mac
```

ตั้งตัวแปรใน Cloud Shell ไว้ใช้ทั้งขั้นที่ 2–3 (ใช้หน้าต่างเดิม ถ้า Cloud Shell หลุดต้องตั้งใหม่):

```bash
SSH_PUBKEY="ssh-ed25519 AAAA...ค่าจาก Mac"
MY_IP="ค่า IP จาก Mac"
RG=rg-smartexpiry
LOC=southeastasia                  # สิงคโปร์ ใกล้ไทยที่สุด
VM=smartexpiry-vm
DNS=smartexpiry-kku                # ต้องไม่ซ้ำใครใน region -> URL: $DNS.southeastasia.cloudapp.azure.com
PG=smartexpiry-db-$RANDOM          # ชื่อเซิร์ฟเวอร์ฐานข้อมูล ต้องไม่ซ้ำทั้ง Azure
DB_PASSWORD="$(openssl rand -base64 24 | tr -d '/+=')Aa1"
echo "จดไว้: PG=$PG  DB_PASSWORD=$DB_PASSWORD"
```

```bash
az group create -n $RG -l $LOC

az vm create -g $RG -n $VM -l $LOC \
  --image Ubuntu2404 \
  --size Standard_B2ats_v2 \
  --admin-username azureuser \
  --ssh-key-values "$SSH_PUBKEY" \
  --public-ip-sku Standard \
  --public-ip-address-dns-name $DNS \
  --os-disk-size-gb 64 --storage-sku Premium_LRS

# เปิด HTTP/HTTPS ให้ทุกคน (Caddy ต้องใช้พอร์ต 80 ตอนขอใบรับรอง)
az vm open-port -g $RG -n $VM --port 80,443 --priority 1010

# SSH เปิดเฉพาะ IP ของเครื่องคุณ (ย้ายเครือข่าย เช่น จากมหาวิทยาลัยไปบ้าน = IP เปลี่ยน ต้องรันใหม่)
az network nsg rule update -g $RG --nsg-name ${VM}NSG -n default-allow-ssh \
  --source-address-prefixes "$MY_IP/32"

VM_IP=$(az vm show -d -g $RG -n $VM --query publicIps -o tsv); echo $VM_IP
```

### ขั้นที่ 3: สร้างฐานข้อมูล

```bash
az postgres flexible-server create -g $RG -n $PG -l $LOC \
  --tier Burstable --sku-name Standard_B1ms \
  --storage-size 32 --version 16 \
  --admin-user expiryadmin --admin-password "$DB_PASSWORD" \
  --public-access $VM_IP \
  --backup-retention 7 --yes

az postgres flexible-server db create -g $RG -s $PG -d expiry
```

`--public-access $VM_IP` = ให้เชื่อมต่อฐานข้อมูลได้จาก VM เท่านั้น
ชื่อ host ของฐานข้อมูลคือ `$PG.postgres.database.azure.com`

### ขั้นที่ 4: ตั้งค่า VM

```bash
ssh azureuser@$DNS.southeastasia.cloudapp.azure.com
```

บน VM:

```bash
# swap 2 GB (RAM มีแค่ 1 GB)
sudo fallocate -l 2G /swapfile && sudo chmod 600 /swapfile
sudo mkswap /swapfile && sudo swapon /swapfile
echo '/swapfile none swap sw 0 0' | sudo tee -a /etc/fstab

# Docker
curl -fsSL https://get.docker.com | sudo sh
sudo usermod -aG docker $USER

# ตรวจว่าเรียก KKU AI จากนอกมหาวิทยาลัยได้ (ได้ 2xx/401 = เชื่อมต่อได้, timeout = ฟีเจอร์ AI จะใช้ไม่ได้)
curl -s -o /dev/null -w '%{http_code}\n' --max-time 10 https://gen.ai.kku.ac.th/api/v1/models

exit   # ออกแล้ว ssh เข้าใหม่ เพื่อให้สิทธิ์ docker มีผล
```

สร้างไฟล์ `.env` บน VM:

```bash
ssh azureuser@$DNS.southeastasia.cloudapp.azure.com
mkdir -p ~/smartexpiry && cd ~/smartexpiry
nano .env
```

ใส่ค่าตาม [azure/.env.example](azure/.env.example):

```env
DOMAIN=smartexpiry-kku.southeastasia.cloudapp.azure.com
DB_HOST=<ค่า $PG>.postgres.database.azure.com
DB_NAME=expiry
DB_USER=expiryadmin
DB_PASSWORD=<ค่า $DB_PASSWORD>
JWT_SECRET=<ผลจาก openssl rand -base64 48>
KKU_AI_API_KEY=<key ของ gen.ai.kku.ac.th>
```

```bash
chmod 600 .env && exit
```

### ขั้นที่ 5: deploy

บน Mac (ในโฟลเดอร์ `expiry-system`):

```bash
export AZ_HOST=azureuser@smartexpiry-kku.southeastasia.cloudapp.azure.com
./deploy/azure/deploy.sh backend
./deploy/azure/deploy.sh logs     # รอจนเห็น "Started ExpirySystemApplication" แล้วกด Ctrl+C
```

ตรวจ:

```bash
curl -i https://smartexpiry-kku.southeastasia.cloudapp.azure.com/api/auth/me
# ต้องได้ HTTP/2 401 = backend ทำงานและ HTTPS ใช้ได้
```

ตารางในฐานข้อมูลถูกสร้างอัตโนมัติตอนเริ่มครั้งแรก

### ขั้นที่ 6: backup รายวัน

```bash
ssh $AZ_HOST
crontab -e
# เพิ่มบรรทัด:
0 3 * * * $HOME/smartexpiry/backup.sh >> $HOME/smartexpiry/backups/backup.log 2>&1
```

ดึง backup กลับมาเก็บที่ Mac เป็นระยะ (เผื่อบัญชีหรือเครดิตมีปัญหา):

```bash
rsync -av "$AZ_HOST:smartexpiry/backups/*.sql.gz" ./backups/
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

แก้ `eas.json` ทั้ง profile `preview` และ `development`:

```json
"EXPO_PUBLIC_API_URL": "https://smartexpiry-kku.southeastasia.cloudapp.azure.com/api"
```

แก้ `app.json`: เปลี่ยน `usesCleartextTraffic` เป็น `false`
(ตั้งเป็น `true` ไว้สำหรับ VM คณะที่ใช้ HTTP เท่านั้น บน Azure ใช้ HTTPS แล้วไม่ต้องอนุญาต HTTP)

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

ส่งลิงก์ `https://smartexpiry-kku.southeastasia.cloudapp.azure.com/download/` ให้ผู้ใช้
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

| ต้องการ | คำสั่ง (บน Mac, ตั้ง `AZ_HOST` แล้ว) |
|---|---|
| อัปเดต backend | `./deploy/azure/deploy.sh backend` |
| ดู log | `./deploy/azure/deploy.sh logs` |
| ดูสถานะ/หน่วยความจำ | `./deploy/azure/deploy.sh status` |
| อัปโหลด APK ใหม่ | `./deploy/azure/deploy.sh apk <ไฟล์>` |
| ดูเครดิตคงเหลือ | Azure Portal → Subscriptions → Azure for Students → Overview |
| เลิกใช้ทั้งหมด (ลบทุกอย่าง) | `az group delete -n rg-smartexpiry` |

กู้คืนฐานข้อมูลจาก backup (บน VM):

```bash
cd ~/smartexpiry && set -a && source .env && set +a
gunzip -c backups/expiry-XXXX.sql.gz | docker run --rm -i -e PGPASSWORD="$DB_PASSWORD" postgres:16-alpine \
  psql "host=$DB_HOST dbname=$DB_NAME user=$DB_USER sslmode=require"
```

## แก้ปัญหา

| อาการ | สาเหตุ / วิธีแก้ |
|---|---|
| `curl` ได้ error เรื่องใบรับรอง | Caddy ยังขอใบรับรองไม่สำเร็จ: ตรวจว่าเปิดพอร์ต 80/443 แล้ว และ `DOMAIN` ใน `.env` ตรงกับชื่อ DNS ของ VM — ดู `docker compose logs caddy` |
| backend ต่อฐานข้อมูลไม่ได้ | firewall ของ PostgreSQL ไม่มี IP ของ VM: `az postgres flexible-server firewall-rule create -g rg-smartexpiry -n <PG> -r allow-vm --start-ip-address <VM_IP> --end-ip-address <VM_IP>` |
| backend หยุดเอง / หน่วยความจำไม่พอ | ดู `./deploy/azure/deploy.sh status` ตรวจว่ามี swap (`free -h`) |
| ฟีเจอร์ AI ใช้ไม่ได้ | KKU AI อาจไม่เปิดให้เรียกจากนอกมหาวิทยาลัย (ตรวจในขั้นที่ 4) หรือไม่ได้ใส่ `KKU_AI_API_KEY` |
| SSH เข้าไม่ได้ | IP ของคุณเปลี่ยน (เช่น ย้ายจากเน็ตมหาวิทยาลัยไปเน็ตบ้าน): ใน Cloud Shell รัน `az network nsg rule update -g rg-smartexpiry --nsg-name smartexpiry-vmNSG -n default-allow-ssh --source-address-prefixes <IP ใหม่>/32` |
| `az login` บน Mac ขึ้น "does not meet the criteria to access this resource" | นโยบายของมหาวิทยาลัยบล็อก CLI: ใช้ Cloud Shell ใน Portal แทน (ขั้นที่ 1) |
| แอปขึ้น "เชื่อมต่อเซิร์ฟเวอร์ไม่ได้" | URL ใน `eas.json` ผิด หรือยังเป็นค่า `CHANGE_ME_VM_IP` — แก้แล้ว build ใหม่ |
