# руславский: grammar

the draft the course is built from, word for word, then what it doesn't settle yet. `tools/make_course.py` has the same tables in code.

## sounds
russian cyrillic plus three relics: є (ye), ѣ (ye, old roots: хлѣб, лѣс), ѫ (u, old roots: рѫка).
stress: always the second to last syllable.

## nouns: 3 cases
| | who | whom | to whom |
|---|---|---|---|
| masculine, alive | друг | друга | другу |
| masculine, thing | дом | дом | дому |
| feminine (-а) | жена | жену | жене |
| neuter | окно | окно | окну |

plural: -и (друг, други). neuter: -а. to whom plural: -ам.
prepositions (в, на, с, од) always take the whom form. "of" = од: дом од друга.

## pronouns
| who | аз | ты | он | она | оно | мы | вы | они |
|---|---|---|---|---|---|---|---|---|
| whom | мене | тебе | его | её | его | нас | вас | их |
| to whom | мне | тебе | ему | ей | ему | нам | вам | им |


## to be
аз єм, ты єси, он єст, мы єсме, вы єсте, они сут.

## verbs
| | гварити (talk) | читати (read) |
|---|---|---|
| аз | гварим | читам |
| ты | гвариш | читаш |
| он | гварит | читат |
| мы | гваримо | читамо |
| вы | гварите | читате |
| они | гварят | читают |

past: гварил, гварила, гварило, гварили.
future: буду, будеш, будет, будемо, будете, будут + гварити.
command: гвари! читай! (to many: гварите! читайте!)

## adjectives
файный, файная, файное, файные. whom: файного (alive), файную (fem).
to whom: файному, файной, plural файным.

## sentences
не goes before the verb. yes/no questions: same order, just ask.

- здрав буди, друже! (друже is a fixed greeting form)
- аз єм джу.
- нянько читат книгу.
- аз гварим другу.
- ты не читаш?
- дякую, барз файно!

---

# open questions

nothing here was decided. where a rule is missing, the course just doesn't use that form (the checker refuses it).

## contradictions

1. **буду and сут are spelled with у**, but both are old ѫ roots (бѫдѫ, сѫть), like рѫка. kept as written in the draft.
2. **дякую** ends in -ую, but the verb table would give "дякам". treated as a frozen word.
3. **нянько** is a "he" that ends in -о like a neuter. its whom / to whom forms aren't given (нянька, няньку?), so it only shows up as "who".
4. **её** has its stress on the first syllable by the stress rule, but ё is always stressed in russian. kept as written.

## gaps the course avoids

1. **whom, plural**: "i see friends" can't be said (други? другов?). this also blocks every preposition with a plural.
2. **past and future of "to be"**: no "i was" / "i will be", буду only goes with a verb.
3. **two verbs together**: "i love to read" (аз любим читати?) isn't covered, -ти only comes after буду.
4. **question words**: who, what, where, when, why, and how кто / что change.
5. **soft endings**: nouns in -ь, -й, -я, -е (день, земля, море), and nouns that lose a vowel (отец, день).
6. **verbs that aren't -ити / -ати** (видѣти, пити, ити), and -ся verbs.
7. **adjectives in -кый / -гый** (великый or великий?), and "they" after ч, ш, ж (бачят or бачат?). words like that were left out.
8. **other prepositions** (у, за, под, без, к...), numbers, "this / that", comparing (bigger, the best).
9. **здрав буди** to a woman or a group: здрава? здрави? it's used as one frozen greeting for everybody.
10. **names like джу**: how they change.
11. **when to write є**: the draft only has it in "to be" (but его and её have a plain е), so that's the only place it's used.

## how the draft was read

these follow from it, but it never says them outright:

- "my, your, his" = од + pronoun: друг од мене, дом од его.
- prepositions always take whom, so "в дом" is both "in the house" and "into the house", and "with me" is "с мене".
- masculine things and neuter words keep their adjective in the whom form: мам новый дом, любим старое село.
- neuter words take the same to whom adjective as masculine ones: файному.
- every -ити / -ати verb follows the two tables, even where russian changes the root: писати → писам, любити → любим, давати → давам.
- "-и" is added as is: доми, сестри, книги.

from russian, because the draft doesn't say: the adjective goes before its noun, "to whom" goes before "whom" (мама дават сыну кашу), "не" goes before буду, commas and sentence order.

the words that weren't in the draft were picked for the course. from rusyn: робити, мати (to have), глядати (to look for), спѣвати, грати, лем, але, бо, днес, смачный, студеный, бандурка. from old slavic: град, млѣко, дрѣво, брѣг, злато, глава, нынѣ, воин. change any of them in `course/`.
