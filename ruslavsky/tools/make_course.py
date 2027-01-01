"""checks the course (course/s*.txt + course/stories/s*.txt) and writes course.json and
dictionary.json into app/src/main/assets/.

course file format:
  section N | title | subtitle
  module N | title
  lesson title
  rule: name, name            grammar taught here (names: see RULES)
  + word | meaning | kind     a new word, taught here (kinds: see KINDS)
  tip: text                   shown before the lesson
  ruslavsky = russian         a sentence

story file format (one story per module, and a gold story for the section):
  section N
  story N title | gold title
  name: ruslavsky = russian
  ? question | right* | wrong | wrong

what it checks:
  - every word is taught in this lesson or an earlier one
  - every ending is used only after the lesson that teaches its rule. forms come from the
    tables in docs/grammar.md, so a form the grammar doesn't define can't be used at all
  - prepositions take the whom form, subjects are in the who form and match their verb,
    objects are whom / to whom, adjectives match their noun
  - no two words share a form by accident
after each module comes its story and a challenge, after each section a gold lesson."""
import json
import re
import sys
from pathlib import Path

ROOT = Path(__file__).resolve().parent.parent
COURSE = ROOT / "course"
ASSETS = ROOT / "app/src/main/assets"

KINDS = {
    "м+": "сущ., м. р., живое", "м": "сущ., м. р.", "ж": "сущ., ж. р.", "с": "сущ., с. р.",
    # only the who form: the grammar doesn't say how these change
    "м!": "сущ., м. р., живое", "имя!": "имя",
    "имя м": "имя", "имя ж": "имя",
    "глаг": "глагол", "прил": "прилагательное", "мест": "местоимение", "быть": "форма «быть»",
    "буду": "форма «буду»", "предл": "предлог", "союз": "союз", "нар": "наречие", "част": "частица", "фраза": "фраза",
}
RULES = {
    "question", "plural", "adj", "i-one", "a-one", "verb-many", "whom-f", "whom-same", "whom-alive", "whom-adj",
    "to-one", "to-pronoun", "to-many", "to-adj", "past", "future", "command-one", "command-many",
}
LETTERS = re.compile(r"[а-яёєѣѫ]+( [а-яёєѣѫ]+)*")
VOWELS = "аеёиоуыэюяєѣѫ"
PRONOUNS = {  # word: (case, person, number, gender), ...
    "аз": [("who", 1, "sg", "")], "ты": [("who", 2, "sg", "")], "он": [("who", 3, "sg", "m")],
    "она": [("who", 3, "sg", "f")], "оно": [("who", 3, "sg", "n")],
    "мы": [("who", 1, "pl", "")], "вы": [("who", 2, "pl", "")], "они": [("who", 3, "pl", "")],
    "мене": [("whom",)], "тебе": [("whom",), ("to",)], "его": [("whom",)], "её": [("whom",)],
    "нас": [("whom",)], "вас": [("whom",)], "их": [("whom",)],
    "мне": [("to",)], "ему": [("to",)], "ей": [("to",)], "нам": [("to",)], "вам": [("to",)], "им": [("to",)],
}
TO_BE = {"єм": (1, "sg"), "єси": (2, "sg"), "єст": (3, "sg"), "єсме": (1, "pl"), "єсте": (2, "pl"), "сут": (3, "pl")}
WILL = {"буду": (1, "sg"), "будеш": (2, "sg"), "будет": (3, "sg"), "будемо": (1, "pl"), "будете": (2, "pl"), "будут": (3, "pl")}


