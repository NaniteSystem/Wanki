#!/usr/bin/env python3
"""Starter ("from zero") decks for Korean, French, German and Arabic.

    python3 -I tools/decks/build_langs.py [--cache DIR]

Run on its own it rewrites only its own decks inside the existing catalog (the other decks and their
sources are left untouched); build.py calls lang_decks() as part of a full rebuild.

Sources:
- alphabets, reading rules, phrases and the Arabic core words: Wanki's own lists (langs_data.py,
  langs_ar_words.py);
- French and German words: frequency from FrequencyWords (OpenSubtitles 2018, hermitdave, CC BY-SA 4.0),
  Russian meanings and gender from Russian Wiktionary via kaikki.org (ru-extract, CC BY-SA 4.0).
"""
import argparse
import gzip
import hashlib
import json
import re
import sys
import urllib.request
from pathlib import Path

sys.path.insert(0, str(Path(__file__).resolve().parent))
import langs_data as D  # noqa: E402
import langs_ar_words as AW  # noqa: E402

ROOT = Path(__file__).resolve().parents[2]
ASSETS = ROOT / "app" / "src" / "main" / "assets"
FREQ = "https://raw.githubusercontent.com/hermitdave/FrequencyWords/master/content/2018/{l}/{l}_50k.txt"
RU_EXTRACT = "https://kaikki.org/dictionary/downloads/ru/ru-extract.jsonl.gz"
LICENSES = {
    "wanki": "Wanki",
    "wikt": "Значения — Викисловарь (kaikki.org), CC BY-SA 4.0; частоты — FrequencyWords (OpenSubtitles), CC BY-SA 4.0",
}
OWN_PREFIXES = ("ko-hangul", "ko-phrases", "fr-", "de-", "ar-")


def tsv_field(s: str) -> str:
    return s.replace("\\", "\\\\").replace("\t", "\\t").replace("\n", "\\n")


class Catalog:
    """Same deck format as build.py's catalog, but appends to the catalog on disk."""

    def __init__(self):
        path = ASSETS / "decks" / "catalog.json"
        data = json.loads(path.read_text(encoding="utf-8"))
        self.decks = [d for d in data["decks"] if not d["id"].startswith(OWN_PREFIXES)]
        for d in data["decks"]:
            if d["id"].startswith(OWN_PREFIXES):
                (ASSETS / "decks" / d["file"]).unlink(missing_ok=True)

    def add(self, deck_id, path, language, rows, description, source, license_key, mode="HANDWRITING"):
        # the answer side is a single line (the app writes/compares it); extra lines go after " · "
        rows = [(k, f, b.replace("\n", " · "), t) for k, f, b, t in rows]
        if mode == "HANDWRITING":
            assert all(" · " not in r[2] for r in rows), deck_id
        keys = [r[0] for r in rows]
        if len(set(keys)) != len(keys):
            sys.exit(f"{deck_id}: duplicate keys")
        body = "".join("\t".join(tsv_field(x) for x in r) + "\n" for r in rows)
        file = f"{deck_id}.tsv"
        (ASSETS / "decks" / file).write_text(body, encoding="utf-8")
        self.decks.append({
            "id": deck_id, "path": path, "language": language, "mode": mode, "count": len(rows), "file": file,
            "description": description, "source": source, "license": LICENSES[license_key],
            "version": hashlib.sha1(body.encode("utf-8")).hexdigest()[:10],
        })
        print(f"{deck_id}: {len(rows)} cards")

    def write(self):
        (ASSETS / "decks" / "catalog.json").write_text(
            json.dumps({"format": 1, "decks": self.decks}, ensure_ascii=False, indent=1) + "\n", encoding="utf-8")


def fetch(cache: Path) -> None:
    cache.mkdir(parents=True, exist_ok=True)
    for l in ("fr", "de"):
        p = cache / f"freq-{l}.txt"
        if not p.exists():
            urllib.request.urlretrieve(FREQ.format(l=l), p)
    p = cache / "ru-extract.jsonl.gz"
    if not p.exists():
        print("downloading ru-extract (~300 MB)…")
        urllib.request.urlretrieve(RU_EXTRACT, p)


