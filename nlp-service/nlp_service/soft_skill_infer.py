# ==== Workmatch · NLP · อนุมาน soft skill จากประโยค ====
# หน้าที่: เสนอ soft skill (9 ทักษะในพจนานุกรม) จากประโยคที่แสดงพฤติกรรมของผู้สมัคร เช่น "เป็นหัวหน้าทีมโครงงาน" -> ภาวะผู้นำ
#          ผลเป็น "ข้อเสนอให้นิสิตยืนยัน" (match_type = inferred) พร้อมประโยคหลักฐาน ไม่ปนกับผล /extract ที่เข้าการคำนวณคะแนน
# ดึงข้อมูลจาก: soft_skill_rules.csv (รูปประโยค), skill_dictionary.csv (ชื่อ/หมวดทักษะ) ผ่าน skill_extractor
# ถูกเรียกโดย: api_server.py (POST /infer), evaluation/run_eval_softskill.py, tests/test_soft_skill_infer.py
# หลักการ: ไม่แน่ใจ = ไม่เสนอ (ตรวจผู้กระทำ หมวดของเรซูเม่ คำปฏิเสธ/ความตั้งใจ หัวข้อเรียน ก่อนจับรูปประโยค)
# สวิตช์ env NLP_INFER=0 ปิดทั้งชั้น (ค่าเริ่มต้นเปิด)
# ====
"""ชั้นกฎอนุมาน soft skill: ตรวจบริบทของประโยคแล้วจับรูปประโยคจาก soft_skill_rules.csv"""
import csv
import os
import re
from functools import lru_cache
from pathlib import Path

from . import skill_extractor as se

ENV_SWITCH = "NLP_INFER"
RULES_FILE = Path(__file__).parent / "soft_skill_rules.csv"
EVIDENCE_MAX = 160            # ความยาวประโยคหลักฐานสูงสุด (ตัวอักษร)
PRIORITY_OVER = {("ภาวะผู้นำ", "การทำงานเป็นทีม")}   # (ชนะ, แพ้) ถ้าช่วงข้อความทับกัน
# (ชนะ, แพ้, กฎของฝ่ายแพ้): ชนะทั้งท่อนประโยคแม้ไม่ทับกัน เช่น "เป็นหัวหน้าทีม 5 คน" ขนาดทีมเป็นบริบทของผู้นำ ไม่ใช่หลักฐานทีม
# "นำเสนอต่อทีมกว่า 30 คน" ขนาดทีมเป็นผู้ฟัง ไม่ใช่หลักฐานการทำงานเป็นทีม
PRIORITY_CLAUSE = {("ภาวะผู้นำ", "การทำงานเป็นทีม", "T2"), ("การนำเสนอ", "การทำงานเป็นทีม", "T2")}
AMBIGUOUS_PAIRS = {frozenset(("การแก้ปัญหา", "การคิดวิเคราะห์"))}   # ทับกันแล้วไม่เดาทั้งคู่

# ---------- บริบท ----------
# หัวข้อของเรซูเม่ที่ไม่ใช่หลักฐานของทักษะ
HOBBY_HEADERS = {"งานอดิเรก", "ความสนใจ", "กิจกรรมยามว่าง", "hobbies", "hobby", "interests", "interest"}
OTHER_HEADERS = {"ประสบการณ์", "โครงงาน", "การศึกษา", "ทักษะ", "ประวัติ", "ผลงาน", "ฝึกงาน", "experience", "projects", "project",
                 "education", "skills", "summary", "internship", "work experience"}
HEADER_LINE = re.compile(r"^\s*([^\n:：]{1,30}?)\s*[:：]?\s*$")
HEADER_INLINE = re.compile(r"^\s*([^\n:：]{1,30}?)\s*[:：]\s*(\S.*)$")

