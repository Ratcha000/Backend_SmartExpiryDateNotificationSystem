# Prompt สำหรับอธิบายโปรเจค Smart Expiry Date Notification System

คุณคือ Senior Software Architect และ Full-Stack Engineer ที่ต้องออกแบบและสร้างระบบจัดการวัตถุดิบและวันหมดอายุสำหรับร้านอาหาร/ครัวให้ครบทั้ง backend และ frontend โดยแยกหน้าที่กันชัดเจน

โปรเจคนี้มีเป้าหมายหลักคือ
- บันทึกวัตถุดิบในร้านอาหารพร้อมวันหมดอายุ
- บันทึกปริมาณวัตถุดิบคงเหลือพร้อมหน่วย เช่น กิโลกรัม ขวด ชิ้น แพ็ก
- ตรวจสอบวัตถุดิบที่ใกล้หมดอายุและหมดอายุแล้ว
- แจ้งเตือนผู้ใช้ล่วงหน้าตามจำนวนวันที่กำหนด
- รองรับการแยกบทบาทผู้ใช้งาน เช่น Manager และ Employee
- รองรับการสแกนวันหมดอายุจากกล้องหรืออัปโหลดรูปภาพ
- รองรับการสร้างเมนูแนะนำจากวัตถุดิบที่ใกล้หมดอายุโดยใช้ AI
- รองรับการติดตามการใช้วัตถุดิบบางส่วนก่อนหมดอายุ
- รองรับ AI recommendation สำหรับการวางแผนซื้อวัตถุดิบรอบถัดไป

ระบบเดิมจากแอป Android มีแนวคิดหลักดังนี้
- ใช้ Firebase Authentication สำหรับล็อกอิน/สมัครสมาชิก
- ใช้ Firestore เป็นฐานข้อมูลหลัก
- มีการจัดการผู้ใช้ ร้านอาหาร วัตถุดิบ และประวัติการใช้งาน
- มีการสแกน OCR เพื่ออ่านข้อความวันหมดอายุจากฉลาก/แพ็กเกจ
- มีระบบแจ้งเตือนอัตโนมัติเมื่อวัตถุดิบใกล้หมดอายุหรือหมดอายุแล้ว
- มีหน้าจอแยกสำหรับ Employee และ Manager

## เป้าหมายของงานที่ต้องทำ

ให้สร้างระบบใหม่โดยแยกเป็น 2 ส่วน

1. Backend
- พัฒนาด้วย Java Spring Boot
- ทำหน้าที่เป็น API กลางของระบบ
- ดูแล business logic, authentication, authorization, validation, notification scheduling และ data persistence

2. Frontend
- เป็น client สำหรับผู้ใช้ปลายทาง
- ทำหน้าที่แสดงผลข้อมูล, รับ input จากผู้ใช้, สแกนวันหมดอายุ, ดูรายการวัตถุดิบ, ดูคำแนะนำเมนู, และจัดการข้อมูลผ่าน API
- frontend สามารถเป็น mobile app หรือ web app ได้ แต่ต้องออกแบบให้ใช้งานง่ายสำหรับงานในร้านอาหาร

## ขอบเขตของระบบ

### 1) User Roles
ระบบต้องรองรับอย่างน้อย 2 บทบาท

- Manager
  - สร้างและจัดการร้านอาหาร
  - สร้าง invite code เพื่อเชิญพนักงานเข้าร้าน
  - ดูภาพรวมสต็อกวัตถุดิบ
  - ดูรายการวัตถุดิบใกล้หมดอายุ/หมดอายุ
  - ดูรายงานและประวัติการใช้งาน
  - จัดการสมาชิกในร้าน

- Employee
  - ล็อกอินเข้าระบบ
  - สแกนวันหมดอายุจากกล้องหรืออัปโหลดรูป
  - เพิ่มวัตถุดิบใหม่
  - แก้ไขสถานะวัตถุดิบ เช่น used, deleted, expired
  - ดูรายการวัตถุดิบของร้าน
  - ดูคำแนะนำเมนูจากวัตถุดิบที่ใกล้หมดอายุ

### 2) Core Features
- Login / Register
- Role-based access control
- Restaurant management
- Ingredient management
- Ingredient expiry tracking
- Quantity-based inventory tracking
- Manual and OCR-based ingredient input
- Notification system
- Suggestion system for menu ideas
- Purchase planning and reorder recommendation
- Usage history tracking
- Offline-friendly behavior on client side หากต้องการ

## Domain Model ที่ควรมี

### User
- id / uid
- email
- displayName
- role: manager หรือ employee
- restaurantId

### Restaurant
- id
- name
- managerId
- inviteCode
- createdAt

### Ingredient
- id
- restaurantId
- name
- lotId optional สำหรับผูกวัตถุดิบหลายรายการที่รับเข้ามาพร้อมกันใน lot เดียว
- lotName optional เช่น เนื้อหมู, ไก่, อาหารทะเล
- category
- initialQuantity
- quantity
- unit
- categoryUnitHint optional สำหรับใช้เป็น preset ฝั่ง UI
- storageLocation optional ที่จัดเก็บ (ข้อความอิสระ ไม่เกิน 100 ตัวอักษร) เช่น "ตู้แช่แข็ง ชั้น 2"
- expiryDate
- notifyDaysBefore
- status: active, used, deleted, expired
- scannedBy
- scannedAt
- lastUsedAt optional
- updatedBy
- createdAt
- updatedAt

### UsageHistory
- id
- ingredientId
- ingredientName
- actionType: added, edited, consumed, restocked, adjusted, used, deleted
- quantityChanged (ค่าสัมบูรณ์เสมอ ทิศทางของ ADJUSTED ดูจาก quantityBefore → quantityAfter)
- unit
- quantityBefore
- quantityAfter
- performedBy (user id)
- performedByName (ชื่อที่แสดงของผู้ทำรายการ ยังได้ชื่อแม้สมาชิกออกจากร้านไปแล้ว)
- performedAt
- restaurantId
- note

### MenuSuggestion
- menuName
- ingredients
- ingredientsInStock
- steps

### IngredientSuggestionGroup
- ingredientName
- daysLeft
- expiryDateFormatted
- menus
- state สำหรับ UI เช่น expanded, loading, hasLoaded

### RestaurantPurchaseSetting
- restaurantId
- buyCycleDays
- nextPlannedPurchaseDate optional
- safetyBufferPercent optional
- updatedAt

