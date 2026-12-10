# ==== Workmatch · NLP · ตัวจำแนก soft skill ขนาดเล็ก (TF-IDF ระดับตัวอักษร + logistic regression) ====
# หน้าที่: ให้ความน่าจะเป็นต่อทักษะต่อประโยค ใช้เทียบกับชั้นกฎ (ยังไม่ต่อเข้า /infer จนกว่าจะอนุมัติ)
# เขียนด้วย Python ล้วน ไม่พึ่งไลบรารีเพิ่ม (ไม่ต้องติดตั้ง scikit-learn) ฝึกในเครื่อง ไม่ดาวน์โหลดโมเดล
# ถูกเรียกโดย: evaluation/run_eval_softskill_cv.py
# ====
import math
import random
from collections import Counter

NGRAM = (2, 4)
MIN_DF = 2


def char_ngrams(text: str) -> list[str]:
    t = " " + " ".join(text.lower().split()) + " "
    return [t[i:i + n] for n in range(NGRAM[0], NGRAM[1] + 1) for i in range(len(t) - n + 1)]


class Tfidf:
    def fit(self, texts):
        df = Counter()
        for t in texts:
            df.update(set(char_ngrams(t)))
        kept = sorted(g for g, c in df.items() if c >= MIN_DF)
        self.index = {g: i for i, g in enumerate(kept)}
        n = len(texts)
        self.idf = [math.log((1 + n) / (1 + df[g])) + 1 for g in kept]
        return self

    def transform(self, text):
        tf = Counter(g for g in char_ngrams(text) if g in self.index)
        vec = {self.index[g]: (1 + math.log(c)) * self.idf[self.index[g]] for g, c in tf.items()}
        norm = math.sqrt(sum(v * v for v in vec.values())) or 1.0
        return {i: v / norm for i, v in vec.items()}


class BinaryLR:
    """logistic regression แบบ SGD + L2 สำหรับเวกเตอร์เบาบาง (dict)"""

    def __init__(self, epochs=40, lr=0.5, l2=1e-4, seed=7):
        self.epochs, self.lr, self.l2, self.seed = epochs, lr, l2, seed

    def fit(self, X, y, dim):
        rnd = random.Random(self.seed)
        self.w, self.b = [0.0] * dim, 0.0
        pos = sum(y) or 1
        wpos = (len(y) - pos) / pos        # ถ่วงน้ำหนักตัวอย่างบวกให้สมดุลกับตัวอย่างลบ
        order = list(range(len(X)))
        for ep in range(self.epochs):
            rnd.shuffle(order)
            step = self.lr / (1 + 0.1 * ep)
            for k in order:
                p = self.prob(X[k])
                g = (p - y[k]) * (wpos if y[k] else 1.0)
                for i, v in X[k].items():
                    self.w[i] -= step * (g * v + self.l2 * self.w[i])
                self.b -= step * g
        return self

    def prob(self, x):
        z = self.b + sum(self.w[i] * v for i, v in x.items())
        return 1 / (1 + math.exp(-max(-30.0, min(30.0, z))))


class SoftSkillClassifier:
    def __init__(self, skills):
        self.skills = list(skills)

    def fit(self, texts, labels):
        """labels = [set(ทักษะ)] ต่อประโยค"""
        self.tf = Tfidf().fit(texts)
        X = [self.tf.transform(t) for t in texts]
        dim = len(self.tf.index)
        self.models = {s: BinaryLR().fit(X, [1 if s in lab else 0 for lab in labels], dim) for s in self.skills}
        return self

    def predict_proba(self, text):
        x = self.tf.transform(text)
        return {s: m.prob(x) for s, m in self.models.items()}
