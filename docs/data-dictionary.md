# พจนานุกรมข้อมูล (Data Dictionary) ของ Workmatch

สร้างจาก entity จริงใน `backend/src/main/java/com/workmatch/entity/` (หลังรวมโมดูล 5, 6, 7 และลืมรหัสผ่าน UC-02) — 17 ตาราง
สคีมาสร้างโดย Hibernate `ddl-auto=update` (เพิ่มคอลัมน์/ตารางใหม่ให้เอง **ไม่ลบ/ไม่แก้ชนิดคอลัมน์เดิม**)
ชนิดที่เขียนเป็นชนิดตรรกะ (MySQL จริงอาจต่างเล็กน้อย เช่น `boolean` = `bit(1)`) · "ว่างได้" = `NULL` ได้

> ยังไม่ได้ตรวจกับ MySQL จริง (ไม่มีสิทธิ์เข้าถึง) ดูขั้นตอนใน `docs/real-mysql-test-checklist.md`

## ภาพรวมความสัมพันธ์

- `users` 1—1 `student_profiles` / `company_profiles` (ตามบทบาท), 1—1 `resumes` (นักศึกษา)
- `users`(บริษัท) 1—N `jobs` 1—N `job_skills`, 1—1 `job_screening_criteria`
- `resumes` 1—N `resume_skills`; `resumes` N—N `jobs` ผ่าน `matches` (**คีย์ด้วย resume ไม่ใช่ user**)
- `users`(นักศึกษา) N—N `jobs` ผ่าน `job_applications` และ `bookmarks`
- `users` 1—N `stored_files`; `company_profiles.document_file_id` / `resumes.resume_file_id` อ้างถึง `stored_files.id` (เก็บเป็นตัวเลข ไม่ใช่ FK)
- `skill_dictionary` 1—N `skill_synonyms`; `deleted_dictionary_terms` (โมดูล 6) แยกอิสระ
- `users` 1—N `password_reset_tokens` (UC-02, ลบตาม user)

## users — บัญชีผู้ใช้ทุกบทบาท (รวมผู้ดูแลระบบ: ไม่มีตาราง ADMIN แยก)
| คอลัมน์ | ชนิด | ว่างได้ | คำอธิบาย |
|---|---|---|---|
| id | bigint PK | ไม่ | รหัสผู้ใช้ |
| email | varchar(255) UNIQUE | ไม่ | อีเมลเข้าสู่ระบบ |
| password_hash | varchar(100) | ไม่ | รหัสผ่านเข้ารหัส BCrypt |
| display_name | varchar(150) | ไม่ | ชื่อที่แสดง |
| role | varchar(20) | ไม่ | STUDENT / COMPANY / ADMIN |
| created_at | datetime | ไม่ | เวลาสมัคร |
| enabled | bit | ใช่ | NULL/true = ใช้งานได้, false = ถูกระงับ (มีผลทันที) |

## student_profiles — ข้อมูลนักศึกษา (1—1 กับ users, ลบตาม user)
| คอลัมน์ | ชนิด | ว่างได้ | คำอธิบาย |
|---|---|---|---|
| id | bigint PK | ไม่ | |
| user_id | bigint FK→users UNIQUE | ไม่ | เจ้าของ |
| first_name, last_name | varchar(100) | ใช่ | ชื่อ-สกุล |
| student_id | varchar(8) | ใช่ | รหัสนิสิต |
| phone | varchar(20) | ใช่ | |
| faculty, major | varchar(150) | ใช่ | คณะ / สาขา |
| gpa | decimal(3,2) | ใช่ | เกรดเฉลี่ย |
| gpa_visible | bit | ใช่ | ให้บริษัทเห็น GPA หรือไม่ |
| coop_start, coop_end | date | ใช่ | ช่วงที่ไปสหกิจได้ |

