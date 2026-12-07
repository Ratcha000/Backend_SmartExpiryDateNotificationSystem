# ตาราง Endpoint และสิทธิ์การเข้าถึง

อ้างอิงจากโค้ดในโปรเจกต์ `expiry-system` ณ ปัจจุบัน โดยดูจาก `SecurityConfig`, controller และ service logic จริง

## คำอธิบายสิทธิ์

- `Public` = เรียกได้โดยไม่ต้องมี Access Token
- `Manager` = ผู้ใช้ role `MANAGER`
- `Employee` = ผู้ใช้ role `EMPLOYEE`
- ถ้ามีเงื่อนไขเพิ่ม เช่น ต้องเป็นคนในร้านเดียวกัน หรือทำได้เฉพาะบางกรณี จะระบุในคอลัมน์ `หน้าที่`

## 1. Authentication

| Method | Endpoint | Public | Manager | Employee | หน้าที่ |
| --- | --- | --- | --- | --- | --- |
| GET | `/` | ✓ | ✓ | ✓ | redirect ไปหน้า Swagger UI |
| POST | `/api/auth/register` | ✓ | ✓ | ✓ | สมัครสมาชิกใหม่ รองรับทั้ง manager และ employee |
| POST | `/api/auth/login` | ✓ | ✓ | ✓ | เข้าสู่ระบบและรับ access token/refresh token |
| POST | `/api/auth/refresh` | ✓ | ✓ | ✓ | ต่ออายุด้วย refresh token ได้ access + refresh token ใหม่ (ตัวเก่าถูก revoke) token ใช้ไม่ได้ → `401` |
| POST | `/api/auth/logout` | ✓ | ✓ | ✓ | body `{ "refreshToken": "..." }` revoke refresh token ที่ server ตอบ `204` เสมอ (ไม่ต้องใช้ access token เพื่อให้ logout ได้แม้ access token หมดอายุ) |
| GET | `/api/auth/me` | ✗ | ✓ | ✓ | ดูข้อมูลผู้ใช้ที่ login อยู่ |

## 2. Users

| Method | Endpoint | Public | Manager | Employee | หน้าที่ |
| --- | --- | --- | --- | --- | --- |
| GET | `/api/users/me` | ✗ | ✓ | ✓ | ดูข้อมูลบัญชีของตัวเอง |
| GET | `/api/users/{id}` | ✗ | ✓ | ✓ | ดูข้อมูลผู้ใช้ตาม id |
| PUT | `/api/users/{id}` | ✗ | ✓ | ✓ | แก้ไขข้อมูลผู้ใช้ โดย employee แก้ได้เฉพาะตัวเอง ส่วน manager แก้ผู้ใช้ในร้านเดียวกันได้ |
| GET | `/api/users` | ✗ | ✓ | ✓ | ดูรายชื่อผู้ใช้ทั้งหมด หรือกรองด้วย `restaurantId` |

## 3. Restaurants

| Method | Endpoint | Public | Manager | Employee | หน้าที่ |
| --- | --- | --- | --- | --- | --- |
| POST | `/api/restaurants` | ✗ | ✓ | ✗ | สร้างร้านอาหารใหม่ เฉพาะ manager ที่ยังไม่สังกัดร้าน |
| GET | `/api/restaurants/{id}` | ✗ | ✓ | ✓ | ดูข้อมูลร้านตาม id โดยต้องเป็นสมาชิกของร้านนั้น |
| GET | `/api/restaurants/me` | ✗ | ✓ | ✓ | ดูข้อมูลร้านของผู้ใช้ปัจจุบัน |
| PUT | `/api/restaurants/{id}` | ✗ | ✓ | ✗ | แก้ไขข้อมูลร้าน เฉพาะ manager เจ้าของร้าน |
| GET | `/api/restaurants/invite/{inviteCode}` | ✗ | ✓ | ✓ | ดูข้อมูลร้านจาก invite code |
| POST | `/api/restaurants/join` | ✗ | ✗ | ✓ | เข้าร่วมร้านด้วย invite code เฉพาะ employee ที่ยังไม่สังกัดร้าน |
| POST | `/api/restaurants/{id}/invite-code` | ✗ | ✓ | ✗ | สร้าง invite code ใหม่ เฉพาะ manager เจ้าของร้าน |
| GET | `/api/restaurants/{id}/members` | ✗ | ✓ | ✓ | ดูสมาชิกในร้าน โดยต้องเป็นสมาชิกของร้านนั้น |

