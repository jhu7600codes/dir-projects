"""makes sure make_course.py really catches mistakes: each sentence here breaks one grammar rule."""
import sys
from pathlib import Path

sys.path.insert(0, str(Path(__file__).resolve().parent))
import make_course as m  # noqa: E402

BROKEN = """аз гвариш. | он читала книгу. | аз гварим друга с другу. | мы єсме в доме. | файная дом єст тут.
аз любим друг. | он мат файный друга. | книга од анна єст тут. | аз читати. | они сут добрый. | аз слухам другов.
там сут дом. | анна и иван єст там. | нянька читат. | аз любим читати. | мама дават кашу сыну. | аз гварю.
с нянько аз ходим. | аз єм хлеб. | Аз єм джу. | аз єм джу"""
FINE = "аз єм джу. | нянько читат книгу. | аз гварим другу. | ты не читаш? | дякую, барз файно! | здрав буди, друже!"

errors = []
checker = m.Checker(errors)
m.build(m.parse(errors), checker, errors)
assert not errors, errors
missed = []
split = lambda s: [x.strip() for x in s.replace("\n", "|").split("|")]  # noqa: E731
for text in split(BROKEN):
    errors.clear()
    checker.sentence(text, "")
    if not errors:
        missed.append(text)
for text in split(FINE):
    errors.clear()
    checker.sentence(text, "")
    if errors:
        missed.append(f"fine, but refused: {errors}")
if missed:
    sys.exit("\n".join(missed))
print(f"caught all {len(split(BROKEN))} broken sentences, accepted all {len(split(FINE))} good ones")