### PurchaseRecommendation
- ingredientName
- category
- unit
- currentQuantity
- estimatedConsumptionUntilNextCycle
- recommendedBuyQuantity
- reason
- confidence optional

## Business Rules

- วัตถุดิบทุกชิ้นต้องผูกกับ restaurantId เสมอ
- วัตถุดิบทุกชิ้นต้องมี quantity และ unit ชัดเจน
- quantity ต้องมีค่า >= 0
- initialQuantity ต้องมีค่า >= quantity ตอนสร้างรายการใหม่
- การรับวัตถุดิบหลายชิ้นส่วนในครั้งเดียวควรใช้ batch lot โดยให้วัตถุดิบแต่ละชิ้นเป็น ingredient แยกกัน แต่ใช้ lotId เดียวกัน
- lotId ใช้สำหรับ group รายการที่เข้ามาพร้อมกัน เช่น เนื้อหมู - สันคอหมู, เนื้อหมู - หมูสามชั้น, เนื้อหมู - สะโพกหมู
- วัตถุดิบใน batch lot ใช้ข้อมูลส่วนกลางร่วมกัน เช่น restaurantId, lotName, category, unit, expiryDate, notifyDaysBefore, scannedBy, scannedAt
- quantity ของแต่ละชิ้นส่วนใน batch lot ต้องจัดการแยกกัน เพื่อให้ consume, restock, adjust ได้ตามรายการจริง
- วัตถุดิบที่มีสถานะ active เท่านั้นที่ต้องนำไปคำนวณแจ้งเตือน
- ถ้า daysLeft < 0 ให้ถือว่า expired
- ถ้า daysLeft <= notifyDaysBefore ให้ถือว่าใกล้หมดอายุ
- เมื่อแก้ไขวัตถุดิบ ต้องอัปเดต updatedAt และ updatedBy
- การใช้วัตถุดิบบางส่วนต้องหัก quantity และเก็บประวัติการใช้งาน
- ถ้า quantity เหลือ 0 ให้เปลี่ยนสถานะเป็น used อัตโนมัติ
- ห้าม consume quantity มากกว่าปริมาณคงเหลือ เว้นแต่เป็น flow ปรับสต็อกที่อนุญาตเฉพาะ Manager
- เมื่อ mark ว่า used หรือ delete ต้องเก็บประวัติการใช้งาน
- การเพิ่มวัตถุดิบจาก OCR ต้องรองรับการแก้ไขข้อมูลก่อนบันทึก
- 1 ร้านอาหารสามารถมีสมาชิกหลายคน แต่ทุกคนต้องอยู่ภายใต้ restaurantId เดียวกัน
- buy cycle สำหรับการซื้อวัตถุดิบกำหนดในระดับร้านอาหารสำหรับ v1
- AI reorder recommendation ต้องอิงอย่างน้อย usage history และ buyCycleDays
- category สามารถช่วยแนะนำหน่วยตั้งต้นได้ แต่ unit ที่เก็บใน ingredient record คือ source of truth

## Backend Requirements: Java Spring Boot

ให้ backend เป็นระบบหลักที่รับผิดชอบข้อมูลทั้งหมด ผ่าน REST API และอาจใช้ WebSocket หรือ Scheduled Jobs ตามความเหมาะสม

### 1) Suggested Tech Stack
- Java 17+
- Spring Boot
- Spring Web
- Spring Validation
- Spring Security
- Spring Data JPA หรือ Spring Data MongoDB ตามฐานข้อมูลที่เลือก
- PostgreSQL หรือ MySQL เป็นตัวเลือกหลักสำหรับ relational data
- Redis optional สำหรับ cache / rate limit / session
- Spring Scheduler หรือ Quartz สำหรับงานแจ้งเตือนตามรอบเวลา
- JWT สำหรับ authentication
- Lombok optional
- OpenAPI / Swagger สำหรับเอกสาร API

### 2) Backend Responsibilities
- จัดการสมัครสมาชิกและล็อกอิน
- ออก JWT token
- ตรวจสอบ role ของผู้ใช้
- จัดการร้านอาหารและ invite code
- CRUD วัตถุดิบ
- จัดการ quantity-based inventory และ stock movement
- เก็บ history ของการใช้งาน
- ตรวจสอบวัตถุดิบใกล้หมดอายุอัตโนมัติ
- สร้าง notification payload สำหรับ frontend หรือ push notification service
- เรียก AI service สำหรับ menu suggestions หากต้องการ
- คำนวณแนวโน้มการใช้วัตถุดิบจาก usage history
- สร้างคำแนะนำปริมาณซื้อรอบถัดไปจาก buy cycle และ usage trend

### 3) API ที่ควรมี

Authentication
- POST /api/auth/register
- POST /api/auth/login
- POST /api/auth/refresh
- POST /api/auth/logout
- GET /api/auth/me

Users
- GET /api/users/me
- GET /api/users/{id}
- PUT /api/users/{id}
- GET /api/users?restaurantId=

Restaurants
- POST /api/restaurants
- GET /api/restaurants/{id}
- PUT /api/restaurants/{id}
- GET /api/restaurants/invite/{inviteCode}
- POST /api/restaurants/{id}/invite-code
- GET /api/restaurants/{id}/members

Ingredients
- POST /api/ingredients
- POST /api/ingredients/batch
- GET /api/ingredients?restaurantId=&status=&category=
- GET /api/ingredients/{id}
- PUT /api/ingredients/{id}
- PATCH /api/ingredients/{id}/consume
- PATCH /api/ingredients/{id}/restock
- PATCH /api/ingredients/{id}/adjust-quantity
- PATCH /api/ingredients/{id}/used
- PATCH /api/ingredients/{id}/delete
- PATCH /api/ingredients/{id}/status
- GET /api/ingredients/expiring?restaurantId=
- GET /api/ingredients/expired?restaurantId=
- GET /api/ingredients/low-stock?restaurantId=

Usage History
- POST /api/usage-history
- GET /api/usage-history?restaurantId=&ingredientId=&actionType=
- GET /api/usage-history/{id}

Suggestions
- POST /api/suggestions/menu
- GET /api/suggestions/ingredients/near-expiry?restaurantId=
- GET /api/suggestions/menu/{ingredientName}?restaurantId=
- POST /api/suggestions/menu-cost

Purchase Planning
- GET /api/purchase-settings/{restaurantId}
- PUT /api/purchase-settings/{restaurantId}
- GET /api/purchase-recommendations?restaurantId=
- GET /api/purchase-recommendations/runs?restaurantId=&limit=
- GET /api/purchase-recommendations/runs/{runId}
- POST /api/purchase-recommendations/generate

