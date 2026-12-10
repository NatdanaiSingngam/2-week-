# ==== Workmatch · NLP · วัดผลการจับคำไทยสะกดต่าง (สวิตช์ NLP_FUZZY_TH 0/1/2) ====
# หน้าที่: วัด Recall ของคำไทยสะกดต่าง/พิมพ์ผิด 3 ชุดจำลอง + ความเสี่ยงจับมั่ว + Precision/Recall ของชุดเดิม + เวลาต่อเรซูเม่
#          เทียบสวิตช์ 0 (ปิด = พฤติกรรมก่อนทำ), 1 (รหัสตรงเป๊ะ), 2 (ผิดได้ 1 ตัว)
# ดึงข้อมูลจาก: ชุดจำลองในไฟล์นี้ (สร้างเอง ไม่ใช่เรซูเม่จริง, สุ่มด้วย seed คงที่), sample-data/*.csv, eval-real/ (ถ้ามี: รายงานเฉพาะตัวเลขสรุป)
# รัน: cd nlp-service && venv/Scripts/python evaluation/run_eval_thai.py [ไฟล์ผลลัพธ์.md]   (eval-real อยู่ที่อื่นให้ตั้ง env EVAL_REAL=โฟลเดอร์)
# ====
import os
import random
import re
import statistics
import sys
import time
from pathlib import Path

if hasattr(sys.stdout, "reconfigure"):
    sys.stdout.reconfigure(encoding="utf-8")

HERE = Path(__file__).resolve().parent
sys.path.insert(0, str(HERE.parent))
sys.path.insert(0, str(HERE))
from pythainlp.corpus.common import thai_words  # noqa: E402

import run_eval_rules as R  # noqa: E402
from run_eval_dictionary import dictionary_set  # noqa: E402
from nlp_service import skill_extractor as se  # noqa: E402

if os.getenv("EVAL_REAL"):
    R.REAL = Path(os.environ["EVAL_REAL"])

THAI = re.compile(r"[฀-๿]")
SKILLS_WITH_THAI = [i for i in se.read_dictionary() if any(THAI.search(f) for f in [i["name"]] + i["aliases"])]
FORMS = {f.lower(): i["name"] for i in SKILLS_WITH_THAI for f in [i["name"]] + i["aliases"] if THAI.search(f)}
TRANSLIT = ["Java", "Python", "JavaScript", "SQL", "React", "Flutter", "Docker", "Linux", "Figma", "Photoshop", "Excel", "Canva"]
PHRASE = ["Data Analysis", "Software Testing", "Networking", "Cybersecurity", "การสื่อสาร", "การทำงานเป็นทีม", "การแก้ปัญหา",
          "ความรับผิดชอบ", "การบริหารเวลา", "ภาวะผู้นำ", "การนำเสนอ", "ความคิดสร้างสรรค์", "การคิดวิเคราะห์"]
