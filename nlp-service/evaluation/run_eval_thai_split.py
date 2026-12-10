# ==== Workmatch · NLP · วัดผลการกู้คำทักษะไทยที่ถูกตัดคำแยก (thai_split_alias) ====
# ชุดข้อมูล: sample-data/thai_split_alias_cases.csv (ข้อมูลสมมติ เขียนโดย Claude)
# เทียบ NLP_TH_SPLIT=0 (ก่อนแก้) กับ 1 (หลังแก้) ที่ NLP_FUZZY_TH = 0, 1, 2
# ใช้: python -B -X utf8 evaluation/run_eval_thai_split.py
# ====
import csv
import json
import os
import subprocess
import sys
from pathlib import Path

ROOT = Path(__file__).resolve().parents[1]
CASES = ROOT.parent / "sample-data" / "thai_split_alias_cases.csv"
CHILD = """
import csv, json, sys
sys.path.insert(0, sys.argv[1])
from nlp_service import skill_extractor as se
rows = list(csv.DictReader(open(sys.argv[2], encoding="utf-8", newline="")))
print(json.dumps([[r["id"], sorted(x["name"] for x in se.extract_skills(r["text"])), r["expected"]] for r in rows], ensure_ascii=False))
"""


def run(split: str, level: str):
    env = dict(os.environ, NLP_TH_SPLIT=split, NLP_FUZZY_TH=level, PYTHONIOENCODING="utf-8")
    out = subprocess.run([sys.executable, "-B", "-X", "utf8", "-c", CHILD, str(ROOT), str(CASES)],
                         capture_output=True, text=True, encoding="utf-8", env=env, check=True).stdout
    tp = fp = fn = 0
    wrong = []
    for rid, got, exp in json.loads(out):
        e, g = {x for x in exp.split("|") if x}, set(got)
        tp, fp, fn = tp + len(e & g), fp + len(g - e), fn + len(e - g)
        if e != g:
            wrong.append(f"#{rid} เกิน={sorted(g - e)} ขาด={sorted(e - g)}")
    return tp, fp, fn, wrong


def main():
    print("[ข้อมูลจำลอง เขียนโดย Claude] thai_split_alias_cases.csv")
    print("| NLP_FUZZY_TH | NLP_TH_SPLIT | TP | FP | FN | ผิด |")
    print("| --- | --- | --- | --- | --- | --- |")
    for level in "012":
        for split in "01":
            tp, fp, fn, wrong = run(split, level)
            print(f"| {level} | {split} | {tp} | {fp} | {fn} | {'; '.join(wrong) or '-'} |")


if __name__ == "__main__":
    main()