## 4. Ingredients

| Method | Endpoint | Public | Manager | Employee | หน้าที่ |
| --- | --- | --- | --- | --- | --- |
| POST | `/api/ingredients` | ✗ | ✓ | ✓ | เพิ่มวัตถุดิบใหม่ในร้านของตัวเอง |
| GET | `/api/ingredients` | ✗ | ✓ | ✓ | ดูรายการวัตถุดิบ โดยส่ง `restaurantId` และ filter เพิ่มได้ |
| GET | `/api/ingredients/{id}` | ✗ | ✓ | ✓ | ดูรายละเอียดวัตถุดิบตาม id |
| PUT | `/api/ingredients/{id}` | ✗ | ✓ | ✓ | แก้ไขข้อมูลวัตถุดิบ รวมถึง `storageLocation` |
| PATCH | `/api/ingredients/{id}/consume` | ✗ | ✓ | ✓ | ตัดจำนวนวัตถุดิบจากการใช้งาน |
| PATCH | `/api/ingredients/{id}/restock` | ✗ | ✓ | ✓ | เติมสต็อกวัตถุดิบ |
| PATCH | `/api/ingredients/{id}/adjust-quantity` | ✗ | ✓ | ✗ | ปรับจำนวนคงเหลือโดยตรง เฉพาะ manager |
| PATCH | `/api/ingredients/{id}/used` | ✗ | ✓ | ✓ | ทำเครื่องหมายว่าวัตถุดิบถูกใช้หมดแล้ว |
| PATCH | `/api/ingredients/{id}/delete` | ✗ | ✓ | ✗ | ลบแบบ soft delete เฉพาะ manager (employee → `403`) |
| PATCH | `/api/ingredients/{id}/status` | ✗ | ✓ | ✓ | เปลี่ยนสถานะวัตถุดิบ ยกเว้นตั้งเป็น `DELETED` หรือแก้ของที่ถูกลบแล้ว ซึ่งทำได้เฉพาะ manager |
| GET | `/api/ingredients/expiring` | ✗ | ✓ | ✓ | ดูวัตถุดิบที่ใกล้หมดอายุในร้าน |
| GET | `/api/ingredients/expired` | ✗ | ✓ | ✓ | ดูวัตถุดิบที่หมดอายุในร้าน |
| GET | `/api/ingredients/low-stock` | ✗ | ✓ | ✓ | ดูวัตถุดิบที่สต็อกต่ำในร้าน |

## 5. Usage History

| Method | Endpoint | Public | Manager | Employee | หน้าที่ |
| --- | --- | --- | --- | --- | --- |
| POST | `/api/usage-history` | ✗ | ✓ | ✓ | สร้างประวัติการใช้งานวัตถุดิบ |
| GET | `/api/usage-history` | ✗ | ✓ | ✗ | ดูรายการประวัติการใช้งานของร้าน เฉพาะ manager |
| GET | `/api/usage-history/{id}` | ✗ | ✓ | ✗ | ดูรายละเอียดประวัติการใช้งานตาม id เฉพาะ manager |

## 6. Purchase Planning

| Method | Endpoint | Public | Manager | Employee | หน้าที่ |
| --- | --- | --- | --- | --- | --- |
| GET | `/api/purchase-settings/{restaurantId}` | ✗ | ✓ | ✗ | ดูค่าตั้งรอบซื้อของร้าน ถ้ายังไม่เคยตั้งจะคืนค่า default |
| PUT | `/api/purchase-settings/{restaurantId}` | ✗ | ✓ | ✗ | ตั้งวันซื้อของ เวลาแจ้งเตือน จำนวนรอบย้อนหลัง และ % เผื่อกันขาด |
| POST | `/api/purchase-recommendations/generate` | ✗ | ✓ | ✗ | สั่ง generate คำแนะนำการซื้อทันที บันทึกเป็นรอบใหม่ `source=MANUAL` |
| GET | `/api/purchase-recommendations?restaurantId=` | ✗ | ✓ | ✗ | ดูรายการของรอบล่าสุดที่สำเร็จ |
| GET | `/api/purchase-recommendations/runs?restaurantId=&limit=` | ✗ | ✓ | ✗ | ดูประวัติการ generate ย้อนหลัง สรุปรอบละ 1 รายการ เรียงใหม่ไปเก่า รวมรอบที่ล้มเหลว |
| GET | `/api/purchase-recommendations/runs/{runId}` | ✗ | ✓ | ✗ | ดูรายละเอียดรอบใดรอบหนึ่ง พร้อมรายการทั้งหมดของรอบนั้น ต้องเป็นรอบของร้านตัวเอง |