## company_profiles — ข้อมูลบริษัทและสถานะยืนยันตัวตน (1—1 กับ users, ลบตาม user)
| คอลัมน์ | ชนิด | ว่างได้ | คำอธิบาย |
|---|---|---|---|
| id | bigint PK | ไม่ | |
| user_id | bigint FK→users UNIQUE | ไม่ | |
| contact_first_name, contact_last_name | varchar(100) | ใช่ | ผู้ติดต่อ |
| tax_id | varchar(13) | ใช่ | เลขประจำตัวผู้เสียภาษี |
| address, about | text | ใช่ | ที่อยู่ / แนะนำบริษัท |
| business_type | varchar(150) | ใช่ | ประเภทธุรกิจ |
| employee_count | varchar(50) | ใช่ | |
| selection_method | varchar(200) | ใช่ | วิธีคัดเลือก |
| website | varchar(255) | ใช่ | |
| verification_status | varchar(10) | ใช่ | PENDING / APPROVED / REJECTED (NULL = บริษัทเก่าก่อนโมดูล 5 ถือว่ารอตรวจ) |
| document_file_id | bigint | ใช่ | id ใน stored_files ของเอกสาร (ภ.พ.20) |
| submitted_at, reviewed_at | datetime | ใช่ | เวลายื่น / ตรวจ |
| reviewed_by | varchar(255) | ใช่ | **ชื่อ/อีเมลผู้ตรวจเก็บเป็นข้อความ ไม่ใช่ FK** |

## jobs — ประกาศงาน
| คอลัมน์ | ชนิด | ว่างได้ | คำอธิบาย |
|---|---|---|---|
| id | bigint PK | ไม่ | |
| company_id | bigint FK→users | ไม่ | บริษัทเจ้าของ |
| title | varchar(200) | ไม่ | ชื่อตำแหน่ง |
| description | text | ไม่ | รายละเอียด (ใช้ดึงทักษะ) |
| created_at | datetime | ไม่ | |
| compensation, work_schedule, accommodation, transport, location | varchar(255) | ใช่ | ค่าตอบแทน / เวลาทำงาน / ที่พัก / การเดินทาง / สถานที่ |
| work_mode | varchar(20) | ใช่ | รูปแบบการทำงาน |
| status | varchar(10) | ใช่ | OPEN / CLOSED (NULL = เปิด) |

## job_skills — ทักษะที่ประกาศต้องการ
id PK · job_id FK→jobs (ไม่ว่าง) · skill_name varchar(100) (ไม่ว่าง) · category varchar(50) (ว่างได้) · is_required bit (ไม่ว่าง, default false)

## job_screening_criteria — เกณฑ์คัดกรอง (1—1 กับ jobs, ลบตาม job)
| คอลัมน์ | ชนิด | ว่างได้ | คำอธิบาย |
|---|---|---|---|
| criteria_id | bigint PK | ไม่ | |
| job_id | bigint FK→jobs UNIQUE | ไม่ | |
| min_match_score | decimal(5,2) | ใช่ | คะแนนขั้นต่ำ (เทียบกับ **คะแนน ณ วันที่สมัคร**) |
| min_gpa | decimal(3,2) | ใช่ | |
| required_major | varchar(1000) | ใช่ | สาขาที่รับ (คั่นหลายค่า) |
| available_start_date, available_end_date | date | ใช่ | ช่วงสหกิจที่ต้องการ |

## resumes — เรซูเม่ (1—1 กับ users นักศึกษา)
id PK · user_id FK→users UNIQUE (ไม่ว่าง) · raw_text text (ไม่ว่าง) · updated_at datetime (ไม่ว่าง) · resume_file_id bigint (ว่างได้; id ไฟล์ใน stored_files) · removed_skills text (ว่างได้; ทักษะที่นักศึกษาลบทิ้ง)

## resume_skills — ทักษะของเรซูเม่
id PK · resume_id FK→resumes (ไม่ว่าง) · skill_name varchar(100) (ไม่ว่าง) · category varchar(50) (ว่างได้) · is_manual bit (ไม่ว่าง; true = นักศึกษาเพิ่มเอง **หรือยืนยันจากข้อเสนอ soft skill**)

