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
SHOW TABLES;                                  -- ต้องมี 17 ตาราง รวม deleted_dictionary_terms, password_reset_tokens
SHOW COLUMNS FROM job_applications;           -- ต้องมี locked_score ... score_locked_at (9 คอลัมน์) และ Null=YES
SHOW COLUMNS FROM job_applications LIKE 'is_shortlisted';
SHOW COLUMNS FROM company_profiles;           -- verification_status, document_file_id, submitted_at, reviewed_at, reviewed_by
SHOW COLUMNS FROM users LIKE 'enabled';
```
**จุดเสี่ยงสำคัญ — `is_shortlisted`:** Shortlist ถูกนำออกจากโค้ดแล้ว (ddl-auto=update ไม่ลบคอลัมน์)
- ถ้า `SHOW COLUMNS ... LIKE 'is_shortlisted'` ไม่คืนแถว → ไม่มีปัญหา
- ถ้ามีคอลัมน์ และ `Null = NO` โดย `Default` ว่าง → **การสมัครงานจะ error** (INSERT ไม่ใส่ค่า) ให้ทีมตัดสินใจ: ตั้ง default (`ALTER TABLE job_applications ALTER is_shortlisted SET DEFAULT 0;`) หรือทิ้งคอลัมน์ (ลบข้อมูล = ต้องทีมยืนยันเอง; ผมไม่ได้รันให้)

### ลืมรหัสผ่าน (UC-02) — ทดสอบบน H2 เท่านั้น
```sql
SHOW CREATE TABLE password_reset_tokens;      -- token_hash UNIQUE ยาว 64, FK user_id ... ON DELETE CASCADE, ดัชนี idx_prt_user_created
SELECT id, user_id, LENGTH(token_hash), expires_at, used_at, created_at FROM password_reset_tokens ORDER BY id DESC LIMIT 5;
```
- ☐ ตารางถูกสร้างเองตอนเปิดแอป ไม่มี error
- ☐ `expires_at - created_at` = 30 นาที และเวลาตรงกับเขตเวลา Asia/Bangkok (`hibernate.jdbc.time_zone`) ลิงก์ที่เพิ่งขอต้องไม่ "หมดอายุ" ทันที
- ☐ ขอลิงก์ 4 ครั้งติดกัน → มีแถวใหม่ 3 แถว; ตั้งรหัสใหม่แล้วแถวนั้นมี `used_at`
- ☐ ลบผู้ใช้ที่มีโทเค็น (หน้าผู้ดูแล) ไม่ติด foreign key
- ☐ ไม่มีค่าโทเค็นจริงในตาราง (มีแต่ hash 64 ตัวอักษร)
- ☐ บัญชีที่มีอยู่ก่อนแล้ว: ถ้ามีอีเมลในตาราง `users` ที่มีอักขระซ่อน ระบบไม่แก้ให้ ตรวจด้วย `SELECT id FROM users WHERE email REGEXP '[^ -~]';` (อ่านอย่างเดียว ถ้าพบให้ทีมตัดสินใจเอง)

### ข้อเสนอ soft skill (`skill_suggestions`) — ทดสอบบน H2 เท่านั้น
```sql
SHOW CREATE TABLE skill_suggestions;          -- FK resume_id ... ON DELETE CASCADE, ดัชนี idx_skill_suggestions_resume, evidence_sentence varchar(120)
SELECT id, resume_id, skill_name, rule_id, CHAR_LENGTH(evidence_sentence), status, created_at, decided_at FROM skill_suggestions ORDER BY id DESC LIMIT 10;
```
- ☐ ตารางถูกสร้างเองตอนเปิดแอป ไม่มี error และตารางเดิมไม่มีคอลัมน์ใหม่
- ☐ ภาษาไทยใน `evidence_sentence` / `skill_name` เก็บและอ่านกลับได้ถูกต้อง (utf8mb4) ความยาวไม่เกิน 120 ตัวอักษร
- ☐ บันทึกเรซูเม่ที่มีประโยค เช่น "เป็นหัวหน้าทีมโครงงาน 5 คน" → มีแถว PENDING; บันทึกซ้ำ → แถว PENDING เก่าหายและมีชุดใหม่
- ☐ กด "ยืนยัน" → แถวเป็น CONFIRMED มี `decided_at` และ `resume_skills` มีทักษะนั้น (`is_manual` = 1) คะแนนจับคู่เปลี่ยน; กด "ไม่ใช่" → DISMISSED บันทึกใหม่แล้วไม่กลับมา
- ☐ ลบเรซูเม่ (หน้าเรซูเม่) และลบผู้ใช้นักศึกษา (หน้าผู้ดูแล) ที่มีข้อเสนอทั้ง 3 สถานะ → ไม่ติด foreign key และ `SELECT COUNT(*) FROM skill_suggestions WHERE resume_id = <id เดิม>;` = 0
- ☐ ปิด NLP แล้วบันทึกเรซูเม่: ถ้า /extract ใช้ไม่ได้ ระบบแจ้งเหมือนเดิม; ถ้าเปิด NLP แต่ตั้ง `NLP_INFER=0` บันทึกได้และไม่มีข้อเสนอใหม่
- ☐ ใน log ของ backend และ NLP ไม่มีข้อความเรซูเม่

### ทดสอบส่งอีเมลจริง (ผู้ใช้ทำเอง ห้ามใส่รหัสในไฟล์/แชต)
1. ใช้บัญชีอีเมลที่ทดสอบได้ (เช่น Gmail ที่เปิด 2-Step Verification แล้วสร้าง App Password) — ห้ามใช้รหัสผ่านหลักของบัญชี
2. เปิดระบบด้วย `run-workmatch.ps1`: ตอบ `MAIL_USER` (ข้อความธรรมดา) และรหัสแอปอีเมล (พิมพ์แล้วไม่แสดงบนจอ) — หรือตั้งเองในหน้าต่าง PowerShell เดียวกัน: `$env:MAIL_HOST`, `$env:MAIL_USER`, `$env:MAIL_PASSWORD` (ไม่บังคับ `$env:MAIL_PORT`, `$env:MAIL_FROM`, `$env:APP_BASE_URL`)
3. log ตอนเปิดต้องมีบรรทัดโหมด `SMTP` (จาก `PasswordResetMailConfig`) และต้องไม่มีรหัสผ่าน
4. หน้า `/forgot-password` กรอกอีเมลของบัญชีทดสอบที่มีในระบบ → หน้าจอต้องแสดงแค่ข้อความเดิม **ไม่มีกล่องลิงก์** แม้รันด้วย profile demo
5. ภายในไม่กี่นาทีต้องได้อีเมลหัวข้อ "รีเซ็ตรหัสผ่าน Workmatch" ลิงก์ขึ้นต้นด้วย `APP_BASE_URL` → เปิดลิงก์ ตั้งรหัสใหม่ → เข้าสู่ระบบด้วยรหัสใหม่ได้ รหัสเก่าไม่ได้
6. ดู log: ต้องไม่มีลิงก์/โทเค็น/รหัสผ่าน/อีเมลเต็ม (มีแค่แบบ `a***@โดเมน`)
7. ลองตั้ง `MAIL_PASSWORD` ผิด → หน้าเว็บยังตอบข้อความเดิม log มีข้อผิดพลาดแบบปิดบังอีเมล ไม่มีอีเมลส่งออก
8. ลองอีเมลที่ไม่มีในระบบ → ข้อความเดียวกัน และไม่มีอีเมลส่งออก
9. เสร็จแล้วปิดหน้าต่าง PowerShell (ตัวแปรหายไปพร้อม process) และเพิกถอน App Password ถ้าไม่ใช้ต่อ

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
| นักศึกษา | **เรซูเม่: ไฟล์ PDF ที่ดึงข้อความไม่ได้ → กรอกข้อความเอง** (ข้อ 3 ของรายการแก้ไขหลังสอบ Raw Text/OCR; ตรวจในโค้ดแล้วเพียงว่ามีเส้นทาง `/student/resume/upload` และฟอร์มกรอกข้อความ ยังไม่เคยลองใช้จริง) | 1) อัปโหลด PDF ที่เป็นรูปสแกน/ไม่มีข้อความให้ดึง → ต้องมีข้อความแจ้ง (ไม่ error 500) และช่องข้อความยังพิมพ์ได้ 2) พิมพ์/วางข้อความเรซูเม่เองในช่องแล้วกด "คำนวณทักษะ" → เห็นทักษะ 3) กด "บันทึก" → บันทึกสำเร็จ มีไฟล์ PDF ติดและคะแนนจับคู่ถูกคำนวณ 4) ลองกรอกข้อความอย่างเดียวโดยไม่แนบ PDF → ได้ผลเท่ากัน 5) ลบไฟล์ PDF → ข้อความและทักษะยังอยู่ |

## 4. ตรวจหลังใช้งาน
```sql
SELECT COUNT(*) total, SUM(locked_score IS NULL) unlocked FROM job_applications;
SELECT term, kind FROM deleted_dictionary_terms;
```
- ปิดประกาศแล้ว `SELECT COUNT(*) FROM matches WHERE job_id = ?` = 0 แต่ `locked_score` ใน job_applications ยังอยู่

## 5. ถ้ามีปัญหา
เอา log ตอนเปิดแอป + ผล `SHOW COLUMNS` ส่งให้ผม ห้ามส่งรหัสผ่าน
