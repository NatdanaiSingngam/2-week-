# ==== Workmatch · NLP · จับคำไทยสะกดต่าง/พิมพ์ผิด ====
# หน้าที่: จับคำไทยที่สะกดต่างจากพจนานุกรมทักษะ (ไพท่อน, ด็อคเกอร์, ลินักซ์) ด้วย "รหัสปรับรูป" ของอักษรไทย
#          และกันจับมั่วด้วยกฎขอบเขตคำ / stoplist / คู่ต้องห้าม ผลลัพธ์เป็นชื่อทักษะมาตรฐานเท่านั้น
# ดึงข้อมูลจาก: คำไทยของ skill_dictionary.csv (ผู้เรียกส่งมา), near_match_th_forbidden.csv, near_match_th_stoplist.csv,
#              พจนานุกรมคำไทยของ PyThaiNLP (ไว้แยกคำไทยปกติออกจากคำที่สะกดผิด)
# ถูกเรียกโดย: skill_extractor.extract_skills() ส่วนภาษาไทย (แยกจาก near_match.py ที่ทำเฉพาะคำละติน)
# สวิตช์ env NLP_FUZZY_TH: 0 = ปิด (พฤติกรรมเดิมทุกอย่าง) / 1 = รหัสตรงเป๊ะ (th_norm) / 2 = รหัสผิดได้ 1 ตัว (th_fuzzy) ค่าเริ่มต้น 1
# หลักการ: ไม่แน่ใจ = ไม่จับ
# ====
"""จับคำไทยสะกดต่างด้วยรหัสปรับรูป (ตัดวรรณยุกต์/ไม้ไต่คู้/การันต์ รวม ต-ท-ธ และ ก-ค) เทียบกับรหัสของคำไทยในพจนานุกรม"""
import csv
import os
import re
from functools import lru_cache
from pathlib import Path

from pythainlp.corpus.common import thai_words
from rapidfuzz import process
from rapidfuzz.distance import DamerauLevenshtein

# ---------- ค่าปรับได้ ----------
ENV_SWITCH = "NLP_FUZZY_TH"          # 0 ปิด / 1 รหัสตรงเป๊ะ / 2 ผิดได้ 1 ตัว (ค่าเริ่มต้น 1)
MIN_CODE_LENGTH = 4                  # รหัสสั้นกว่านี้ไม่เทียบ (กันคำสั้นชนคำทั่วไป)
MIN_FUZZY_LENGTH = 6                 # ผิด 1 ตัวได้เฉพาะรหัสยาวตั้งแต่นี้ (ทั้งฝั่งข้อความและฝั่งพจนานุกรม) ไม่มีผิด 2 ตัว
MAX_WINDOW_TOKENS = 8                # ต่อ token ไทยติดกันได้ไม่เกินกี่ token
EDGE_MIN_LENGTH = 2                  # คำข้างเคียงที่เป็นภาษาไทยต้องรู้จัก (อยู่ในพจนานุกรมไทย/ทักษะ) และยาวอย่างน้อยเท่านี้
FORBIDDEN_FILE = Path(__file__).parent / "near_match_th_forbidden.csv"
STOPLIST_FILE = Path(__file__).parent / "near_match_th_stoplist.csv"

THAI = re.compile(r"[฀-๿]")
LINK_OR_EMAIL = re.compile(r"(?:https?://|www\.)\S+|\S+@\S+")
_TONES_AND_MAITAIKHU = "่้๊๋็"   # ่ ้ ๊ ๋ ็
_KARAN_PAIR = re.compile("[ก-ฮ]์")        # พยัญชนะ + ์ (ต์ ท์ ซ์ ล์)
_REPEAT = re.compile(r"(.)\1+")
_FOLD = str.maketrans({"ธ": "ท", "ฑ": "ท", "ฒ": "ท", "ต": "ท", "ถ": "ท", "ค": "ก", "ฆ": "ก", "ศ": "ส", "ษ": "ส",
                       "ซ": "ส", "ผ": "พ", "ภ": "พ", "ฝ": "ฟ"})