Notifications
- GET /api/notifications
- GET /api/notifications/unread-count
- POST /api/notifications/test
- PATCH /api/notifications/{id}/read
- PATCH /api/notifications/read-all

OCR / Scan Support
- POST /api/ocr/scan
- POST /api/ocr/scan-image
- POST /api/ocr/extract-expiry-date

### 3.1) API Access Matrix

หมายเหตุ
- `Public` คือ endpoint ที่เรียกได้โดยไม่ต้องล็อกอิน
- `Manager, Employee` คือผู้ใช้ที่ล็อกอินแล้วและอยู่ในขอบเขตข้อมูลของร้านที่ตนมีสิทธิ์เข้าถึง
- endpoint ที่เกี่ยวกับการจัดการร้าน, สมาชิก, หรือรายงานเชิงบริหาร ให้ถือว่า Manager เป็นผู้มีสิทธิ์หลัก

| Method | Endpoint | Role ที่เข้าได้ | หน้าที่ |
| --- | --- | --- | --- |
| POST | `/api/auth/register` | Public | สมัครสมาชิกใหม่และกำหนดบทบาทเริ่มต้นของผู้ใช้ |
| POST | `/api/auth/login` | Public | ล็อกอินเพื่อรับ access token และข้อมูลผู้ใช้ |
| POST | `/api/auth/refresh` | Public | ส่ง `{ "refreshToken": "..." }` เพื่อรับ access token **และ refresh token ใหม่** (rotation: ตัวเก่าถูก revoke ทันที) ถ้า refresh token ไม่ถูกต้อง/หมดอายุ/ถูก revoke ตอบ `401` |
| POST | `/api/auth/logout` | Public (ยืนยันด้วย refresh token ใน body) | ส่ง `{ "refreshToken": "..." }` เพื่อ revoke refresh token นั้นที่ฝั่ง server ตอบ `204` เสมอ (เรียกซ้ำได้) จากนั้น client ต้องล้าง token ที่เก็บไว้ |
| GET | `/api/auth/me` | Manager, Employee | ดึงข้อมูลผู้ใช้ที่ล็อกอินอยู่ในปัจจุบัน |
| GET | `/api/users/me` | Manager, Employee | ดูโปรไฟล์ของผู้ใช้ปัจจุบัน |
| GET | `/api/users/{id}` | Manager, Employee | ดูรายละเอียดผู้ใช้ตามรหัสผู้ใช้ |
| PUT | `/api/users/{id}` | Manager, Employee | แก้ไขข้อมูลผู้ใช้ เช่น display name หรือข้อมูลที่ระบบอนุญาต |
| GET | `/api/users?restaurantId=` | Manager | ดูรายชื่อผู้ใช้ โดยสามารถกรองตามร้านอาหารได้ |
| POST | `/api/restaurants` | Manager | สร้างร้านอาหารใหม่และผูก manager เข้ากับร้าน (body: `name`, `restaurantType` ไม่บังคับ เช่น "ร้านอาหารตามสั่ง", "คาเฟ่") |
| GET | `/api/restaurants/{id}` | Manager, Employee | ดูรายละเอียดร้านอาหารของร้านที่ผู้ใช้สังกัด |
| PUT | `/api/restaurants/{id}` | Manager | แก้ไขข้อมูลร้านอาหาร (`name`, `restaurantType`; ถ้าไม่ส่ง `restaurantType` ค่าเดิมจะถูกล้าง) |
| GET | `/api/restaurants/invite/{inviteCode}` | Public | ตรวจสอบ invite code และดูข้อมูลร้านเบื้องต้นก่อนเข้าร่วม |
| POST | `/api/restaurants/{id}/invite-code` | Manager | สร้างหรือเปลี่ยน invite code สำหรับเชิญพนักงาน |
| GET | `/api/restaurants/{id}/members` | Manager | ดูรายชื่อสมาชิกในร้าน |
| POST | `/api/ingredients` | Manager, Employee | เพิ่มวัตถุดิบใหม่เข้าสู่ระบบของร้าน (รับ `storageLocation` ได้ ไม่บังคับ) |
| POST | `/api/ingredients/batch` | Manager, Employee | เพิ่มวัตถุดิบหลายรายการพร้อมกันใน lot เดียว เช่น เพิ่มเนื้อหมูหลายชิ้นส่วนโดยใช้วันหมดอายุและหน่วยร่วมกัน (`storageLocation` ระดับ lot ใช้กับทุกชิ้น) |
| GET | `/api/ingredients?restaurantId=&status=&category=` | Manager, Employee | ดูรายการวัตถุดิบโดยกรองตามร้าน สถานะ และหมวดหมู่ได้ พร้อมข้อมูล quantity และ unit |
| GET | `/api/ingredients/{id}` | Manager, Employee | ดูรายละเอียดวัตถุดิบรายชิ้น รวมทั้ง quantity คงเหลือและ unit |
| PUT | `/api/ingredients/{id}` | Manager, Employee | แก้ไขข้อมูลวัตถุดิบ เช่น ชื่อ หมวดหมู่ quantity unit วันหมดอายุ การแจ้งเตือน และ `storageLocation` (PUT แทนที่ทั้งก้อน ถ้าไม่ส่ง `storageLocation` ค่าเดิมจะถูกล้าง) |
| PATCH | `/api/ingredients/{id}/consume` | Manager, Employee | หักปริมาณวัตถุดิบตามจำนวนที่ใช้ และบันทึก quantity before/after |
| PATCH | `/api/ingredients/{id}/restock` | Manager, Employee | เพิ่มปริมาณวัตถุดิบในรายการเดิมสำหรับของที่เติมเข้ามา |
| PATCH | `/api/ingredients/{id}/adjust-quantity` | Manager | ปรับ quantity โดยตรงจากการนับของจริงหรือแก้ข้อมูลผิดพลาด body: `{ "quantity": n, "reason": "..." }` (ใช้ `reason` ไม่ใช่ `note`) |
| PATCH | `/api/ingredients/{id}/used` | Manager, Employee | ปิดรายการวัตถุดิบเป็น used แบบ explicit เมื่อไม่ใช้ flow consume เป็นหลัก |
| PATCH | `/api/ingredients/{id}/delete` | Manager | เปลี่ยนสถานะวัตถุดิบเป็น deleted และบันทึกประวัติการใช้งาน (Employee → `403`) |
| PATCH | `/api/ingredients/{id}/status` | Manager, Employee | ปรับสถานะวัตถุดิบตาม workflow ของร้าน การตั้งเป็น `DELETED` หรือแก้วัตถุดิบที่ถูกลบแล้ว ทำได้เฉพาะ Manager (Employee → `403`) |
| GET | `/api/ingredients/expiring?restaurantId=` | Manager, Employee | ดูรายการวัตถุดิบที่ใกล้หมดอายุ |
| GET | `/api/ingredients/expired?restaurantId=` | Manager, Employee | ดูรายการวัตถุดิบที่หมดอายุแล้ว |
| GET | `/api/ingredients/low-stock?restaurantId=` | Manager, Employee | ดูรายการวัตถุดิบที่ปริมาณคงเหลืออยู่ในระดับต่ำเพื่อช่วยวางแผนการซื้อ |
| POST | `/api/usage-history` | Manager, Employee | บันทึกเหตุการณ์การใช้งานหรือการเปลี่ยนแปลงวัตถุดิบ รวมถึง quantity movement |
| GET | `/api/usage-history?restaurantId=&ingredientId=&actionType=` | Manager | ดูประวัติการใช้งานของร้านโดยกรองตามวัตถุดิบหรือประเภทเหตุการณ์ได้ (กรองที่ฐานข้อมูล เรียงใหม่ → เก่า มี `performedByName`) |
| GET | `/api/usage-history/{id}` | Manager | ดูรายละเอียดประวัติการใช้งานแต่ละรายการ |
| POST | `/api/suggestions/menu` | Manager, Employee | ขอเมนูแนะนำจากวัตถุดิบที่มีหรือใกล้หมดอายุ |
| GET | `/api/suggestions/ingredients/near-expiry?restaurantId=` | Manager, Employee | ดูวัตถุดิบใกล้หมดอายุทั้งหมด พร้อมเมนูแนะนำรวมไม่เกิน 3 เมนูที่ใช้วัตถุดิบใกล้หมดอายุก่อน (เรียก AI ครั้งเดียว) |
| GET | `/api/suggestions/menu/{ingredientName}?restaurantId=` | Manager, Employee | ดูเมนูแนะนำที่สัมพันธ์กับวัตถุดิบที่ระบุ โดยใช้ stock ของร้านเพื่อแยกของที่มีและของที่ขาด |
| POST | `/api/suggestions/menu-cost` | Manager, Employee | ประเมินค่าใช้จ่ายของวัตถุดิบที่ต้องซื้อเพิ่ม (`missingIngredients`) ของเมนูที่เลือก จากราคาตลาดของกระทรวงพาณิชย์ |
| GET | `/api/purchase-settings/{restaurantId}` | Manager | ดูค่ารอบการซื้อวัตถุดิบของร้าน เช่น buy cycle days |
| PUT | `/api/purchase-settings/{restaurantId}` | Manager | ตั้งค่าหรือแก้ไขรอบการซื้อวัตถุดิบของร้าน |
| GET | `/api/purchase-recommendations?restaurantId=` | Manager | ดูรายการ recommendation ของรอบล่าสุดที่สำเร็จ |
| GET | `/api/purchase-recommendations/runs?restaurantId=&limit=` | Manager | ดูประวัติการ generate ย้อนหลัง สรุปรอบละ 1 รายการ เรียงใหม่ไปเก่า |
| GET | `/api/purchase-recommendations/runs/{runId}` | Manager | ดูรายละเอียดของรอบใดรอบหนึ่ง พร้อมรายการ recommendation ทั้งหมดของรอบนั้น |
| POST | `/api/purchase-recommendations/generate` | Manager | สั่งให้ระบบคำนวณ recommendation ใหม่จาก stock และ usage history ล่าสุด |
| GET | `/api/notifications` | Manager, Employee | ดูรายการการแจ้งเตือนของผู้ใช้หรือของร้าน |
| POST | `/api/notifications/test` | Manager | ทดสอบการสร้างหรือส่ง notification |
| PATCH | `/api/notifications/{id}/read` | Manager, Employee | ทำเครื่องหมายว่าอ่าน notification แล้ว (ของคนอื่น → `403`) |
| GET | `/api/notifications/unread-count` | Manager, Employee | จำนวน notification ที่ยังไม่อ่านของผู้ใช้ปัจจุบัน ตอบ `{ "count": n }` (ใช้กับ badge กระดิ่ง) |
| PATCH | `/api/notifications/read-all` | Manager, Employee | ทำเครื่องหมายว่าอ่านแล้วทุกรายการของผู้ใช้ปัจจุบัน ตอบ `204` |
| POST | `/api/ocr/scan` | Manager, Employee | สแกนข้อมูลวันหมดอายุจากกล้องหรือแหล่งข้อมูลสด |
| POST | `/api/ocr/scan-image` | Manager, Employee | อัปโหลดรูปภาพเพื่อให้ระบบ OCR อ่านข้อมูล |
| POST | `/api/ocr/extract-expiry-date` | Manager, Employee | แยกและตีความวันหมดอายุจากข้อความหรือผล OCR |