HOBBY_MARK = re.compile(r"ชอบ|งานอดิเรก|hobb|เล่น ๆ|เล่นเกม|ฆ่าเวลา|ในเวลาว่าง|ยามว่าง|เวลาว่าง|for fun")
# คำปฏิเสธ ความตั้งใจ ความอยาก (เพิ่มจาก NEGATION_TRIGGERS ของชั้นจับตรง)
# "อยาก"/"อยากจะ" + กริยาใดก็ได้ = ความตั้งใจ ยกเว้น "อยากให้" (อยากให้คนอื่นเป็นอย่างไร ไม่ใช่สิ่งที่ผู้เขียนยังไม่ได้ทำ)
INTENT_NEG = re.compile(
    r"ไม่(?:เคย|ค่อย|มี|ชอบ|ถนัด|เก่ง|สนใจ)|ไม่ได้(?:ใช้|ทำ|เคย|ร่วม)|ยังไม่|เกลียด|หวังว่า|หวังจะ|"
    r"อยาก(?!(?:จะ)?\s*ให้)(?:จะ)?\s*[ก-๙a-z]|ต้องการ(?:พัฒนา|เป็น|ฝึก)|อยาก(?:ให้)?(?:มี)?โอกาส|ตั้งใจ(?:จะ)?|สนใจเรียน|วางแผนจะ|ตั้งเป้า|"
    r"\b(?:never|haven'?t|hasn'?t|have not|has not|don'?t|do not|not good|no experience|hope to|hoping to|would like to|would love to|"
    r"plan to|aim to|want the chance to|want to|wants to|interested in learning|looking to)\b")
# ไม่เคยหลุด/พลาด/ขาด = ยืนยันว่าทำได้ ไม่ใช่การปฏิเสธ
DOUBLE_NEG = re.compile(r"ไม่เคย(?:หลุด|พลาด|ขาด|ส่งช้า|ส่ง(?:งาน)?(?:ช้า|ล่าช้า|เลท)|มาสาย|สาย|ลา|ทิ้งงาน|ผิดนัด|มี(?:มา)?ก่อน)|"
                        r"ไม่(?:ขาด(?:งาน|เรียน|ประชุม|การประชุม|ซ้อม|เวร)|ทิ้งงาน)|\bnever (?:been )?(?:missed|late|failed to)\b")
# คำปฏิเสธที่ขยายบุคคลหรือสิ่งอื่น ไม่ใช่ผู้สมัคร เช่น "ช่วยเพื่อนที่ไม่ถนัดโค้ด", "แก้ปัญหาที่ไม่มีใครแก้ได้", "teammates who had never used git"
NEG_OTHER = re.compile(
    r"(?<=\S)(?:ที่|ซึ่ง)\s*(?:ยัง)?ไม่(?:มี|ถนัด|คุ้น|เคย|เก่ง|ค่อย|รู้|เข้าใจ|สามารถ|ได้)\S{0,20}|"
    r"\b(?:who|that|which) (?:had |have |has )?(?:never|not|didn'?t|did not|weren'?t|wasn'?t|couldn'?t|don'?t|doesn'?t)\b[^,.;]{0,40}")
# หัวข้อ/ชื่อวิชา/ชื่อระบบ ไม่ใช่พฤติกรรมของผู้สมัคร
TOPIC_MARK = re.compile(
    r"(?<!ร้อง)เรียน(?:วิชา|เรื่อง|สาขา)|วิชา(?:เลือก|ปี|นี้)|ในวิชา|ในรายวิชา|ประกอบวิชา|หัวข้อ|รายงานเรื่อง|(?<!เวลา)อ่าน(?:บทความ|หนังสือ)|\bthis course\b|(?<!การ)ศึกษา(?:เรื่อง|โมเดล|วิธี|แนว)|"
    r"สัมมนา|\bthesis\b|\btopic\b|\b(?:took|taking|enrolled in|attended) (?:a |an |the )?(?:\w+ )?course\b(?! load)|\bcourse (?:on|about|in)\b|เรียนรู้|ในมาตรฐาน|\bprotocol\b|\blayer\b|\bmode is\b|ระบบแนะนำ|โมเดลวิเคราะห์|"
    r"\bposition is open\b|\bis open at\b|\bwe are hiring\b|รับสมัคร")
# ประธานของประโยคไม่ใช่ผู้สมัคร (ขึ้นต้นประโยค) หรือมีคำที่บอกว่าคนอื่นเป็นผู้ทำ
THIRD_START = re.compile(
    r"^(?:และ|แต่|ส่วน|โดย)?\s*(?:หัวหน้า|ประธาน|เพื่อน|รุ่นพี่|พี่|อาจารย์|ลูกค้า|ทีมอื่น|ทีมงาน|แม่|คุณแม่|คุณพ่อ|พ่อ|เขา|เธอ|พวกเขา|"
    r"ร้านค้า|ชมรมนี้|บริษัท|ผู้จัดการ|ผู้นำเข้า)|^(?:my (?:manager|boss|teammates?|professor|supervisor|mentor)|our (?:professor|manager|"
    r"team lead|instructor)|the |they |he |she |his |her |their |deadline for)")
