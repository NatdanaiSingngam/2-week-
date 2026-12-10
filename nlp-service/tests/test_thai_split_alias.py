# ==== Workmatch · NLP · ทดสอบการกู้คำทักษะไทยที่ถูกตัดคำแยก (แบบขวาซ้อน) ====
# ประโยคเป็นข้อมูลสมมติ เขียนโดย Claude
# ====
import pytest

from nlp_service import skill_extractor as se
from nlp_service import thai_split_alias as tsa


def names(text):
    return {s["name"] for s in se.extract_skills(text)}


@pytest.mark.parametrize("level", ["0", "1", "2"])
@pytest.mark.parametrize("text,skill", [
    ("สามารถแก้ปัญหาเฉพาะหน้าได้อย่างใจเย็น", "การแก้ปัญหา"),
    ("ฝึกการบริหารเวลาทำงานให้ส่งงานตรงกำหนด", "การบริหารเวลา"),
    ("ฟังและพูดภาษาจีนกลางได้ในระดับดี", "ภาษาจีน"),
    ("ชอบการนำเสนอหน้าชั้นเรียน", "การนำเสนอ"),
])
def test_rescued_at_every_level(monkeypatch, level, text, skill):
    monkeypatch.setenv("NLP_FUZZY_TH", level)
    assert skill in names(text)


@pytest.mark.parametrize("text,skill", [
    ("เรียนสาขาการสื่อสารมวลชน", "การสื่อสาร"),          # คำยกเว้น
    ("ทำงานเป็นผู้นำเข้าสินค้าจากจีน", "ภาวะผู้นำ"),     # ทักษะทั้งคำอยู่ใน token เดียว
    ("เป็นผู้นำเสนอผลงานของกลุ่ม", "ภาวะผู้นำ"),        # คำยกเว้น ผู้นำเสนอ
    ("พ่อเป็นผู้นำเที่ยวที่เชียงใหม่", "ภาวะผู้นำ"),     # คำยกเว้น
    ("เขียนโปรแกรมด้วยจาวางปุ่มบนหน้าจอ", "Java"),      # ส่วนที่เหลือ (งปุ่ม) ไม่ใช่คำ
    ("ไปหาหมอเพราะต่อมไพทอนซิลอักเสบ", "Python"),
    ("วิธีการสื่อสารของทีมใช้ไลน์กลุ่ม", "การสื่อสาร"),  # อยู่ในคำยาวคำเดียว ไม่รับเหมือนเดิม
])
def test_not_rescued(text, skill):
    assert skill not in names(text)


def test_negation_still_applies():
    assert "การแก้ปัญหา" not in names("ไม่ถนัดแก้ปัญหาเฉพาะหน้า")


def test_switch_off(monkeypatch):
    monkeypatch.setenv("NLP_TH_SPLIT", "0")
    assert "การแก้ปัญหา" not in names("สามารถแก้ปัญหาเฉพาะหน้าได้อย่างใจเย็น")


def test_exception_file_loaded():
    assert {"สื่อสารมวลชน", "ผู้นำเข้า"} <= set(tsa.exceptions())