### 3.1.1) HTTP Status Codes และรูปแบบ Error

ทุก error ตอบเป็น JSON รูปแบบเดียวกัน (ทั้งจาก controller และจาก security filter):

```json
{
  "timestamp": "2026-12-07T03:00:00Z",
  "status": 401,
  "error": "Unauthorized",
  "message": "Invalid or expired access token"
}
```

| Status | ความหมาย | สิ่งที่ client ควรทำ |
| --- | --- | --- |
| `400` | input ไม่ถูกต้อง (validation, ข้อมูลไม่ครบ, สถานะไม่อนุญาต เช่น "User is not assigned to any restaurant") | แสดงข้อความให้ผู้ใช้แก้ไข |
| `401` | ไม่มี access token / token ผิดรูปแบบ / token หมดอายุ / ผู้ใช้ของ token ไม่มีแล้ว | เรียก `POST /api/auth/refresh` 1 ครั้งแล้วยิง request เดิมซ้ำ |
| `401` จาก `/api/auth/refresh` | refresh token ไม่ถูกต้อง หมดอายุ หรือถูก revoke แล้ว | ล้าง token แล้วพาผู้ใช้กลับหน้า Login |
| `403` | login แล้วแต่ไม่มีสิทธิ์ (เช่น "Only the manager can ...", "Unauthorized to access this restaurant") | แสดงข้อความ "ไม่มีสิทธิ์" **ห้าม** ถือเป็น session หมดอายุ |
| `500` | ข้อผิดพลาดภายใน server | แสดงข้อความทั่วไป |