## 7. Menu Suggestions

| Method | Endpoint | Public | Manager | Employee | หน้าที่ |
| --- | --- | --- | --- | --- | --- |
| POST | `/api/suggestions/menu` | ✗ | ✓ | ✓ | ขอเมนูแนะนำจากวัตถุดิบที่เลือก ต้องเป็นคนในร้านเดียวกัน |
| GET | `/api/suggestions/ingredients/near-expiry?restaurantId=` | ✗ | ✓ | ✓ | ดูวัตถุดิบใกล้หมดอายุทั้งหมด พร้อมเมนูแนะนำรวมไม่เกิน 3 เมนู |
| GET | `/api/suggestions/menu/{ingredientName}?restaurantId=` | ✗ | ✓ | ✓ | ดูเมนูแนะนำจากวัตถุดิบ 1 รายการ |
| POST | `/api/suggestions/menu-cost` | ✗ | ✓ | ✓ | ประเมินค่าใช้จ่ายของวัตถุดิบที่ต้องซื้อเพิ่ม จากราคาตลาดของกระทรวงพาณิชย์ |

## 8. Notifications

| Method | Endpoint | Public | Manager | Employee | หน้าที่ |
| --- | --- | --- | --- | --- | --- |
| GET | `/api/notifications` | ✗ | ✓ | ✓ | รายการ notification ของผู้ใช้ปัจจุบัน |
| GET | `/api/notifications/unread-count` | ✗ | ✓ | ✓ | จำนวนที่ยังไม่อ่าน `{ "count": n }` |
| PATCH | `/api/notifications/{id}/read` | ✗ | ✓ | ✓ | อ่านแล้ว 1 รายการ (ต้องเป็นของตัวเอง ไม่ใช่ → `403`) |
| PATCH | `/api/notifications/read-all` | ✗ | ✓ | ✓ | อ่านแล้วทุกรายการของตัวเอง ตอบ `204` |

## 9. เอกสารระบบ

| Method | Endpoint | Public | Manager | Employee | หน้าที่ |
| --- | --- | --- | --- | --- | --- |
| GET | `/swagger-ui.html` | ✓ | ✓ | ✓ | หน้า Swagger UI |
| GET | `/swagger-ui/**` | ✓ | ✓ | ✓ | static asset ของ Swagger UI |
| GET | `/v3/api-docs/**` | ✓ | ✓ | ✓ | OpenAPI schema |

## หมายเหตุสำคัญจากโค้ดจริง

- Status code: ไม่มี/ผิด/หมดอายุ access token → `401`; login แล้วแต่ไม่มีสิทธิ์ (role ไม่ถึง หรือไม่ใช่ร้านของตัวเอง) → `403`; input ไม่ถูกต้อง → `400` (รายละเอียดใน `api.md` หัวข้อ 3.1.1)

- หลาย endpoint ในหมวด `Ingredients`, `Restaurants` และ `Usage History` แม้ role จะผ่าน แต่ยังต้องเป็นผู้ใช้ที่อยู่ใน `restaurantId` เดียวกันด้วย
- `GET /api/users` และ `GET /api/users/{id}` ตอนนี้เปิดให้ผู้ใช้ที่ login แล้วทุก role เรียกได้ เพราะไม่มีการเช็ก role เพิ่มใน service
- `PUT /api/users/{id}` มีพฤติกรรมพิเศษ: ถ้าเป็น manager สามารถแก้ข้อมูลผู้ใช้ในร้านเดียวกันได้ แต่การเปลี่ยน `role` ในโค้ดปัจจุบันจะเกิดขึ้นได้เฉพาะกรณีแก้บัญชีของตัวเอง
