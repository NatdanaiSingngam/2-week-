# ==== Workmatch · NLP · ทดสอบชั้นอนุมาน soft skill ====
# ประโยคในไฟล์นี้เป็นข้อมูลสมมติ เขียนโดย Claude
# ====
import pytest
from fastapi.testclient import TestClient

from nlp_service import skill_extractor as se
from nlp_service import soft_skill_infer as ssi
from nlp_service.api_server import app


def names(text):
    return {p["name"] for p in ssi.infer(text)}


@pytest.mark.parametrize("text,skill", [
    ("เป็นหัวหน้ากลุ่มโครงงานจบ แบ่งงานให้สมาชิก 4 คน", "ภาวะผู้นำ"),
    ("Led a team of 4 students to build a mobile app", "ภาวะผู้นำ"),
    ("ทำงานร่วมกับเพื่อนในกลุ่ม 4 คน แบ่งงานกันคนละส่วน", "การทำงานเป็นทีม"),
    ("server ล่มคืนก่อนส่งงาน นั่งไล่ log จนเจอสาเหตุแล้วแก้ได้", "การแก้ปัญหา"),
    ("Coordinated with stakeholders to confirm requirements each week", "การสื่อสาร"),
    ("พรีเซนต์โครงงานจบต่อคณะกรรมการ", "การนำเสนอ"),
    ("ส่งงานทุกชิ้นก่อนกำหนดตลอดภาคการศึกษา", "การบริหารเวลา"),
    ("ได้รับมอบหมายให้ดูแลระบบจองห้องของคณะและทำจนเสร็จ", "ความรับผิดชอบ"),
    ("คิดไอเดียกิจกรรมใหม่ ๆ ให้ชมรมทุกเทอม", "ความคิดสร้างสรรค์"),
    ("เปรียบเทียบข้อดีข้อเสียของสองเฟรมเวิร์กก่อนเลือกใช้", "การคิดวิเคราะห์"),
])
def test_positive(text, skill):
    assert skill in names(text)


@pytest.mark.parametrize("text", [
    "หัวหน้าทีมของผมเก่งมากและแบ่งงานได้ดี",          # บุคคลที่สาม
    "My manager led a team of ten engineers",
    "Presentation layer ในโมเดล OSI",                  # หัวข้อ/ชื่อระบบ
    "debug mode is turned off in production",
    "ชอบเล่นเกมกลยุทธ์ วิเคราะห์เกมและวางแผน",          # งานอดิเรก
    "ผมเกลียดการพูดหน้าชั้น",                          # ปฏิเสธ
    "ผมไม่ชอบทำงานกับเพื่อนในทีมที่ไม่ตั้งใจ",
    "อยากเป็นหัวหน้าทีมในอนาคต",                       # ความตั้งใจ
    "หวังว่าจะได้ฝึกพรีเซนต์งานให้ลูกค้า",
    "ต้องการพัฒนาทักษะการแก้บั๊กให้ดีขึ้น",
    "ร้านค้าส่งสินค้าตรงเวลาทุกวัน",
    "ขยัน อดทน ซื่อสัตย์",                              # นอก 9 ทักษะ
])
def test_negative(text):
    assert names(text) == set()


def test_hobby_section_header_blocks():
    assert names("งานอดิเรก\nนำทีมฟุตบอลของหมู่บ้าน") == set()
    assert "ภาวะผู้นำ" in names("ประสบการณ์\nนำทีมพัฒนาเว็บไซต์ร้านค้าชุมชน")


def test_explicit_skill_not_reproposed():
    # ชื่อทักษะตรง ๆ เป็นงานของชั้นจับตรง ไม่นับเป็นผลอนุมาน
    assert "ภาวะผู้นำ" not in names("มีภาวะผู้นำ เคยเป็นประธานชมรม")


def test_never_missed_deadline_is_not_negation():
    assert "การบริหารเวลา" in names("จัดลำดับงานด่วนก่อน ไม่เคยหลุด deadline")


def test_output_is_dictionary_name_with_evidence():
    canon = set(se.load_skills()[2])
    for p in ssi.infer("เป็นหัวหน้าทีมโครงงาน และพรีเซนต์งานต่ออาจารย์"):
        assert p["name"] in canon and p["match_type"] == "inferred" and p["evidence"]


def test_switch_off(monkeypatch):
    monkeypatch.setenv("NLP_INFER", "0")
    assert ssi.infer("เป็นหัวหน้าทีมโครงงาน") == []


def test_extract_unchanged_and_infer_endpoint():
    c = TestClient(app)
    text = "เป็นหัวหน้าทีมโครงงาน"
    assert all(s.get("match_type") != "inferred" for s in c.post("/extract", json={"text": text}).json()["skills"])
    body = c.post("/infer", json={"text": text}).json()
    assert body["proposals"][0]["name"] == "ภาวะผู้นำ"


@pytest.mark.parametrize("text,expected", [
    ("ผมเป็นหัวหน้าทีม ส่วนเพื่อนเป็นคนพรีเซนต์", {"ภาวะผู้นำ"}),           # เปลี่ยนประธานกลางประโยค
    ("I wrote the tests and my teammate presented the demo", set()),
    ("ผมทำหน้าเว็บโดยมีหัวหน้าทีมเป็นคนแบ่งงานให้ทุกคน", set()),
    ("The capstone was led by my supervisor", set()),
    ("หัวหน้าฝ่ายมอบงานด่วนมา ผมจัดลำดับงานใหม่จนส่งได้ตรงเวลา", {"การบริหารเวลา"}),
    ("Balanced a part-time job with a full course load", {"การบริหารเวลา"}),   # course load ไม่ใช่หัวข้อเรียน
    ("วางตารางงานล่วงหน้าทุกสัปดาห์ เพราะอยากให้ส่งงานทันกำหนด", {"การบริหารเวลา"}),  # อยากให้ ไม่ใช่ความตั้งใจ
    ("อยากให้มีโอกาสได้เป็นหัวหน้าทีมสักครั้ง", set()),
])
def test_subject_switch_and_narrowed_guards(text, expected):
    assert names(text) == expected
