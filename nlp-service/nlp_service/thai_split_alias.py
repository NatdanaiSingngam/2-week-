# ==== Workmatch · NLP · กู้คำทักษะไทยที่ถูกตัดคำแยก (แบบขวาซ้อน) ====
# ปัญหา: newmm เลือกคำยาวที่สุด ถ้าคำท้ายของทักษะรวมกับคำถัดไปเป็นคำในพจนานุกรม PyThaiNLP
#        ทักษะจะแตกเป็นหลาย token เช่น "แก้ปัญหาเฉพาะหน้า" -> แก้ | ปัญหาเฉพาะหน้า (ไม่มี token "แก้ปัญหา")
# วิธี: หลังตัดคำ ค้นรูปคำไทยของทักษะในสตริงดิบ รับเมื่อ
#   1) ต้นคำตรงขอบ token และ token ก่อนหน้าผ่านกฎขอบเขตแบบเดียวกับ thai_near_match
#   2) ท้ายคำตกอยู่กลาง token ที่เริ่มหลังต้นคำ (คำถัดไปกลืนส่วนท้ายไป) -> ไม่รับกรณีทักษะทั้งคำอยู่ใน token เดียว (ผู้นำเข้า)
#   3) ส่วนที่เหลือของ token ที่กลืน ต้องเป็นคำไทยที่รู้จัก ยาว >= 2 (กัน จาวา|งปุ่ม, ไพทอน|ซิล)
#   4) ไม่ชนคำยกเว้นใน thai_split_alias_exceptions.csv (คำที่ความหมายเปลี่ยน เช่น สื่อสารมวลชน, เสนอหน้า)
#      และไม่ชน stoplist ของ thai_near_match
# ถูกเรียกโดย: skill_extractor.extract_skills  ปิดได้ด้วย env NLP_TH_SPLIT=0 (ค่าเริ่มต้นเปิด)
# ====
import csv
import os
import re
from functools import lru_cache
from pathlib import Path

from . import thai_near_match

ENV_SWITCH = "NLP_TH_SPLIT"
EXCEPTIONS_FILE = Path(__file__).parent / "thai_split_alias_exceptions.csv"
THAI = re.compile(r"[฀-๿]")


def enabled() -> bool:
    return os.getenv(ENV_SWITCH, "1").strip().lower() not in {"0", "false", "off", "no"}


@lru_cache(maxsize=1)
def exceptions() -> tuple[str, ...]:
    with open(EXCEPTIONS_FILE, encoding="utf-8", newline="") as f:
        return tuple(r["word"].strip().lower() for r in csv.DictReader(f) if r["word"].strip())


def find(tokens: list[str], lowered: str, surface: dict) -> list[tuple[int, int, str, str]]:
    """[(เริ่ม, จบ, ชื่อทักษะ, exact|alias)] ของรูปคำไทยที่ถูกตัดคำแยกแบบขวาซ้อน"""
    starts, ends, pos = [], [], 0
    for tok in tokens:
        starts.append(pos)
        pos += len(tok)
        ends.append(pos)
    start_index = {s: i for i, s in enumerate(starts)}
    blocked = [m.span() for w in exceptions() + thai_near_match.stoplist() for m in re.finditer(re.escape(w), lowered)]
    out = []
    for form, name in surface.items():
        if not THAI.search(form) or len(form) < 2:
            continue
        a = lowered.find(form)
        while a != -1:
            b = a + len(form)
            i = start_index.get(a)
            if i is not None and b not in ends:                   # 1) ต้นตรงขอบ token แต่ท้ายไม่ตรง
                j = next(k for k in range(i, len(tokens)) if ends[k] > b - 1)
                tail = lowered[b:ends[j]].strip()
                before = tokens[i - 1] if i > 0 else None
                if (starts[j] > a                                  # 2) ไม่ใช่ทักษะทั้งคำอยู่ใน token เดียว
                        and THAI.search(tokens[j])
                        and thai_near_match._known(tail, surface)  # 3) ส่วนที่เหลือเป็นคำที่รู้จัก
                        and thai_near_match._edge_ok(before, surface)
                        and not any(x < ends[j] and a < y for x, y in blocked)):  # 4)
                    out.append((a, b, name, "exact" if form == name.lower() else "alias"))
            a = lowered.find(form, a + 1)
    return out