def forms(word, kind):
    """every form of a word: dicts with the form, its russian label, grammar features and the rule it needs"""
    out = []

    def add(form, label, rule=None, **features):
        out.append({"form": form, "label": label, "rule": rule, **features})

    if kind in ("м+", "м", "ж", "с", "имя м", "имя ж"):
        name = kind.startswith("имя")
        gender = {"м+": "m", "м": "m", "ж": "f", "с": "n", "имя м": "m", "имя ж": "f"}[kind]
        alive = kind in ("м+", "имя м")
        stem = word if gender == "m" else word[:-1]
        common = {"t": "noun", "gender": gender, "alive": alive}
        whom, rule = {"f": (stem + "у", "whom-f"), "n": (word, "whom-same")}.get(
            gender, (stem + "а", "whom-alive") if alive else (word, "whom-same"))
        add(word, "кто, что", case="who", num="sg", **common)
        add(whom, "кого, что", rule, case="whom", num="sg", **common)
        add(stem + ("е" if gender == "f" else "у"), "кому", "to-one", case="to", num="sg", **common)
        if not name:
            add(stem + ("а" if gender == "n" else "и"), "кто, что · много", "plural", case="who", num="pl", **common)
            add(stem + "ам", "кому · много", "to-many", case="to", num="pl", **common)
    elif kind in ("м!", "имя!"):
        add(word, "кто, что", t="noun", gender="m" if kind == "м!" else "", alive=True, case="who", num="sg")
    elif kind == "прил":
        s = word[:-2]
        for form, label, rule, case, gender, alive in [
            (s + "ый", "он", None, "who", "m", None), (s + "ая", "она", "adj", "who", "f", None),
            (s + "ое", "оно", "adj", "who", "n", None), (s + "ые", "они", "adj", "who", "pl", None),
            (s + "ого", "кого · он, живой", "whom-adj", "whom", "m", True), (s + "ый", "кого, что · он, вещь", "whom-adj", "whom", "m", False),
            (s + "ую", "кого, что · она", "whom-adj", "whom", "f", None), (s + "ое", "кого, что · оно", "whom-adj", "whom", "n", None),
            (s + "ому", "кому · он", "to-adj", "to", "m", None), (s + "ой", "кому · она", "to-adj", "to", "f", None),
            (s + "ым", "кому · они", "to-adj", "to", "pl", None),
        ]:
            add(form, label, rule, t="adj", case=case, gender=gender, alive=alive)
    elif kind == "глаг":
        s, v = word[:-3], word[-3]  # гвар-и-ти, чит-а-ти
        one = {"и": "i-one", "а": "a-one"}[v]
        add(word, "что делать", "future", t="inf")
        for who, person, num, end in [("аз", 1, "sg", "м"), ("ты", 2, "sg", "ш"), ("он, она, оно", 3, "sg", "т"),
                                      ("мы", 1, "pl", "мо"), ("вы", 2, "pl", "те"), ("они", 3, "pl", None)]:
            form = s + v + end if end else s + {"и": "ят", "а": "ают"}[v]
            add(form, who, one if num == "sg" else "verb-many", t="verb", person=person, num=num)
        for end, who, gender in [("л", "прошлое · он", "m"), ("ла", "прошлое · она", "f"), ("ло", "прошлое · оно", "n"), ("ли", "прошлое · они", "pl")]:
            add(s + v + end, who, "past", t="past", gender=gender)
        command = s + {"и": "и", "а": "ай"}[v]
        add(command, "команда одному", "command-one", t="command")
        add(command + "те", "команда многим", "command-many", t="command")
    elif kind == "мест":
        for p in PRONOUNS[word]:
            who = p[0] == "who"
            add(word, {"who": "кто", "whom": "кого", "to": "кому"}[p[0]], "to-pronoun" if p[0] == "to" else None, t="pron", case=p[0],
                person=p[1] if who else 0, num=p[2] if who else "", gender=p[3] if who else "")
    elif kind in ("быть", "буду"):
        person, num = (TO_BE if kind == "быть" else WILL)[word]
        add(word, "", t="be" if kind == "быть" else "will", person=person, num=num)
    else:
        add(word, "", t={"предл": "prep", "союз": "conj", "нар": "adv", "част": "part", "фраза": "phrase"}[kind])
    return out