ข้อความ `message` ของ `401`:
- ไม่มี header `Authorization` → `"Authentication required"`
- มี Bearer token แต่ใช้ไม่ได้ (ผิดรูปแบบ / หมดอายุ / เป็น refresh token) → `"Invalid or expired access token"`

Refresh token rotation:
- ทุกครั้งที่เรียก `/api/auth/refresh` สำเร็จ จะได้ refresh token ใหม่ client ต้องบันทึกตัวใหม่ทับตัวเดิม
- ถ้านำ refresh token ที่ถูก revoke ไปแล้วมาใช้ซ้ำ (เช่น token หลุด) server จะ revoke refresh token ทั้งหมดของผู้ใช้นั้น และตอบ `401`
- client ควรให้มีการเรียก refresh ได้ทีละครั้ง (request อื่นที่ได้ `401` พร้อมกันให้รอผล refresh ครั้งเดียวกัน) ไม่เช่นนั้น request ที่สองจะใช้ token ที่เพิ่งถูก revoke และทำให้ผู้ใช้ถูก logout
- refresh token มีอายุ 7 วัน (`JWT_REFRESH_EXPIRATION_DAYS`), access token 15 นาที (`JWT_ACCESS_EXPIRATION_MINUTES`)

### 3.2) Ingredient Batch Lot Request Example

ใช้สำหรับ flow รับของเข้าร้านที่มีวัตถุดิบหลายชิ้นส่วนในครั้งเดียว เช่น เพิ่มเนื้อหมู 1 lot แล้วเลือกชิ้นส่วนหลายรายการจาก dropdown

```http
POST /api/ingredients/batch
```

```json
{
  "restaurantId": "restaurant-id",
  "lotName": "เนื้อหมู",
  "category": "meat",
  "unit": "kg",
  "categoryUnitHint": "kg",
  "storageLocation": "ตู้แช่แข็ง ชั้น 2",
  "expiryDate": "2026-08-12",
  "notifyDaysBefore": 2,
  "scannedBy": "user-id",
  "scannedAt": "2026-08-06T09:17:25.457Z",
  "items": [
    {
      "partName": "สันคอหมู",
      "initialQuantity": 2,
      "quantity": 2
    },
    {
      "partName": "หมูสามชั้น",
      "initialQuantity": 3,
      "quantity": 3
    },
    {
      "partName": "สะโพกหมู",
      "initialQuantity": 4,
      "quantity": 4
    }
  ]
}
```

ผลลัพธ์คือระบบสร้าง ingredient แยกตามชิ้นส่วน แต่ทุก record ใช้ lotId เดียวกัน เช่น

- เนื้อหมู - สันคอหมู
- เนื้อหมู - หมูสามชั้น
- เนื้อหมู - สะโพกหมู

### 3.3) AI Menu Suggestion Request Example

ระบบเรียก KKU IntelSphere API จาก backend โดยอ่าน config จาก `.env`

```env
KKU_AI_BASE_URL=https://gen.ai.kku.ac.th/api/v1
KKU_AI_API_KEY=your-kku-api-key
KKU_AI_MODEL=gemini-2.5-flash-lite
```

ขอเมนูจากวัตถุดิบหลายรายการ:

```http
POST /api/suggestions/menu
```

```json
{
  "restaurantId": "restaurant-id",
  "ingredientNames": ["Chicken Breast", "Egg"],
  "maxMenus": 5,
  "language": "th"
}
```

ขอเมนูจากวัตถุดิบ 1 รายการ:

```http
GET /api/suggestions/menu/Chicken%20Breast?restaurantId=restaurant-id
```

ดึงวัตถุดิบใกล้หมดอายุพร้อมเมนูแนะนำ:

```http
GET /api/suggestions/ingredients/near-expiry?restaurantId=restaurant-id
```

ระบบส่งวัตถุดิบใกล้หมดอายุ**ทั้งหมด**พร้อมสต็อกในครัวไปให้ AI **ครั้งเดียว** แล้วให้ AI เลือกวัตถุดิบใกล้หมดอายุมารวมกันทำเมนู โดยใช้ตัวที่ใกล้หมดอายุที่สุดก่อน ผลลัพธ์รวมได้ **ไม่เกิน 3 เมนู** ถ้าไม่มีวัตถุดิบใกล้หมดอายุ ระบบจะคืน `menus: []` โดยไม่เรียก AI

```json
{
  "restaurantId": "restaurant-id",
  "nearExpiryIngredients": [
    { "ingredientId": "ing-1", "ingredientName": "หมูสับ", "category": "meat",
      "quantity": 5.0, "unit": "kg", "expiryDate": "2026-10-19", "daysLeft": 1 }
  ],
  "menus": [ { "menuName": "...", "priority": "HIGH", "reason": "...", "...": "..." } ]
}
```

ผลลัพธ์ของเมนูแนะนำจะมีข้อมูลหลัก:

- menuName
- description
- ingredientsRequired
- ingredientsInStock
- missingIngredients
- steps
- priority
- reason

### 3.4) Menu Cost Estimate (ต้นทุนวัตถุดิบที่ต้องซื้อเพิ่ม)

หลังจาก AI แนะนำเมนู แอปส่ง `missingIngredients` ของเมนูที่ผู้ใช้เลือกมาเพื่อดูว่าต้องจ่ายเงินประมาณเท่าไหร่

แหล่งข้อมูล (กรมการค้าภายใน กระทรวงพาณิชย์ ฟรี ไม่ต้องใช้ key ใช้ราคา**ขายปลีก**):

