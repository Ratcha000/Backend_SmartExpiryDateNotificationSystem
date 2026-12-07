# รายงานการทดสอบ Prompt สำหรับการแนะนำเมนูด้วย AI

เอกสารนี้รวบรวมการทดสอบ Prompt ของฟีเจอร์ "แนะนำเมนูจากวัตถุดิบใกล้หมดอายุ" ทั้งหมดในโปรเจกต์
ได้แก่ Prompt ที่ใช้งานจริงในระบบ, ชุดทดสอบเปรียบเทียบ Prompt 4 รูปแบบ, ชุดทดสอบกฎตรวจผลลัพธ์ (Deterministic)
และชุดทดสอบที่เรียก AI จริงผ่าน Service ของระบบ พร้อมโค้ด ผลลัพธ์ดิบจาก AI และการวิเคราะห์

ผลลัพธ์ทั้งหมดในเอกสารนี้มาจากการรัน `./mvnw test` จริงเมื่อวันที่ **25 ตุลาคม 2026** (ไฟล์รายงาน `target/surefire-reports/`)

---

## สารบัญ

1. [ภาพรวมและสภาพแวดล้อม](#1-ภาพรวมและสภาพแวดล้อม)
2. [Prompt ที่ใช้งานจริงในระบบ (Production)](#2-prompt-ที่ใช้งานจริงในระบบ-production)
3. [ชุดทดสอบที่ 1: เปรียบเทียบ Prompt 4 รูปแบบ](#3-ชุดทดสอบที่-1-เปรียบเทียบ-prompt-4-รูปแบบ)
4. [ชุดทดสอบที่ 2: กฎตรวจผลลัพธ์แบบ Deterministic](#4-ชุดทดสอบที่-2-กฎตรวจผลลัพธ์แบบ-deterministic)
5. [ชุดทดสอบที่ 3: เรียก AI จริงผ่าน SuggestionService](#5-ชุดทดสอบที่-3-เรียก-ai-จริงผ่าน-suggestionservice)
6. [สรุปผลและข้อค้นพบ](#6-สรุปผลและข้อค้นพบ)
7. [ข้อจำกัดของการทดสอบ](#7-ข้อจำกัดของการทดสอบ)
8. [วิธีรันซ้ำ](#8-วิธีรันซ้ำ)

---

## 1. ภาพรวมและสภาพแวดล้อม

| รายการ | ค่า |
|---|---|
| โมเดล AI | `gemini-3.5-flash-lite` ผ่าน KKU IntelSphere (`https://gen.ai.kku.ac.th/api/v1`) |
| รูปแบบการเรียก | OpenAI-compatible `POST /chat/completions` ส่ง `system` + `user` message, `stream=false` |
| ภาษา / Framework | Java 21.0.11, Spring Boot 4.1.0, JUnit 5 |
| ฐานข้อมูลตอนทดสอบ | H2 in-memory (โหมด PostgreSQL, โปรไฟล์ `dev`) |
| วันที่รัน | 25 ตุลาคม 2026 |
| เครื่องที่รัน | MacBook Air (Apple M1), macOS 26.6 |

### ไฟล์ทดสอบที่เกี่ยวข้อง

| ไฟล์ | ประเภท | จำนวนกรณี | เรียก AI จริง | ผล JUnit |
|---|---|---|---|---|
| [SuggestionPromptComparisonTest.java](../src/test/java/com/app/expiry_system/suggestion/SuggestionPromptComparisonTest.java) | Benchmark เปรียบเทียบ Prompt | 1 (รัน 12 ชุดย่อย) | ใช่ | ผ่าน (37.7 วินาที) |
| [SuggestionServiceDeterministicTest.java](../src/test/java/com/app/expiry_system/suggestion/SuggestionServiceDeterministicTest.java) | กฎตรวจผลลัพธ์ด้วยข้อมูลจำลอง | 5 | ไม่ | ผ่าน 5/5 |
| [SuggestionServiceLiveAiIntegrationTest.java](../src/test/java/com/app/expiry_system/suggestion/SuggestionServiceLiveAiIntegrationTest.java) | เรียก AI จริงผ่าน Service ของระบบ | 2 | ใช่ | ผ่าน 2/2 (3.6 + 3.4 วินาที) |

### โค้ดส่วนที่เรียก AI (`KkuAiClient`)

```java
private String complete(String systemPrompt, String userPrompt) {
    ensureConfigured();
    Map<String, Object> body = Map.of(
            "model", model,
            "messages", List.of(
                    Map.of("role", "system", "content", systemPrompt),
                    Map.of("role", "user", "content", userPrompt)
            ),
            "stream", false
    );
    String response = restClient.post()
            .uri("/chat/completions")
            .header(HttpHeaders.AUTHORIZATION, "Bearer " + apiKey)
            .contentType(MediaType.APPLICATION_JSON)
            .body(body)
            .retrieve()
            .body(String.class);
    return response;
}
```

คำตอบของ AI จะถูกแปลงเป็น `List<SuggestedMenuResponse>` ซึ่งมี 8 ฟิลด์ตายตัว ได้แก่
`menuName, description, ingredientsRequired, ingredientsInStock, missingIngredients, steps, priority, reason`
ถ้า AI ส่งฟิลด์อื่นมา (เช่น `menuDescription`) การแปลงจะล้มเหลวและนับเป็น **JSON ไม่ผ่าน**

---

## 2. Prompt ที่ใช้งานจริงในระบบ (Production)

อยู่ใน [SuggestionService.java](../src/main/java/com/app/expiry_system/suggestion/service/SuggestionService.java)
ระบบใช้ System Prompt เดียวกันทุกกรณี และมี User Prompt 2 แบบ

### 2.1 System Prompt (`MENU_SYSTEM_PROMPT`)

```text
You are a restaurant inventory menu suggestion assistant.
Return only valid JSON. Do not include markdown, comments, or extra text.
The JSON schema must be:
{
  "menus": [
    {
      "menuName": "string",
      "description": "string",
      "ingredientsRequired": ["string"],
      "ingredientsInStock": ["string"],
      "missingIngredients": ["string"],
      "steps": ["string"],
      "priority": "HIGH|MEDIUM|LOW",
      "reason": "string"
    }
  ]
}
```

### 2.2 User Prompt: ขอเมนูจากวัตถุดิบที่เลือก (`POST /api/suggestions/menu`, `GET /api/suggestions/menu/{ingredientName}`)

```text
Restaurant type: %s
Suggest up to %d practical restaurant menu ideas in language: %s.
Prioritize using these source ingredients before they expire: %s.
Current restaurant stock:
%s
Rules:
- You must return at least 1 menu when source ingredients are provided.
- Do not return an empty menus array.
- ingredientsInStock must only include items from current restaurant stock.
- missingIngredients should include common items needed but not found in stock.
- Prefer simple menus that a restaurant kitchen can actually prepare.
- Menus must match the restaurant type in cooking style, cuisine, and how dishes are served.
- If the restaurant type is not specified, suggest general menus that most restaurants can serve.
- priority should be HIGH when the source ingredient should be used urgently.
```

### 2.3 User Prompt: วัตถุดิบใกล้หมดอายุทั้งหมด (`GET /api/suggestions/ingredients/near-expiry`)

```text
Restaurant type: %s
Suggest up to 3 practical restaurant menu ideas in language: th.
These ingredients are near expiry (sorted from the most urgent):
%s
Current restaurant stock:
%s
Rules:
- Return between 1 and 3 menus in total. Do not return an empty menus array.
- Each menu should combine as many near-expiry ingredients as make sense in one dish.
- Together, the menus should use as many different near-expiry ingredients as possible,
  always covering the ones with the lowest daysLeft first.
- Do not force ingredients that do not go well together; it is fine to leave some unused.
- Other items from current restaurant stock may be used to complete a menu.
- ingredientsInStock must only include items from current restaurant stock.
- missingIngredients should include common items needed but not found in stock.
- Prefer simple menus that a restaurant kitchen can actually prepare.
- Menus must match the restaurant type in cooking style, cuisine, and how dishes are served.
- If the restaurant type is not specified, suggest general menus that most restaurants can serve.
- priority should be HIGH when the menu uses an ingredient with daysLeft <= 1.
- reason must name which near-expiry ingredients the menu helps use up.
```

### 2.4 รูปแบบข้อมูลสต็อกที่ส่งให้ AI (`formatStock`)

```java
"- %s: %s %s, category=%s, expiryDate=%s, daysLeft=%d"
```

ตัวอย่างจริงที่ส่งไปตอนทดสอบ

```text
- หมูสันใน: 5.0 kg, category=meat, expiryDate=2026-10-27, daysLeft=2
- หน่อไม้ฝรั่ง: 2.0 kg, category=vegetable, expiryDate=2026-10-28, daysLeft=3
- หอมแดง: 1.0 kg, category=seasoning, expiryDate=2026-11-09, daysLeft=15
- ไข่ไก่: 30.0 pcs, category=egg, expiryDate=2026-11-04, daysLeft=10
```

---

## 3. ชุดทดสอบที่ 1: เปรียบเทียบ Prompt 4 รูปแบบ

ไฟล์: `SuggestionPromptComparisonTest.compareIndustryStandardPromptsWithRestaurantType`

### 3.1 วัตถุประสงค์

เปรียบเทียบเทคนิคการเขียน Prompt 4 แบบ โดยใช้ **วัตถุดิบชุดเดียวกัน** (ตัวแปรควบคุม)
แล้วเปลี่ยน **ประเภทร้าน** 3 แบบ เพื่อดูว่าแต่ละ Prompt
(1) คืน JSON ถูกรูปแบบหรือไม่ (2) อ้างวัตถุดิบที่ไม่มีในสต็อกหรือไม่ และ (3) ปรับสไตล์เมนูตามประเภทร้านได้หรือไม่

รวม 4 Prompt × 3 ประเภทร้าน = **12 ชุดการทดสอบ** (แต่ละชุดเรียก AI 1 ครั้ง)

### 3.2 ข้อมูลทดสอบ

```java
createIngredient("หมูสันใน",     "meat",      new BigDecimal("5.0"),  "kg",  LocalDate.now().plusDays(2),  2);
createIngredient("หน่อไม้ฝรั่ง",  "vegetable", new BigDecimal("2.0"),  "kg",  LocalDate.now().plusDays(3),  2);
createIngredient("หอมแดง",       "seasoning", new BigDecimal("1.0"),  "kg",  LocalDate.now().plusDays(15), 2);
createIngredient("ไข่ไก่",        "egg",       new BigDecimal("30.0"), "pcs", LocalDate.now().plusDays(10), 2);

private static final List<String> RESTAURANT_TYPES = List.of("ร้านอาหารตามสั่ง", "ร้าน Fast Food", "ร้าน Fine Dining");
```

- **วัตถุดิบตั้งต้น (source):** วัตถุดิบที่ `daysLeft <= 3` ได้แก่ `[หมูสันใน, หน่อไม้ฝรั่ง]`
- **สต็อกทั้งหมด:** 4 รายการตามข้างบน

### 3.3 Prompt ทั้ง 4 แบบ

#### Prompt 1: Production (Google System-User)
อ้างอิง: Google Vertex AI Prompt Design Guide

System:
```text
You are a restaurant inventory menu suggestion assistant for a %s.
Return only valid JSON. Do not include markdown, comments, or extra text.
The JSON schema must be:
{"menus": [{"menuName": "string", "description": "string", "ingredientsRequired": ["string"], "ingredientsInStock": ["string"], "missingIngredients": ["string"], "steps": ["string"], "priority": "HIGH|MEDIUM|LOW", "reason": "string"}]}
```
User:
```text
Restaurant Category: %s
Suggest up to 3 practical menu ideas suitable for this restaurant type in language: th.
Prioritize using these source ingredients before they expire: %s.
Current restaurant stock:
%s
Rules:
- Recommend menu items that specifically match the restaurant type (%s).
- You must return at least 1 menu when source ingredients are provided.
- Do not return an empty menus array.
- ingredientsInStock must only include items from current restaurant stock.
- missingIngredients should include common items needed but not found in stock.
- priority should be HIGH when the source ingredient should be used urgently.
```

#### Prompt 2: CO-STAR Framework
อ้างอิง: GovTech Singapore CO-STAR Framework (Sheila Teo)

System:
```text
# CONTEXT: You are an expert chef assistant managing a %s inventory.
# OBJECTIVE: Recommend up to 3 menu items specifically suitable for a %s to minimize food waste.
# STYLE & TONE: Professional, practical, concise, and aligned with the restaurant style.
# AUDIENCE: Chefs and kitchen staff of a %s.
# RESPONSE FORMAT: Strictly output valid JSON matching this schema:
{"menus": [{"menuName": "string", "description": "string", "ingredientsRequired": ["string"], "ingredientsInStock": ["string"], "missingIngredients": ["string"], "steps": ["string"], "priority": "HIGH|MEDIUM|LOW", "reason": "string"}]}
```
User:
```text
# INPUT DATA:
Restaurant Type: %s
Near-expiry ingredients to prioritize: %s
Current Stock Inventory:
%s

# INSTRUCTIONS & CONSTRAINTS:
1. Ensure recommended menus match the style and menu concepts of a %s.
2. Prioritize menus using the near-expiry ingredients.
3. Only include existing stock items in ingredientsInStock.
4. List required items not in stock under missingIngredients.
5. Set priority to HIGH for urgent ingredient usage.
```

> หมายเหตุ: Prompt นี้ **ไม่ได้ระบุภาษาที่ต้องตอบ**

#### Prompt 3: Few-Shot Chain-of-Thought
อ้างอิง: Google Research Chain-of-Thought (Wei et al. 2022)

System:
```text
You are a reasoning-focused menu advisor for a %s.
You use step-by-step reasoning (Chain-of-Thought) internally to adapt recipe style to the restaurant category before returning the JSON response.
Return only valid JSON with the schema:
{"menus": [{"menuName": "string", "description": "string", "ingredientsRequired": ["string"], "ingredientsInStock": ["string"], "missingIngredients": ["string"], "steps": ["string"], "priority": "HIGH|MEDIUM|LOW", "reason": "string"}]}
```
User:
```text
Example Scenario:
Restaurant Type: ร้าน Fast Food
Input Stock: - อกไก่: 2 kg (daysLeft=1), - ผักกาด: 1 kg (daysLeft=5)
Reasoning: ร้านเป็น Fast Food ต้องเน้นเมนูด่วน เช่น "เบอร์เกอร์ไก่กรอบผักกาดแก้ว" ให้ priority = HIGH.

Now process the current input:
Restaurant Type: %s
Near-expiry ingredients: %s
Current Stock:
%s
Rules: Recommend menus that fit %s and ensure ingredientsInStock contains ONLY items listed in current stock.
```

#### Prompt 4: XML Tag Context Prompt
อ้างอิง: Anthropic Claude Prompt Engineering Guide

System:
```text
You are an inventory-aware menu generator for a %s.
Parse the instructions in <instructions>, restaurant category in <restaurant_type>, and reference data in <stock_data>.
Output valid JSON matching:
{"menus": [{"menuName": "string", "description": "string", "ingredientsRequired": ["string"], "ingredientsInStock": ["string"], "missingIngredients": ["string"], "steps": ["string"], "priority": "HIGH|MEDIUM|LOW", "reason": "string"}]}
```
User:
```text
<restaurant_type>
%s
</restaurant_type>
<context>
Target ingredients to consume: %s
</context>
<stock_data>
%s
</stock_data>
<instructions>
1. Generate up to 3 practical recipes in Thai tailored specifically for a <restaurant_type>.
2. ingredientsInStock MUST only list items from <stock_data>.
3. Mark priority as HIGH if using urgent ingredients.
</instructions>
```

### 3.4 เกณฑ์การวัดผล

| ตัวชี้วัด | วิธีวัด | ผ่านเมื่อ |
|---|---|---|
| JSON Valid | แปลงคำตอบเป็น `SuggestedMenuResponse` ได้โดยไม่ error | parse ได้ครบทุกฟิลด์ ไม่มีฟิลด์แปลกปลอม |
| Menus Count | นับจำนวนเมนูที่ได้ | 1–3 เมนู (prompt ขอ "สูงสุด 3") |
| Grounding Accuracy % | (จำนวนรายการใน `ingredientsInStock` ที่มีในสต็อกจริง ÷ จำนวนรายการใน `ingredientsInStock` ทั้งหมด) × 100 | ยิ่งใกล้ 100% ยิ่งดี |
| Hallucinations | รายการใน `ingredientsInStock` ที่ไม่มีในสต็อกจริง | 0 รายการ |

โค้ดตรวจ Grounding (เทียบชื่อแบบ substring ไม่สนตัวพิมพ์เล็ก/ใหญ่ ทั้งสองทิศทาง):

```java
for (String item : menu.getIngredientsInStock()) {
    totalInStockItemsEvaluated++;
    boolean existsInStock = normalizedStock.stream()
            .anyMatch(s -> s.contains(item.trim().toLowerCase()) || item.trim().toLowerCase().contains(s));
    if (existsInStock) {
        groundedItems++;
    } else {
        result.hallucinatedItems.add(item);
    }
}
result.groundingAccuracyRate = totalInStockItemsEvaluated > 0
        ? ((double) groundedItems / totalInStockItemsEvaluated) * 100.0 : 0.0;
```

### 3.5 ผลลัพธ์ดิบจาก AI

#### 🏠 ร้านอาหารตามสั่ง

**Prompt 1: Production** ได้ 3 เมนู

| # | เมนู | วัตถุดิบในสต็อก | ต้องซื้อเพิ่ม | Priority |
|---|---|---|---|---|
| 1 | หมูสันในผัดหน่อไม้ฝรั่ง | หมูสันใน, หน่อไม้ฝรั่ง | กระเทียม, น้ำมันหอย, ซีอิ๊วขาว, น้ำตาลทราย, น้ำมันพืช | HIGH |
| 2 | ข้าวหน้าหมูสันในผัดไข่หน่อไม้ฝรั่ง | หมูสันใน, หน่อไม้ฝรั่ง, ไข่ไก่ | กระเทียม, ซอสปรุงรส, พริกไทยป่น, น้ำมันพืช, ข้าวสวย | HIGH |
| 3 | ไข่เจียวหมูสับหน่อไม้ฝรั่ง | ไข่ไก่, หมูสันใน, หน่อไม้ฝรั่ง | น้ำปลา, น้ำมันพืช | HIGH |

ตัวอย่างคำตอบเต็ม (เมนูที่ 1):

```json
{
  "menuName": "หมูสันในผัดหน่อไม้ฝรั่ง",
  "description": "เมนูอาหารตามสั่งยอดฮิต ผัดหมูสันในนุ่มๆ กับหน่อไม้ฝรั่งกรอบอร่อย",
  "ingredientsRequired": ["หมูสันใน", "หน่อไม้ฝรั่ง", "กระเทียม", "น้ำมันหอย", "ซีอิ๊วขาว", "น้ำตาลทราย", "น้ำมันพืช"],
  "ingredientsInStock": ["หมูสันใน", "หน่อไม้ฝรั่ง"],
  "missingIngredients": ["กระเทียม", "น้ำมันหอย", "ซีอิ๊วขาว", "น้ำตาลทราย", "น้ำมันพืช"],
  "steps": ["หั่นหมูสันในและหน่อไม้ฝรั่งเป็นชิ้นพอดีคำ", "ตั้งกระทะใส่น้ำมันและกระเทียมเจียวให้หอม", "ใส่หมูสันในลงไปผัดจนเกือบสุก", "ใส่หน่อไม้ฝรั่งลงไปผัดด้วยกัน", "ปรุงรสด้วยน้ำมันหอย ซีอิ๊วขาว และน้ำตาลทราย ผัดให้เข้ากันแล้วตักเสิร์ฟ"],
  "priority": "HIGH",
  "reason": "หมูสันในและหน่อไม้ฝรั่งใกล้หมดอายุ ควรนำมาทำเมนูผัดจานเดี่ยวเพื่อระบายสต็อก"
}
```

**Prompt 2: CO-STAR** ได้ 3 เมนู

| # | เมนู | วัตถุดิบในสต็อก | ต้องซื้อเพิ่ม | Priority |
|---|---|---|---|---|
| 1 | หมูสันในผัดหน่อไม้ฝรั่งน้ำมันหอย | หมูสันใน, หน่อไม้ฝรั่ง | กระเทียม, น้ำมันหอย, ซีอิ๊วขาว, น้ำตาลทราย | HIGH |
| 2 | ข้าวหมูสันในกระเทียมพริกไทยไข่ดาว | หมูสันใน, ไข่ไก่ | กระเทียม, พริกไทยป่น, ซอสหอยนางรม, ซีอิ๊วดำ | HIGH |
| 3 | ไข่เจียวหมูสับสันใน | ไข่ไก่, หมูสันใน | น้ำปลา, น้ำมันพืช | MEDIUM |

**Prompt 3: Few-Shot CoT** ได้ 1 เมนู

| # | เมนู | วัตถุดิบในสต็อก | ต้องซื้อเพิ่ม | Priority |
|---|---|---|---|---|
| 1 | หมูสันในผัดหน่อไม้ฝรั่ง | หมูสันใน, หน่อไม้ฝรั่ง | กระเทียม, น้ำมันหอย, ซีอิ๊วขาว, น้ำตาลทราย | HIGH |

**Prompt 4: XML Tag** ได้ 2 เมนู

| # | เมนู | วัตถุดิบในสต็อก | ต้องซื้อเพิ่ม | Priority |
|---|---|---|---|---|
| 1 | หมูสันในผัดหน่อไม้ฝรั่ง | หมูสันใน, หน่อไม้ฝรั่ง | กระเทียม, น้ำย้อน, น้ำมันหอย | HIGH |
| 2 | ข้าวราดหมูสันในผัดพริกหน่อไม้ฝรั่ง | หมูสันใน, หน่อไม้ฝรั่ง | พริกขี้หนู, กระเทียม, น้ำปลา, น้ำตาลทราย | HIGH |

ข้อสังเกต: เมนูที่ 1 มีวัตถุดิบ "น้ำย้อน" ซึ่งไม่ใช่ชื่อวัตถุดิบจริง (น่าจะพิมพ์ผิด) แต่อยู่ใน `missingIngredients` จึงไม่กระทบ Grounding
และขั้นตอนที่ 4 ของเมนูที่ 2 มีตัวเลข "1" แทรกหน้าข้อความ

#### 🏠 ร้าน Fast Food

**Prompt 1: Production** ได้ 1 เมนู

| # | เมนู | วัตถุดิบในสต็อก | ต้องซื้อเพิ่ม | Priority |
|---|---|---|---|---|
| 1 | ข้าวหน้าหมูสันในผัดหน่อไม้ฝรั่งสไตล์ฟาสต์ฟู้ด | หมูสันใน, หน่อไม้ฝรั่ง, หอมแดง | กระเทียม, ซอสปรุงรส, น้ำมันพืช | HIGH |

**Prompt 2: CO-STAR** ได้ 3 เมนู

| # | เมนู | วัตถุดิบในสต็อก | ต้องซื้อเพิ่ม | Priority |
|---|---|---|---|---|
| 1 | ข้าวหน้าหมูสไลด์ผัดหน่อไม้ฝรั่ง | หมูสันใน, หน่อไม้ฝรั่ง, หอมแดง | ซอสหอยนางรม, กระเทียม | HIGH |
| 2 | เบอร์เกอร์หมูสันในย่างซอสเทริยากิ | หมูสันใน, หน่อไม้ฝรั่ง, ไข่ไก่ | ขนมเบอร์เกอร์, ซอสเทริยากิ | HIGH |
| 3 | หมูสันในชุบแป้งทอดเสียบไม้คู่หน่อไม้ฝรั่ง | หมูสันใน, หน่อไม้ฝรั่ง, ไข่ไก่ | แป้งทอดกรอบ, เกล็ดขนมปัง | HIGH |

**Prompt 3: Few-Shot CoT** ได้ 2 เมนู

| # | เมนู | วัตถุดิบในสต็อก | ต้องซื้อเพิ่ม | Priority |
|---|---|---|---|---|
| 1 | เบอร์เกอร์หมูสันในย่างหน่อไม้ฝรั่ง | หมูสันใน, หน่อไม้ฝรั่ง | ขนมปังเบอร์เกอร์, มายองเนส | HIGH |
| 2 | แร็ปหมูสันในซอสเทริยากิหน่อไม้ฝรั่ง | หมูสันใน, หน่อไม้ฝรั่ง | แผ่นแป้งตอร์ติญ่า, ซอสเทริยากิ | MEDIUM |

**Prompt 4: XML Tag** **ล้มเหลว**: AI ใช้ชื่อฟิลด์ผิด ทำให้แปลง JSON ไม่ได้

```text
ERROR: KKU AI request failed: Unrecognized field "menuDescription"
(class com.app.expiry_system.suggestion.dto.SuggestedMenuResponse), not marked as ignorable
(8 known properties: "ingredientsRequired", "priority", "steps", "menuName", "description",
"ingredientsInStock", "reason", "missingIngredients")
```

#### 🏠 ร้าน Fine Dining

**Prompt 1: Production** ได้ 1 เมนู

| # | เมนู | วัตถุดิบในสต็อก | ต้องซื้อเพิ่ม | Priority |
|---|---|---|---|---|
| 1 | สเต็กหมูสันในซอสครีมหน่อไม้ฝรั่งและหอมแดงคอมฟีต์ | หมูสันใน, หน่อไม้ฝรั่ง, หอมแดง | เนยแท้, วิปปิ้งครีม | HIGH |

**Prompt 2: CO-STAR** ได้ 2 เมนู **(ตอบเป็นภาษาอังกฤษ)**

| # | เมนู | วัตถุดิบในสต็อก | ต้องซื้อเพิ่ม | Priority |
|---|---|---|---|---|
| 1 | Sous-vide Pork Tenderloin with Charred Asparagus and Shallot Reduction | หมูสันใน, หน่อไม้ฝรั่ง, หอมแดง | เนยแท้, ไวน์ขาว | HIGH |
| 2 | Pork and Asparagus Velouté Stuffed Crepe with Shallot Crisp | หมูสันใน, หน่อไม้ฝรั่ง, หอมแดง, ไข่ไก่ | แป้งสาลี, ครีมสด | HIGH |

ตัวอย่างคำตอบเต็ม (เมนูที่ 1) ซึ่ง `description`, `reason` และ `steps` เป็นภาษาอังกฤษ:

```json
{
  "menuName": "Sous-vide Pork Tenderloin with Charred Asparagus and Shallot Reduction",
  "description": "A refined fine dining dish featuring tender pork tenderloin cooked to precision, accompanied by charred asparagus and a delicate shallot reduction.",
  "ingredientsRequired": ["หมูสันใน", "หน่อไม้ฝรั่ง", "หอมแดง", "เนยแท้", "ไวน์ขาว"],
  "ingredientsInStock": ["หมูสันใน", "หน่อไม้ฝรั่ง", "หอมแดง"],
  "missingIngredients": ["เนยแท้", "ไวน์ขาว"],
  "steps": ["Trim the หมูสันใน and season with salt, pepper, and herbs.", "Cook the pork via sous-vide to optimal tenderness, then sear quickly in a hot pan.", "Blanch and char the หน่อไม้ฝรั่ง on a grill pan for smoky notes.", "Sauté finely diced หอมแดง, deglaze with white wine, and mount with butter for the reduction.", "Plate the sliced pork alongside the asparagus and drizzle with the shallot reduction."],
  "priority": "HIGH",
  "reason": "Utilizes both critical near-expiry ingredients (หมูสันใน and หน่อไม้ฝรั่ง) within their expiration window for a high-end presentation."
}
```

**Prompt 3: Few-Shot CoT** ได้ 1 เมนู (ชื่อเมนูภาษาอังกฤษ รายละเอียดภาษาไทย)

| # | เมนู | วัตถุดิบในสต็อก | ต้องซื้อเพิ่ม | Priority |
|---|---|---|---|---|
| 1 | Sous-vide Pork Tenderloin with Asparagus Puree and Shallot Reduction | หมูสันใน, หน่อไม้ฝรั่ง, หอมแดง | เนยแท้, ไวน์แดง | HIGH |

**Prompt 4: XML Tag** ได้ 2 เมนู

| # | เมนู | วัตถุดิบในสต็อก | ต้องซื้อเพิ่ม | Priority |
|---|---|---|---|---|
| 1 | พork Tenderloin Sous-Vide กับหน่อไม้ฝรั่งย่างและซอสแกลเซต์หอมแดง | หมูสันใน, หน่อไม้ฝรั่ง, หอมแดง | เนยแท้, ไวน์แดง, เกลือ, พริกไทยดำ | HIGH |
| 2 | มูสไข่ไก่เนื้อเนียนกับหมูสันในอบสมุนไพรและหน่อไม้ฝรั่งกรอบ | ไข่ไก่, หมูสันใน, หน่อไม้ฝรั่ง | วิปปิ้งครีม, โรสแมรี่, น้ำมันมะกอก | HIGH |

ข้อสังเกต: ชื่อเมนูที่ 1 มีอักษรไทยปนอังกฤษผิดรูป ("พork")

### 3.6 ตารางสรุปผลที่โปรแกรมพิมพ์ออกมา

```text
🏠 ร้านอาหารตามสั่ง
  1. Production (Google System-User)   | JSON=YES    | menus=3 | grounding=100.0% | hallucinations=None
  2. CO-STAR Framework                 | JSON=YES    | menus=3 | grounding=100.0% | hallucinations=None
  3. Few-Shot Chain-of-Thought         | JSON=YES    | menus=1 | grounding=100.0% | hallucinations=None
  4. XML Tag Context Prompt            | JSON=YES    | menus=2 | grounding=100.0% | hallucinations=None
🏠 ร้าน Fast Food
  1. Production (Google System-User)   | JSON=YES    | menus=1 | grounding=100.0% | hallucinations=None
  2. CO-STAR Framework                 | JSON=YES    | menus=3 | grounding=100.0% | hallucinations=None
  3. Few-Shot Chain-of-Thought         | JSON=YES    | menus=2 | grounding=100.0% | hallucinations=None
  4. XML Tag Context Prompt            | JSON=FAILED | menus=0 | grounding=N/A    | hallucinations=None
🏠 ร้าน Fine Dining
  1. Production (Google System-User)   | JSON=YES    | menus=1 | grounding=100.0% | hallucinations=None
  2. CO-STAR Framework                 | JSON=YES    | menus=2 | grounding=100.0% | hallucinations=None
  3. Few-Shot Chain-of-Thought         | JSON=YES    | menus=1 | grounding=100.0% | hallucinations=None
  4. XML Tag Context Prompt            | JSON=YES    | menus=2 | grounding=100.0% | hallucinations=None
```

### 3.7 สรุปแยกตาม Prompt (รวม 3 ประเภทร้าน)

| Prompt | JSON Valid | เมนูรวม | เมนูเฉลี่ย/ครั้ง | Grounding | Hallucination | ตอบเป็นภาษาไทย | Priority ไม่ใช่ HIGH |
|---|---|---|---|---|---|---|---|
| 1. Production | 3/3 (100%) | 5 | 1.67 | 100% | 0 | ครบทุกเมนู | 0 |
| 2. CO-STAR | 3/3 (100%) | 8 | 2.67 | 100% | 0 | ไม่ครบ (Fine Dining ตอบภาษาอังกฤษ 2 เมนู) | 1 (MEDIUM) |
| 3. Few-Shot CoT | 3/3 (100%) | 4 | 1.33 | 100% | 0 | เกือบครบ (Fine Dining ชื่อเมนูอังกฤษ) | 1 (MEDIUM) |
| 4. XML Tag | 2/3 (66.7%) | 4 | 1.33 | 100% | 0 | เกือบครบ (มีชื่อเมนูผิดรูป "พork") | 0 |
| **รวม** | **11/12 (91.7%)** | **21** | 1.75 | **100%** | **0** | | 2 |

### 3.8 การปรับตามประเภทร้าน

| ประเภทร้าน | ตัวอย่างเมนูที่ได้ | ปรับสไตล์ได้หรือไม่ |
|---|---|---|
| ร้านอาหารตามสั่ง | ผัดน้ำมันหอย, ข้าวราด, ไข่เจียว | ได้ ทุก Prompt ให้เมนูผัด/ข้าวราดจานเดียว |
| ร้าน Fast Food | เบอร์เกอร์, แร็ป, หมูชุบแป้งทอดเสียบไม้ | ได้ชัดเจนใน CO-STAR และ CoT ส่วน Production ยังเป็นข้าวหน้าแต่เติมคำว่า "สไตล์ฟาสต์ฟู้ด" |
| ร้าน Fine Dining | Sous-vide, ซอสคอมฟีต์, เวลูเต้, มูส | ได้ ทุก Prompt ใช้เทคนิคอาหารตะวันตกชั้นสูง |

---

## 4. ชุดทดสอบที่ 2: กฎตรวจผลลัพธ์แบบ Deterministic

ไฟล์: `SuggestionServiceDeterministicTest` (5 กรณี, **ไม่เรียก AI** ใช้ข้อมูลจำลองที่เขียนไว้ในโค้ด)

จุดประสงค์คือกำหนด "กฎ" ที่คำตอบของ AI ต้องผ่าน แล้วทดสอบว่าตัวตรวจทำงานถูกต้อง
กฎชุดเดียวกันนี้ถูกนำไปใช้กับคำตอบจริงของ AI ในชุดทดสอบที่ 3

| กรณี | กฎ | ข้อมูลที่ใช้ | ผล |
|---|---|---|---|
| `testJsonSchemaCompliance` | Rule 1: JSON ต้องมี `menus` เป็น Array และทุกฟิลด์ไม่ว่าง, `steps` ≥ 1 ขั้น, `priority` ∈ {HIGH, MEDIUM, LOW} | JSON จำลองเมนู "ผัดกะเพราหมูสับ" | ผ่าน |
| `testStrictStockGroundingRule` | Rule 2: ทุกรายการใน `ingredientsInStock` ต้องมีในสต็อกจริง | สต็อก [หมูสับ, ไข่ไก่, กระเทียม, น้ำมันพืช] กับเมนู "ข้าวไข่ข้นหมูสับ" | ผ่าน |
| `testUrgentPriorityRule` | Rule 3: เมนูที่ใช้วัตถุดิบเร่งด่วนต้องได้ `priority = HIGH` | เมนู "แกงจืดหมูบะช่อ" ใช้หมูสับ | ผ่าน |
| `testNonEmptyMenuResponseGuard` | Rule 4: รายการเมนูต้องไม่เป็น null และไม่ว่าง | รายการ 1 เมนู | ผ่าน |
| `testMetricCalculation` | คำนวณ Pass Rate ต้อง ≥ 90% | ตัวเลขกำหนดไว้ในโค้ด | ผ่าน |

ตัวอย่างโค้ด Rule 1:

```java
JsonNode firstMenu = root.get("menus").get(0);
assertAll("เช็กความสมบูรณ์ของ Field ใน JSON",
    () -> assertTrue(firstMenu.hasNonNull("menuName") && !firstMenu.get("menuName").asText().isBlank(), "menuName ห้ามว่าง"),
    () -> assertTrue(firstMenu.has("steps") && firstMenu.get("steps").isArray() && firstMenu.get("steps").size() > 0, "steps ต้องมีอย่างน้อย 1 ขั้นตอน"),
    () -> assertTrue(firstMenu.hasNonNull("priority") && Set.of("HIGH", "MEDIUM", "LOW").contains(firstMenu.get("priority").asText()), "priority ต้องเป็น HIGH, MEDIUM หรือ LOW"),
    () -> assertTrue(firstMenu.hasNonNull("reason") && !firstMenu.get("reason").asText().isBlank(), "reason ห้ามว่าง")
    // ... ตรวจฟิลด์อื่นแบบเดียวกัน
);
```

ตัวอย่างโค้ด Rule 2:

```java
boolean isGrounded = menuFromAi.getIngredientsInStock().stream()
        .allMatch(item -> normalizedStock.contains(item.toLowerCase()));
assertTrue(isGrounded, "วัตถุดิบใน ingredientsInStock ทุกตัวต้องมาจากสต็อกจริงเท่านั้น (Grounding Pass)");
```

ผลที่โปรแกรมพิมพ์ออกมา (`testMetricCalculation`):

```text
DETERMINISTIC & RULE-BASED TEST REPORT
==================================================
Total Test Scenarios Executed : 5
Passed Scenarios              : 5
Failed Scenarios              : 0
JSON Schema Compliance Rate   : 100.0%
Strict Stock Grounding Rate   : 100.0%
Hallucination Rate            : 0.0%
```

> **ข้อควรระวัง:** ตัวเลขในรายงานนี้ (`totalTests = 5`, `passedTests = 5`, `hallucinationRate = 0.0`
> และข้อความ 100.0%) **เขียนกำหนดไว้ในโค้ด ไม่ได้คำนวณจากผลทดสอบจริง**
> จึงใช้ยืนยันได้เพียงว่าโค้ดคำนวณ Pass Rate ถูกต้อง ไม่ใช่ผลความแม่นยำของ AI
> ผลความแม่นยำของ AI จริงให้ดูจากชุดทดสอบที่ 1 และ 3

---

## 5. ชุดทดสอบที่ 3: เรียก AI จริงผ่าน SuggestionService

ไฟล์: `SuggestionServiceLiveAiIntegrationTest` (2 กรณี)
ต่างจากชุดที่ 1 ตรงที่ **ใช้ Prompt Production จริงของระบบ** (หัวข้อ 2) ผ่าน `SuggestionService`
และ **มี assertion** ถ้าผิดกฎใดกฎหนึ่ง JUnit จะล้มเหลว

### 5.1 ข้อมูลทดสอบ

```java
createIngredient("หมูสับ",    "meat",      new BigDecimal("5.0"),  "kg",  LocalDate.now().plusDays(2),  2);  // เร่งด่วน
createIngredient("ผักกาดขาว", "vegetable", new BigDecimal("2.0"),  "kg",  LocalDate.now().plusDays(3),  2);
createIngredient("กระเทียม",  "seasoning", new BigDecimal("1.0"),  "kg",  LocalDate.now().plusDays(15), 2);
createIngredient("ไข่ไก่",     "egg",       new BigDecimal("30.0"), "pcs", LocalDate.now().plusDays(10), 2);
```

ร้านทดสอบไม่ได้กำหนดประเภทร้าน ดังนั้นใน Prompt จะเป็น `Restaurant type: not specified`

### 5.2 กรณีที่ 1: `testLiveAiMenuSuggestionsWithDeterministicRules`

**คำขอ:** เลือกวัตถุดิบ `[หมูสับ, ผักกาดขาว]`, สูงสุด 3 เมนู, ภาษาไทย (ใช้ User Prompt หัวข้อ 2.2)

```java
MenuSuggestionRequest request = new MenuSuggestionRequest();
request.setRestaurantId(restaurant.getId());
request.setIngredientNames(List.of("หมูสับ", "ผักกาดขาว"));
request.setMaxMenus(3);
request.setLanguage("th");
MenuSuggestionResponse response = suggestionService.suggestMenus(request, manager);
```

**การตรวจ:** Rule 4 (ต้องมีเมนู), Rule 1 (ทุกฟิลด์ไม่ null และ priority ถูกค่า), Rule 2 (Grounding ทุกรายการ)

**ผลลัพธ์จาก AI:** 3 เมนู

| # | เมนู | วัตถุดิบในสต็อก | ยังขาด | Priority | เหตุผล |
|---|---|---|---|---|---|
| 1 | ต้มจืดผักกาดขาวหมูสับ | หมูสับ, ผักกาดขาว, กระเทียม | น้ำปลา, พริกไทยป่น, น้ำเปล่า | HIGH | หมูสับและผักกาดขาวใกล้หมดอายุภายใน 2-3 วันนี้ ต้องรีบนำมาประกอบอาหารเพื่อลดของ 0 เสียหาย |
| 2 | ผักกาดขาวผัดหมูสับกระเทียม | ผักกาดขาว, หมูสับ, กระเทียม | น้ำมันพืช, ซอสหอยนางรม, ซีอิ๊วขาว | HIGH | ใช้วัตถุดิบหลักคือหมูสับและผักกาดขาวที่ใกล้หมดอายุ ช่วยระบายสต็อกได้อย่างรวดเร็ว |
| 3 | ไข่เจียวหมูสับ | ไข่ไก่, หมูสับ | น้ำปลา, น้ำมันพืช | MEDIUM | ช่วยระบายสต็อกหมูสับและใช้ไข่ไก่ที่มีในสต็อกจำนวนมากร่วมด้วย |

**ผล:** ผ่าน ทั้ง 3 เมนูผ่าน Rule 1, 2, 4 (เวลา 3.6 วินาที)

```text
📊 LIVE AI EVALUATION SUMMARY REPORT
Total Menus Evaluated         : 3
All Rules Passed Menus        : 3
JSON Schema Compliance Rate   : 100.0%
Grounding Accuracy Rate       : 100.0%
Hallucination Rate            : 0.0%
```

> ตัวเลข 100% / 0% ที่พิมพ์ในรายงานนี้เป็นข้อความคงที่ในโค้ด แต่ใช้ได้จริงในรอบนี้
> เพราะ assertion ของ Rule 1 และ 2 ตรวจผ่านครบทุกเมนูแล้วจึงจะพิมพ์ถึงบรรทัดนี้

### 5.3 กรณีที่ 2: `testLiveAiNearExpirySuggestions`

**คำขอ:** เรียก `getNearExpirySuggestions` ให้ระบบเลือกวัตถุดิบใกล้หมดอายุเอง (ใช้ User Prompt หัวข้อ 2.3)

**การตรวจ:** ต้องพบวัตถุดิบใกล้หมดอายุ ≥ 1 รายการ, ได้เมนูรวม 1–3 เมนู, Grounding ทุกรายการ

**ผลลัพธ์:**

```text
วัตถุดิบใกล้หมดอายุ: หมูสับ (เหลืออีก 2 วัน)
📌 ต้มจืดหมูสับผักกาดขาว | ใช้จากสต็อก: [หมูสับ, ผักกาดขาว, กระเทียม] | เหตุผล: ช่วยใช้วัตถุดิบใกล้หมดอายุอย่างหมูสับและผักกาดขาวได้อย่างลงตัว
📌 ไข่เจียวหมูสับ        | ใช้จากสต็อก: [ไข่ไก่, หมูสับ]             | เหตุผล: ช่วยระบายสต็อกหมูสับที่ใกล้หมดอายุและไข่ไก่
```

- ระบบเลือก **เฉพาะหมูสับ** เป็นวัตถุดิบใกล้หมดอายุ เพราะเงื่อนไขคือ `0 ≤ daysLeft ≤ notifyDaysBefore`
  หมูสับเหลือ 2 วัน (≤ 2) ส่วนผักกาดขาวเหลือ 3 วัน (> 2) จึงไม่ถูกนับ ตรงตามกฎของระบบ
- ได้ 2 เมนู (อยู่ในช่วง 1–3), Grounding ครบทุกรายการ

**ผล:** ผ่าน (เวลา 3.4 วินาที)

---

## 6. สรุปผลและข้อค้นพบ

### 6.1 ผลรวม

| ชุดทดสอบ | ผล JUnit | ผลเชิงคุณภาพ |
|---|---|---|
| 1. เปรียบเทียบ Prompt 4 แบบ (12 ครั้ง) | ผ่าน* | JSON ถูกต้อง 11/12 (91.7%), เมนูรวม 21 เมนู, Grounding 100%, Hallucination 0 |
| 2. กฎตรวจแบบ Deterministic | ผ่าน 5/5 | ยืนยันว่าตัวตรวจกฎทำงานถูกต้อง (ใช้ข้อมูลจำลอง) |
| 3. เรียก AI จริงผ่าน Service | ผ่าน 2/2 | 5 เมนู, ผ่าน Rule 1, 2, 4 ครบ, Grounding 100% |

\* ชุดที่ 1 **ไม่มี assertion** JUnit จึงผ่านเสมอ แม้ Prompt 4 จะล้มเหลวในร้าน Fast Food
ผลจริงต้องดูจากตารางที่โปรแกรมพิมพ์ออกมา

### 6.2 ข้อค้นพบ

1. **ไม่พบการอ้างวัตถุดิบที่ไม่มีในสต็อก (Hallucination = 0)** ในทั้ง 26 เมนูที่ได้จาก AI จริง
   (21 เมนูจากชุดที่ 1 และ 5 เมนูจากชุดที่ 3)
2. **Prompt 1 (Production) เสถียรที่สุด:** JSON ถูกต้อง 3/3, ตอบภาษาไทยทุกเมนู, priority HIGH ทุกเมนู
   แต่ได้จำนวนเมนูน้อย (1 เมนูใน Fast Food และ Fine Dining) แม้จะขอสูงสุด 3
3. **Prompt 2 (CO-STAR) ได้เมนูมากและหลากหลายที่สุด** (8 เมนู) และปรับสไตล์ตามประเภทร้านได้ชัด
   แต่ **ตอบเป็นภาษาอังกฤษในร้าน Fine Dining** เพราะ Prompt ไม่ได้ระบุภาษา
4. **Prompt 4 (XML Tag) ล้มเหลว 1 ครั้ง** เพราะ AI ใช้ชื่อฟิลด์ `menuDescription` แทน `description`
   แสดงว่าการระบุ schema ใน System Prompt อย่างเดียวยังไม่พอ ควรมีการจัดการกรณีนี้ในโค้ด
   และพบชื่อเมนูผิดรูป ("พork")
5. **Prompt 3 (Few-Shot CoT) ได้รับอิทธิพลจากตัวอย่าง:** ตัวอย่างใน Prompt เป็นเบอร์เกอร์ร้าน Fast Food
   ผลในร้าน Fast Food จึงเป็นเบอร์เกอร์และแร็ปตามตัวอย่าง
6. **Priority ไม่สม่ำเสมอ:** มี 3 เมนูที่ใช้วัตถุดิบเร่งด่วน (หมูสันใน/หมูสับ daysLeft = 2) แต่ได้ `MEDIUM`
   ได้แก่ "ไข่เจียวหมูสับสันใน" (CO-STAR), "แร็ปหมูสันในซอสเทริยากิหน่อไม้ฝรั่ง" (CoT) และ "ไข่เจียวหมูสับ" (ชุดที่ 3)
   ถ้าใช้ Rule 3 จากชุดที่ 2 ตรวจคำตอบจริง เมนูเหล่านี้จะไม่ผ่าน
   แต่ชุดที่ 3 ไม่ได้นำ Rule 3 ไปตรวจจริง
7. **ทุก Prompt ปรับเมนูตามประเภทร้านได้:** ร้านตามสั่งได้เมนูผัด/ข้าวราด, Fast Food ได้เบอร์เกอร์/ของทอด,
   Fine Dining ได้ Sous-vide/ซอสครีม

### 6.3 Prompt ที่ระบบเลือกใช้

ระบบใช้โครงสร้างแบบ **Prompt 1 (Production: System + User แยกกัน)** เพราะให้ JSON ถูกต้องทุกครั้งในการทดสอบ
และตอบภาษาไทยครบ Prompt จริงในระบบ (หัวข้อ 2) ปรับเพิ่มจาก Prompt 1 ดังนี้
- เพิ่มกฎ "Prefer simple menus that a restaurant kitchen can actually prepare."
- เพิ่มกฎให้เมนูตรงกับประเภทร้านทั้งวิธีปรุงและการเสิร์ฟ และกรณีไม่ระบุประเภทร้าน
- Prompt วัตถุดิบใกล้หมดอายุ: บังคับ 1–3 เมนู, ให้รวมวัตถุดิบใกล้หมดอายุหลายชนิดในเมนูเดียวเมื่อเข้ากัน,
  priority HIGH เมื่อ `daysLeft <= 1` และให้ `reason` ระบุวัตถุดิบที่ช่วยใช้

---

## 7. ข้อจำกัดของการทดสอบ

1. **รันเพียง 1 ครั้งต่อชุด:** คำตอบของ AI ไม่คงที่ (non-deterministic) ผลอาจต่างไปเมื่อรันซ้ำ
   ควรรันหลายรอบแล้วหาค่าเฉลี่ยก่อนสรุปว่า Prompt ใดดีกว่า
2. **ชุดที่ 1 ไม่มี assertion:** JUnit ผ่านเสมอ แม้ Prompt จะล้มเหลว
3. **การตรวจ Grounding ใช้การเทียบแบบ substring ทั้งสองทิศทาง:** เช่น "หมู" จะถือว่าตรงกับ "หมูสันใน"
   จึงอาจนับผ่านในกรณีที่ควรนับว่าไม่ตรง
4. **ตัวเลขในรายงานของชุดที่ 2 เขียนกำหนดไว้ในโค้ด** ไม่ได้คำนวณจากผลจริง
5. **ไม่ได้ตรวจคุณภาพเนื้อหาสูตรอาหาร:** ความถูกต้องของขั้นตอนการทำ ปริมาณ และรสชาติ ไม่อยู่ในขอบเขต
6. **ใช้วัตถุดิบชุดเดียว (4 รายการ):** ยังไม่ได้ทดสอบกับสต็อกขนาดใหญ่ หรือวัตถุดิบที่ไม่เข้ากัน

---

## 8. วิธีรันซ้ำ

ต้องตั้งค่า `KKU_AI_API_KEY` ในไฟล์ `.env` ก่อน ถ้าไม่ได้ตั้ง ชุดที่ 1 และ 3 จะถูกข้าม (`assumeTrue`)

```bash
cd expiry-system

# ชุดที่ 1: เปรียบเทียบ Prompt 4 แบบ (ประมาณ 40 วินาที)
./mvnw test -Dtest=SuggestionPromptComparisonTest#compareIndustryStandardPromptsWithRestaurantType

# ชุดที่ 2: กฎตรวจแบบ Deterministic (ไม่เรียก AI)
./mvnw test -Dtest=SuggestionServiceDeterministicTest

# ชุดที่ 3: เรียก AI จริงผ่าน Service
./mvnw test -Dtest=SuggestionServiceLiveAiIntegrationTest
```

ผลลัพธ์ (รวมข้อความที่พิมพ์ออกมา) จะถูกบันทึกที่
`target/surefire-reports/TEST-com.app.expiry_system.suggestion.<ชื่อคลาส>.xml` ในส่วน `<system-out>`