## skill_suggestions — **ตารางใหม่ (อนุมาน soft skill, สาขา feat/soft-skill-inference)** ข้อเสนอ soft skill ที่ระบบอนุมานจากเรซูเม่ รอนิสิตยืนยัน (N—1 กับ resumes, ลบตาม resume)
| คอลัมน์ | ชนิด | ว่างได้ | ความหมาย |
| --- | --- | --- | --- |
| id | bigint PK auto | ไม่ | |
| resume_id | bigint FK→resumes **ON DELETE CASCADE** | ไม่ | เรซูเม่เจ้าของข้อเสนอ (service ลบข้อเสนอเองก่อนลบเรซูเม่/ผู้ใช้ และมี cascade กันพลาด) |
| skill_name | varchar(100) | ไม่ | ชื่อทักษะในพจนานุกรม (9 ทักษะหมวด soft) |
| rule_id | varchar(20) | ใช่ | รหัสกฎที่ใช้อนุมาน เช่น L1, T2 (`nlp-service/nlp_service/soft_skill_rules.csv`) |
| evidence_sentence | varchar(120) | ใช่ | ประโยคหลักฐานจากเรซูเม่ ตัดไม่เกิน 120 ตัวอักษร (ยาวเกินลงท้าย …) |
| status | varchar(20) | ไม่ | `PENDING` รอตัดสินใจ (ไม่นับในคะแนน) / `CONFIRMED` ยืนยันแล้ว (ทักษะเข้า resume_skills แบบ is_manual) / `DISMISSED` ปฏิเสธ (ไม่เสนอซ้ำ) |
| created_at | datetime | ไม่ | เวลาที่ระบบเสนอ |
| decided_at | datetime | ใช่ | เวลาที่นิสิตยืนยัน/ปฏิเสธ |

ดัชนี: `idx_skill_suggestions_resume (resume_id)` · บันทึก/สกัดเรซูเม่ซ้ำ: แถว PENDING ถูกแทนด้วยชุดใหม่ ไม่แตะ CONFIRMED/DISMISSED · ที่มาของทักษะใน resume_skills ไม่มีคอลัมน์ source แยก (ไม่ได้เพิ่มคอลัมน์) ดูได้จากแถว CONFIRMED ที่ชื่อทักษะตรงกันในตารางนี้

## matches — คะแนนความสอดคล้อง **สด** ของเรซูเม่ × ประกาศ (คำนวณใหม่ได้ ถูกลบเมื่อประกาศไม่เปิดรับ)
| คอลัมน์ | ชนิด | ว่างได้ | คำอธิบาย |
|---|---|---|---|
| id | bigint PK | ไม่ | |
| resume_id | bigint FK→resumes | ไม่ | **คีย์ด้วยเรซูเม่** |
| job_id | bigint FK→jobs | ไม่ | UNIQUE คู่กับ resume_id |
| score | decimal(5,1) | ไม่ | คะแนน 0–100 (TF-IDF + Cosine) |
| cosine | decimal(5,1) | ไม่ | ค่า cosine ×100 |
| matched_skills, missing_skills | text | ไม่ | ทักษะที่ตรง / ที่ขาด (JSON) |
| created_at | datetime | ไม่ | |