- **รายการสินค้า** (ชื่อ → รหัส): ไฟล์ `src/main/resources/market/moc-products.tsv` แปลงมาจาก `doc/ข้อมูลสินค้าเกษตร.xlsx` (ดาวน์โหลดจาก [MOC Open Data](https://data.moc.go.th/OpenData/GISProducts)) — ไม่ต้องเรียก API จึงไม่พังเวลา API ล่ม ถ้ากระทรวงเพิ่มสินค้าใหม่ให้ดาวน์โหลด Excel ใหม่แล้วแปลงทับ
- **ราคารายวัน**: `GET https://dataapi.moc.go.th/gis-product-prices?product_id=&from_date=&to_date=` (เอกสารทางการเขียน `gis-product-price` แต่ path นั้นได้ 404)

```env
MARKET_PRICE_BASE_URL=https://dataapi.moc.go.th   # ไม่ต้องตั้งก็ได้ มีค่า default
```

```http
POST /api/suggestions/menu-cost
```

```json
{
  "restaurantId": "restaurant-id",
  "menuName": "ผัดกะเพราไก่",
  "missingIngredients": ["อกไก่", "ไข่ไก่", "น้ำปลา"]
}
```

ผลลัพธ์:

```json
{
  "restaurantId": "restaurant-id",
  "menuName": "ผัดกะเพราไก่",
  "items": [
    { "ingredientName": "อกไก่", "status": "PRICED", "productId": "P11012",
      "productName": "ไก่สดชำแหละ เนื้ออก (เนื้อล้วน)", "quantity": 1, "unit": "กก.",
      "priceMin": 85.00, "priceMax": 90.00, "estimatedCost": 87.50,
      "priceDate": "2026-10-08", "priceSource": "LIVE" },
    { "ingredientName": "ไข่ไก่", "status": "PRICED", "productId": "P11025",
      "productName": "ไข่ไก่ เบอร์ 0", "quantity": 10, "unit": "ฟอง",
      "priceMin": 51.00, "priceMax": 53.00, "estimatedCost": 52.00,
      "priceDate": "2026-10-07", "priceSource": "LAST_KNOWN" },
    { "ingredientName": "น้ำปลา", "status": "NOT_IN_CATALOG" }
  ],
  "totalMin": 136.00,
  "totalMax": 143.00,
  "totalEstimated": 139.50,
  "pricedCount": 2,
  "unpricedIngredients": ["น้ำปลา"],
  "source": "กรมการค้าภายใน กระทรวงพาณิชย์ (ราคาขายปลีก)"
}
```

`status` ของแต่ละรายการ:

| status | ความหมาย | ควรลองใหม่ไหม |
|---|---|---|
| `PRICED` | มีราคา — ดู `priceSource`: `LIVE` = ราคาที่ดึงได้ล่าสุดวันนี้, `LAST_KNOWN` = API กระทรวงล่ม ใช้ราคาล่าสุดที่เคยเก็บไว้ (ดูวันที่ที่ `priceDate`) | - |
| `NOT_IN_CATALOG` | กระทรวงไม่มีสินค้านี้ เช่น น้ำปลา กะเพรา | ไม่ช่วย |
| `MATCH_FAILED` | ยังจับคู่ชื่อกับสินค้าไม่ได้เพราะ AI ไม่พร้อม | ลองใหม่ภายหลัง |
| `PRICE_UNAVAILABLE` | รู้ว่าเป็นสินค้าตัวไหน แต่ API ราคาล่มและยังไม่เคยเก็บราคาไว้ | ลองใหม่ภายหลัง |

รายการที่ไม่ใช่ `PRICED` จะอยู่ใน `unpricedIngredients` และไม่นับในยอดรวม — request ไม่ error

หลักการทำงาน:

- **ปริมาณ** = ปริมาณซื้อขั้นต่ำ 1 หน่วยตามหน่วยราคาของกระทรวง (1 กก., 1 ขีด, 1 ขวด) ยกเว้นไข่คิด 10 ฟอง
- **ราคา** = ราคาล่าสุดภายใน 7 วัน `estimatedCost = (priceMin + priceMax) / 2` × ปริมาณ, cache ในหน่วยความจำวันละครั้งต่อสินค้า และเก็บราคาล่าสุดลงตาราง `market_price_snapshot` ไว้ใช้ตอน API ล่ม
- ถ้า API ราคาล่มระหว่าง request จะเลิกเรียกสำหรับรายการที่เหลือทันที (รอ timeout 5 วินาทีแค่ครั้งเดียว)
- **การจับคู่ชื่อ → รหัสสินค้า** เก็บไว้ในตาราง `ingredient_price_mapping` (ใช้ร่วมทุกร้าน)
  - ชื่อที่เคยจับคู่แล้ว → ใช้รหัสเดิมทันที ไม่เรียก AI
  - ชื่อใหม่ → ค้นจากไฟล์รายการสินค้าแบบข้อความก่อน (เช่น "ไข่ไก่" → "ไข่ไก่ เบอร์ 0") ที่เหลือให้ AI เลือก (เช่น "อกไก่" → "ไก่สดชำแหละ เนื้ออก") แล้วบันทึกผล
  - productId ที่ AI ตอบต้องมีอยู่ในรายการจริง ไม่งั้นไม่ใช้และไม่บันทึก

ตารางสำหรับ production (`ddl-auto: validate`) ต้องสร้างเองบน Supabase:

```sql
create table ingredient_price_mapping (
    id varchar(36) primary key,
    ingredient_name varchar(120) not null unique,
    product_id varchar(20),
    product_name varchar(255),
    match_source varchar(20) not null,
    created_at timestamp with time zone not null
);

create table market_price_snapshot (
    product_id varchar(20) primary key,
    product_name varchar(255),
    unit varchar(30),
    price_min numeric(19, 2) not null,
    price_max numeric(19, 2) not null,
    price_date date not null,
    fetched_at timestamp with time zone not null
);
```

### 4) Backend Workflow

#### Register / Login Flow
1. User สมัครสมาชิก
2. Backend ตรวจ role และ restaurant affiliation
3. ถ้าเป็น manager ให้สร้าง restaurant ได้
4. ถ้าเป็น employee ให้เข้าร้านผ่าน invite code
5. Login สำเร็จแล้วส่ง access token + refresh token และข้อมูล role กลับไป (hash ของ refresh token ถูกเก็บในตาราง `refresh_tokens`)
6. เมื่อ access token หมดอายุ (`401`) client เรียก `/api/auth/refresh` เพื่อรับ token คู่ใหม่ (refresh token ตัวเก่าถูก revoke)
7. Logout: client ส่ง refresh token ไปที่ `/api/auth/logout` เพื่อ revoke แล้วล้าง token ในเครื่อง

#### Ingredient Add Flow
1. Frontend ส่งข้อมูลวัตถุดิบ
2. Backend validate ชื่อ, category, initialQuantity, quantity, unit, expiryDate, notifyDaysBefore
3. ระบบบันทึกลงฐานข้อมูลพร้อม createdAt/updatedAt
4. สร้างประวัติการเพิ่มข้อมูล

#### Ingredient Batch Lot Add Flow
1. ผู้ใช้เลือกประเภทวัตถุดิบหลัก เช่น เนื้อหมู หรือ ไก่
2. Frontend แสดง field ส่วนกลางของ lot เช่น expiryDate, notifyDaysBefore, category, unit
3. ผู้ใช้เลือกชิ้นส่วนจาก dropdown เช่น สันคอหมู, หมูสามชั้น, สะโพกหมู หรือ ปีกบนไก่, น่องไก่
4. ผู้ใช้กดเพิ่มแถวชิ้นส่วนและกรอก quantity ของแต่ละชิ้น
5. Frontend ส่งข้อมูลไปที่ `POST /api/ingredients/batch`
6. Backend สร้าง lotId เดียวกันให้ ingredient ทุกชิ้นใน request
7. Backend สร้าง ingredient แยกตามชิ้นส่วน เช่น `เนื้อหมู - สันคอหมู`, `เนื้อหมู - หมูสามชั้น`
8. Ingredient แต่ละชิ้นยัง consume, restock, adjust, used, delete ได้แยกกัน
9. บันทึก usage history เป็น added แยกตาม ingredient แต่ละรายการ

#### Ingredient Consume Flow
1. Frontend เลือกรายการวัตถุดิบและกรอกจำนวนที่ใช้
2. Backend ตรวจว่า quantity ที่ขอใช้มากกว่า 0 และไม่เกินปริมาณคงเหลือ
3. ระบบหัก quantity คงเหลือ
4. ถ้า quantity เหลือ 0 ให้เปลี่ยนสถานะเป็น used อัตโนมัติ
5. บันทึก usage history พร้อม quantityBefore, quantityChanged, quantityAfter, unit

#### Ingredient Restock / Adjustment Flow
1. Frontend ส่งจำนวนที่ต้องการเพิ่มหรือปรับแก้
2. Backend ตรวจสิทธิ์ของผู้ใช้ โดย adjustment direct quantity ให้ Manager เป็นหลัก
3. ระบบอัปเดต quantity และ updatedAt/updatedBy
4. บันทึก usage history เป็น restocked หรือ adjusted

#### Expiry Check Flow
1. Scheduled job รันทุกวัน
2. Query วัตถุดิบที่ status = active
3. คำนวณ daysLeft จาก expiryDate
4. แยกเป็น expiring และ expired
5. สร้าง notification record หรือส่ง push notification

#### Suggestion Flow
1. ดึงวัตถุดิบที่ใกล้หมดอายุ
2. ส่งข้อมูลวัตถุดิบไปยัง AI service
3. AI คืนเมนูแนะนำ, วัตถุดิบที่ต้องใช้, วัตถุดิบที่มีอยู่, ขั้นตอนทำอาหาร
4. Backend cache ผลลัพธ์ถ้าจำเป็น

#### Purchase Recommendation Flow
1. Manager ตั้งค่า buyCycleDays ของร้าน
2. Backend ดึง usage history และ quantity คงเหลือของวัตถุดิบแต่ละรายการ
3. ระบบคำนวณอัตราการใช้เฉลี่ยต่อวันหรือเฉลี่ยต่อรอบ
4. ประเมินปริมาณที่ต้องใช้จนถึงรอบซื้อครั้งถัดไป
5. AI service หรือ rule engine สร้าง recommendedBuyQuantity พร้อมเหตุผลประกอบ
6. ส่งผลลัพธ์ให้ frontend ใช้เป็นรายการช่วยตัดสินใจก่อนซื้อของเข้าร้าน

## Frontend Requirements

Frontend ต้องเน้นการใช้งานจริงในร้านอาหาร จึงควรเรียบง่าย เร็ว และกดใช้งานได้ในไม่กี่ขั้นตอน

### 1) Suggested Frontend Modules
- Login screen
- Register screen
- Splash screen
- Dashboard screen
- Ingredient list screen
- Ingredient detail / edit screen
- Ingredient consume modal or page
- Ingredient restock / stock adjustment modal
- Ingredient batch lot add screen สำหรับรับของเข้าร้านหลายรายการในครั้งเดียว
- Scan screen for OCR
- Add ingredient dialog or page
- Suggestions screen
- Purchase recommendation screen
- Profile screen
- Settings screen
- Purchase settings screen
- Manager dashboard
- Employee dashboard

### 2) Frontend Features
- แสดงรายการวัตถุดิบแบบ real-time หรือ near real-time
- แสดงสีสถานะตามความเสี่ยงของวันหมดอายุ
- ค้นหาและกรองตาม category
- เรียงลำดับตามวันหมดอายุ
- แสดง quantity คงเหลือและ unit อย่างชัดเจน
- ปัดลบ / mark as used / edit item
- บันทึกการใช้วัตถุดิบบางส่วนด้วยการกรอกจำนวนที่ใช้
- เพิ่ม stock หรือปรับ stock ได้ตามสิทธิ์
- สแกนวันหมดอายุจากกล้อง
- อัปโหลดรูปจาก gallery
- แสดงคำแนะนำเมนูที่ใช้วัตถุดิบใกล้หมดอายุ
- แสดงคำแนะนำปริมาณซื้อรอบถัดไป
- แสดงการแจ้งเตือนและ history

### 3) Frontend UX Requirements
- UI ต้องใช้งานง่ายสำหรับคนทำงานภาคสนาม
- ปุ่มหลักต้องชัดเจน เช่น Scan, Add, Save, Consume, Used, Delete
- ต้องรองรับมือถือเป็นหลัก
- ข้อมูลสำคัญ เช่น days left, status, expiry date, remaining quantity ต้องมองเห็นเร็ว
- ควรมี preset unit ตาม category เช่น เนื้อสัตว์เป็น kg, ซอสเป็น bottle, วัตถุดิบชิ้นนับเป็น pcs
- flow การใช้วัตถุดิบต้องกรอกจำนวนได้เร็วและเห็นยอดคงเหลือทันที
- แสดง empty state และ error state อย่างชัดเจน
- ควรมี loading state ระหว่างดึงข้อมูลหรือสแกน OCR

## OCR / Scan Feature Specification

ระบบสแกนวันหมดอายุควรออกแบบให้รองรับ
- Camera scanning แบบ real-time
- Upload image จาก gallery
- Text recognition ด้วย OCR
- Date pattern detection เช่น dd/MM/yyyy, dd-MM-yyyy, yyyy-MM-dd, MM/yyyy
- มีการ parse ข้อความที่ขึ้นต้นด้วย keyword เช่น EXP, BBF, วันหมดอายุ
- เมื่อเจอวันที่ ให้แสดง preview ก่อนบันทึกจริง
- ผู้ใช้สามารถแก้ไขวันหมดอายุด้วยตนเองก่อน save

## Notification Specification

ระบบแจ้งเตือนควรมีทั้ง
- แจ้งเตือนรายชิ้น เมื่อวัตถุดิบใกล้หมดอายุ
- แจ้งเตือนเมื่อหมดอายุแล้ว
- แจ้งเตือนสรุปแบบกลุ่มถ้ามีหลายรายการ
- กำหนด notification channel ชัดเจน เช่น expiry_alerts

เงื่อนไขแจ้งเตือน
- expired = daysLeft < 0
- expiring = daysLeft <= notifyDaysBefore
- active items ที่ยังไม่ถึงช่วงแจ้งเตือนไม่ต้องแจ้ง

## AI Menu Recommendation Specification

ระบบแนะนำเมนูควรทำงานดังนี้
- ตรวจวัตถุดิบที่ใกล้หมดอายุ
- วิเคราะห์ว่าวัตถุดิบที่มีอยู่สามารถทำเมนูอะไรได้บ้าง
- แสดงเมนูพร้อมส่วนประกอบ
- แสดงวัตถุดิบที่มีในสต็อกและวัตถุดิบที่ยังขาด
- แสดงขั้นตอนการทำแบบสั้นและอ่านง่าย

ถ้าจะเชื่อม AI service ให้ backend เป็นตัวกลางเรียก AI แทน frontend เพื่อควบคุมข้อมูลและความปลอดภัย

## AI Purchase Recommendation Specification

ระบบแนะนำการซื้อวัตถุดิบควรทำงานดังนี้
- ใช้ quantity คงเหลือปัจจุบันของวัตถุดิบแต่ละรายการ
- ใช้ usage history เพื่อคำนวณแนวโน้มการใช้จริง
- ใช้ buyCycleDays ของร้านเพื่อประเมินว่าต้องมีของพอถึงรอบซื้อถัดไป
- แนะนำ recommendedBuyQuantity พร้อม unit เดิมของวัตถุดิบนั้น
- แสดงเหตุผลประกอบ เช่น ใช้เฉลี่ยสูงขึ้น, stock ปัจจุบันไม่พอถึงรอบถัดไป, หรือมีของใกล้หมดอายุที่ควรระวัง
- เปิดทางให้มี safety buffer ในอนาคต เช่น สั่งเพิ่มอีก 10-20% สำหรับวัตถุดิบที่ใช้ผันผวน

ถ้าระบบยังไม่พร้อมใช้ AI เต็มรูปแบบในช่วงแรก สามารถเริ่มจาก rule-based recommendation ก่อน แล้วค่อยเพิ่ม AI explanation ภายหลังได้

## Data Storage Suggestion

ถ้าทำ backend ใหม่ด้วย Spring Boot แนะนำโครงสร้างฐานข้อมูลแบบ relational เช่น

- users
- restaurants
- ingredients
- usage_history
- restaurant_purchase_settings
- notifications
- menu_suggestions
- purchase_recommendations

ความสัมพันธ์หลัก
- restaurant 1 ต่อ many users
- restaurant 1 ต่อ many ingredients
- lotId 1 ต่อ many ingredients ในกรณีรับวัตถุดิบหลายชิ้นส่วนเข้าพร้อมกัน
- ingredient 1 ต่อ many usage_history
- restaurant 1 ต่อ many notifications
- restaurant 1 ต่อ 1 purchase setting สำหรับ v1

## Acceptance Criteria

ระบบถือว่าสมบูรณ์เมื่อ
- ผู้ใช้สมัคร/ล็อกอินได้
- แยก role manager และ employee ได้
- สร้างร้านอาหารและ invite code ได้
- เพิ่ม แก้ไข ลบ เปลี่ยนสถานะวัตถุดิบได้
- เพิ่มวัตถุดิบพร้อม quantity และ unit ได้
- เพิ่มวัตถุดิบหลายชิ้นส่วนใน lot เดียวได้ เช่น เนื้อหมู 1 lot มีสันคอหมู หมูสามชั้น และสะโพกหมู
- ใช้วัตถุดิบบางส่วนและหัก stock ได้
- ระบบ mark วัตถุดิบเป็น used อัตโนมัติเมื่อ quantity หมดได้
- ดูรายการวัตถุดิบและสถานะได้
- สแกนวันหมดอายุจาก OCR ได้
- มี job ตรวจสอบวันหมดอายุอัตโนมัติ
- แจ้งเตือนวัตถุดิบใกล้หมดอายุได้
- ดูคำแนะนำเมนูจากวัตถุดิบใกล้หมดอายุได้
- บันทึกประวัติการใช้งานได้
- ดูประวัติการใช้วัตถุดิบแบบ quantity movement ได้
- Manager ตั้งค่ารอบการซื้อของร้านได้
- ระบบแนะนำปริมาณซื้อรอบถัดไปได้

## สิ่งที่ควรเน้นเวลาพัฒนา

- ออกแบบ backend ให้เป็น source of truth
- อย่าให้ frontend คำนวณ business logic สำคัญเพียงอย่างเดียว
- ตรวจสิทธิ์ทุก endpoint ตาม role และ restaurantId
- ทำ validation ทั้งฝั่ง client และ server
- เก็บ audit trail สำหรับการแก้ไขและลบข้อมูล
- แยกให้ชัดระหว่าง flow consume, restock, และ manual adjustment
- ทำ quantity และ unit ให้เป็น canonical data ของ ingredient แต่ละรายการ
- ใช้ lotId เป็นข้อมูลสำหรับ group รายการที่รับเข้าพร้อมกัน แต่ไม่แทนที่ ingredientId ของแต่ละวัตถุดิบ
- ทำ API ให้พร้อมต่อยอดเป็น mobile app และ web app ได้ในอนาคต

## คำสั่งสุดท้ายสำหรับการพัฒนา

ให้พัฒนาโปรเจคนี้เป็นระบบ Smart Expiry Date Notification System ที่มีโครงสร้างแยก frontend/backend ชัดเจน โดย backend ใช้ Java Spring Boot เป็นหลัก รองรับ authentication, restaurant management, ingredient tracking, quantity-based inventory, OCR ingestion, notification scheduling, usage history, AI menu suggestion, และ AI purchase recommendation ส่วน frontend ให้เป็น client ที่เรียกใช้งานผ่าน REST API และเน้นประสบการณ์ใช้งานที่รวดเร็ว เข้าใจง่าย และเหมาะกับบริบทของร้านอาหารหรือครัวจริง
