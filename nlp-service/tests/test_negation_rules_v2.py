# ==== Workmatch · NLP · ทดสอบคำปฏิเสธ/ความตั้งใจชุดขยาย และคำหัวข้อ (เฉพาะทักษะ soft) ====
# ประโยคเป็นข้อมูลสมมติ เขียนโดย Claude (ไม่ได้คัดจาก hold-out ชุดใด)
# ====
import csv
from pathlib import Path

import pytest

from nlp_service.skill_extractor import extract_skills

CASES = Path(__file__).resolve().parents[2] / "sample-data" / "negation_cases_v2.csv"


def names(text):
    return {s["name"] for s in extract_skills(text)}


@pytest.mark.parametrize("text, dropped", [
    ("ไม่ชอบทำงานเป็นทีม ชอบทำงานคนเดียวมากกว่า", "การทำงานเป็นทีม"),
    ("ตั้งใจจะฝึกภาวะผู้นำให้มากขึ้นในปีหน้า", "ภาวะผู้นำ"),
    ("ยังไม่ค่อยคล่อง Docker เท่าไร", "Docker"),
    ("ขาดประสบการณ์ด้าน Kubernetes", "Kubernetes"),
    ("I plan to improve my leadership skills next year", "ภาวะผู้นำ"),
    ("Not confident with Docker yet", "Docker"),
    ("Hoping to develop my time management habits", "การบริหารเวลา"),
])
def test_new_negation_and_intention_phrases(text, dropped):
    assert dropped not in names(text)


@pytest.mark.parametrize("text, kept", [
    ("กำลังฝึกงานที่บริษัทซอฟต์แวร์ ใช้ Java และ Spring Boot ทุกวัน", {"Java", "Spring Boot"}),   # ฝึกงาน ไม่ใช่ความตั้งใจ
    ("ไม่ชอบงานที่ไม่มีระบบ ปัจจุบันใช้ Git จัดการโค้ดทุกโปรเจกต์", {"Git"}),                   # ตัดช่วงประโยคที่ ปัจจุบัน
    ("ใช้ Figma ออกแบบหน้าจอ ไม่ชอบงานเอกสาร", {"Figma"}),                                    # ทักษะอยู่ก่อนคำปฏิเสธ
    ("Planned and delivered the project using Python and Django", {"Python", "Django"}),       # รูปอดีต ไม่ใช่ความตั้งใจ
    ("Aimed for clean code with unit tests in Java", {"Java"}),
])
def test_real_skills_are_kept(text, kept):
    assert kept <= names(text)


def test_topic_words_drop_only_soft_skills():
    got = names("โครงงานเรื่องการนำเสนอข้อมูลด้วยแดชบอร์ด ใช้ Power BI และ SQL")
    assert "การนำเสนอ" not in got and {"Power BI", "SQL"} <= got
    assert "การสื่อสาร" not in names("The communication protocol between services was REST")
    assert "การนำเสนอ" in names("สามารถนำเสนองานต่อลูกค้าได้อย่างมั่นใจ")


def test_v2_case_file_has_no_unexpected_misses():
    """ทุกทักษะที่คาดหวังต้องถูกจับ (FP ที่ทราบ: #35 คำปฏิเสธอยู่หลังทักษะ ไม่อยู่ในขอบเขต)"""
    for r in csv.DictReader(open(CASES, encoding="utf-8", newline="")):
        expected = {x for x in r["expected_skills"].split("|") if x}
        assert expected <= names(r["text"]), r["id"]
