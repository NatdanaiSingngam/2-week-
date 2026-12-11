# ==== Workmatch · NLP · เทสต์กฎอนุมาน soft skill รอบ 3 ====
# หน้าที่: ตรวจกฎที่เพิ่มตามข้อเสนอ 6 ข้อจากผล hold-out ชุดแรก (ประโยคเขียนใหม่ทั้งหมด ไม่ได้คัดจากไฟล์ hold-out)
# ====
import pytest

from nlp_service import soft_skill_infer as ssi


def names(text):
    return {p["name"] for p in ssi.infer(text)}


# (ก) ภาวะผู้นำชนะทีมเมื่อทีมมาจากกฎจำนวนสมาชิก (T2) ทั้งท่อนประโยค
@pytest.mark.parametrize("text", [
    "เป็นหัวหน้ากลุ่ม 5 คนในการแข่งขันออกแบบแอป",
    "ได้รับเลือกเป็นประธานค่าย มีทีมงาน 30 คน",
    "Served as club president of a 40-person chapter",
])
def test_leader_wins_over_team_size(text):
    got = names(text)
    assert "ภาวะผู้นำ" in got and "การทำงานเป็นทีม" not in got


def test_explicit_dictionary_word_is_not_proposed_again():
    # "ผู้นำ" อยู่ในพจนานุกรม ชั้นจับตรง /extract จับแล้ว /infer จึงไม่เสนอซ้ำ
    assert "ภาวะผู้นำ" not in names("ทำหน้าที่ผู้นำฝ่ายพยาบาลในค่ายอาสา")


def test_complaint_is_not_a_course_topic():
    assert "การแก้ปัญหา" in names("จัดการกับข้อร้องเรียนเรื่องอาหารในงานเลี้ยงรุ่น")


def test_team_size_alone_still_counts_as_team():
    assert names("ทำแอปส่งอาหารกับทีม 3 คนเป็นโครงงานปีสาม") == {"การทำงานเป็นทีม"}


def test_leader_does_not_remove_team_from_other_rules():
    got = names("เป็นหัวหน้าทีมและแบ่งงานกันตามความถนัดของแต่ละคน")
    assert "ภาวะผู้นำ" in got and "การทำงานเป็นทีม" in got


# (ข) demo และ ตารางเวลา ต้องมีกริยา
@pytest.mark.parametrize("text,skill", [
    ("โชว์เดโมแชตบอตให้อาจารย์ในงานนิทรรศการ", "การนำเสนอ"),
    ("Gave a live demo of the booking page to the hotel staff", "การนำเสนอ"),
    ("ยึดตารางเวลาที่วางไว้จนทำโปรเจกต์เสร็จก่อนสอบ", "การบริหารเวลา"),
])
def test_demo_and_schedule_with_verb(text, skill):
    assert skill in names(text)


@pytest.mark.parametrize("text", [
    "เดโมเวอร์ชันแรกเปิดให้ทดลองได้ที่หน้าเว็บ",
    "ตารางเวลารถรับส่งอยู่หน้าหอพัก",
    "Demo build is attached in the repository",
    "สไลด์ พรีเซนต์ส่งให้อาจารย์ทางอีเมลแล้ว",
])
def test_bare_nouns_are_not_evidence(text):
    assert names(text) == set()


# (ค) ปฏิเสธซ้อน = ผลบวก และคำปฏิเสธที่ขยายคนอื่นไม่ตัดประโยค
@pytest.mark.parametrize("text,skill", [
    ("ไม่เคยมาสายตลอดสองปีที่ทำงานร้านหนังสือ", "การบริหารเวลา"),
    ("ไม่ขาดเวรห้องสมุดเลยทั้งเทอม", "ความรับผิดชอบ"),
    ("ไม่เคยพลาดเดดไลน์ส่งบทความให้นิตยสารคณะ", "การบริหารเวลา"),
    ("Never been late to a client meeting during the internship", "การบริหารเวลา"),
    ("ช่วยเหลือรุ่นน้องที่ไม่เคยใช้ Linux ตั้งเครื่องจนใช้งานได้", "การทำงานเป็นทีม"),
    ("Coached new volunteers who didn't know the venue layout", "ภาวะผู้นำ"),
])
def test_double_negation_and_negation_of_others(text, skill):
    assert skill in names(text)


@pytest.mark.parametrize("text", [
    "ไม่เคยคุมทีมมาก่อน",
    "ยังไม่ได้ทำเดโมให้ลูกค้าดู",
    "ไม่ค่อยได้เจรจากับใคร",
    "I have not handled customer complaints yet",
    "อยากจะพัฒนาการนำเสนอให้มั่นใจขึ้น",
])
def test_real_negation_and_intent_still_blocked(text):
    assert names(text) == set()