CARRIERS = ["ใช้{}ในโปรเจกต์", "มีทักษะ {} ระดับดี", "ประสบการณ์ด้าน{}มา 2 ปี", "เก่ง {} และทำงานหนัก", "{}"]
# สะกดต่างที่เขียนมือ (อิสระจากตัวจับ) ตัดรูปที่ตรงพจนานุกรมอยู่แล้วออก
HAND = {
    "Python": ["ไพท่อน", "ไพธ่อน", "ไพทอร์น", "ไพทอนน", "ไพธอล", "ไพทอน์"],
    "Docker": ["ด็อคเกอร์", "ดอกเกอร์", "ด็อกเกอ", "ดอคเกอร์", "ด๊อคเกอร์", "ดอกเกอ"],
    "Linux": ["ลินักซ์", "ลีนักซ์", "ลีนุกซ์", "ลินุกส์", "ลีนุกซ", "ลินุก"],
    "Excel": ["เอ็กเซลล์", "เอ๊กเซล", "เอกเซลล์", "เอ็กเซ็ล", "เอ็กเชล", "เอกซ์เซล"],
    "Photoshop": ["โฟโต้ช๊อป", "โฟโตช็อป", "โฟโต้ชอฟ", "โฟโตชอป", "โฟโต๊ะช็อป", "โฟโต้ช็อพ"],
    "Figma": ["ฟิกมา", "ฟิกม้า", "ฟิกม่", "ฟิกม่าา", "ฟีกม่า", "ฟิคม่า"],
    "Flutter": ["ฟลัทเทอร์", "ฟลัตเตอ", "ฟลัตเต้อร์", "ฟลัทเตอร์", "ฟลัตเตอร", "ฟลาตเตอร์"],
    "React": ["รีแอ็คท์", "รีแอ็กต์", "รีแอคต์", "รีแอ็ค", "รีแอท์", "รีเเอคท์"],
    "Canva": ["แคนว่า", "แคนวา", "แคนวาร์", "แคนว้า", "แคนวา์", "แคลวา"],
    "JavaScript": ["จาวาสคริป", "จาวาสคริปท", "จาวาสคริบต์", "จาว่าสคริปต์", "จาวาสครีปต์", "จาวาสคลิปต์"],
    "Java": ["จาว่า", "จาวา์", "จาวาา", "จาว้า", "จาฟา", "จาวะ"],
    "SQL": ["เอสคิวเเอล", "เอสคิวเเอล์", "เอสคิวแอว", "เอสคิวแอลล์", "เอสคิวแอร", "เอสควิแอล"],
    "Data Analysis": ["วิเคราะข้อมูล", "การวิเคราะห์ขอมูล", "วิเคราะห์ข้อมุล", "การวิเคราะข้อมูล", "วิเคราห์ข้อมูล"],
    "Software Testing": ["ทดสอบซอฟแวร์", "ทดสอบซอฟท์แวร์", "ทดสอบซอฟต์แวล", "การทดสอบซอฟแวร์", "ทดสอบซอฟต์แวร"],
    "การทำงานเป็นทีม": ["ทำงานเปนทีม", "การทำงานเป็นที", "การทำงานเป้นทีม", "ทำงานเป็นทีมม", "การทํางานเป็นทีม"],
    "การแก้ปัญหา": ["การแก้ไขปัญหา", "แก้ปัญา", "การแก้ปัญหาา", "การแก้ปัยหา", "แก้ปัญห"],
    "ภาวะผู้นำ": ["ภาวะผู้นํา", "ภาวะผู้นา", "ภาวะผูนำ", "ภาวะผู้นำา", "ภาวผู้นำ"],
    "ความคิดสร้างสรรค์": ["ความคิดสร้างสรร", "ความคิดสร้างสรรค", "ความคิดสรางสรรค์", "ความคิดสร้างสันค์"],
    "ความรับผิดชอบ": ["ความรับผิดชอป", "ความรับผิดชอบบ", "ความรับผิดชอ", "ความรับผิดชอร"],
    "การนำเสนอ": ["การนําเสนอ", "การนำเสนาอ", "นําเสนอ"],
}
HAND = {k: [v for v in vs if v.lower() not in FORMS] for k, vs in HAND.items()}
CONFUSABLE = ["ด็อกเตอร์", "ซิกม่า", "แคนวาส", "เอ็กเซลเลนท์", "ลิงค์", "ลีนุกส์ครีม", "ไพทัน", "จาวานีส", "ฟิกเกอร์", "ฟลัตเตอร์ริ่ง",
              "รีแอคชั่น", "ไลน์", "เอสเอ็มอี", "เอสคิวซี", "แอลลี่", "ชวา", "โฟโต้บุ๊ค", "โฟโต้ช็อต", "เน็ตเวิร์ก", "ผู้นำเข้า",
              "รับผิดชอบงาน", "นำเสนอสินค้า", "ซอฟต์แวร์เฮาส์", "ทดสอบระบบ", "สื่อสารองค์กร", "ถกปัญหา", "คำเสนอ"]


def carry(v, i):
    return CARRIERS[i % len(CARRIERS)].format(v)


def random_typos():
    """พิมพ์ผิด 1 ตัวอักษร (ลบ/เพิ่ม/แทน/สลับ) ของรูปไทยทุกรูป ซ้ำรูปละ 4 ครั้ง seed คงที่ (ชุดเดียวกับที่ใช้ตัดสินใจเลือกวิธี)"""
    rnd = random.Random(7)
    cons = [chr(c) for c in range(0x0E01, 0x0E2F)]

    def typo(s):
        i, k = rnd.randrange(len(s)), rnd.choice("dist")
        if k == "d":
            return s[:i] + s[i + 1:]
        if k == "i":
            return s[:i] + rnd.choice(cons) + s[i:]
        if k == "s":
            return s[:i] + rnd.choice(cons) + s[i + 1:]
        return s[:i] + s[i + 1] + s[i] + s[i + 2:] if len(s) > 1 and i < len(s) - 1 else s[:i] + s[i + 1:]

    out = []
    for name in TRANSLIT + PHRASE:
        for f in [f for f, n in FORMS.items() if n == name]:
            for _ in range(4):
                t = typo(f)
                if t not in FORMS and t != f:
                    out.append((t, name))
    return list(dict.fromkeys(out))


def names(text):
    return {s["name"] for s in se.extract_skills(text)}


def set_level(level):
    os.environ["NLP_FUZZY_TH"] = str(level)


def recall_rows(cases):
    """(จับถูก, จับเป็นทักษะอื่นแทน) ต่อสวิตช์ 0/1/2"""
    out = []
    for level in (0, 1, 2):
        set_level(level)
        ok = wrong = 0
        for text, want in cases:
            got = names(text)
            if want in got:
                ok += 1
            elif got:
                wrong += 1
        out.append((ok, wrong))
    return out


