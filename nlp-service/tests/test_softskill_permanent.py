"""ชุดทดสอบถาวรของ /infer: ทุกแถวบวกต้องออกทักษะครบและไม่เกิน ทุกแถวลบต้องไม่ออกข้อเสนอ
(รายละเอียด: python -B -X utf8 evaluation/run_softskill_permanent.py --show-text)"""
import sys
from pathlib import Path

sys.path.insert(0, str(Path(__file__).resolve().parents[1] / "evaluation"))
import run_softskill_permanent as perm  # noqa: E402


def _res():
    if not hasattr(_res, "cache"):
        _res.cache = perm.evaluate()
    return _res.cache


def test_set_size_and_kinds():
    rows = perm.load()
    assert sum(r["kind"] == "positive" for r in rows) >= 250
    neg = [r for r in rows if r["kind"] != "positive"]
    assert len(neg) >= 120
    assert {r["kind"] for r in neg} == set(perm.KINDS) - {"positive"}
    assert len({r["id"] for r in rows}) == len(rows)


def test_no_positive_sentence_is_caught_by_extract():
    assert _res()["explicit_conflict"] == []


def test_every_positive_row_passes():
    assert _res()["missed"] == [] and _res()["extra"] == [], perm.report(_res())


def test_no_negative_row_gets_a_suggestion():
    assert _res()["wrong_negative"] == [], perm.report(_res())
