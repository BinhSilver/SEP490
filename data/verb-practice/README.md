# Foundation context coverage

The supplement provides 30 distinct context sentences for each of 5 verb levels,
3 verb groups and 5 foundation forms (MASU, TE, NAI, TA, NAKATTA): 2,250 rows.
Each cell uses 10 authored verb phrases and 3 tense-specific sentence frames.
Level follows the target verb; it does not certify all sentence grammar/vocabulary at that level.
Only controllable actions are used so requests, plans and completed-action frames fit.
Vietnamese translations are composed from the corresponding tense/polarity frame and authored action meaning.

Source: `data/verb-practice/foundation-phrases.tsv`.
Generator: `node tools/verb-practice/build-foundation-contexts.mjs .`.
Generated data: `foundation-contexts.json` and `foundation-contexts.tsv` in this directory.
Generated seed: `sql/seeds/verb_practice_foundation_contexts.sql`.
Run the supplement after `sql/seeds/seed_data_verb_practice.sql` on the selected database.
Re-running adds only missing IDs/sentences and preserves existing rows and manual edits.
No schema migration or change to the session question limit is required.

Existing app processes cache the catalog in memory. Restart them after an out-of-band SQL import
so they load the updated contexts. This supplement does not alter past sessions or user mistake history.
The 30-question guarantee applies to context practice when a foundation form is selected;
mistake-review mode still depends on the user's own mistakes.