def main():
    out = Path(sys.argv[1]) if len(sys.argv) > 1 else None
    hand = [(carry(v, i), n) for n, vs in HAND.items() for i, v in enumerate(vs)]
    rand = [(carry(v, i), n) for i, (v, n) in enumerate(random_typos())]
    control = [(carry(f, i), n) for i, (f, n) in enumerate(FORMS.items())]
    lines = ["# ผลวัดการจับคำไทยสะกดต่าง (NLP_FUZZY_TH 0 / 1 / 2)\n",
             "ข้อมูลทั้งหมดเป็นข้อความจำลองที่สร้างเอง (ไม่ใช่เรซูเม่จริง) ตัวเลขจึงเป็นผลของชุดจำลอง ใช้ extract_skills จริง (เปิดกฎคำปฏิเสธ)\n",
             "## 1) Recall ของชุดจำลอง 3 ชุด\n",
             "| ชุด | จำนวน | สวิตช์ 0 | สวิตช์ 1 | สวิตช์ 2 |", "| --- | --- | --- | --- | --- |"]
    for label, cases in (("ควบคุม (รูปที่อยู่ในพจนานุกรมแล้ว)", control), ("สะกดต่างเขียนมือ", hand), ("พิมพ์ผิดสุ่ม 1 ตัวอักษร", rand)):
        cells = [f"{ok}/{len(cases)} = {100 * ok / len(cases):.1f}% (ผิดตัว {wrong})" for ok, wrong in recall_rows(cases)]
        lines.append(f"| {label} | {len(cases)} | " + " | ".join(cells) + " |")

    lines += ["\n## 2) ความเสี่ยงจับมั่ว\n"]
    words = [w for w in thai_words() if 2 <= len(w) <= 6 and not re.search(r"[a-zA-Z0-9\s]", w)]
    rnd = random.Random(11)
    docs = ["".join(rnd.choice(words) for _ in range(6)) for _ in range(1500)]
    lines += ["| รายการ | สวิตช์ 0 | สวิตช์ 1 | สวิตช์ 2 |", "| --- | --- | --- | --- |"]
    row_conf, row_rand, shown = [], [], {}
    for level in (0, 1, 2):
        set_level(level)
        fp = [w for w in CONFUSABLE if names("ทำงานด้าน" + w + "มาหลายปี")]
        shown[level] = fp
        row_conf.append(f"{len(fp)}/{len(CONFUSABLE)}")
        row_rand.append(f"{sum(1 for d in docs if names(d))}/1500")
    lines.append(f"| คำไทยปกติที่หน้าตาใกล้ทักษะ ({len(CONFUSABLE)} คำ) ที่ถูกจับผิด | " + " | ".join(row_conf) + " |")
    lines.append("| สตริงสุ่มจากคำไทยปกติ 1,500 ชุดที่ถูกจับทักษะ | " + " | ".join(row_rand) + " |")
    for level in (0, 1, 2):
        lines.append(f"\n- สวิตช์ {level} จับผิด: {', '.join(shown[level]) or '-'}")

    lines += ["\n## 3) ชุดเดิม (TP / FP / FN, Precision %, Recall %)\n",
              "| ชุด | สวิตช์ 0 | สวิตช์ 1 | สวิตช์ 2 |", "| --- | --- | --- | --- |"]
    real = R.real_set()
    sets = [("ประโยคคำปฏิเสธ 20", R.negation_set()), ("ชุดจำลองเดิม 20 (เรซูเม่ 10 + ประกาศ 10)", R.synthetic_set()),
            ("ประโยคคำใหม่ 12", dictionary_set())]
    if real:
        sets.append((f"eval-real {len(real)} (เฉพาะตัวเลขสรุป)", real))
    for label, items in sets:
        cells = []
        for level in (0, 1, 2):
            set_level(level)
            (tp, fp, fn, p, r, _), _rows = R.score(items, True)
            cells.append(f"{tp}/{fp}/{fn}, P {p:.1f}, R {r:.1f}")
        lines.append(f"| {label} | " + " | ".join(cells) + " |")

    texts = [t for _, t, _ in R.synthetic_set()[:10]] + [t for _, t, _ in real]
    lines += ["\n## 4) เวลาต่อเรซูเม่ (มัธยฐานของ 5 รอบ)\n", f"เอกสารที่ใช้วัด {len(texts)} ฉบับ (เรซูเม่จำลอง 10" + (f" + eval-real {len(real)}" if real else "") + ")\n",
              "| สวิตช์ | มิลลิวินาทีต่อฉบับ |", "| --- | --- |"]
    for level in (0, 1, 2):
        set_level(level)
        se.extract_skills(texts[0])
        runs = []
        for _ in range(5):
            t0 = time.perf_counter()
            for t in texts:
                se.extract_skills(t)
            runs.append((time.perf_counter() - t0) / len(texts) * 1000)
        lines.append(f"| {level} | {statistics.median(runs):.2f} |")
    text = "\n".join(lines) + "\n"
    print(text)
    if out:
        out.write_text(text, encoding="utf-8")


if __name__ == "__main__":
    main()