def phrase_rows(phrases, tag):
    return [(f"{i:03d}", ru, f"{target}\n{tr}", tag) for i, (ru, target, tr) in enumerate(phrases, 1)]


# --- Korean ------------------------------------------------------------------------------------

def korean(catalog):
    rows = [(j, f"{rr}\n{ru}\n{name} · {note}", j, "hangul jamo") for j, name, rr, ru, note in D.HANGUL_JAMO]
    catalog.add("ko-hangul-jamo", ["Корейский", "С нуля", "1. Хангыль: буквы"], "ko", rows,
                "40 букв хангыля: 14 согласных, 5 напряжённых, 10 гласных и 11 сложных гласных. "
                "Вопрос — латиница (новая романизация) и звучание по-русски, ответ — буква.",
                "Wanki", "wanki")
    rows = []
    for ci, crr, cru in D.HANGUL_INITIALS:
        for vi, vrr, vru in D.HANGUL_VOWELS:
            syl = chr(0xAC00 + (ci * 21 + vi) * 28)
            rows.append((syl, f"{crr}{vrr}\n{cru}{vru}", syl, "hangul syllable"))
    catalog.add("ko-hangul-syllables", ["Корейский", "С нуля", "2. Хангыль: слоги"], "ko", rows,
                "84 открытых слога: 14 согласных × 6 простых гласных (ㅏ ㅓ ㅗ ㅜ ㅡ ㅣ). "
                "Вопрос — латиница и звучание, ответ — слог.",
                "Wanki", "wanki")
    catalog.add("ko-phrases", ["Корейский", "С нуля", "3. Фразы на каждый день"], "ko",
                phrase_rows(D.KO_PHRASES, "phrase"),
                f"{len(D.KO_PHRASES)} самых нужных фраз вежливого стиля (-요/-ㅂ니다): приветствия, просьбы, магазин, кафе. "
                "Вопрос — по-русски, ответ — по-корейски и латиницей.",
                "Wanki", "wanki", mode="CLASSIC")


# --- French / German words ---------------------------------------------------------------------

POS_ORDER = ["particle", "pron", "prep", "conj", "verb", "adv", "intj", "adj", "noun", "num", "unknown"]
SKIP_POS = {"phrase", "suffix", "prefix", "abbrev", "name", "article", "proverb", "affix", "letter", "symbol"}

