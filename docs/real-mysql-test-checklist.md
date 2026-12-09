# ขั้นตอนทดสอบกับ MySQL จริง (ให้ทีมทำก่อน merge) — ยังไม่เคยรันกับ MySQL จริง

ทุกอย่างที่ผ่านแล้วผ่านบน H2 (ฐานข้อมูลจำลองของเทสต์) เท่านั้น อย่าใส่รหัสผ่านจริงในไฟล์/แชต ใช้ตัวแปรสภาพแวดล้อม

## 0. เตรียม
- **สำรองฐานข้อมูลก่อน** (`mysqldump`) หรือใช้ฐานข้อมูลสำเนา — การรันครั้งแรกจะเพิ่มตาราง/คอลัมน์ใหม่
- ตัวแปรสภาพแวดล้อม (ชื่อจาก `application.properties`; **ห้ามใส่ค่าจริงลงไฟล์/แชต**): `DB_USER`, `DB_PASSWORD`; บัญชีผู้ดูแลแรกเริ่ม (ไม่บังคับ) `WORKMATCH_ADMIN_EMAIL`, `WORKMATCH_ADMIN_PASSWORD`; URL ฐานข้อมูลดูที่บรรทัด `spring.datasource.url` ในไฟล์เดียวกัน
- ใช้ผู้ใช้ MySQL ที่มีสิทธิ์ `ALTER`/`CREATE` (ddl-auto=update ต้องใช้)

## 1. ลำดับคำสั่ง
1. รัน NLP service ก่อน (`cd nlp-service` → เปิดเวอร์ชันของ venv → `uvicorn nlp_service.api_server:app --port 8000`)
2. รันแอป: `cd backend` → `./mvnw spring-boot:run` (ตั้งตัวแปรสภาพแวดล้อมในหน้าต่างเดียวกัน)
3. ดู log ตอนเปิด ต้องไม่มี `SQLSyntaxErrorException` / `Unknown column`
4. (ถ้าต้องการข้อมูลตัวอย่าง) เพิ่ม profile `demo` แล้วรันใหม่ — ห้ามใช้กับฐานข้อมูลจริงของผู้ใช้

## 2. ตรวจสคีมาด้วย SQL (รันใน MySQL client)
```sql
SHOW TABLES;                                  -- ต้องมี 16 ตาราง รวม deleted_dictionary_terms
SHOW COLUMNS FROM job_applications;           -- ต้องมี locked_score ... score_locked_at (9 คอลัมน์) และ Null=YES
SHOW COLUMNS FROM job_applications LIKE 'is_shortlisted';
SHOW COLUMNS FROM company_profiles;           -- verification_status, document_file_id, submitted_at, reviewed_at, reviewed_by
SHOW COLUMNS FROM users LIKE 'enabled';
```
**จุดเสี่ยงสำคัญ — `is_shortlisted`:** Shortlist ถูกนำออกจากโค้ดแล้ว (ddl-auto=update ไม่ลบคอลัมน์)
- ถ้า `SHOW COLUMNS ... LIKE 'is_shortlisted'` ไม่คืนแถว → ไม่มีปัญหา
- ถ้ามีคอลัมน์ และ `Null = NO` โดย `Default` ว่าง → **การสมัครงานจะ error** (INSERT ไม่ใส่ค่า) ให้ทีมตัดสินใจ: ตั้ง default (`ALTER TABLE job_applications ALTER is_shortlisted SET DEFAULT 0;`) หรือทิ้งคอลัมน์ (ลบข้อมูล = ต้องทีมยืนยันเอง; ผมไม่ได้รันให้)

## 3. ตรวจตามบทบาท
| บทบาท | ทำ | ผลที่ต้องเห็น |
|---|---|---|
| นักศึกษา | สมัครบัญชี → บันทึกเรซูเม่ → ดูคะแนน → สมัครงาน | เห็นป้ายเหมาะ ≥70 / ปานกลาง / ไม่เหมาะ ≤40; สมัครสำเร็จ |
| บริษัท (ยังไม่ผ่าน) | สมัคร → ลงประกาศ | ถูกกัน/ถูกพาไปหน้ายื่นยืนยันตัวตน |
| ผู้ดูแล | อนุมัติบริษัท → บริษัทลงประกาศได้ | ประกาศโผล่ให้นักศึกษา |
| ผู้ดูแล | ระงับบริษัท | ประกาศของบริษัทนั้นหายจากฝั่งนักศึกษาทันที; เปิดใช้งานแล้วกลับมา |
| บริษัท | เปิดรายการผู้สมัคร / ดาวน์โหลด CSV | คอลัมน์ "คะแนน ณ วันที่สมัคร"; ใบสมัครเก่า = "ยังไม่ล็อก" |
| ผู้ดูแล | เพิ่ม/ลบทักษะ, แก้คำพ้อง | ลบทักษะที่ประกาศเปิดอยู่ใช้ → ถูกปฏิเสธ; รีสตาร์ทแล้วทักษะที่ลบไม่กลับมา |
| ผู้ดูแล | ลบนักศึกษา/บริษัท (หน้ายืนยัน) | ลบ admin หรือตัวเองไม่ได้; บริษัทที่มีใบสมัครลบไม่ได้ |

## 4. ตรวจหลังใช้งาน
```sql
SELECT COUNT(*) total, SUM(locked_score IS NULL) unlocked FROM job_applications;
SELECT term, kind FROM deleted_dictionary_terms;
```
- ปิดประกาศแล้ว `SELECT COUNT(*) FROM matches WHERE job_id = ?` = 0 แต่ `locked_score` ใน job_applications ยังอยู่

## 5. ถ้ามีปัญหา
เอา log ตอนเปิดแอป + ผล `SHOW COLUMNS` ส่งให้ผม ห้ามส่งรหัสผ่าน