## job_applications — ใบสมัคร + คะแนนที่ล็อกตอนสมัคร (โมดูล 7)
| คอลัมน์ | ชนิด | ว่างได้ | คำอธิบาย |
|---|---|---|---|
| id | bigint PK | ไม่ | |
| student_id | bigint FK→users | ไม่ | UNIQUE คู่กับ job_id (สมัครซ้ำไม่ได้) |
| job_id | bigint FK→jobs | ไม่ | |
| cover_letter | text | ใช่ | ข้อความแนะนำตัว |
| status | varchar(10) | ไม่ | PENDING / REVIEWED / ACCEPTED / REJECTED |
| applied_at, updated_at | datetime | ไม่ | |
| locked_score | decimal(5,1) | **ใช่** | คะแนน ณ วันที่สมัคร (NULL = ยังไม่ล็อก) |
| locked_matched_skills, locked_missing_skills | text | ใช่ | ทักษะที่ตรง/ขาด ณ ตอนนั้น (JSON) |
| locked_resume_skills, locked_job_skills | text | ใช่ | ทักษะสองฝั่ง ณ ตอนนั้น (JSON) |
| locked_idf | text | ใช่ | น้ำหนัก IDF ที่ใช้จริง (JSON ทักษะ→น้ำหนัก) |
| score_formula_version | varchar(40) | ใช่ | เวอร์ชันสูตร เช่น tfidf-cosine-v1 |
| score_dictionary_version | varchar(40) | ใช่ | hash 12 ตัวของพจนานุกรมตอนนั้น |
| score_locked_at | datetime | ใช่ | เวลาที่ล็อก |

## bookmarks — งานที่นักศึกษาบันทึกไว้
id PK · student_id FK→users (ไม่ว่าง, ลบตาม user) · job_id FK→jobs (ไม่ว่าง, ลบตาม job) · created_at (ไม่ว่าง) · UNIQUE(student_id, job_id)

## stored_files — ไฟล์ที่อัปโหลด (เรซูเม่ PDF, เอกสารยืนยันตัวตนบริษัท เช่น ภ.พ.20)
id PK · owner_id FK→users (ไม่ว่าง, ลบตาม user) · file_name varchar(255) · content_type varchar(100) · size_bytes bigint · created_at (ทุกคอลัมน์ไม่ว่าง) · *(ตารางนี้เก็บเฉพาะข้อมูลไฟล์ ไม่มีคอลัมน์เนื้อไฟล์)*

## skill_dictionary — พจนานุกรมทักษะ (DB เป็นแหล่งจริง; ไฟล์ CSV ของ NLP ถูกเขียนตาม)
id PK · name varchar(100) UNIQUE (ไม่ว่าง) · category varchar(50) (ไม่ว่าง) · active bit (ไม่ว่าง) · created_at (ไม่ว่าง)

## skill_synonyms — คำพ้อง/คำสะกดอื่นของทักษะ
id PK · alias varchar(100) UNIQUE (ไม่ว่าง) · skill_id FK→skill_dictionary (ไม่ว่าง, ลบตามทักษะ)

## deleted_dictionary_terms — **ตารางใหม่ (โมดูล 6)** คำที่ผู้ดูแลลบแล้ว กันไม่ให้นำกลับจาก CSV ตอนเปิดระบบ
id PK · term varchar(100) UNIQUE (ตัวพิมพ์เล็ก, ไม่ว่าง) · kind varchar(10) SKILL/SYNONYM (ไม่ว่าง) · deleted_at (ไม่ว่าง)

## password_reset_tokens — **ตารางใหม่ (UC-02 ลืมรหัสผ่าน)** โทเค็นรีเซ็ตรหัสผ่าน (N—1 กับ users, ลบตาม user)
| คอลัมน์ | ชนิด | ว่างได้ | คำอธิบาย |
|---|---|---|---|
| id | bigint PK | ไม่ | รหัสโทเค็น |
| user_id | bigint FK→users | ไม่ | เจ้าของบัญชี (ON DELETE CASCADE) |
| token_hash | char/varchar(64) UNIQUE | ไม่ | SHA-256 (hex) ของโทเค็น **ไม่เก็บโทเค็นจริง** (โทเค็นจริง = SecureRandom 32 ไบต์ base64url อยู่เฉพาะในลิงก์) |
| expires_at | datetime | ไม่ | หมดอายุ 30 นาทีหลังสร้าง |
| used_at | datetime | ใช่ | NULL = ยังใช้ได้; มีค่า = ใช้ตั้งรหัสแล้ว หรือถูกยกเลิกเพราะมีคำขอใหม่/ตั้งรหัสใหม่แล้ว |
| created_at | datetime | ไม่ | เวลาขอ (ใช้นับจำกัด 3 คำขอต่อชั่วโมงต่ออีเมล) |

