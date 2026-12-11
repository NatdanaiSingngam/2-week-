"""ทุกกฎใน soft_skill_rules.csv ต้องมีตัวอย่างบวก ≥3 และลบ ≥2 (คอลัมน์ examples_pos / examples_neg คั่นด้วย |)
ตัวอย่างบวก: regex ของกฎนั้นต้องจับได้ และ /infer ต้องเสนอทักษะนั้น; ตัวอย่างลบ: /infer ต้องไม่เสนอทักษะนั้น"""
import csv

import pytest

from nlp_service import soft_skill_infer as ssi

ROWS = list(csv.DictReader(open(ssi.RULES_FILE, encoding="utf-8", newline="")))
RX = {rid: rx for _, rid, rx in ssi._rules()}


def _split(s):
    return [x.strip() for x in (s or "").split("|") if x.strip()]


def test_rule_ids_unique_and_prefixed_by_skill():
    ids = [r["rule_id"] for r in ROWS]
    assert len(ids) == len(set(ids))
    prefix = {}
    for r in ROWS:
        prefix.setdefault(r["rule_id"][0], set()).add(r["skill"])
    assert all(len(v) == 1 for v in prefix.values()), prefix


@pytest.mark.parametrize("row", ROWS, ids=[r["rule_id"] for r in ROWS])
def test_rule_has_examples(row):
    assert len(_split(row["examples_pos"])) >= 3 and len(_split(row["examples_neg"])) >= 2


CASES_POS = [(r["rule_id"], r["skill"], s) for r in ROWS for s in _split(r["examples_pos"])]
CASES_NEG = [(r["rule_id"], r["skill"], s) for r in ROWS for s in _split(r["examples_neg"])]


@pytest.mark.parametrize("rid,skill,text", CASES_POS)
def test_positive_example(rid, skill, text):
    assert RX[rid].search(text.lower()), f"{rid} regex does not match"
    assert skill in {p["name"] for p in ssi.infer(text)}


@pytest.mark.parametrize("rid,skill,text", CASES_NEG)
def test_negative_example(rid, skill, text):
    assert skill not in {p["name"] for p in ssi.infer(text)}