# The most frequent function words: Wiktionary describes them instead of translating them.
OVERRIDES = {
    "fr": {
        "de": "из, от; (родительный падеж)", "à": "в, на, к (куда, где, когда)", "en": "в, на; оттуда, об этом",
        "y": "там, туда; об этом", "que": "что; который", "et": "и", "ce": "это, этот", "on": "мы; кто-то (безличное)",
        "se": "себя, -ся", "me": "меня, мне", "te": "тебя, тебе", "lui": "ему, ей; он", "leur": "им; их",
        "dans": "в, внутри", "par": "через, по; (кем-то)", "pour": "для, чтобы", "sur": "на", "avec": "с (вместе с)",
        "qui": "кто; который", "plus": "больше, более", "comme": "как", "si": "если; так", "tout": "весь, всё",
        "y'a": "есть, имеется", "ça": "это", "mon": "мой", "ton": "твой", "son": "его, её (свой)",
        "rien": "ничего", "bien": "хорошо", "avoir": "иметь", "être": "быть", "aller": "идти, ехать",
        "pourquoi": "почему", "dire": "сказать, говорить", "parler": "говорить", "il": "он", "tous": "все",
        "devoir": "быть должным", "vouloir": "хотеть", "oui": "да", "moi": "я, меня, мне", "même": "даже; тот же, сам",
    },
    "de": {
        "zu": "к; слишком; закрыто", "was": "что", "mich": "меня", "dich": "тебя", "sich": "себя, -ся", "mir": "мне",
        "dir": "тебе", "uns": "нас, нам", "euch": "вас, вам", "ihn": "его", "ihm": "ему", "es": "оно; это",
        "haben": "иметь", "sein": "быть", "werden": "становиться; (будущее время)", "sollen": "быть должным, следует",
        "geben": "давать", "mal": "раз; -ка (смягчение)", "doch": "же, ведь; всё-таки; (да, в ответ на отрицание)",
        "im": "в (= in dem)", "am": "у, на (= an dem)", "zum": "к (= zu dem)", "vom": "от (= von dem)", "auf": "на",
        "an": "у, на, к", "aus": "из", "um": "вокруг; в (о времени); чтобы", "als": "когда; чем; в качестве",
        "wie": "как", "so": "так", "da": "там, тут; так как", "denn": "ведь, потому что; же (в вопросе)",
        "wissen": "знать", "wollen": "хотеть", "können": "мочь, уметь", "müssen": "быть должным, надо",
        "aber": "но", "nicht": "не", "gut": "хорошо; хороший", "gehen": "идти", "nach": "после; в (страну, город)",
        "vor": "перед; назад (о времени)", "man": "(безличное) — говорят, можно, нужно", "ja": "да; ведь, же",
        "schon": "уже", "und": "и", "in": "в", "mit": "с", "für": "для", "von": "от, из", "mein": "мой",
    },
}
# more fixes after reading the generated lists: word -> meaning, or (meaning, answer); None drops the word
FIXES = {
    "fr": {
        "beaucoup": "много, очень", "mère": ("мать", "la mère"), "nuit": ("ночь", "la nuit"),
        "voiture": ("машина, автомобиль", "la voiture"), "gens": "люди", "film": ("фильм", "le film"),
        "an": ("год (м.)", "l'an"), "bébé": ("малыш, младенец", "le bébé"), "café": ("кофе; кафе", "le café"),
        "avocat": ("адвокат (м.)", "l'avocat"), "fin": ("конец", "la fin"), "boulot": ("работа (разг.)", "le boulot"),
        "agent": ("агент (м.)", "l'agent"), "monsieur": "господин; месье", "madame": "госпожа; мадам",
        "dieu": ("бог", "Dieu"), "trois": "три", "preuve": ("доказательство", "la preuve"), "sûr": "уверенный; конечно",
        "instant": ("мгновение (м.)", "l'instant"), "rappeler": "перезвонить; напомнить",
        "passer": "проходить; проводить (время)", "comprendre": "понимать", "argent": ("деньги; серебро (м.)", "l'argent"),
        "état": ("состояние; государство (м.)", "l'état"), "côté": ("сторона", "le côté"),
        "façon": ("способ, манера", "la façon"), "plan": ("план", "le plan"), "envie": ("желание (ж.)", "l'envie"),
        "moyen": ("способ, средство", "le moyen"), "enfants": None, "bonne": None, "passe": None, "belle": None,
        "première": None, "nouvelle": None, "propos": None, "abord": None, "courant": None, "joue": None,
        "écoute": None, "deux": "два", "personne": "никто; человек", "tout": "весь, всё", "petit": "маленький",
        "mort": "мёртвый; смерть", "fort": "сильный; сильно", "droit": "право; прямо", "bas": "низкий; низко",
    },
    "de": {
        "lassen": "позволять; оставлять; заставлять", "Leid": ("жаль (es tut mir leid)", "leid"),
        "paar": "несколько (ein paar)", "sicher": "конечно; уверенный; надёжный", "stimmen": "быть верным (das stimmt)",
        "Halt": ("просто, же (частица)", "halt"), "Fall": ("случай", "der Fall"), "bereit": "готовый",
        "groß": "большой", "laut": "громкий; громко", "wert": "стоящий, ценный", "verrückt": "сумасшедший",
        "bloß": "только, лишь", "Wagen": ("машина; повозка", "der Wagen"), "rein": "внутрь; чистый",
        "gleich": "сейчас; одинаковый", "Kumpel": ("приятель", "der Kumpel"), "nett": "милый, славный",
        "vorstellen": "представлять (себе)", "wohl": "наверное; хорошо", "gerade": "как раз, только что; прямой",
        "arm": "бедный", "Grund": ("причина; основание", "der Grund"), "Ahnung": ("понятие, представление", "die Ahnung"),
        "Gott": ("бог", "Gott"), "Zeit": ("время", "die Zeit"), "Welt": ("мир", "die Welt"),
        "Gute": None, "Ganze": None, "stunden": None, "tagen": None, "Schau": None, "licht": None, "Scheiß": None,
        "plan": None, "paar": "несколько (ein paar)", "Teil": ("часть", "der Teil"), "Tag": ("день", "der Tag"),
    },
}