# (ง) คำศัพท์ทั่วไปของทั้ง 9 ทักษะ (รวมการแก้ปัญหาที่ไม่ใช่สายเทคนิค)
@pytest.mark.parametrize("text,skill", [
    ("รับตำแหน่ง scrum master ของทีมพัฒนา", "ภาวะผู้นำ"),
    ("ลีดทีมทำเว็บไซต์งานวิ่งการกุศล", "ภาวะผู้นำ"),
    ("ร่วมออกแบบโปสเตอร์กับเพื่อนในชมรม", "การทำงานเป็นทีม"),
    ("แก้ไขปัญหาเฉพาะหน้าตอนรถรับส่งแขกเสียกลางทาง", "การแก้ปัญหา"),
    ("จัดการกับข้อร้องเรียนเรื่องอาหารในงานเลี้ยงรุ่น", "การแก้ปัญหา"),
    ("คลี่คลายปัญหาห้องพักซ้อนกันของผู้เข้าร่วมงาน", "การแก้ปัญหา"),
    ("หาทางออกตอนวิทยากรติดธุระกะทันหัน", "การแก้ปัญหา"),
    ("Figured out why the shared printer kept jamming", "การแก้ปัญหา"),
    ("เจรจากับเจ้าของสถานที่เรื่องเวลาเลิกงาน", "การสื่อสาร"),
    ("Communicated weekly progress to the faculty advisor", "การสื่อสาร"),
    ("เป็นวิทยากรอบรมการใช้ Canva ให้ชมรม", "การนำเสนอ"),
    ("Hosted a webinar for incoming freshmen", "การนำเสนอ"),
    ("ส่งงานทุกชิ้นทันแม้ทำงานพิเศษสองที่", "การบริหารเวลา"),
    ("Met every deadline while taking 21 credits", "การบริหารเวลา"),
    ("ตรวจทานตัวเลขในรายงานการเงินของชมรมก่อนส่ง", "ความรับผิดชอบ"),
    ("Responsible for the weekly backup of the lab server", "ความรับผิดชอบ"),
    ("ริเริ่มตลาดนัดหนังสือมือสองในคณะ", "ความคิดสร้างสรรค์"),
    ("Came up with a reusable packaging idea for the campus cafe", "ความคิดสร้างสรรค์"),
    ("วิเคราะห์แนวโน้มยอดจองห้องประชุมเพื่อปรับราคา", "การคิดวิเคราะห์"),
    ("Identified the bottleneck in the checkout process", "การคิดวิเคราะห์"),
])
def test_wider_vocabulary(text, skill):
    assert skill in names(text)


# (จ) สะกดต่าง / ตัวย่อ
@pytest.mark.parametrize("text,skill", [
    ("แก้บั๊กหน้าตะกร้าสินค้าที่คำนวณราคาผิด", "การแก้ปัญหา"),
    ("แก้บัคระบบลงทะเบียนก่อนเปิดใช้", "การแก้ปัญหา"),
    ("ดีบักแอปจนไม่ค้างตอนเปิด", "การแก้ปัญหา"),
    ("พรีเซ้นต์ไอเดียต่อกรรมการรอบชิง", "การนำเสนอ"),
    ("เป็นหน.ทีมเขียนเว็บของคณะ", "ภาวะผู้นำ"),
    ("ส่งงานก่อนเดทไลน์ทุกครั้ง", "การบริหารเวลา"),
])
def test_spelling_variants(text, skill):
    assert skill in names(text)


# บริบทที่ต้องไม่เสนอ: หัวข้อ บุคคลที่สาม งานอดิเรก คำนามที่บังเอิญตรง
@pytest.mark.parametrize("text", [
    "วิชานี้สอนการเจรจาต่อรองทางธุรกิจ",
    "เรียนเรื่องการวิเคราะห์แนวโน้มตลาดหุ้น",
    "หัวหน้าเป็นคนหาทางออกให้ทีม",
    "my manager negotiated the contract",
    "งานอดิเรก: ชอบคิดเมนูใหม่ทำกินเองที่บ้าน",
    "เป็นผู้นำเข้าสินค้าจากญี่ปุ่น",
    "ทีมมักพลาดเดดไลน์ช่วงปลายเทอม",
])
def test_contexts_that_are_not_evidence(text):
    assert names(text) == set()