def shape_ok(word, kind):
    """only words the draft grammar knows how to change"""
    hard = lambda s: s != "" and s[-1] in "бвгдзклмнпрстфхчшж"  # noqa: E731
    if not LETTERS.fullmatch(word):
        return False
    return {
        "м+": hard(word), "м": hard(word), "имя м": hard(word),
        "ж": word[-1:] == "а" and hard(word[:-1]), "имя ж": word[-1:] == "а" and hard(word[:-1]),
        "с": word[-1:] == "о" and hard(word[:-1]),
        # -кый / -гый, and -чят / -шят in the "they" form, aren't settled
        "прил": word.endswith("ый") and word[-3:-2] not in "гкхчшжщ",
        "глаг": word.endswith("ати") or (word.endswith("ити") and word[-4:-3] not in "гкхчшжщ"),
        "мест": word in PRONOUNS, "быть": word in TO_BE, "буду": word in WILL,
    }.get(kind, True)


def stress(word):
    """the stress rule: an accent on the second to last syllable"""
    def one(w):
        at = [i for i, c in enumerate(w) if c in VOWELS]
        return w if len(at) < 2 else w[:at[-2] + 1] + "\u0301" + w[at[-2] + 1:]
    return " ".join(one(w) for w in word.split())


def read(path):
    for n, raw in enumerate(path.read_text(encoding="utf-8").splitlines(), 1):
        line = raw.strip()
        if line and not line.startswith("#"):
            yield f"{path.name}:{n}", line


def parse(errors):
    sections = []
    for path in sorted(COURSE.glob("s*.txt")):
        section = module = lesson = None
        for where, line in read(path):
            if line.startswith("section "):
                num, title, subtitle = (x.strip() for x in line[8:].split("|"))
                section = {"id": int(num), "title": title, "subtitle": subtitle, "modules": []}
                sections.append(section)
            elif line.startswith("module "):
                num, title = (x.strip() for x in line[7:].split("|"))
                module = {"id": num, "title": title, "lessons": []}
                section["modules"].append(module)
            elif line.startswith("lesson "):
                lesson = {"title": line[7:].strip(), "tip": "", "rules": [], "words": [], "sentences": [], "where": where}
                module["lessons"].append(lesson)
            elif line.startswith("rule:"):
                lesson["rules"] = [r.strip() for r in line[5:].split(",")]
            elif line.startswith("+"):
                lesson["words"].append(tuple(x.strip() for x in line[1:].split("|")) + (where,))
            elif line.startswith("tip:"):
                lesson["tip"] = line[4:].strip()
            elif " = " in line:
                v, e = (x.strip() for x in line.split(" = ", 1))
                lesson["sentences"].append({"v": v, "e": e, "where": where})
            else:
                errors.append(f"{where}: can't read: {line}")
    for path in sorted((COURSE / "stories").glob("s*.txt")):
        section = story = None
        for where, line in read(path):
            if line.startswith("section "):
                section = next(s for s in sections if s["id"] == int(line.split()[1]))
            elif line.startswith("story "):
                _, num, title = line.split(" ", 2)
                story = {"title": title, "parts": [], "where": where}
                next(m for m in section["modules"] if m["id"] == num)["story"] = story
            elif line.startswith("gold "):
                story = {"title": line[5:], "parts": [], "where": where}
                section["gold"] = story
            elif line.startswith("?"):
                q, *options = (x.strip() for x in line[1:].split("|"))
                right = [i for i, o in enumerate(options) if o.endswith("*")]
                if len(right) != 1 or len(options) < 2:
                    errors.append(f"{where}: a question needs exactly one answer marked with *")
                    continue
                story["parts"].append({"q": q, "options": [o.rstrip("*").strip() for o in options], "answer": right[0]})
            elif ":" in line and " = " in line:
                who, rest = line.split(":", 1)
                v, e = (x.strip() for x in rest.split(" = ", 1))
                story["parts"].append({"who": who.strip(), "v": v, "e": e, "where": where})
            else:
                errors.append(f"{where}: can't read: {line}")
    return sections