SKIP_GLOSS = ("форма ", "вариант ", "то же, что", "то же что", "сокращ", "мн. ч. от", "причастие", "деепричастие",
              "женск. к", "уменьш. к", "передаёт", "употребляется", "в сложном предложении", "указывает",
              "выражает", "безличный")
LABEL = re.compile(r"^(?:(?:разг|перен|устар|книжн|прост|офиц|жарг|спорт|техн|юр|мед|воен|ирон|шутл|груб|бран|"
                   r"редк|поэт|высок|фам|арго|сленг|экон|муз|рел|полит|хим|физ|матем|бот|зоол|кулин|диал|обл|истор|эвф|неодобр|презр|анат|грам|театр|геогр|филос|религ|перех|неперех|неисч|сексол|биол|экспр|ед\. ч|мн\. ч|lang)\.\s*)+", re.I)
VULGAR = {"merde", "putain", "con", "connard", "salope", "bordel", "foutre", "enculé", "chier", "bite", "cul", "pute",
          "scheiße", "arsch", "ficken", "fick", "verdammt", "hure", "mist", "arschloch", "schlampe", "wichser"}

# frequent irregular forms the Wiktionary entries do not list
EXTRA_FORMS = {
    "fr": {
        "être": "suis es est sommes êtes sont été étais était étions étiez étaient serai seras sera serons serez seront "
                "serais serait soit sois soyez soyons",
        "avoir": "ai as a avons avez ont eu avais avait avions aviez avaient aurai auras aura aurons aurez auront "
                 "aurais aurait aie ait ayez",
        "aller": "vais vas va allons allez vont allé allée allés allait irai iras ira irons irez iront irais irait aille",
        "pouvoir": "peux peut pouvons pouvez peuvent pu pourrais pourrait pourra pouvait puisse",
        "vouloir": "veux veut voulons voulez veulent voulu voudrais voudrait voulait veuille",
        "devoir": "dois doit devons devez doivent dû dois devrais devrait devait",
        "savoir": "sais sait savons savez savent su saurais saurait savait sache",
        "faire": "fais fait faisons faites font fera ferai ferais ferait",
        "dire": "dis dit disons dites disent",
        "venir": "viens vient venons venez viennent venu venue",
        "voir": "vois voit voyons voyez voient vu vue verrai verra",
        "prendre": "prends prend prenons prenez prennent pris prise",
        "falloir": "faut fallait faudra faudrait",
    },
    "de": {
        "sein": "bin bist ist sind seid war warst waren wart gewesen wäre wären",
        "haben": "habe hast hat habt hatte hattest hatten gehabt hätte hätten hab",
        "werden": "werde wirst wird werdet wurde wurden geworden würde würden",
        "können": "kann kannst könnt konnte konnten könnte könnten",
        "müssen": "muss musst müsst musste mussten müsste",
        "wollen": "will willst wollt wollte wollten",
        "sollen": "soll sollst sollt sollte sollten",
        "dürfen": "darf darfst dürft durfte dürfte",
        "mögen": "mag magst möchte möchtest möchten mochte",
        "wissen": "weiß weißt wisst wusste wussten gewusst",
        "gehen": "geht gehe gehst ging gegangen",
        "kommen": "komme kommst kommt kam kamen gekommen",
        "sehen": "sehe siehst sieht sah gesehen",
        "geben": "gebe gibst gibt gab gegeben",
        "tun": "tue tust tut tat getan",
        "sagen": "sage sagst sagt sagte gesagt",
        "machen": "mache machst macht machte gemacht",
    },
}
ARTICLES = {"fr": {"le", "la", "les", "un", "une", "des", "l'", "du"},
            "de": {"der", "die", "das", "den", "dem", "des", "ein", "eine", "einen", "einem", "einer", "eines"}}
GENDER = {"Мужской род": "m", "Женский род": "f", "Средний род": "n"}


