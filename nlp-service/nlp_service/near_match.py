# ==== Workmatch · NLP · จับคำใกล้เคียง (fuzzy) ====
# หน้าที่: หาคำละตินที่พิมพ์ผิดเล็กน้อยของทักษะในพจนานุกรม ผลลัพธ์เป็นชื่อทักษะมาตรฐานเท่านั้น
# ดึงข้อมูลจาก: คำละตินของ skill_dictionary.csv (ผู้เรียกส่งมา), near_match_forbidden.csv, near_match_stoplist.csv
# ถูกเรียกโดย: skill_extractor.extract_skills() หลังจับตรง/alias และก่อนตัดคำปฏิเสธ
# หลักการ: ไม่แน่ใจ = ไม่จับ
# ====
"""จับคำใกล้เคียงด้วย rapidfuzz (Damerau-Levenshtein) เฉพาะคำละตินที่ยังไม่ถูกจับแบบตรง/alias"""
import csv
import os
import re
from functools import lru_cache
from pathlib import Path

from rapidfuzz import process
from rapidfuzz.distance import DamerauLevenshtein

# ---------- ค่าปรับได้ ----------
ENV_SWITCH = "NLP_FUZZY"                    # ตั้งเป็น 0 / false / off / no เพื่อปิด (ค่าเริ่มต้น: เปิด)
DISTANCE_BY_LENGTH = ((9, 2), (6, 1))       # (ความยาวขั้นต่ำ, ผิดได้) สั้นกว่า 6 ตัวไม่ทำ fuzzy
FORBIDDEN_MARGIN = 1                        # คู่ต้องห้าม: อีกตัวต้องห่างเกินเกณฑ์มากกว่าค่านี้
INFLECTION_SUFFIXES = ("s", "es", "d", "ed")  # ต่างจากพจนานุกรมแค่คำเติมท้าย = ไม่จับ
MAX_ERRORS_PER_WORD = 1                     # ทักษะหลายคำ: ผิดได้คำละเท่านี้
SHORT_WORD = 3                              # คำในทักษะหลายคำที่สั้นไม่เกินนี้ต้องตรง
FORBIDDEN_FILE = Path(__file__).parent / "near_match_forbidden.csv"
STOPLIST_FILE = Path(__file__).parent / "near_match_stoplist.csv"

TOKEN = re.compile(r"[a-z0-9+#.\-]+")
LINK_OR_EMAIL = re.compile(r"(?:https?://|www\.)\S+|\S+@\S+")


def enabled() -> bool:
    return os.getenv(ENV_SWITCH, "1").strip().lower() not in {"0", "false", "off", "no"}


def max_distance(length: int) -> int:
    return next((d for size, d in DISTANCE_BY_LENGTH if length >= size), 0)


def _squash(form: str) -> str:
    """ตัดช่องว่างและขีดออก ใช้เทียบ Spring-Boot / springboot / spring boot"""
    return re.sub(r"[ \-]+", "", form)


@lru_cache(maxsize=1)
def _forbidden() -> tuple[tuple[str, str], ...]:
    with open(FORBIDDEN_FILE, encoding="utf-8", newline="") as f:
        return tuple((r["skill_a"].strip(), r["skill_b"].strip()) for r in csv.DictReader(f))


@lru_cache(maxsize=1)
def _stoplist() -> frozenset[str]:
    with open(STOPLIST_FILE, encoding="utf-8", newline="") as f:
        return frozenset(r["word"].strip().lower() for r in csv.DictReader(f))


_cache: tuple | None = None  # (surface ที่ใช้สร้าง, ดัชนี)


def _index(surface: dict):
    """ดัชนีคำละติน: แยกตามจำนวนคำ และตามรูปที่ตัดช่องว่าง/ขีด
    สร้างใหม่เองเมื่อ load_skills() คืนพจนานุกรมชุดใหม่ (เช่น หลัง write_dictionary)"""
    global _cache
    if _cache is None or _cache[0] is not surface:
        by_words, by_squash = {}, {}
        for form in surface:
            if form.isascii():
                by_words.setdefault(len(form.split()), []).append(form)
                by_squash.setdefault(_squash(form), []).append(form)
        _cache = (surface, (by_words, by_squash, max(by_words, default=0)))
    return _cache[1]