class Checker:
    def __init__(self, errors):
        self.errors = errors
        self.entries = []          # in the order they're taught
        self.by_form = {}          # form -> [form dicts], taught words only
        self.rules = set()
        self.phrases = []

    def teach(self, lesson):
        for r in lesson["rules"]:
            if r not in RULES:
                self.errors.append(f"{lesson['where']}: no rule called {r}")
            if r in self.rules:
                self.errors.append(f"{lesson['where']}: rule {r} was already taught")
            self.rules.add(r)
        if lesson["rules"] and not lesson["tip"]:
            self.errors.append(f"{lesson['where']}: a new rule needs a tip")
        for word, meaning, kind, where in lesson["words"]:
            if kind not in KINDS:
                self.errors.append(f"{where}: no kind called {kind}")
                continue
            if not shape_ok(word, kind):
                self.errors.append(f"{where}: the grammar doesn't say how {word} ({kind}) changes")
                continue
            if any(e["word"] == word for e in self.entries):
                self.errors.append(f"{where}: {word} is already taught")
            if any(e["meaning"] == meaning for e in self.entries):
                self.errors.append(f"{where}: another word already means “{meaning}”")
            fs = forms(word, kind)
            for f in fs:
                f["word"] = word
                for other in self.by_form.get(f["form"], []):
                    if other["word"] != word:
                        self.errors.append(f"{where}: {f['form']} is a form of both {word} and {other['word']}")
            for f in fs:
                self.by_form.setdefault(f["form"], []).append(f)
            if " " in word:
                self.phrases.append(word)
            self.entries.append({"word": word, "meaning": meaning, "kind": kind, "forms": fs})

    def sentence(self, text, where):
        def bad(why):
            self.errors.append(f"{where}: {why} ({text})")

        if text != text.lower():
            bad("capital letters")
        if "?" in text and "question" not in self.rules:
            bad("questions weren't taught yet")
        body = text
        for p in self.phrases:
            body = re.sub(rf"\b{p}\b", p.replace(" ", "_"), body)
        subject = None
        for part in re.findall(r"[^.!?]+[.!?]+", body):
            subject = None
            for conj in re.findall(r"\b(?:а|але|бо)\b", part):
                if conj not in self.by_form:
                    bad(f"'{conj}' wasn't taught yet")
            for clause in re.split(r",|\b(?:а|але|бо)\b", part):
                tokens = [t.replace("_", " ") for t in re.findall(r"[^\s.,!?]+", clause)]
                parsed = []
                for t in tokens:
                    found = self.by_form.get(t)
                    if not found:
                        return bad(f"'{t}' wasn't taught yet")
                    usable = [f for f in found if f["rule"] is None or f["rule"] in self.rules]
                    if not usable:
                        return bad(f"'{t}' uses a rule that wasn't taught yet: {found[0]['rule']}")
                    parsed.append((t, usable))
                subject = self.clause(parsed, subject, bad)
        if not re.search(r"[.!?]$", text):
            bad("no . ! or ? at the end")

    def clause(self, tokens, carried, bad):
        """checks one clause, gives back its subject (for a next clause that leaves it out)"""
        kinds = lambda fs: {f["t"] for f in fs}  # noqa: E731
        verbal = {"verb", "past", "command", "be", "will"}
        has_verb = any(kinds(fs) & verbal for _, fs in tokens)
        subject, verb, verbs = [], None, 0
        adjectives, prep, last_case, joined, seen_whom = [], None, None, False, False
        predicate, late, waiting = None, [], None  # waiting: a "be" whose subject comes later

        def agrees(adj, noun):
            return (adj["case"] == noun["case"] and adj["gender"] == ("pl" if noun["num"] == "pl" else
                    "m" if noun["gender"] == "n" and adj["case"] == "to" else noun["gender"])
                    and adj["alive"] in (None, noun["alive"]))

        for t, fs in tokens:
            k = kinds(fs)
            if "prep" in k:
                prep = t
            elif "adj" in k:
                adjectives.append((t, fs))
            elif k & {"noun", "pron"}:
                for a, afs in adjectives:
                    fs = [f for f in fs if f["t"] == "noun" and any(agrees(x, f) for x in afs)]
                    if not fs:
                        return bad(f"{a} doesn't match {t}")
                adjectives = []
                if prep:
                    want = {"whom"}
                elif joined and last_case:
                    want = last_case
                elif verb in ("verb", "past", "command", "inf"):
                    want = {"whom", "to"}
                elif has_verb or t in PRONOUNS:
                    want = {"who"}
                else:
                    want = {"who", "whom", "to"}  # a short answer with no verb
                fs = [f for f in fs if f["case"] in want]
                if not fs:
                    return bad(f"{t} should be in the {' / '.join(sorted(want))} form" + (f" after {prep}" if prep else ""))
                last_case = {f["case"] for f in fs}
                if not prep and verb is None:
                    subject.append(fs[0])
                if not prep and waiting:
                    late.append(fs[0])
                if not prep and verb in ("verb", "past", "command", "inf") and not joined:
                    if "to" in last_case and last_case != {"whom", "to"} and seen_whom:
                        bad("to whom should come before whom")
                    seen_whom = seen_whom or last_case == {"whom"}
                prep, joined = None, False
            elif t == "и":
                joined = True
                continue
            elif k & verbal:
                v = None
                who = subject or carried
                if not subject and "be" in k:
                    waiting = (t, fs)
                    v = fs[0]
                elif not who:
                    v = next((f for f in fs if f["t"] == "command"), None)
                    if not v:
                        return bad(f"{t} has no subject")
                else:
                    many = len(who) > 1 or who[0]["num"] == "pl"
                    person = 3 if len(who) > 1 else who[0].get("person", 3)
                    gender = "pl" if many else who[0]["gender"]
                    for f in fs:
                        if f["t"] in ("verb", "be", "will") and (f["person"], f["num"]) == (person, "pl" if many else "sg"):
                            v = f
                        if f["t"] == "past" and (f["gender"] == gender or (gender == "" and f["gender"] in "mf")):
                            v = f
                    if not v and not subject:  # други, слухайте!
                        v = next((f for f in fs if f["t"] == "command"), None)
                    if not v:
                        return bad(f"{t} doesn't match its subject")
                verb, last_case, joined = v["t"], None, False
                verbs += 1
                predicate = who
            elif "inf" in k:
                if verb not in ("will", "inf"):
                    return bad(f"{t} needs буду before it")
                verb = "inf"
            if t not in ("и",) and not k & {"noun", "pron", "adj"}:
                joined = False if k & verbal else joined
        if prep:
            bad(f"nothing after {prep}")
        if waiting:
            who = late or carried
            if not who:
                return bad(f"{waiting[0]} has no subject")
            person, num = (3, "pl") if len(who) > 1 else (who[0].get("person", 3), who[0]["num"])
            if (waiting[1][0]["person"], waiting[1][0]["num"]) != (person, num):
                bad(f"{waiting[0]} doesn't match its subject")
            subject = subject or late
        if verb == "will":
            bad("буду needs a verb after it")
        for a, afs in adjectives:  # он єст добрый
            if verb != "be":
                return bad(f"{a} has no noun")
            predicate = predicate or late or carried
            s = predicate[0]
            genders = {"pl"} if len(predicate) > 1 or s["num"] == "pl" else {s["gender"]} if s["gender"] else {"m", "f"}
            if not any(x["case"] == "who" and x["gender"] in genders for x in afs):
                bad(f"{a} doesn't match its subject")
        return subject or carried

    def story(self, story):
        lines = [p for p in story["parts"] if "v" in p]
        if len(lines) < 4 or sum("q" in p for p in story["parts"]) < 2:
            self.errors.append(f"{story['where']}: a story needs at least 4 lines and 2 questions")
        for p in lines:
            self.sentence(p["v"], p["where"])