def load_wikt(cache: Path, lang: str):
    p = cache / f"ruwikt-{lang}.json"
    if not p.exists():
        out = {"fr": [], "de": []}
        with gzip.open(cache / "ru-extract.jsonl.gz", "rt", encoding="utf-8") as f:
            for line in f:
                if '"lang_code": "fr"' not in line and '"lang_code": "de"' not in line:
                    continue
                e = json.loads(line)
                l = e.get("lang_code")
                if l not in out:
                    continue
                senses = [{"g": s["glosses"], "tags": s.get("tags", [])} for s in e.get("senses", []) if s.get("glosses")]
                if senses:
                    out[l].append({"w": e["word"], "pos": e.get("pos"), "tags": e.get("tags", []), "s": senses,
                                   "forms": sorted({x["form"] for x in e.get("forms", []) if x.get("form")})[:120],
                                   "cats": [c for c in e.get("categories", []) if "род" in c][:5]})
        for l, v in out.items():
            (cache / f"ruwikt-{l}.json").write_text(json.dumps(v, ensure_ascii=False), encoding="utf-8")
    return json.loads(p.read_text(encoding="utf-8"))


def clean_gloss(g: str):
    g = g.replace("\u0301", "").strip()
    if " — " in g:   # "translation — Example sentence", but "личное местоимение … — меня"
        head, tail = g.split(" — ", 1)
        g = tail if re.search("местоимение|форма", head) else head
    g = LABEL.sub("", g)
    g = re.sub(r"^(?:[а-яё]{2,8}\.(?:,|\s+и)?\s*)+", "", g)   # any other leading labels: «психол., неисч.»
    g = re.sub(r"^\([^)]*\)\s*", "", g)              # leading grammar note: "(von D, um A) знать"
    g = re.sub(r"\s*◆.*$", "", g)                    # inline example
    g = re.sub(r"\s*\(\s*\)", "", g)                 # empty parentheses
    g = re.sub(r"(?<=[а-яё)])[a-z]$", "", g)          # stray Latin letter glued at the end
    g = re.sub(r"\s*\([^)]{25,}\)", "", g)          # long explanations in parentheses
    g = re.sub(r"\s+", " ", g).strip(" ,;:.")
    if g.count("(") != g.count(")"):
        g = g.split("(")[0].strip(" ,;:")
    g = re.sub(r";?\s*не переводится", "", g).strip(" ,;:")
    if not re.search("[а-яё]", g, re.I) or g.lower().startswith(SKIP_GLOSS) or g.endswith("местоимение"):
        return None
    if re.match("[А-ЯЁ]", g) and not re.match("[А-ЯЁ]{2}", g):   # a proper name: «Панама», «Иосиф»
        return "NAME"
    if len(g) > 45:   # keep the first ;-group, then as many comma parts as fit
        parts = g.split(";")[0].split(", ")
        g = parts[0]
        for p in parts[1:]:
            if len(g) + 2 + len(p) > 45:
                break
            g += ", " + p
        if len(g) > 50:
            return None
    return g


def meaning(entry):
    """The first usable gloss of the entry, plus a second short one if it adds something."""
    found = []
    for s in entry["s"][:4]:
        for g in s["g"][::-1]:   # nested senses: the last gloss is the most specific
            c = clean_gloss(g)
            if c == "NAME":
                return "NAME"
            if c and c not in found:
                found.append(c)
                break
        if len(found) == 2:
            break
    if not found:
        return None
    return found[0]


def gender(entry):
    for c in entry.get("cats", []):
        for k, v in GENDER.items():
            if c.startswith(k):
                return v
    for t in entry.get("tags", []):
        if t in ("masculine", "feminine", "neuter"):
            return t[0]
    return None


def shorten(parts, limit=55):
    out = []
    for p in parts:
        if p and p not in out and len("; ".join(out + [p])) <= limit:
            out.append(p)
    return "; ".join(out)