def level() -> int:
    """ระดับที่เปิดอยู่ 0/1/2 (ค่าที่อ่านไม่ออกถือเป็นค่าเริ่มต้น)"""
    raw = os.getenv(ENV_SWITCH, "1").strip().lower()
    if raw in {"0", "false", "off", "no"}:
        return 0
    return 2 if raw == "2" else 1


def code(text: str) -> str:
    """รหัสปรับรูป: ตัดวรรณยุกต์ ไม้ไต่คู้ การันต์ (พร้อมพยัญชนะที่ถูกการันต์) สระอะ แล้วรวมพยัญชนะเสียงคล้าย
    ไพท่อน/ไพธอน/ไพทอน์ -> รหัสเดียวกัน"""
    s = text.lower().replace("ํา", "ำ")       # นิคหิต+า -> ำ
    s = _KARAN_PAIR.sub("", s).replace("์", "")
    for ch in _TONES_AND_MAITAIKHU:
        s = s.replace(ch, "")
    s = s.replace("เเ", "แ").replace("ใ", "ไ").replace("ะ", "")
    s = _REPEAT.sub(r"\1", s)
    return s.translate(_FOLD)


@lru_cache(maxsize=1)
def _words() -> frozenset[str]:
    return frozenset(thai_words())


@lru_cache(maxsize=1)
def _forbidden() -> tuple[tuple[str, str], ...]:
    with open(FORBIDDEN_FILE, encoding="utf-8", newline="") as f:
        return tuple((r["skill_a"].strip(), r["skill_b"].strip()) for r in csv.DictReader(f))


@lru_cache(maxsize=1)
def stoplist() -> tuple[str, ...]:
    with open(STOPLIST_FILE, encoding="utf-8", newline="") as f:
        return tuple(r["word"].strip().lower() for r in csv.DictReader(f) if r["word"].strip())


_cache: tuple | None = None  # (surface ที่ใช้สร้าง, ดัชนี)


def _index(surface: dict):
    """รหัส -> ชุดทักษะ (เฉพาะคำไทยในพจนานุกรม) สร้างใหม่เองเมื่อ load_skills() คืนพจนานุกรมชุดใหม่"""
    global _cache
    if _cache is None or _cache[0] is not surface:
        by_code: dict[str, set[str]] = {}
        for form, name in surface.items():
            if THAI.search(form):
                by_code.setdefault(code(form), set()).add(name)
        long_codes = [c for c in by_code if len(c) >= MIN_FUZZY_LENGTH]
        _cache = (surface, (by_code, long_codes, max((len(c) for c in by_code), default=0)))
    return _cache[1]


def _known(token: str, surface: dict) -> bool:
    return len(token) >= EDGE_MIN_LENGTH and (token in _words() or token in surface)


def _edge_ok(token: str | None, surface: dict) -> bool:
    """คำข้างเคียงของคำที่จับได้ ต้องเป็นขอบเขต (ไม่มี/ไม่ใช่ภาษาไทย/ช่องว่าง) หรือคำไทยที่รู้จัก
    ไม่งั้นถือว่าคำที่จับได้เป็นแค่ส่วนหนึ่งของคำอื่น (เอ็กเซล|เลนท์, จาวา|นีส)"""
    if token is None or not THAI.search(token):
        return True
    return _known(token.strip(), surface)


def _judge(window_code: str, surface: dict, lvl: int) -> tuple[str | None, str]:
    """รหัสของช่วงคำ -> (ชื่อทักษะ, match_type) ถ้าไม่แน่ใจคืน (None, เหตุผล) เหตุผล ambiguous/forbidden ใช้กันการเดาซ้ำ"""
    by_code, long_codes, _ = _index(surface)
    names = set(by_code.get(window_code, ()))
    kind = "th_norm"
    if not names and lvl >= 2 and len(window_code) >= MIN_FUZZY_LENGTH:
        kind = "th_fuzzy"
        for c, _, _ in process.extract(window_code, long_codes, scorer=DamerauLevenshtein.distance,
                                       score_cutoff=1, limit=None):
            names |= by_code[c]
    if not names:
        return None, "no_candidate"
    if len(names) > 1:
        return None, "ambiguous"
    winner = next(iter(names))
    for a, b in _forbidden():
        other = b if winner == a else a if winner == b else None
        if other is None:
            continue
        for c, ns in by_code.items():  # คู่ต้องห้ามอยู่ใกล้ (รหัสเท่ากันหรือห่าง 1 ตัว) = ไม่เดา
            if other in ns and DamerauLevenshtein.distance(window_code, c) <= 1:
                return None, "forbidden"
    return winner, kind