def parts(story):
    return [{k: v for k, v in p.items() if k != "where"} for p in story["parts"]]


def build(sections, checker, errors):
    out = []
    for section in sections:
        modules, section_lessons = [], []
        for module in section["modules"]:
            lessons = []
            for i, lesson in enumerate(module["lessons"], 1):
                checker.teach(lesson)
                if len(lesson["sentences"]) < 5:
                    errors.append(f"{lesson['where']}: only {len(lesson['sentences'])} sentences")
                for s in lesson["sentences"]:
                    checker.sentence(s["v"], s["where"])
                used = {f["word"] for s in lesson["sentences"]
                        for t in re.findall(r"[^\s.,!?]+", s["v"]) for f in checker.by_form.get(t, [])}
                for word, *_, where in lesson["words"]:
                    if word not in used and " " not in word:
                        errors.append(f"{where}: {word} is taught but not in any sentence of its lesson")
                lessons.append({"id": f"m{module['id']}-l{i}", "kind": "lesson", "title": lesson["title"], "tip": lesson["tip"],
                                "words": [w[0] for w in lesson["words"]],
                                "sentences": [{"v": s["v"], "e": s["e"]} for s in lesson["sentences"]]})
            ids = [l["id"] for l in lessons]
            section_lessons += ids
            if "story" in module:
                checker.story(module["story"])
                lessons.append({"id": f"m{module['id']}-story", "kind": "story", "title": module["story"]["title"], "parts": parts(module["story"])})
            else:
                errors.append(f"module {module['id']} has no story")
            lessons.append({"id": f"m{module['id']}-challenge", "kind": "challenge", "title": "испытание", "from": ids})
            modules.append({"id": module["id"], "title": module["title"], "lessons": lessons})
        if "gold" in section:
            checker.story(section["gold"])
            modules[-1]["lessons"].append({"id": f"s{section['id']}-gold", "kind": "gold", "title": "золотой урок",
                                           "from": section_lessons, "parts": parts(section["gold"])})
        else:
            errors.append(f"section {section['id']} has no gold story")
        out.append({"id": section["id"], "title": section["title"], "subtitle": section["subtitle"], "modules": modules})
    for r in sorted(RULES - checker.rules):
        errors.append(f"the course never teaches the rule {r}")
    return {"sections": out}