def word_rows(cache: Path, lang: str, total: int):
    entries = load_wikt(cache, lang)
    by_word = {}
    for e in entries:
        if e["pos"] in SKIP_POS or not e["w"] or " " in e["w"] or re.search(r"[\d.]", e["w"]):
            continue
        if lang == "fr" and e["w"][0].isupper():
            continue
        by_word.setdefault(e["w"], []).append(e)
    freq = {}
    for line in (cache / f"freq-{lang}.txt").read_text(encoding="utf-8").splitlines():
        w, n = line.rsplit(" ", 1)
        freq[w] = freq.get(w, 0) + int(n)
    extra = {f: lemma for lemma, forms in EXTRA_FORMS[lang].items() for f in forms.split()}
    score = {}

    def credit(lemma, n):
        score[lemma] = score.get(lemma, 0) + n

    form_owner = {}
    for w, es in by_word.items():
        for e in es:
            for f in e["forms"]:
                if f != w:
                    form_owner.setdefault(f.lower(), w)
    for token, n in freq.items():
        if token in ARTICLES[lang] or token in VULGAR:
            continue
        if token in extra:
            credit(extra[token], n)
            continue
        cands = [token] if token in by_word else []
        if lang == "de" and not cands and token.capitalize() in by_word:
            cands = [token.capitalize()]
        if cands:
            credit(cands[0], n)
        elif token in form_owner:
            credit(form_owner[token], n)
    rows = []
    for w, n in sorted(score.items(), key=lambda kv: -kv[1]):
        if w.lower() in VULGAR or w not in by_word:
            continue
        es = [e for e in by_word[w] if not (e["s"][0]["g"][-1].startswith("форма "))]
        es.sort(key=lambda e: POS_ORDER.index(e["pos"]) if e["pos"] in POS_ORDER else 99)
        es = [e for e in es if meaning(e) not in (None, "NAME")]
        if not es:
            continue
        fix = FIXES[lang].get(w, "")
        if fix is None:
            continue
        if isinstance(fix, tuple):
            rows.append((w, fix[0], fix[1], f"{lang} {es[0]['pos']}"))
            if len(rows) >= total:
                break
            continue
        front = fix or OVERRIDES[lang].get(w) or meaning(es[0])
        noun = next((e for e in es if e["pos"] == "noun"), None)
        answer = w
        if noun is not None and es[0]["pos"] == "noun" and w not in OVERRIDES[lang] and not fix:
            g = gender(noun)
            if lang == "de":
                if not g:
                    continue
                answer = {"m": "der", "f": "die", "n": "das"}[g] + " " + w
            elif lang == "fr" and g:
                if re.match(r"[aeiouyâàéèêëîïôûœh]", w, re.I):
                    answer = "l'" + w
                    front += " (м.)" if g == "m" else " (ж.)"
                else:
                    answer = ("le " if g == "m" else "la ") + w
        rows.append((w, front, answer, f"{lang} {es[0]['pos']}"))
        if len(rows) >= total:
            break
    return rows


def french_german(catalog, cache: Path):
    names = {"fr": ("Французский", "по-французски"), "de": ("Немецкий", "по-немецки")}
    for lang in ("fr", "de"):
        lang_name, adverb = names[lang]
        reading = D.FR_READING if lang == "fr" else D.DE_READING
        catalog.add(f"{lang}-reading", [lang_name, "С нуля", "1. Чтение: буквы и звуки"], lang,
                    [(f"{i:03d}", f"{sp}\nнапример: {ex}", f"{sound}" + (f"\n{note}" if note else ""), "reading")
                     for i, (sp, sound, ex, note) in enumerate(reading, 1)],
                    f"{len(reading)} правил чтения: как звучат буквы и буквосочетания, с примерами. "
                    "Вопрос — написание, ответ — звук и пояснение.",
                    "Wanki", "wanki", mode="CLASSIC")
        phrases = D.FR_PHRASES if lang == "fr" else D.DE_PHRASES
        catalog.add(f"{lang}-phrases", [lang_name, "С нуля", "2. Фразы на каждый день"], lang,
                    phrase_rows(phrases, "phrase"),
                    f"{len(phrases)} самых нужных фраз: приветствия, знакомство, просьбы, магазин, кафе. "
                    f"Вопрос — по-русски, ответ — {adverb} и примерное произношение.",
                    "Wanki", "wanki", mode="CLASSIC")
        rows = word_rows(cache, lang, 2000)
        art = "с артиклем (der/die/das)" if lang == "de" else "с артиклем (le/la, l' — род в вопросе)"
        for i, (lo, hi) in enumerate(((0, 500), (500, 1000), (1000, 2000)), 3):
            part = rows[lo:hi]
            catalog.add(f"{lang}-words-{lo + 1:04d}", [lang_name, "С нуля", f"{i}. Слова {lo + 1}–{lo + len(part)}"],
                        lang, part,
                        f"{len(part)} самых частых слов разговорного языка (по субтитрам), по частоте. "
                        f"Вопрос — значение по-русски, ответ — слово {adverb}; существительные {art}.",
                        "FrequencyWords (OpenSubtitles), Викисловарь", "wikt")


