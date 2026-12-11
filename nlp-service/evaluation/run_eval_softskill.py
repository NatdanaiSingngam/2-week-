# ==== Workmatch · NLP · วัดผลการอนุมาน soft skill ====
# หน้าที่: อ่าน sample-data/softskill_dev.csv (ข้อมูลสมมติ เขียนโดย Claude) แล้ววัด TP/FP/FN ของชั้นกฎ รายทักษะและรายกฎ
# ใช้: python -B -X utf8 evaluation/run_eval_softskill.py [--split tune|validate|all] [--csv path] [--show-errors]
# หมายเหตุ: ประโยคที่มี section จะต่อเป็น "section\nข้อความ" ก่อนส่งเข้า infer
# ====
import argparse
import csv
import random
import sys
from collections import defaultdict
from pathlib import Path

ROOT = Path(__file__).resolve().parents[1]
sys.path.insert(0, str(ROOT))
from nlp_service import soft_skill_infer as ssi  # noqa: E402

DEFAULT_CSV = ROOT.parent / "sample-data" / "softskill_dev.csv"
SPLIT_SEED = 20260611


def load(path):
    with open(path, encoding="utf-8", newline="") as f:
        return list(csv.DictReader(f))


def split(rows, which):
    """แบ่ง tune/validate 70/30 แบบสุ่มคงที่ (seed ตายตัว)"""
    if which == "all":
        return rows
    idx = list(range(len(rows)))
    random.Random(SPLIT_SEED).shuffle(idx)
    cut = int(len(rows) * 0.7)
    chosen = set(idx[:cut]) if which == "tune" else set(idx[cut:])
    return [r for i, r in enumerate(rows) if i in chosen]


def sets(r):
    exp = {x for x in r["expected"].split("|") if x}
    extra = {x for x in r["acceptable_extra"].split("|") if x}
    return exp, extra


def predict(r):
    text = (r["section"] + "\n" + r["text"]) if r["section"] else r["text"]
    return ssi.infer(text)


def evaluate(rows):
    per = defaultdict(lambda: [0, 0, 0])      # skill -> TP FP FN
    rule = defaultdict(lambda: [0, 0])        # rule -> TP FP
    errors = []
    for r in rows:
        exp, extra = sets(r)
        pred = predict(r)
        names = {p["name"] for p in pred}
        for p in pred:
            if p["name"] in exp:
                per[p["name"]][0] += 1
                rule[p["rule_id"]][0] += 1
            elif p["name"] in extra:
                pass
            else:
                per[p["name"]][1] += 1
                rule[p["rule_id"]][1] += 1
                errors.append(("FP", r, p))
        for s in exp - names:
            per[s][2] += 1
            errors.append(("FN", r, {"name": s}))
    return per, rule, errors


def prf(tp, fp, fn):
    p = tp / (tp + fp) if tp + fp else float("nan")
    rc = tp / (tp + fn) if tp + fn else float("nan")
    return p, rc


def main():
    ap = argparse.ArgumentParser()
    ap.add_argument("--split", default="all", choices=["tune", "validate", "all"])
    ap.add_argument("--csv", default=str(DEFAULT_CSV))
    ap.add_argument("--show-errors", action="store_true")
    a = ap.parse_args()
    rows = split(load(a.csv), a.split)
    per, rule, errors = evaluate(rows)
    tp = sum(v[0] for v in per.values()); fp = sum(v[1] for v in per.values()); fn = sum(v[2] for v in per.values())
    neg = [r for r in rows if not r["expected"]]
    neg_hit = sum(1 for r in neg if predict(r))
    p, rc = prf(tp, fp, fn)
    print(f"[ข้อมูลจำลอง เขียนโดย Claude] split={a.split} ประโยค={len(rows)} (ลบ {len(neg)})")
    print(f"รวม TP={tp} FP={fp} FN={fn}  Precision={p:.1%}  Recall={rc:.1%}  ประโยคลบที่ถูกเสนอผิด={neg_hit}/{len(neg)}")
    for s in sorted(per):
        t, f, n = per[s]
        pp, rr = prf(t, f, n)
        print(f"  {s:<18} TP={t:<3} FP={f:<3} FN={n:<3} P={pp:.0%} R={rr:.0%}")
    print("กฎ (TP,FP):", ", ".join(f"{k}=({v[0]},{v[1]})" for k, v in sorted(rule.items())))
    if a.show_errors:
        for kind, r, p in errors:
            print(f"{kind} {p['name']} [{r['category']}] #{r['id']}: {r['text']}" + (f"  <= {p.get('rule_id')}" if kind == 'FP' else ""))


if __name__ == "__main__":
    main()