THIRD_ANY = re.compile(r"(?:ให้|แทน)(?:ผม|ฉัน|เรา)|ผมแค่|ไม่ได้ร่วม|ชมรมนี้|\bfor me\b|\bmy (?:manager|boss|professor)\b|"
                       r"\b(?:led|presented|managed|assigned|organi[sz]ed|run|handled) by\b|"
                       r"(?<!เป็น)(?:หัวหน้า|อาจารย์|เพื่อน|รุ่นพี่|ลูกค้า|ผู้จัดการ)\S{0,12}เป็น(?:คน|ผู้)")
# บรรทัดเรซูเม่หลัง bullet ที่ขึ้นต้นด้วยตำแหน่ง + หน่วยงาน = ตำแหน่งของผู้เขียนเอง ไม่ใช่บุคคลที่สาม
# เช่น "• หัวหน้าทีมพัฒนาแอป" (ผ่าน) แต่ "• หัวหน้าชมว่า…", "• หัวหน้าสั่ง…" ยังเป็นบุคคลที่สาม
BULLET_ONLY = re.compile(r"^\s*[•▪●◦]\s*$")
OWN_TITLE = re.compile(r"^\s*(?:หัวหน้า|ประธาน)(?:ทีม|กลุ่ม|โครงการ|ฝ่าย|ชมรม|งาน)")
# จุดเปลี่ยนประธานกลางประโยค: ตัดท่อนก่อนคำที่บอกผู้กระทำคนใหม่ แล้วตรวจแต่ละท่อนแยกกัน
SUBJECT_SWITCH = re.compile(
    r"(?:^|\s|ส่วน|แต่|โดยมี|และ)((?:หัวหน้า|อาจารย์|เพื่อน|รุ่นพี่|ลูกค้า|ผู้จัดการ|เขา|เธอ)[^\n]{0,20}?(?:เป็นคน|เป็นผู้|คอย))|"
    r"(?:^|\s)((?:my|our|the) (?:manager|supervisor|boss|professor|teammates?|team lead|lead|instructor|mentor|client)\b)|"
    r"(?:^|\s)((?:ผม|ฉัน|ดิฉัน|หนู|เรา)|i (?=[a-z]))")


@lru_cache(maxsize=1)
def _rules():
    """[(ทักษะ, รหัสกฎ, regex)] ทุกกฎต้องชี้ไปที่ทักษะที่มีในพจนานุกรม"""
    canon = set(se.load_skills()[2])
    rules = []
    with open(RULES_FILE, encoding="utf-8", newline="") as f:
        for row in csv.DictReader(f):
            if row["skill"] not in canon:
                raise ValueError(f"กฎ {row['rule_id']} ชี้ไปที่ทักษะที่ไม่มีในพจนานุกรม: {row['skill']}")
            rules.append((row["skill"], row["rule_id"], re.compile(row["pattern"], re.I)))
    return rules


def enabled() -> bool:
    return os.getenv(ENV_SWITCH, "1").strip().lower() not in {"0", "false", "off", "no"}


def _sections(text: str):
    """แยกข้อความเป็นช่วงบรรทัด [(เริ่ม, จบ, เป็นหัวข้องานอดิเรกหรือไม่)] ตามหัวข้อที่รู้จัก (หัวข้อไม่รู้จัก = ไม่เปลี่ยนสถานะ)"""
    out, pos, hobby = [], 0, False
    for line in text.split("\n"):
        start, end = pos, pos + len(line)
        pos = end + 1
        low = line.lower()
        m = HEADER_LINE.match(low)
        if m and m.group(1).strip() in HOBBY_HEADERS | OTHER_HEADERS:
            hobby = m.group(1).strip() in HOBBY_HEADERS
            continue
        m = HEADER_INLINE.match(low)
        if m and m.group(1).strip() in HOBBY_HEADERS | OTHER_HEADERS:
            out.append((start + m.start(2), end, m.group(1).strip() in HOBBY_HEADERS))
            continue
        out.append((start, end, hobby))
    return out