ดัชนี: `idx_prt_user_created (user_id, created_at)` · แถวเก่าไม่ถูกลบอัตโนมัติ (ยังไม่มีงานล้างตาราง)

## error_logs — บันทึกข้อผิดพลาดของระบบ
id PK · occurred_at (ไม่ว่าง) · level varchar(10) (ไม่ว่าง) · source varchar(30) · path varchar(255) · error_type varchar(150) · message varchar(1000) · user_email varchar(255) · http_status int (ที่เหลือว่างได้)

---

# จุดที่เล่ม A04 ไม่ตรงกับระบบ (ไม่ได้แก้เล่ม — ให้ทีมตัดสินว่าจะปรับเล่มหรือระบบ)

อ้างอิงเล่มฉบับ 20 ก.ย. (ฉบับ 30 ก.ย. ยังไม่ยืนยันว่าเป็นฉบับส่ง)

1. **ไม่มีตาราง ADMIN** — ผู้ดูแลระบบอยู่ใน `users` (role=ADMIN) ไม่แยกตาราง
2. **matches เก็บตามเรซูเม่ (resume_id) ไม่ใช่ตามผู้ใช้** และถูกลบเมื่อประกาศปิด/ไม่เปิดรับ
3. **ผู้อนุมัติเก็บเป็นชื่อ (reviewed_by ข้อความ)** ไม่ใช่รหัสผู้ดูแลที่เป็น FK
4. **เอกสารยืนยันตัวตนบริษัท (ภ.พ.20) อยู่ใน `stored_files`** อ้างผ่าน `company_profiles.document_file_id` ไม่ใช่ตารางเฉพาะ
5. **Shortlist ถูกนำออกแล้ว** — ไม่มีปุ่ม/ตัวกรอง/คอลัมน์ในโค้ด (เล่มอาจยังกล่าวถึง) ฐานข้อมูลเก่าอาจยังมีคอลัมน์ `is_shortlisted` ค้าง (ดูข้อกำชับใน checklist MySQL)
6. **ปุ่ม "ยกเลิกการอนุมัติ" (โมดูล 5)** เกินแผนเล่ม (UC-28 / ตารางที่ 30 / ลำดับที่ 18 มีแค่อนุมัติ/ไม่อนุมัติ)
7. **ตารางใหม่ `deleted_dictionary_terms` (โมดูล 6)** ไม่อยู่ในแผนภาพของเล่ม; ลำดับที่ 19 ในเล่มวาดเฉพาะเส้นทาง "เพิ่ม" แต่โค้ดมีลบ/แก้ไข/ส่งไป NLP/ดึงทักษะเรซูเม่ใหม่ด้วย
8. **คอลัมน์ล็อกคะแนนใน `job_applications` (โมดูล 7)** 9 คอลัมน์ใหม่ ไม่อยู่ในเล่ม; ระดับ "เหมาะ" เปลี่ยนจาก 90 เป็น 70 ขึ้นไป (ข้อเสนอของทีม ยังไม่ยืนยันกับอาจารย์)
9. ชื่อคลาส/ตารางในโค้ดต่างจากเล่มเล็กน้อย เช่น `Skill`/`SkillSynonym` ในแผนภาพ ↔ `skill_dictionary`/`skill_synonyms` จริง
10. **ตารางใหม่ `password_reset_tokens` (UC-02)** ไม่อยู่ในแผนภาพของเล่ม; ดูรายการแก้เล่มใน `docs/book-edits-shortlist.md` หัวข้อ E
11. **ตารางใหม่ `skill_suggestions` (อนุมาน soft skill)** ไม่อยู่ในแผนภาพของเล่ม และมีกรณีใช้งานใหม่ "ยืนยัน/ปฏิเสธทักษะที่ระบบเสนอ"; ดู `docs/book-edits-shortlist.md` หัวข้อ F
