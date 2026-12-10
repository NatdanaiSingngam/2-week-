# nlp-service — ฝั่ง NLP ของระบบ Workmatch

Python service (FastAPI) ที่ Spring Boot เรียกใช้ มี 2 หน้าที่
1. `/extract` สกัดทักษะจากข้อความเรซูเม่หรือประกาศงาน
2. `/match` คำนวณคะแนนจับคู่ระหว่างทักษะผู้สมัครกับทักษะที่งานต้องการ

รายละเอียดรูปแบบ JSON อยู่ใน [api-contract.md](api-contract.md)

## ไฟล์แต่ละตัวคืออะไร

| ไฟล์ | หน้าที่ |
|---|---|
| `nlp_service/api_server.py` | กำหนด endpoint `/extract`, `/match`, `/health` |
| `nlp_service/skill_extractor.py` | ตัดคำไทย/อังกฤษด้วย PyThaiNLP แล้วหาทักษะที่อยู่ใน dictionary |
| `nlp_service/near_match.py` | จับคำละตินที่พิมพ์ผิดเล็กน้อย (ค่าปรับได้อยู่หัวไฟล์ ปิดได้ด้วย env `NLP_FUZZY=0`) |
| `nlp_service/thai_near_match.py` | จับคำไทยสะกดต่าง/พิมพ์ผิดด้วยรหัสปรับรูป + กฎขอบเขตคำ (env `NLP_FUZZY_TH` 0/1/2) พร้อม `near_match_th_stoplist.csv` และ `near_match_th_forbidden.csv` |
| `nlp_service/near_match_forbidden.csv`, `near_match_stoplist.csv` | คู่ทักษะที่ห้ามเดาข้ามกัน และคำทั่วไปที่ห้ามจับ |
| `nlp_service/match_scorer.py` | คำนวณค่าร้อยละความสอดคล้องด้วย TF-IDF + Cosine Similarity (และ Cosine แบบ 0/1 ไว้เทียบ) |
| `nlp_service/skill_dictionary.csv` | รายการทักษะ + ชื่อเรียกอื่น + หมวด (แก้ไฟล์นี้เพื่อเพิ่มทักษะ ไม่ต้องแก้โค้ด) |
| `tests/test_extract_and_match.py` | ชุดทดสอบ 10 ข้อ |
| `tests/sample_resume_backend.txt` | เรซูเม่ตัวอย่างสาย Backend (Java, Spring Boot, MySQL) |
| `tests/sample_resume_frontend.txt` | เรซูเม่ตัวอย่างสาย Frontend (HTML, CSS, React, Figma) |
| `tests/sample_resume_data.txt` | เรซูเม่ตัวอย่างสาย Data (Python, pandas, Machine Learning) |
| `api-contract.md` | สัญญา API ที่ตกลงกับฝั่ง Spring Boot |
| `requirements.txt` | รายการ package ที่ต้องติดตั้ง |

## วิธีใช้

ติดตั้งครั้งแรก:

    python -m venv venv
    venv\Scripts\activate          (Windows)   หรือ   source venv/bin/activate   (Mac/Linux)
    pip install -r requirements.txt

รัน service:

    uvicorn nlp_service.api_server:app --port 8000

เปิดหน้าเอกสาร API อัตโนมัติที่ http://localhost:8000/docs

รันชุดทดสอบ:

    python -m pytest -q

วัดความถูกต้องของการดึงทักษะและคะแนนจับคู่ด้วยข้อมูลจำลองใน `../sample-data`:

    python evaluation/run_eval.py              (พิมพ์ผล)
    python evaluation/run_eval.py ผล.md         (บันทึกเป็นไฟล์ markdown)

ผลที่วัดไว้อยู่ใน `evaluation/results_baseline.md` (ก่อนปรับพจนานุกรม) และ `evaluation/results_after_dictionary_update.md` (หลังปรับ)
ข้อมูลทดสอบและเฉลยเขียนขึ้นเองโดยผู้พัฒนา ผลหลังปรับจึงเอนเอียงเข้าข้างชุดข้อมูลนี้ ควรทดสอบซ้ำกับ resume จริง

## หมายเหตุ
- `skill_dictionary.csv` เป็นร่างแรก ควรให้ผู้รับผิดชอบข้อมูลช่วยตรวจและเพิ่มทักษะตามตำแหน่งที่ใช้เดโมจริง
- เรซูเม่ใน `tests/` เป็นข้อมูลตัวอย่างที่เขียนขึ้นเพื่อทดสอบ ไม่ใช่ข้อมูลจริง
