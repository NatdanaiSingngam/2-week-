# ==== Workmatch · NLP · ชุดทดสอบถาวรของการอนุมาน soft skill (/infer) ====
# หน้าที่: รันทุกแถวใน sample-data/softskill_permanent.csv ผ่าน soft_skill_infer.infer (ฟังก์ชันเดียวกับ POST /infer)
#          แล้วรายงาน TP/FP/FN รายทักษะ, แถวบวกที่พลาด, แถวลบที่ผิด (เป็น id)
# ใช้: python -B -X utf8 evaluation/run_softskill_permanent.py [--csv path] [--show-text]
#      exit code 0 = ผ่านทุกแถว, 1 = มีแถวพลาด/ผิด (pytest เรียก evaluate() ผ่าน tests/test_softskill_permanent.py)
# กติกาแถว: expected_skill ว่าง = ต้องไม่ออกข้อเสนอเลย; มีค่า (คั่นด้วย |) = ต้องออกครบทุกทักษะ และไม่ออกทักษะอื่น
#           แถวบวกที่ชั้นจับตรง (/extract) จับทักษะที่คาดหวังได้เอง ถือว่าข้อมูลผิด (/infer จะไม่เสนอซ้ำ) ให้แก้ประโยค
# ข้อมูลทั้งหมดเป็นประโยคแต่งขึ้น ไม่มีข้อมูลคนจริง; สคริปต์ไม่เขียน log และพิมพ์ประโยคเฉพาะเมื่อสั่ง --show-text
# ====
import argparse
import csv
import sys
from collections import defaultdict
from pathlib import Path

ROOT = Path(__file__).resolve().parents[1]
sys.path.insert(0, str(ROOT))
from nlp_service import skill_extractor as se  # noqa: E402
from nlp_service import soft_skill_infer as ssi  # noqa: E402

DEFAULT_CSV = ROOT.parent / "sample-data" / "softskill_permanent.csv"
KINDS = ("positive", "aspiration", "negation", "topic", "third_person", "hobby", "vague")


def load(path=DEFAULT_CSV):
    with open(path, encoding="utf-8", newline="") as f:
        rows = list(csv.DictReader(f))
    for r in rows:
        if r["kind"] not in KINDS:
            raise ValueError(f"{r['id']}: kind ไม่รู้จัก {r['kind']!r}")
        if (r["kind"] == "positive") != bool(r["expected_skill"].strip()):
            raise ValueError(f"{r['id']}: แถว positive ต้องมี expected_skill และแถวลบต้องว่าง")
    return rows


def evaluate(path=DEFAULT_CSV) -> dict:
    """ผลรวมของทั้งชุด: per_skill {ทักษะ: {tp, fp, fn}}, missed [(id, ทักษะที่ขาด)], extra [(id, ทักษะเกิน)],
    wrong_negative [(id, kind, ทักษะ)], explicit_conflict [(id, ทักษะ)], counts"""
    rows = load(path)
    canon = set(se.load_skills()[2])
    per = defaultdict(lambda: {"tp": 0, "fp": 0, "fn": 0})
    out = {"missed": [], "extra": [], "wrong_negative": [], "explicit_conflict": [], "rows": {}}
    for r in rows:
        exp = {s.strip() for s in r["expected_skill"].split("|") if s.strip()}
        unknown = exp - canon
        if unknown:
            raise ValueError(f"{r['id']}: ทักษะไม่มีในพจนานุกรม {sorted(unknown)}")
        pred = {p["name"]: p["rule_id"] for p in ssi.infer(r["sentence"])}
        got = set(pred)
        out["rows"][r["id"]] = pred
        explicit = exp & {s["name"] for s in se.extract_skills(r["sentence"])}
        if explicit:
            out["explicit_conflict"].append((r["id"], sorted(explicit)))
        for s in got & exp:
            per[s]["tp"] += 1
        for s in got - exp:
            per[s]["fp"] += 1
        for s in exp - got:
            per[s]["fn"] += 1
        if exp:
            if exp - got:
                out["missed"].append((r["id"], sorted(exp - got)))
            if got - exp:
                out["extra"].append((r["id"], sorted(got - exp)))
        elif got:
            out["wrong_negative"].append((r["id"], r["kind"], sorted(got)))
    out["per_skill"] = dict(per)
    out["counts"] = {"positive": sum(r["kind"] == "positive" for r in rows),
                     "negative": sum(r["kind"] != "positive" for r in rows)}
    tp = sum(v["tp"] for v in per.values()); fp = sum(v["fp"] for v in per.values()); fn = sum(v["fn"] for v in per.values())
    out["total"] = {"tp": tp, "fp": fp, "fn": fn}
    out["ok"] = not (out["missed"] or out["extra"] or out["wrong_negative"] or out["explicit_conflict"])
    return out


def _pct(a, b):
    return f"{a / b:.1%}" if b else "n/a"


def report(res: dict, text_by_id: dict | None = None) -> str:
    lines = [f"rows: positive {res['counts']['positive']}, negative {res['counts']['negative']}",
             f"{'skill':<22}{'TP':>5}{'FP':>5}{'FN':>5}{'P':>8}{'R':>8}"]
    for s, v in sorted(res["per_skill"].items()):
        lines.append(f"{s:<22}{v['tp']:>5}{v['fp']:>5}{v['fn']:>5}{_pct(v['tp'], v['tp'] + v['fp']):>8}{_pct(v['tp'], v['tp'] + v['fn']):>8}")
    t = res["total"]
    lines.append(f"{'TOTAL':<22}{t['tp']:>5}{t['fp']:>5}{t['fn']:>5}{_pct(t['tp'], t['tp'] + t['fp']):>8}{_pct(t['tp'], t['tp'] + t['fn']):>8}")
    pos_fail = {i for i, _ in res["missed"]} | {i for i, _ in res["extra"]}
    lines.append(f"positive rows passed: {res['counts']['positive'] - len(pos_fail)}/{res['counts']['positive']}")
    lines.append(f"negative rows wrong: {len(res['wrong_negative'])}/{res['counts']['negative']}")
    for title, key in (("missed (positive)", "missed"), ("extra skill (positive)", "extra"),
                       ("wrong (negative)", "wrong_negative"), ("explicit conflict (fix the sentence)", "explicit_conflict")):
        if res[key]:
            lines.append(f"{title}:")
            for item in res[key]:
                lines.append("  " + " ".join(str(x) for x in item) + (f"  | {text_by_id[item[0]]}" if text_by_id else ""))
    lines.append("RESULT: " + ("PASS" if res["ok"] else "FAIL"))
    return "\n".join(lines)


def main():
    ap = argparse.ArgumentParser()
    ap.add_argument("--csv", default=str(DEFAULT_CSV))
    ap.add_argument("--show-text", action="store_true", help="พิมพ์ประโยคของแถวที่พลาดด้วย (ชุดนี้เป็นประโยคแต่งขึ้น)")
    a = ap.parse_args()
    res = evaluate(a.csv)
    texts = {r["id"]: r["sentence"] for r in load(a.csv)} if a.show_text else None
    print(report(res, texts))
    sys.exit(0 if res["ok"] else 1)


if __name__ == "__main__":
    main()