def dictionary(checker):
    out = []
    for e in checker.entries:
        table = [{"label": f["label"], "form": f["form"]} for f in e["forms"]] if len(e["forms"]) > 1 and e["kind"] != "мест" else []
        out.append({"word": e["word"], "stress": stress(e["word"]), "meaning": e["meaning"], "pos": KINDS[e["kind"]], "forms": table}
                   # words with forms the grammar hasn't settled: the app says so
                   | ({"gap": "как меняется это слово, грамматика пока не говорит"} if e["kind"] == "м!" else
                      {"gap": "«кого» для многих: правила пока нет"} if e["kind"] in ("м+", "м", "ж", "с") else {}))
    return out


def main():
    errors = []
    sections = parse(errors)
    checker = Checker(errors)
    course = build(sections, checker, errors)
    if errors:
        sys.exit("\n".join(errors) + f"\n{len(errors)} problems")
    words = dictionary(checker)
    for name, data in (("course.json", course), ("dictionary.json", words)):
        (ASSETS / name).write_text(json.dumps(data, ensure_ascii=False, indent=1) + "\n", encoding="utf-8")
    lessons = [l for s in course["sections"] for m in s["modules"] for l in m["lessons"]]
    count = lambda kind: sum(l["kind"] == kind for l in lessons)  # noqa: E731
    print(f"{len(words)} words, {len(checker.by_form)} forms, {len(checker.rules)} rules")
    print(f"{count('lesson')} lessons, {sum(len(l.get('sentences', [])) for l in lessons)} sentences, "
          f"{sum(1 for l in lessons if l.get('parts'))} stories, {count('challenge')} challenges, {count('gold')} gold lessons")


if __name__ == "__main__":
    main()
