# ==== Workmatch · NLP · ทดสอบ (pytest) ====
# หน้าที่: ทดสอบการจับคำใกล้เคียง (fuzzy) ผลทุกตัวต้องเป็นชื่อทักษะในพจนานุกรม
# ข้อมูล: sample-data/near_match_cases.csv (ข้อความสมมติ)
# ====
"""ทดสอบการจับคำใกล้เคียง: ชุดกรณี, คำพิมพ์ผิดของทุกทักษะ, negation, cache และ match_type ผ่าน API"""
import csv
import shutil
from pathlib import Path

import pytest
from fastapi.testclient import TestClient

from nlp_service import skill_extractor
from nlp_service.api_server import app
from nlp_service.skill_extractor import extract_skills

CASES_FILE = Path(__file__).resolve().parents[2] / "sample-data" / "near_match_cases.csv"
with open(CASES_FILE, encoding="utf-8", newline="") as f:
    CASES = list(csv.DictReader(f))


def names(text, **kw):
    return {s["name"] for s in extract_skills(text, **kw)}


def types(text):
    return {s["name"]: s["match_type"] for s in extract_skills(text)}


def canon_names():
    return set(skill_extractor.load_skills()[2])


@pytest.mark.parametrize("case", CASES, ids=[c["id"] for c in CASES])
def test_case(case):
    expected = {s for s in case["expected_skills"].split("|") if s}
    got = names(case["text"])
    assert got == expected, case["note"]
    assert got <= canon_names()


def typos(name):
    """คำพิมพ์ผิดของชื่อทักษะ: สลับตัวติดกัน และตกหนึ่งตัว"""
    for i in range(len(name) - 1):
        if name[i] != name[i + 1]:
            yield name[:i] + name[i + 1] + name[i] + name[i + 2:]
    for i in range(len(name)):
        yield name[:i] + name[i + 1:]


LONG_SKILLS = [n for n in skill_extractor.load_skills()[2] if len(n) >= 6 and not skill_extractor._is_thai(n)]


@pytest.mark.parametrize("skill", LONG_SKILLS)
def test_typo_never_becomes_another_skill(skill):
    for typo in typos(skill):
        text = f"ใช้ {typo} ในโปรเจกต์"
        before = names(text, apply_fuzzy=False)  # ผลจากการจับตรง/alias เดิม
        after = names(text, apply_fuzzy=True)
        assert after - before <= {skill}, typo   # ที่เพิ่มมาต้องเป็นทักษะที่ตั้งใจพิมพ์ผิดเท่านั้น
        assert before <= after, typo             # ผลเดิมไม่หาย
        assert after <= canon_names(), typo


@pytest.mark.parametrize("text", [
    "ไม่เคยใช้ JavaScript",          # ตรงพจนานุกรมแล้วถูกปฏิเสธ
    "I have never used TensorFlow",
    "ไม่เคยใช้ NestJS",              # ต้องไม่กลายเป็น Next.js
    "ผม excel ในการเรียนมาก",        # ถูกปัดตกเพราะตัวพิมพ์เล็ก
    "เก็บโค้ดไว้บน GitLab",           # ถูกปัดตกเพราะไม่ใช่คำเต็มของ Git
])
def test_rejected_words_do_not_fall_through_to_fuzzy(text):
    assert names(text) == set()


def test_fuzzy_off_matches_nothing_new():
    assert names("ใช้ Pyhton", apply_fuzzy=False) == set()


@pytest.mark.parametrize("value", ["0", "false", "off", "no"])
def test_env_switch_turns_fuzzy_off(monkeypatch, value):
    monkeypatch.setenv("NLP_FUZZY", value)
    assert names("ใช้ Pyhton") == set()
    assert names("ใช้ Pyhton", apply_fuzzy=True) == {"Python"}  # พารามิเตอร์ชนะ env


def test_fuzzy_is_on_by_default(monkeypatch):
    monkeypatch.delenv("NLP_FUZZY", raising=False)
    assert names("ใช้ Pyhton") == {"Python"}


def test_match_type_exact_alias_fuzzy():
    assert types("Python") == {"Python": "exact"}
    assert types("ใช้ js") == {"JavaScript": "alias"}
    assert types("Pyhton") == {"Python": "fuzzy"}
    assert types("Pyhton แล้วก็ Python") == {"Python": "exact"}  # เจอหลายแบบ เก็บแบบที่ตรงที่สุด


@pytest.fixture()
def client(tmp_path, monkeypatch):
    temp_csv = tmp_path / "skill_dictionary.csv"
    shutil.copy(skill_extractor.SKILLS_FILE, temp_csv)
    monkeypatch.setattr(skill_extractor, "SKILLS_FILE", temp_csv)
    # ล้างด้วยการเรียกจริง ไม่เรียกชื่อ cache ภายใน เพื่อให้เทสต์ยืนยันว่า write_dictionary() ล้างครบ
    skill_extractor.write_dictionary(skill_extractor.read_dictionary())
    yield TestClient(app)
    monkeypatch.undo()
    skill_extractor.load_skills.cache_clear()
    skill_extractor._trie.cache_clear()
    skill_extractor._latin_pattern.cache_clear()


def test_match_type_through_api(client):
    body = client.post("/extract", json={"text": "Java และ Pyhton"}).json()
    assert body["skills"] == [
        {"name": "Java", "category": "programming", "match_type": "exact"},
        {"name": "Python", "category": "programming", "match_type": "fuzzy"},
    ]


def test_write_dictionary_clears_fuzzy_cache(client):
    assert names("ใช้ Pyhton") == {"Python"}  # สร้าง cache จากชุดเดิมก่อน
    items = [i for i in skill_extractor.read_dictionary() if i["name"] != "Python"]
    items.append({"name": "Ansible", "category": "tools", "aliases": []})
    skill_extractor.write_dictionary(items)
    assert names("ใช้ Pyhton") == set()          # ทักษะที่ถูกลบต้องไม่ถูกจับอีก
    assert names("ใช้ Ansibel") == {"Ansible"}   # ทักษะใหม่จับคำใกล้เคียงได้ทันที
