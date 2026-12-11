"""ด่านกรองที่แก้ในสาขา feat/soft-skill-rules-v2 (อนุญาตโดยเจ้าของโปรเจกต์)
1) "อยาก"/"อยากจะ" + กริยาใดก็ได้ = ความตั้งใจ (ไม่เสนอ) ยกเว้น "อยากให้"
2) บรรทัดหลัง bullet ที่ขึ้นต้น "หัวหน้า"/"ประธาน" + ทีม/กลุ่ม/โครงการ/ฝ่าย/ชมรม/งาน = ตำแหน่งของผู้เขียนเอง"""
import pytest

from nlp_service import soft_skill_infer as ssi


def names(text):
    return {p["name"] for p in ssi.infer(text)}


@pytest.mark.parametrize("text", [
    "อยากแก้บั๊กระบบใหญ่ให้เก่งขึ้น",
    "อยากจะเจรจากับลูกค้าให้คล่องกว่านี้",
    "อยากเปรียบเทียบราคาซัพพลายเออร์ให้เป็นระบบ",
    "อยากร่วมงานกับทีมต่างประเทศ",
    "อยาก ตรวจทานเอกสารให้ละเอียดขึ้น",
])
def test_intent_any_verb_after_yak_is_blocked(text):
    assert names(text) == set()
    assert ssi._blocked(text.lower()) == "negation_or_intent"


@pytest.mark.parametrize("text,skill", [
    ("อยากให้ลูกค้าเข้าใจง่าย เลยเขียนคู่มือการใช้งานให้", "การสื่อสาร"),
    ("อยากให้ทุกคนได้ซ้อม เลยจัดตารางซ้อมให้ทั้งทีม", "การบริหารเวลา"),
    ("อยากจะให้น้องเห็นภาพ เลยพรีเซนต์ตัวอย่างงานจริง", "การนำเสนอ"),
    ("งานยากแค่ไหนก็แก้บั๊กจนเสร็จ", "การแก้ปัญหา"),
])
def test_yak_hai_and_yak_difficult_are_not_blocked(text, skill):
    assert skill in names(text)


@pytest.mark.parametrize("text,skill", [
    ("• หัวหน้าทีมพัฒนาแอปจองห้องประชุม (ทีม 6 คน)", "ภาวะผู้นำ"),
    ("• ประธานชมรมหุ่นยนต์ แบ่งงานให้สมาชิกทุกสัปดาห์", "ภาวะผู้นำ"),
    ("• หัวหน้าฝ่ายสถานที่งานรับน้อง คุมสตาฟ 20 คน", "ภาวะผู้นำ"),
    ("• หัวหน้าโครงการค่ายอาสา พาทีมสร้างห้องสมุดให้โรงเรียน", "ภาวะผู้นำ"),
])
def test_own_title_after_bullet_is_not_third_person(text, skill):
    seg = text.lower().split("•", 1)[1]
    assert ssi._blocked(seg, own_title=True) is None
    assert skill in names(text)


@pytest.mark.parametrize("text", [
    "• หัวหน้าชมว่าแก้บั๊กหน้าแรกได้เร็ว",
    "• หัวหน้าสั่งให้แบ่งงานให้สมาชิกใหม่",
    "• หัวหน้าบอกว่าต้องส่งงานก่อนกำหนด",
    "หัวหน้าทีมเป็นคนแบ่งงานให้สมาชิก",
    "ประธานชมรมเจรจากับผู้สนับสนุนจนได้งบ",
])
def test_other_head_and_president_lines_stay_third_person(text):
    assert names(text) == set()