def _clauses(low: str, start: int, end: int):
    """ตัดช่วงบรรทัดเป็นช่วงประโยคด้วยตัวตัดเดียวกับกฎคำปฏิเสธเดิม"""
    seg, cuts, s = low[start:end], [], 0
    for m in se._CLAUSE_BREAK.finditer(seg):
        cuts.append((s, m.end()))
        s = m.end()
    cuts.append((s, len(seg)))
    return [(start + a, start + b) for a, b in cuts if seg[a:b].strip()]


def _segments(clause: str):
    """ช่วงย่อยของท่อนประโยค [(a, b)] ตัดที่จุดเปลี่ยนประธาน"""
    cuts = sorted({m.start(next(g for g in (1, 2, 3) if m.group(g))) for m in SUBJECT_SWITCH.finditer(clause)} - {0})
    bounds = [0] + cuts + [len(clause)]
    return [(a, b) for a, b in zip(bounds, bounds[1:]) if clause[a:b].strip()]


def _blocked(clause: str, own_title: bool = False) -> str | None:
    """เหตุผลที่ประโยคนี้ไม่ใช่หลักฐาน (None = ผ่าน); own_title = ท่อนนี้เป็นตำแหน่งของผู้เขียนหลัง bullet (ข้ามเฉพาะ THIRD_START)"""
    c = clause.strip()
    if HOBBY_MARK.search(c):
        return "hobby"
    if INTENT_NEG.search(NEG_OTHER.sub(" ", DOUBLE_NEG.sub(" ", c))):
        return "negation_or_intent"
    if TOPIC_MARK.search(c):
        return "topic"
    if (not own_title and THIRD_START.search(c)) or THIRD_ANY.search(c):
        return "third_party"
    return None


def infer(text: str, explicit: set[str] | None = None) -> list[dict]:
    """ข้อเสนอ soft skill จากข้อความ -> [{name, category, match_type:"inferred", rule_id, evidence, start, end}]
    explicit = ทักษะที่ชั้นจับตรงได้แล้ว (ไม่เสนอซ้ำ) ถ้าไม่ส่งมาจะเรียก extract_skills เอง"""
    if not enabled() or not text:
        return []
    categories = se.load_skills()[1]
    if explicit is None:
        explicit = {s["name"] for s in se.extract_skills(text)}
    low = text.lower()
    found = {}
    for sec_start, sec_end, hobby in _sections(text if len(low) == len(text) else low):
        if hobby:
            continue
        for cs, ce in _clauses(low, sec_start, sec_end):
            clause = low[cs:ce]
            after_bullet = bool(BULLET_ONLY.match(low[sec_start:cs]))
            cand = {}
            for sa, sb in _segments(clause):
                seg = clause[sa:sb]
                if _blocked(seg, own_title=after_bullet and sa == 0 and bool(OWN_TITLE.match(seg))):
                    continue
                for skill, rule_id, rx in _rules():
                    if skill in explicit or skill in found or skill in cand:
                        continue
                    m = rx.search(seg)
                    if m:
                        cand[skill] = (rule_id, (sa + m.start(), sa + m.end()))
            for win, lose, lose_rule in PRIORITY_CLAUSE:
                if win in cand and lose in cand and cand[lose][0] == lose_rule:
                    del cand[lose]
            for win, lose in PRIORITY_OVER:
                if win in cand and lose in cand and _overlap(cand[win][1], cand[lose][1]):
                    del cand[lose]
            for pair in AMBIGUOUS_PAIRS:
                a, b = tuple(pair)
                if a in cand and b in cand and _overlap(cand[a][1], cand[b][1]):
                    del cand[a], cand[b]
            for skill, (rule_id, (a, b)) in cand.items():
                found[skill] = {"name": skill, "category": categories[skill], "match_type": "inferred", "rule_id": rule_id,
                                "evidence": text[cs:ce].strip()[:EVIDENCE_MAX], "start": cs + a, "end": cs + b}
    return list(found.values())


def _overlap(a: tuple[int, int], b: tuple[int, int]) -> bool:
    return a[0] < b[1] and b[0] < a[1]
