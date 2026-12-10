# ==== Workmatch · NLP · ทดสอบ (pytest) ====
# หน้าที่: ทดสอบการจับคำไทยสะกดต่าง/พิมพ์ผิด (thai_near_match.py) ทุกระดับของสวิตช์ NLP_FUZZY_TH
# ข้อมูล: sample-data/thai_near_match_cases.csv (ข้อความสมมติ)
# ====
"""ทดสอบรหัสปรับรูปภาษาไทย, ชุดเคส, กฎกันจับมั่ว, match_type และสวิตช์ 0/1/2"""
import csv
from pathlib import Path

import pytest
from fastapi.testclient import TestClient

from nlp_service import skill_extractor, thai_near_match
from nlp_service.api_server import app
from nlp_service.skill_extractor import extract_skills

CASES_FILE = Path(__file__).resolve().parents[2] / "sample-data" / "thai_near_match_cases.csv"
with open(CASES_FILE, encoding="utf-8", newline="") as f:
    CASES = list(csv.DictReader(f))


def names(text):
    return {s["name"] for s in extract_skills(text)}


def types(text):
    return {s["name"]: s["match_type"] for s in extract_skills(text)}


@pytest.fixture(params=["1", "2"])
def on_level(request, monkeypatch):
    monkeypatch.setenv("NLP_FUZZY_TH", request.param)
    return int(request.param)


@pytest.mark.parametrize("case", CASES, ids=[c["id"] for c in CASES])
def test_case(case, on_level):
    expected = {s for s in case["expected_skills"].split("|") if s}
    got = names(case["text"])
    if case["kind"] == "match" and int(case["min_level"]) > on_level:
        assert got == set(), "ระดับต่ำกว่าที่ต้องใช้ ต้องไม่จับ"  # ระดับ 1 ต้องไม่เดาแบบผิด 1 ตัว
        return
    assert got == expected, case["note"]
    assert got <= set(skill_extractor.load_skills()[2])


def test_switch_off_restores_old_behaviour(monkeypatch):
    monkeypatch.setenv("NLP_FUZZY_TH", "0")
    assert names("ใช้ไพท่อนทำโปรเจกต์") == set()          # ไม่มีสะกดต่าง
    assert names("ผลงานเอ็กเซลเลนท์ตามเกณฑ์") == {"Excel"}   # FP เดิมกลับมา (ปิดกฎขอบเขตด้วย)
    assert names("ทำเว็บด้วยจาวาสคริปมา 2 ปี") == {"Java"}   # พฤติกรรมเดิมที่ผิด


def test_match_types(monkeypatch):
    monkeypatch.setenv("NLP_FUZZY_TH", "2")
    assert types("ใช้ไพท่อนทำโปรเจกต์") == {"Python": "th_norm"}
    assert types("ทำเว็บด้วยจาวสคริปต์มา 2 ปี") == {"JavaScript": "th_fuzzy"}
    assert types("ใช้ด็อกเกอรันระบบทดสอบ") == {"Docker": "th_norm"}
    assert types("ใช้ไพทอนทำโปรเจกต์") == {"Python": "alias"}
    assert types("ใช้ Python ทำโปรเจกต์") == {"Python": "exact"}


def test_exact_beats_variant_in_same_text(monkeypatch):
    monkeypatch.setenv("NLP_FUZZY_TH", "2")
    assert types("ใช้ไพทอนและไพท่อน") == {"Python": "alias"}


def test_code_normalisation():
    assert thai_near_match.code("ไพท่อน") == thai_near_match.code("ไพธอน") == thai_near_match.code("ไพทอน")
    assert thai_near_match.code("ด็อคเกอร์") == thai_near_match.code("ด็อกเกอร์")
    assert thai_near_match.code("ภาวะผู้นํา") == thai_near_match.code("ภาวะผู้นำ")
    assert thai_near_match.code("จาวา") != thai_near_match.code("จาวาสคริปต์")


def test_level_parsing(monkeypatch):
    for raw, want in (("0", 0), ("off", 0), ("1", 1), ("2", 2), ("", 1), ("abc", 1)):
        monkeypatch.setenv("NLP_FUZZY_TH", raw)
        assert thai_near_match.level() == want
    monkeypatch.delenv("NLP_FUZZY_TH")
    assert thai_near_match.level() == 1


def test_english_fuzzy_unchanged(monkeypatch):
    monkeypatch.setenv("NLP_FUZZY_TH", "2")
    assert names("Built a web app with Javascipt") == {"JavaScript"}
    monkeypatch.setenv("NLP_FUZZY", "0")
    assert names("Built a web app with Javascipt") == set()


def test_forbidden_and_stoplist_files_load():
    assert ("Java", "JavaScript") in thai_near_match._forbidden()
    assert "ด็อกเตอร์" in thai_near_match.stoplist()
    canon = set(skill_extractor.load_skills()[2])
    assert all(a in canon and b in canon for a, b in thai_near_match._forbidden())


def test_api_reports_new_match_type(monkeypatch):
    monkeypatch.setenv("NLP_FUZZY_TH", "1")
    body = TestClient(app).post("/extract", json={"text": "ใช้ไพท่อนทำโปรเจกต์"}).json()
    assert body["skills"] == [{"name": "Python", "category": "programming", "match_type": "th_norm"}]