def resolve(tokens: list[str], exact: list[tuple[int, int, str, str]], surface: dict, lowered: str,
            original: str | None = None) -> list[tuple[int, str, str]]:
    """รวมผลคำไทยทั้งหมดของข้อความหนึ่งชุด -> [(ตำแหน่ง, ชื่อทักษะ, match_type)]
    tokens = ผลตัดคำ newmm ของ lowered / original = ข้อความก่อน clean() (เพราะ clean() ลบ : ทำให้หาลิงก์ไม่เจอ) / exact = ที่จับตรงแล้ว [(เริ่ม, จบ, ชื่อ, exact|alias)]
    1) ที่จับตรงต้องผ่านกฎขอบเขต/stoplist (ตัด เอ็กเซลเลนท์ -> Excel, จาวานีส -> Java)
    2) ช่วง token ไทยติดกัน (ยาวก่อน) ที่รหัสตรง/ใกล้พจนานุกรม ต้องไม่ใช่คำไทยปกติ ไม่ชนช่วงที่จับแล้ว ไม่อยู่ในลิงก์/อีเมล"""
    lvl = level()
    blocked = [m.span() for w in stoplist() for m in re.finditer(re.escape(w), lowered)]
    link_text = original.lower() if original is not None and len(original.lower()) == len(lowered) else lowered
    blocked_links = [m.span() for m in LINK_OR_EMAIL.finditer(link_text)]
    spans, pos = [], 0
    for tok in tokens:
        spans.append((pos, pos + len(tok), tok))
        pos += len(tok)
    index_at = {s: i for i, (s, _, _) in enumerate(spans)}

    def overlaps(a: int, b: int, ranges) -> bool:
        return any(a < y and x < b for x, y in ranges)

    def edges_ok(i: int, j: int) -> bool:
        before = spans[i - 1][2] if i > 0 else None
        after = spans[j + 1][2] if j + 1 < len(spans) else None
        return _edge_ok(before, surface) and _edge_ok(after, surface)

    result, taken = [], []
    for s, e, name, kind in exact:
        i = index_at[s]
        if overlaps(s, e, blocked) or not edges_ok(i, i):
            continue  # ถูกปัดตก: ไม่ใส่ใน taken เพื่อให้ช่วงที่ยาวกว่าลองใหม่ได้ (จาวา + สคริป -> JavaScript)
        result.append((s, name, kind))
        taken.append((s, e))

    max_len = _index(surface)[2] + 3
    for n in range(MAX_WINDOW_TOKENS, 0, -1):
        for i in range(len(spans) - n + 1):
            group = spans[i:i + n]
            if any(not THAI.search(g[2]) for g in group):
                continue  # ไม่ข้ามช่องว่าง ตัวเลข หรือคำอังกฤษ
            a, b = group[0][0], group[-1][1]
            if b - a > max_len or overlaps(a, b, taken) or overlaps(a, b, blocked) or overlaps(a, b, blocked_links):
                continue
            raw = "".join(g[2] for g in group)
            if raw in surface:
                continue  # จับตรงไปแล้ว หรือถูกปัดตกด้วยกฎขอบเขต
            if raw in _words():
                continue  # คำไทยปกติทั้งช่วง ไม่เดา (ด็อกเตอร์, ถกปัญหา)
            window_code = code(raw)
            if len(window_code) < MIN_CODE_LENGTH:
                continue
            name, info = _judge(window_code, surface, lvl)
            if name is None:
                if info in ("ambiguous", "forbidden"):
                    taken.append((a, b))  # ไม่ให้ส่วนย่อยข้างในถูกเดาต่อ
                continue
            if not edges_ok(i, i + n - 1):
                continue
            result.append((a, name, info))
            taken.append((a, b))
    return result