def judge(words: list[str], surface: dict) -> tuple[str | None, str | None, str]:
    """ตัดสินคำ (หรือกลุ่มคำ) หนึ่งชุด -> (ชื่อทักษะ, คำในพจนานุกรมที่ใกล้, เหตุผล)
    เหตุผล: match, short, stoplist, no_candidate, suffix, word_rule, ambiguous, forbidden"""
    by_words, by_squash, _ = _index(surface)
    joined, n = " ".join(words), len(words)
    if joined in _stoplist():
        return None, None, "stoplist"
    squashed = _squash(joined)
    limit = max_distance(len(squashed))
    if not limit:
        return None, None, "short"

    distances: dict[str, int] = {}  # ชื่อทักษะ -> ระยะที่ใกล้ที่สุด (รวมตัวที่เกินเกณฑ์เล็กน้อย ใช้กับคู่ต้องห้าม)
    forms: dict[str, str] = {}
    blocked = "no_candidate"
    near = [f for f, _, _ in process.extract(joined, by_words.get(n, []), scorer=DamerauLevenshtein.distance,
                                             score_cutoff=limit + FORBIDDEN_MARGIN, limit=None)]
    for form in near + by_squash.get(squashed, []):
        if _squash(form) == squashed:
            distance = 0  # ต่างแค่ช่องว่างหรือขีด
        else:
            parts = form.split()
            if len(parts) != n:
                continue
            if any(joined == form + s for s in INFLECTION_SUFFIXES):
                blocked = "suffix"
                continue
            if n > 1:
                per_word = [DamerauLevenshtein.distance(a, b) for a, b in zip(words, parts)]
                if any(d > MAX_ERRORS_PER_WORD or (d and len(p) <= SHORT_WORD) for d, p in zip(per_word, parts)):
                    blocked = "word_rule"
                    continue
                distance = sum(per_word)
            else:
                distance = DamerauLevenshtein.distance(joined, form)
        name = surface[form]
        if distance < distances.get(name, distance + 1):
            distances[name], forms[name] = distance, form

    within = {name: d for name, d in distances.items() if d <= limit}
    if not within:
        return None, None, blocked
    best = min(within.values())
    winners = [name for name, d in within.items() if d == best]
    if len(winners) != 1:
        return None, None, "ambiguous"
    winner = winners[0]
    for a, b in _forbidden():
        if (winner == a and b in distances) or (winner == b and a in distances):
            return None, None, "forbidden"
    return winner, forms[winner], "match"


def find_near_matches(text: str, surface: dict, used_spans: list[tuple[int, int]],
                      case_sensitive: set[str]) -> list[tuple[int, str]]:
    """คืน [(ตำแหน่ง, ชื่อทักษะ)] จากคำละตินที่ยังไม่ถูกจับ
    used_spans = ช่วงที่จับตรง/alias แล้ว (รวมตัวที่ถูกปัดตก) ห้ามนำมาทำ fuzzy อีก"""
    lowered = text.lower()
    if len(lowered) != len(text):  # อักขระพิเศษที่ lower() แล้วยาวขึ้น: ไม่เสี่ยงตำแหน่งคลาด
        return []
    _, _, max_words = _index(surface)
    tokens = []
    for m in TOKEN.finditer(lowered):
        word = m.group(0).strip(".-")
        if word:
            start = m.start() + m.group(0).index(word)
            tokens.append((start, start + len(word), word))

    taken = list(used_spans) + [m.span() for m in LINK_OR_EMAIL.finditer(lowered)]
    found = []
    for n in range(max_words, 0, -1):  # กลุ่มยาวก่อน
        for i in range(len(tokens) - n + 1):
            group = tokens[i:i + n]
            if any(text[a[1]:b[0]].strip(" ") for a, b in zip(group, group[1:])):
                continue  # ไม่ต่อคำข้ามเครื่องหมายหรือขึ้นบรรทัดใหม่
            start, end = group[0][0], group[-1][1]
            if any(start < b and a < end for a, b in taken):
                continue
            name, form, reason = judge([t[2] for t in group], surface)
            if reason in ("ambiguous", "forbidden"):
                taken.append((start, end))  # ไม่ให้คำย่อยข้างในถูกเดาต่อ
            if name is None or (form in case_sensitive and not text[start].isupper()):
                continue
            found.append((start, name))
            taken.append((start, end))
    return found