# --- Arabic ------------------------------------------------------------------------------------

def arabic(catalog):
    rows = [(l, f"{name}\n{tr} — {sound}", l, "arabic letter") for l, name, tr, sound, _, _ in D.AR_LETTERS]
    catalog.add("ar-letters", ["Арабский", "С нуля", "1. Алфавит"], "ar", rows,
                "28 букв арабского алфавита. Вопрос — название, транслитерация и звучание, ответ — буква "
                "(в отдельном написании). Пишется справа налево.",
                "Wanki", "wanki")
    rows = [(l, f"{l}\n{name}", f"{forms}\n" + ("соединяется с обеих сторон" if joins else
                                                    "не соединяется со следующей буквой"), "arabic forms")
            for l, name, _, _, joins, forms in D.AR_LETTERS]
    catalog.add("ar-letter-forms", ["Арабский", "С нуля", "2. Формы букв"], "ar", rows,
                "Как буква выглядит в начале, середине и конце слова. Вопрос — буква и её название, "
                "ответ — формы (начальная, средняя, конечная).",
                "Wanki", "wanki", mode="CLASSIC")
    rows = [(f"{i:02d}", f"{sign}\n{name}", what, "arabic signs") for i, (sign, name, what) in enumerate(D.AR_SIGNS, 1)]
    catalog.add("ar-signs", ["Арабский", "С нуля", "3. Огласовки и знаки"], "ar", rows,
                "Краткие гласные (огласовки), сукун, шадда, танвин, хамза, та марбута, артикль и другие знаки. "
                "Вопрос — знак, ответ — как читается.",
                "Wanki", "wanki", mode="CLASSIC")
    catalog.add("ar-phrases", ["Арабский", "С нуля", "4. Фразы на каждый день"], "ar",
                phrase_rows(D.AR_PHRASES, "phrase"),
                f"{len(D.AR_PHRASES)} нужных фраз литературного арабского (фусха) с огласовками и транслитерацией.",
                "Wanki", "wanki", mode="CLASSIC")
    for n, words, title in ((1, AW.AR_WORDS_1, "5. Слова: основа"), (2, AW.AR_WORDS_2, "6. Слова: прилагательные, глаголы, ещё")):
        rows = []
        for i, (ru, ar, tr) in enumerate(words, 1):
            # the back is what gets written by hand: the past form only; the present goes into the question
            past, _, present = ar.partition(" / ")
            tr_past, _, tr_present = tr.partition(" / ")
            front = f"{ru}\n{tr_past}" + (f"   (наст. вр.: {present} — {tr_present})" if present else "")
            rows.append((f"{n}-{i:03d}", front, past, "arabic word"))
        catalog.add(f"ar-words-{n}", ["Арабский", "С нуля", title], "ar", rows,
                    f"{len(rows)} базовых слов с огласовками и транслитерацией. Существительные — без артикля, "
                    "глаголы — в прошедшем времени (3 л. м. р.), настоящее время — подсказкой. "
                    "Вопрос — значение и транслитерация, ответ — слово арабским письмом; огласовки при проверке не обязательны.",
                    "Wanki", "wanki")


def lang_decks(catalog, cache: Path) -> None:
    korean(catalog)
    french_german(catalog, cache)
    arabic(catalog)


def main() -> None:
    ap = argparse.ArgumentParser()
    ap.add_argument("--cache", type=Path, default=Path(__file__).resolve().parent / ".cache")
    args = ap.parse_args()
    fetch(args.cache)
    catalog = Catalog()
    lang_decks(catalog, args.cache)
    catalog.write()


if __name__ == "__main__":
    main()
