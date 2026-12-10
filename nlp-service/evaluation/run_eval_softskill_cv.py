# ==== Workmatch · NLP · เทียบ 3 โหมดอนุมาน soft skill ด้วย cross-validation ====
# โหมด: rules (ชั้นกฎ) | clf (ตัวจำแนกอย่างเดียว) | hybrid (กฎ + ตัวจำแนกที่มั่นใจสูงและผ่านด่านบริบท)
# ข้อมูล: sample-data/softskill_dev.csv (สมมติ เขียนโดย Claude) ตัวจำแนกฝึกใน fold เท่านั้น ไม่เห็นประโยคที่ทดสอบ
# ใช้: python -B -X utf8 evaluation/run_eval_softskill_cv.py [--folds 5] [--target 0.85]
# ====
import argparse
import random
import sys
from collections import defaultdict
from pathlib import Path

ROOT = Path(__file__).resolve().parents[1]
sys.path.insert(0, str(ROOT))
sys.path.insert(0, str(Path(__file__).parent))
from nlp_service import soft_skill_infer as ssi  # noqa: E402
from nlp_service.soft_skill_clf import SoftSkillClassifier  # noqa: E402
from nlp_service import skill_extractor as se  # noqa: E402
import run_eval_softskill as base  # noqa: E402

SKILLS = ["ภาวะผู้นำ", "การทำงานเป็นทีม", "การแก้ปัญหา", "การสื่อสาร", "การนำเสนอ", "การบริหารเวลา", "ความรับผิดชอบ", "ความคิดสร้างสรรค์", "การคิดวิเคราะห์"]


def folds(rows, k, seed=11):
    idx = list(range(len(rows)))
    random.Random(seed).shuffle(idx)
    return [idx[i::k] for i in range(k)]


def context_ok(text):
    """ผ่านด่านบริบท (ผู้กระทำ/หัวข้อ/ปฏิเสธ/งานอดิเรก) ทุกท่อนประโยคหรืออย่างน้อยหนึ่งท่อน"""
    low = text.lower()
    return any(ssi._blocked(low[a:b]) is None for a, b in ssi._clauses(low, 0, len(low)))


def score(rows, preds):
    per = defaultdict(lambda: [0, 0, 0])
    for r, names in zip(rows, preds):
        exp, extra = base.sets(r)
        for n in names:
            if n in exp: per[n][0] += 1
            elif n not in extra: per[n][1] += 1
        for n in exp - names:
            per[n][2] += 1
    tp = sum(v[0] for v in per.values()); fp = sum(v[1] for v in per.values()); fn = sum(v[2] for v in per.values())
    return per, tp, fp, fn


def fmt(tp, fp, fn):
    p, r = base.prf(tp, fp, fn)
    return f"P={p:.1%} R={r:.1%} (TP={tp} FP={fp} FN={fn})"


def main():
    ap = argparse.ArgumentParser()
    ap.add_argument("--folds", type=int, default=5)
    ap.add_argument("--target", type=float, default=0.85)
    a = ap.parse_args()
    rows = base.load(base.DEFAULT_CSV)
    texts = [(r["section"] + "\n" + r["text"]) if r["section"] else r["text"] for r in rows]
    exp = [base.sets(r)[0] for r in rows]
    explicit = [{s["name"] for s in se.extract_skills(t)} for t in texts]
    rule_pred = [{p["name"] for p in ssi.infer(t, explicit=e)} for t, e in zip(texts, explicit)]
    proba = [None] * len(rows)
    for f in folds(rows, a.folds):
        test = set(f)
        tr = [i for i in range(len(rows)) if i not in test]
        clf = SoftSkillClassifier(SKILLS).fit([texts[i] for i in tr], [exp[i] for i in tr])
        for i in f:
            proba[i] = clf.predict_proba(texts[i])
    print(f"[ข้อมูลจำลอง เขียนโดย Claude] ประโยค={len(rows)} CV {a.folds}-fold (ตัวจำแนกไม่เห็นประโยคที่ทดสอบ; ชั้นกฎไม่ได้ฝึก แต่ผู้เขียนเห็นชุดนี้ตอนเขียนกฎ จึงมองในแง่ดีเกินจริง)")
    _, tp, fp, fn = score(rows, rule_pred)
    print("rules  :", fmt(tp, fp, fn))
    best = None
    print("threshold sweep (clf เดี่ยว / hybrid):")
    for t in [0.3, 0.4, 0.5, 0.6, 0.7, 0.8, 0.9, 0.95]:
        clf_pred = [{s for s, p in pr.items() if p >= t and s not in ex} if context_ok(tx) else set() for pr, tx, ex in zip(proba, texts, explicit)]
        hyb_pred = [rp | cp for rp, cp in zip(rule_pred, clf_pred)]
        _, c1, c2, c3 = score(rows, clf_pred)
        _, h1, h2, h3 = score(rows, hyb_pred)
        print(f"  t={t:.2f}  clf: {fmt(c1, c2, c3)} | hybrid: {fmt(h1, h2, h3)}")
        pc = base.prf(c1, c2, c3)[0]
        if pc >= a.target and (best is None or base.prf(c1, c2, c3)[1] > best[1]):
            best = (t, base.prf(c1, c2, c3)[1])
    if best:
        print(f"threshold ที่ Precision(clf)>={a.target:.0%} และ Recall สูงสุด: t={best[0]} (เลือกจาก CV ชุดเดียวกัน จึงมองในแง่ดีเล็กน้อย)")
    else:
        print(f"ไม่มี threshold ที่ Precision(clf)>={a.target:.0%}")
    t = best[0] if best else 0.7
    clf_pred = [{s for s, p in pr.items() if p >= t and s not in ex} if context_ok(tx) else set() for pr, tx, ex in zip(proba, texts, explicit)]
    hyb_pred = [rp | cp for rp, cp in zip(rule_pred, clf_pred)]
    print(f"\nรายทักษะที่ t={t}")
    for name, pred in (("rules", rule_pred), ("clf", clf_pred), ("hybrid", hyb_pred)):
        per, tp, fp, fn = score(rows, pred)
        print(f"== {name}: {fmt(tp, fp, fn)}")
        for s in SKILLS:
            x = per[s]; p, r = base.prf(*x)
            print(f"   {s:<18} P={p:.0%} R={r:.0%} (TP={x[0]} FP={x[1]} FN={x[2]})")


if __name__ == "__main__":
    main()
