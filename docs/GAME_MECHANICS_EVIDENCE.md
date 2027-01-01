# Explicit game mechanics evidence

TechScan AI accepts optional user-entered rule observations in this format:

`mechanic | trigger | conditions | effect/result | evidence reference`

Example:

`Token capture | token lands on opponent | opponent token is not on a safe square | opponent token returns to base | screen-12.png`

The parser is bounded to 100,000 input characters and 500 accepted records. Incomplete lines are recorded by line number. Fields are length-limited and emitted as structured JSON plus a readable report.

All entries are labelled USER_REPORTED_NOT_INDEPENDENTLY_VERIFIED. The parser does not validate whether the game actually implements the rule, infer missing conditions, execute actions, inspect private servers, or treat one example as a universal rule. Preserve exceptions, random outcomes, tie-breaks, contradictory observations and unknown gaps.

The structured evidence is included in the single-file ChatGPT reconstruction dossier as `game_mechanics_evidence`.
