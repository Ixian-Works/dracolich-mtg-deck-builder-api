# dracolich-mtg-deck-builder-api

MTG deck builder service. Java 25 + Spring Boot 4.x + WebFlux + MongoDB. Owns deck CRUD, favorites, listing, stats, format rules, deck text import/export, public profile reads, and the AI bridge to `dracolich-ai-api`.

## Build & Run

```bash
mvn clean install -s ~/.m2/settings-personal.xml
```

The service is deployed to the `dracolich-dev` cluster and reached through
`https://dev.dracolich.app/dracolich/mtg-deck-builder/api/v0/`, and that deployed environment is the
usual target — running the whole ecosystem locally is avoided by preference. Running *this* service
locally is expected when developing a feature or chasing a bug here. For pure code work,
`mvn clean install` is verification enough.

To run it locally, create an uncommitted `mtg-deck-builder-api-web/src/main/resources/application-local.yml`
and run with `SPRING_PROFILES_ACTIVE=local`. It is gitignored and must stay that way — never commit
local config. Without it the service fails at startup, not at first request, because none of the
following has a default:

```
ANON_COOKIE_SECRET=<32+ char random string>   # openssl rand -base64 48
MONGODB_DATABASE=...
MONGODB_URI=...
CORS_ALLOWED_ORIGINS=...
PORT=<override; every Dracolich service defaults to 8080>
```

Plus two properties that `application.yml` does **not** declare at all — they live only in the Helm
values, but `MtgLibraryConfig` and `AiApiConfig` read them, so they must be supplied:

```
dracolich.mtg-library.api.base-url
dracolich.ai.api.base-url
```

The JWT public key is **not** in the repo. Copy `ec-public.pem` from user-api to
`mtg-deck-builder-api-web/src/main/resources/keys/` or point `DRACOLICH_JWT_PUBLIC_KEY` at it —
never copy the private key.

End-to-end runtime needs MongoDB plus four services, all of which default to port 8080 in their own
pod: user-api, mtg-library-api, ai-api, deck-builder-api.

## Module Structure

| Module | Purpose |
|--------|---------|
| `mtg-deck-builder-api-web` | Spring Boot app, controllers, `SecurityConfig`, Swagger UI |
| `mtg-deck-builder-core` | Services, MapStruct mappers, format rules engine, stats calculator, deck text parser/exporter |
| `mtg-deck-builder-integration` | WebClient → mtg-library-api + ai-api (both unwrap `DmdResponse`) |
| `mtg-deck-builder-api-data` | MongoDB entities (`DeckEntity`, `DeckCardEntity`, `FavoriteEntity`, `AuditEntity`, `AiCacheEntity`) and repositories |
| `mtg-deck-builder-api-dto` | DTOs, records, enums (`Visibility`, `DeckStatus`, `CardCategory`, `ValidationSeverity`), `ErrorCodes` |

## API Endpoints

Base path: `/dracolich/mtg-deck-builder/api/v0/`

### Decks (`/decks`)

| Method | Path | Auth | Description |
|--------|------|------|-------------|
| POST | `/` | OWNED | Create a deck (anon → forced PRIVATE; user → respects request `visibility`). The commander is `commander` (one) or `commanders` (one or two, a partner pair); giving both, or more than two, is 400 (DMD044). Bumps `audit.lastModified`. |
| POST | `/validate` | NO | Stateless: validate + stats for an unsaved deck (sent in body) |
| POST | `/import` (JSON) | OWNED | Import a deck from Scryfall/Moxfield-style text. Strict mode: fails entirely if any card unresolvable. |
| POST | `/import` (text/plain) | OWNED | Same as above, body is raw deck text, metadata in query params |
| POST | `/import/validate` (JSON) | NO | Validate + stats from text without persisting |
| POST | `/import/validate` (text/plain) | NO | Same, raw body |
| POST | `/import/check` (JSON) | NO | Check a pasted list line by line, never refusing it for its content: every non-blank line's number, text, and the card it matched (count, board, `card_id`, `card_name`), the board a heading switched to, or a reason code. With the format's rule problems and the stats of the matched lines. Saves nothing. See "Deck Text Parser" below. |
| POST | `/{id}/cards` | OWNED | Add card to a deck the caller owns, into `card_category` (default MAINBOARD). If that board already holds the card, its count rises instead of a second entry appearing. Bumps `audit.lastModified`, invalidates AI cache. |
| POST | `/{id}/cards/batch` | OWNED | Add many cards (`cards`: card id, count, board; at most 250) in one write, each merging with an entry on its board. All or nothing: a card the library doesn't have is 404 (DMD033) and the deck is unchanged. |
| POST | `/{id}/copy` | YES | Copy a deck the caller can read (by the `GET /{id}` rule: one's own whatever its visibility, anyone else's if PUBLIC or UNLISTED) into the caller's account. The copy is PRIVATE, keeps its name if it was someone else's and is `<name> (copy)` if it was the caller's own (`Untitled deck` when unnamed), keeps `copiedFromId`, resets `favoritesCount`, and has no AI session or cache. Guests get 401. |
| POST | `/{id}/claim` | YES (USER) + anon cookie | Transfer anon-owned deck to the authenticated user. Verifies signed `dracolich_anon_id` cookie matches `deck.anonId`. 409 if already claimed (DMD036). |
| GET | `/` | YES | Paginated list of caller's decks. Optional filters: `format`, `status`, `visibility` |
| GET | `/popular` | NO | Public decks sorted by `favoritesCount` DESC. Optional `format` filter |
| GET | `/latest` | NO | Public decks sorted by `audit.created_at` DESC. Optional `format` filter |
| GET | `/{id}` | NO/OWNED | Public and unlisted decks → anyone with the id; private → owner only (see "Visibility" below) |
| GET | `/{id}/stats` | NO/OWNED | Deterministic stats (mana curve, color pie, type breakdown, warnings) |
| GET | `/{id}/validate` | NO/OWNED | Format rules validation against the saved deck |
| GET | `/{id}/export` | NO/OWNED | Returns the deck as Scryfall-compatible text (`text/plain`) |
| PUT | `/{id}` | OWNED | Update deck metadata (name, description, format, status, visibility) and the commanders (`commander_ids`: one or two library ids; `[]` removes them). Partial: only non-null fields applied. Anon cannot promote off PRIVATE (401). Bumps `audit.lastModified`. |
| PUT | `/{id}/cards/{cardId}` | OWNED | Change the entry in the `?category=` board (default MAINBOARD): `count` (>= 1) sets the copies, `card_category` moves it to another board, merging with an entry already there. With `move_count` and `card_category`, only that many copies move and the rest stay (more than the board holds, or `move_count` with `count`, is 400, DMD044). One of `count` and `card_category` is required (400, DMD044). 404 if (cardId, category) not in deck. Bumps `audit.lastModified`. |
| POST | `/{id}/cards/moves` | OWNED | Several moves in one write: `moves`, each `card_id`, `from` (default MAINBOARD), `to`, and `count` (every copy when absent), merging into an entry already on `to`. All or nothing: one invalid move (400, DMD044) or missing card (404, DMD033) leaves the deck unchanged. Answers `{deck, merged}`, where `merged` lists each move that joined an existing entry with that entry's count. At most 250 moves. |
| POST | `/{id}/commander` | OWNED | Make a card in the deck its commander, or its second commander, in one write: one copy leaves the entry on `card_category` (default MAINBOARD) for the command zone. A deck with two commanders, or the card already a commander, is 400 (DMD044). The colours follow the new commander. |
| DELETE | `/{id}` | YES | Delete deck (USER only). Anon decks expire via TTL. |
| DELETE | `/{id}/cards/{cardId}` | OWNED | Remove the card's entry from the `?category=` board (default MAINBOARD); other boards keep theirs. 404 if that board doesn't hold it. Bumps `audit.lastModified`, invalidates AI cache. |

### Favorites (`/favorites`)

| Method | Path | Auth | Description |
|--------|------|------|-------------|
| POST | `?deck_id=` | YES | Favorite someone else's public deck. Your own deck is refused (400, DMD049); a deck that isn't public is refused (401). Favoriting twice is one favorite. Increments `favoritesCount` only when a favorite was made. |
| DELETE | `?deck_id=` | YES | Unfavorite, even a deck since deleted or made non-public. Decrements `favoritesCount` (clamped at 0) only when a favorite was removed. |
| GET | `/ids` | YES | The caller's favorite deck ids, newest favorite first, all in one answer (at most 5,000), for drawing every star without paging through decks. |

### User profile (`/users`)

| Method | Path | Auth | Description |
|--------|------|------|-------------|
| GET | `/{userId}/decks` | NO | Public-only listing of a user's decks. Optional `format` filter, paginated, sorted by `audit.last_modified` DESC. |
| GET | `/{userId}/favorites` | NO | Public-only listing of decks the user has favorited, **newest favorite first**. Favorites of decks deleted or no longer public are skipped and not counted. |

Path is `userId` rather than `username` for now — frontend already has userId from JWT claims. Username support is a thin add-on (would need a `GET /users/by-username/{username}` on user-api + a `DracolichUserClient` here).

### AI bridge (`/ai`)

| Method | Path | Auth | Description |
|--------|------|------|-------------|
| POST | `/decks/{id}/suggest` | YES | AI card suggestions. Returns `DeckAiResultDto` JSON. Cached per-deck until modified. |
| POST | `/decks/{id}/analyze` | YES | AI deck analysis with structured issues. Returns `DeckAiResultDto` JSON. Cached per-deck until modified. |

Both refuse a deck with no commander and no cards (422, `DMD042`) without calling ai-api. A deck
that is only its commander is accepted. The per-card endpoint
`/cards/{cardId}/format/{format}/suggest` was removed: it sent the card id where ai-api expects a
name, and no screen called it.

### Auth labels

- **YES** — JWT required (anon principals are rejected by the service)
- **OWNED** — JWT *or* signed anon cookie; ownership of the resource enforced via `OwnershipResolver` (USER → matches `userId`, ANON → matches `anonId`). `loadOwnedDeckOrFail` returns 404 if deck doesn't exist, 401 if it exists but caller doesn't own it.
- **NO** — no identity required for public reads. Mutations always need at least an anon cookie.

## Security

`SecurityConfig` wires four beans, all from `forge:common`:

```java
@Bean JwtAuthenticationWebFilter jwtFilter(JwtTokenValidator v)        // order 10
@Bean AnonCookieFilter anonCookieFilter(...)                           // order 20
@Bean AnonCookieSigner anonCookieSigner(...)
@Bean JwtTokenValidator jwtTokenValidator(...)                         // EcPublicKeyJwtValidator.fromResource
```

Filter order: JWT runs first; if it sets a `Principal(USER, ...)` the cookie filter skips. Anon users get a `Principal(ANON, mintedId)` and a `Set-Cookie: dracolich_anon_id=...` (24h, HttpOnly, SameSite=Lax).

Service methods read identity via `ReactiveSecurityContextUtil.getPrincipal()` then `switchIfEmpty(Mono.error(unauthorized()))`. Modification endpoints route through `loadOwnedDeckOrFail()` which separates 404 (doesn't exist) from 401 (exists but not yours) — the second case happens often when a JWT expires mid-session.

**Claim flow special case**: `POST /decks/{id}/claim` is the only endpoint that needs to read the anon cookie *while* a JWT is present. Since the cookie filter skips when JWT is set, the controller pulls the cookie via `AnonCookieFilter.readAnonIdCookie(exchange, anonCookieSigner)` (verifies signature) and passes the verified anonId to the service. Missing/invalid cookie → 401. Mismatch with `deck.anonId` → 401. Already claimed (`deck.userId != null`) → 409.

Swagger UI exposes the "Authorize" button via `@SecurityScheme(name = "bearerAuth")` + `@OpenAPIDefinition(security = @SecurityRequirement(name = "bearerAuth"))` on `MtgDeckBuilderWebApplication`. The header is attached to every Try-it-out call when authorized; service-layer Principal checks do the actual gating.

## Data Model

### `DeckEntity` (MongoDB collection: `decks`)

```
id, userId, anonId, copiedFromId, audit (AuditEntity)
name, description, format (Format enum), status (DeckStatus enum)
colors (Set<Color>), commander (List<DeckCardEntity> — supports partners)
cards (List<DeckCardEntity>), favoritesCount (Long, default 0)
visibility (PUBLIC | PRIVATE | UNLISTED)
aiSessionId (String) — ai-api session reused per deck
aiCache (AiCacheEntity) — structured suggest + analyze results
version (Long, @Version) — optimistic locking
```

- **Concurrent writes.** A whole-deck save carrying an older `version` fails with
  `OptimisticLockingFailureException` instead of overwriting a newer write. Edits in `DeckServiceImpl`
  rerun read-change-save up to three times, then answer 409 (`DMD048`). The favorites counter, the AI
  cache and the ai-api session id are written with targeted updates (`$inc`, `$set`) that also bump
  `version`, so they never save the whole deck and a stale save can't undo them.
  `DeckVersionBackfill` gives decks saved before versioning `version: 0` at startup; without it,
  saving one would be treated as an insert. `DeckWriteRaceTest` covers this against an embedded MongoDB.

- `userId` xor `anonId` (anon decks always `visibility=PRIVATE`)
- `commander.cardCategory` is null (commander zone is separate from MAINBOARD/SIDEBOARD/MAYBE_BOARD)
- `format` references `dm.dracolich.mtgLibrary.dto.enums.Format`
- `audit.lastModified` is bumped on any composition or metadata change via `touchLastModified()` — drives AI cache invalidation
- Claim flow: sets `userId = principal.id()`, clears `anonId`, leaves cards/cache intact (no `lastModified` bump since composition unchanged)
- `DeckDto` exposes computed `card_count`, `mainboard_count`, `sideboard_count`, `maybeboard_count` via MapStruct `@AfterMapping`

### Visibility

| Visibility | Who can open it by its id (deck, stats, validation, export) | Who can copy it | Who can favorite it | Listed (popular, latest, a profile's decks, favorites) |
|---|---|---|---|---|
| `PUBLIC` | Anyone, signed in or not | Any signed-in player | Any signed-in player | Yes |
| `UNLISTED` | Anyone with its link, signed in or not | Any signed-in player | Its owner only | No |
| `PRIVATE` | Its owner only | Its owner only | Its owner only | No |

The owner's own list (`GET /decks`) holds all three. `canAccess` in `DeckServiceImpl` decides reading and
copying. `FavoriteServiceImpl.isPublic` decides favoriting, and is narrower so that an unlisted deck
never lands in anyone's Favorites; nobody can favorite their own deck. A guest's deck is always private. Unlisted decks opened by link and
copyable by link came with Ixian-Works/dracolich-mtg-deck-builder-api#34.

### `DeckCardEntity` (embedded — denormalized snapshot)

```
cardId (FK → mtg-library-api), name, manaCost, cmc, colors, typeLine,
imageUri (Map<String,String> — Scryfall sizes), artist, anyNumberInDeck, maxInDeck, count, cardCategory
```

Display data is denormalized for fast deck reads. Card identity stays referential via `cardId`. The `(cardId, cardCategory)` pair is the unique key when targeting a specific copy via PUT/DELETE — same `cardId` can appear with different `cardCategory` values across MAINBOARD / SIDEBOARD / MAYBE_BOARD.

### `FavoriteEntity` (MongoDB collection: `deck_favorites`)

```
id, userId (user_id), deckId (deck_id), favoritedAt (favorited_at)
```

One document per favorite, since Ixian-Works/dracolich-mtg-deck-builder-api#32. A document rather than
an entry in a per-player list because:

- a unique index on (`user_id`, `deck_id`) makes favoriting twice one favorite, even when two requests race;
- an index on (`user_id`, `favorited_at`) lists a player's favorites newest first;
- an index on (`deck_id`, `favorited_at`) lets favorites be counted by period, as popular-this-week
  (Ixian-Works/dracolich-mtg-deck-builder-api#31) needs, with a plain aggregation.

`FavoriteStoreMigration` creates the three indexes at startup. It also moves anything left in the old
`favorites` collection, one document per player with a `deckIds` set. Those favorites get the
migration's time, so they sort together after anything newer. Favorites of one's own deck, and of
a deck that no longer exists, are dropped, and every deck it touched gets `favorites_count` set to its number of favorites. It can be
interrupted and run again. Deck-side `favoritesCount` is the denormalized counter for popular-deck
queries.

### `AiCacheEntity` (embedded on `DeckEntity`)

```
suggestResult (DeckAiResultDto), suggestAt (Instant)
analyzeResult (DeckAiResultDto), analyzeAt (Instant)
```

Stores the full structured AI response so cache hits skip the AI call entirely. Validity check: `audit.lastModified <= cachedAt`.

## Format Rules Engine

`FormatRuleSet` interface + 3 concrete impls + registry, and `LegalityRules` for every format:

| Class | Format(s) | Rules enforced |
|---|---|---|
| `CommanderRuleSet` | `COMMANDER`, `DUEL`, `PRE_DH`, `PAUPER_COMMANDER`, `BRAWL`, `HISTORIC_BRAWL` (100 cards); `STANDARD_BRAWL`, `OATHBREAKER` (60) | the exact size counting the commanders, 1-2 commanders (Partner/Background), singleton across the commanders and the mainboard (basics and the card's own limit excepted), color identity ⊆ commander |
| `SixtyCardFormatRuleSet` | `STANDARD`, `PIONEER`, `MODERN`, `LEGACY`, `VINTAGE`, `PAUPER`, `PENNY`, `HISTORIC`, `ALCHEMY`, `EXPLORER`, `TIMELESS`, `OLDSCHOOL`, `PREMODERN`, `FUTURE` | no commander allowed, mainboard ≥60, sideboard ≤15, ≤4 of each card across mainboard+sideboard (basics and the card's own limit excepted) |
| `SingletonFormatRuleSet` | `GLADIATOR` | exactly 100 cards, singleton (basics and the card's own limit excepted), no commander |
| `LegalityRules` | all | no `banned` or `not_legal` card, at most one copy of a `restricted` one; in `DUEL` a `restricted` card is banned as the commander and allowed in the deck |
| `CommanderPairRules` | `COMMANDER` | each commander can be one (`commander_not_allowed`), and two can be so together (`commander_pair`) |

**A card's own limit on copies** is snapshotted from the library's `any_number_in_deck` (Relentless Rats) and
`max_in_deck` (Seven Dwarves, seven) when the card is added, and `DeckCards.copyLimit` reads it. Copies are
counted per card name across the boards that are part of the deck (`DeckCards.copiesByCard`). An entry
saved before the limit was snapshotted is judged by the format's own limit until the card is added again.

`FormatRuleSetRegistry` is a `@Component` with an `EnumMap` lookup. Its switch has no default, so a format
added to the library's enum doesn't compile until it has its rules.

**Legality** comes from the library's `legalities` at validation time, in one collection call per hundred
cards, and is never stored on the deck, since a ban announcement would make a stored copy wrong. It is as
current as the library's last import (Ixian-Works/dracolich-mtg-library-api#13). Pauper's "commons only"
is part of it. A card the library has no answer for is never called illegal: one `legality_unknown`
**warning** says what wasn't checked, and the deck can still be valid. That is also the answer when the
library can't be reached.

The warning carries `unchecked`, for the app to word it (it never prints a service's sentence):
`{all, count, card_names, reason}`. `count` is different cards, not copies. `reason` is
`FORMAT_HAS_NO_DATA` (permanent, until an import brings some), `CARDS_HAVE_NO_DATA` (these cards, in a
format others have data for) or `LIBRARY_UNAVAILABLE` (passing). A warning is never counted as a problem.

- Scryfall has no `EXPLORER` or `HISTORIC_BRAWL`, so those two answer with the warning. `STANDARD_BRAWL`,
  `PAUPER_COMMANDER` and `PRE_DH` do so until a library of 1.8.2 or later has had a full sync.

**Commanders** are judged with the library's `can_be_commander` and `pairings`, read when the deck is checked
and not kept on it, so a deck saved before they existed is judged too. A Background is allowed only beside a
commander that chooses one. A card imported before the fields existed, one the library doesn't have and a
library that can't be reached break no rule and give no warning of their own. Only `COMMANDER`: the library
works the fields out for that format alone.

**Not enforced**: Companion, a colorless Brawl commander's basic lands, Pauper Commander's commander (it isn't
checked for legality at all), that Oathbreaker's two are a planeswalker and a signature spell, and which
commanders the formats other than `COMMANDER` allow.

## Stats Calculator

`DeckStatsCalculator` is a pure-static helper. Every number below counts **the main deck and the
commanders**; an entry with no board counts as main deck. The sideboard is reported apart, in
`sideboard` (`card_count`, `land_count`, `mana_curve`, `type_breakdown`), which is absent when the
deck has none. The maybe board is never counted (Ixian-Works/dracolich-mtg-deck-builder-api#27).

- `cardCount`, `landCount`
- `manaCurve` (TreeMap<Integer, Integer>, non-lands only, bucketed by `cmc.intValue()`)
- `colorPie` (Map<Color, Double>, normalized 3-decimal percentages, lands and colorless excluded)
- `typeBreakdown` (Map<String, Integer>, a card with multiple types counts in each)
- `averageCmc` (mean of non-land CMCs, weighted, 2-decimal)
- `warnings` (deterministic — low/high land ratio, high average CMC)

Used by `/decks/{id}/stats`, `/decks/validate`, `/decks/import/validate`, AND the AI bridge (stats injected into prompts). The prompt says the numbers are the main deck's and, when there is a sideboard, says it isn't counted in them; the deck list sent to ai-api leaves out the maybe board.

## Deck Text Parser / Exporter

`core/text/DeckTextParser` reads a pasted list line by line; `DeckTextExporter` writes one. What the
parser accepts (Ixian-Works/dracolich-mtg-deck-builder-api#30), with an example of each:

| Form | Example | Read as |
|---|---|---|
| Count and name | `4 Lightning Bolt` | 4 copies on the current board |
| Count with an x | `4x Lightning Bolt`, `4 x Lightning Bolt` | 4 copies |
| A name alone | `Sol Ring` | 1 copy |
| Set, number, foil after the name | `4 Lightning Bolt (M21) 162`, `1 Sol Ring *F*` | The name only |
| A split card | `1 Fire // Ice`, `Fire // Ice` | A card, not a heading |
| Sideboard prefix | `SB: 2 Negate` | 2 copies in the sideboard, whatever the heading; the heading stays |
| Main deck heading | `Deck`, `Main`, `Mainboard`, `Main deck`, `// Deck` | Later cards go in the main deck |
| Other board headings | `Commander`, `Sideboard`, `Side`, `Maybeboard`, `Maybe`, `// Outside the Game` | Later cards go there |
| Any heading's decoration | `sideboard:`, `Deck (60)`, `Main [60]`, `//Sideboard` | Case, `//`, a trailing colon and a bracketed count don't matter |

A line with a count is always a card, so `1 Commander` is a card; for a line with no count a heading
word wins. Blank lines are skipped and still counted in line numbers.

Reason codes (`ImportLineReason`), for a line not read as a card or a board heading:

| Code | When | Example |
|---|---|---|
| `NOT_A_CARD_LINE` | No card name in it | `4`, `SB:`, `***` |
| `COUNT_NOT_VALID` | A count of 0, or too large | `0 Lightning Bolt` |
| `NO_SUCH_CARD` | A card line whose name the library doesn't have (`/import/check` only, with `name_as_read`) | `1 Not A Card` |
| `UNKNOWN_HEADING` | A heading that names no board; it changes nothing | `Companion`, `About`, `Name My deck`, `Lands (36)`, any other `// …` line |
| `LINE_TOO_LONG` | Longer than 200 characters; not read at all | |

**Limits.** Pasted text over 20,000 characters is refused before it's read, on every paste
endpoint (400, DMD050), and a line over 200 characters is `LINE_TOO_LONG` before any pattern is
tried on it (`DeckTextParser.MAX_TEXT_LENGTH`, `MAX_LINE_LENGTH`). Either holds any real list. The
parser's patterns are written so no two neighbouring parts match the same character, and headings
and name suffixes are read by plain string code, so a line is read in one pass.

`/import/check` reports every line this way and never refuses. Its only refusal is the size limit. `/import` and `/import/validate` stay
strict: any line with a reason other than `UNKNOWN_HEADING`, or a name the library doesn't have, fails
the whole list with 422 and DMD035, one error per line. The app creates a pasted deck through
`POST /decks` with the ids the check returned, or adds to one through `/{id}/cards/batch`.

The exporter writes the main deck with no heading, then `// Commander`, `// Sideboard` and
`// Maybeboard`, which the parser reads back as the same list. Whether other products accept that
text, or what exactly they export, nobody has tried yet.

DFC name resolution flows through mtg-library-api.

## AI Bridge

deck-builder-api owns the public AI endpoints; ai-api is treated as internal infrastructure and is
never called by the frontend. Deck stats are computed here (`DeckStatsCalculator`) and injected into
the prompt, which is why ai-api no longer has a `DeckAnalysisTool`. The same block names the
commander or commanders.

Suggest and analyze both open an `ANALYSIS` session, with the whole deck in `deck_list`: the
commanders first, each with `is_commander=true`, then every other card. ai-api reads the commander
and the colour identity from that flag. A `BUILD` session is never used: ai-api refuses one without
a commander name, and keeps only the commander of one. ai-api takes the first flagged card as the
commander, so for partners it knows one and the colour identity of that one.

**Every call to ai-api carries the calling player's own access token.** `CallerTokenFilter` puts it in the
request's reactive context and `CallerToken.forward()` puts it on the call. Without one there is no call.
ai-api refuses callers without it from Ixian-Works/dracolich-ai-api#22 on, and ignored it before, so
**release this service first and ai-api after it**.

ai-api's failures have their own codes and are never reported as library errors
(`DracolichAiClient`, `integration/helpers/ErrorUtil`):

| ai-api answers | deck-builder answers | Errors |
|---|---|---|
| 422 (the model declined) | 422 | `DMD040`, then ai-api's own (`DMD037`) |
| 429 (rate limited) | 429 | `DMD040`, then ai-api's own (`DMD038`) |
| 401 (the token expired while the assistant worked) | 401 | `DMD040`, then ai-api's own if it sent any |
| any other 4xx | 502, because the request was deck-builder's and not the caller's | `DMD040`, then ai-api's own |
| 5xx, or a body that is not an envelope | 503 | `DMD041`, then ai-api's own if it sent any (`DMD039`) |

`DeckAiServiceImplTest` covers all of this against `StubAiApi`, a stand-in for ai-api over real
HTTP.

For the structured-response shape and tool architecture see `dracolich-ai-api/CLAUDE.md`; for the
cross-repo picture see the workspace `CLAUDE.md` at `~/Dev/Dracolich/CLAUDE.md`.

## Repository — `DeckCustomRepository` queries

Hand-rolled `ReactiveMongoTemplate` queries that go beyond `ReactiveMongoRepository` derived methods:

| Method | Used by |
|---|---|
| `findUserDecksByFilters(userId, format, status, visibility, page, size)` | `GET /decks` (caller's own list) |
| `findPopularPublicDecks(format, page, size)` | `GET /decks/popular` |
| `findLatestPublicDecks(format, page, size)` | `GET /decks/latest` |
| `findPublicDecksByUserId(userId, format, page, size)` | `GET /users/{userId}/decks` |
| `findPublicDecksByIds(deckIds, page, size)` | Public decks among a set of ids, newest change first |
| `findPublicDecksInOrder(orderedIds, page, size)` | `GET /users/{userId}/favorites`: the public decks among the ids, in the given order (newest favorite first), skipping the rest |

Shared `paginated(criteria, page, size, sort)` helper does the count + find + `PageImpl` assembly.

## Error Codes

| Code | Meaning |
|------|---------|
| DMD030 | MTG Library lookup failed |
| DMD031 | MTG Library request rejected |
| DMD032 | MTG Library API unavailable |
| DMD033 | Generic not-found (deck, card) |
| DMD034 | User not authorized to perform this action |
| DMD035 | Deck import failed (per-line errors in response, returns 422) |
| DMD036 | Deck already claimed (returns 409) |
| DMD044 | Invalid deck change, such as a count below 1 or more than two commanders (returns 400) |
| DMD048 | The deck was changed by other requests three times in a row during an edit (returns 409) |
| DMD049 | Favoriting one's own deck (returns 400) |
| DMD050 | Pasted deck text longer than 20,000 characters (returns 400) |
| DMD040 | ai-api rejected the request (401, 422 and 429 pass through; any other 4xx returns 502) |
| DMD041 | ai-api unavailable (returns 503) |
| DMD042 | The deck has no cards to send to the AI (returns 422) |

DMD037 to DMD039 belong to ai-api.

Two `ErrorUtil` classes split by module concerns:
- `core/helpers/ErrorUtil` — `notFound`, `unauthorized`, `internalServerError`, `importFailed`, `deckAlreadyClaimed`, `emptyDeck` + `ImportFailure` record
- `integration/helpers/ErrorUtil` — `libraryNotFound`, `libraryClientError`, `libraryUnavailable`, `aiRejected`, `aiUnavailable`

## Required Properties

What `application.yml` actually contains:

```yaml
spring:
  webflux:
    base-path: dracolich/mtg-deck-builder/api/v0/
  mongodb:
    database: ${MONGODB_DATABASE}
    uri: ${MONGODB_URI}

server:
  port: ${PORT:8080}          # actuator is separate, on 7980

dracolich:
  cookie:
    secret: ${ANON_COOKIE_SECRET}     # >= 32 chars
    lifetime: PT24H
    secure: false                      # true in prod
  jwt:
    public-key: ${DRACOLICH_JWT_PUBLIC_KEY:classpath:keys/ec-public.pem}
```

**Deliberately absent from `application.yml`** but required by `MtgLibraryConfig` / `AiApiConfig`:

```yaml
dracolich:
  mtg-library:
    api:
      base-url: <mtg-library-api base>
  ai:
    api:
      base-url: <ai-api base>
```

These are environment-specific, so they are defined per environment in the Helm charts rather than
defaulted here — that way no environment can silently pick up a hardcoded repo value. Supply them
from your environment when running locally. **Don't add defaults to `application.yml`** to make the
clone self-starting; the missing values are the point.

## Required Dependency Versions

Current pins in `pom.xml`:

```xml
<dracolich.forge.version>8.1.4</dracolich.forge.version>     <!-- >=8.1.4 for failures that read back as failures, and DMD055 -->
<dracolich.mtg-library.version>1.12.1</dracolich.mtg-library.version>
<dracolich.ai-api.version>1.2.0</dracolich.ai-api.version>   <!-- >=1.1.0 for IssueDto + topic on CardSuggestionDto -->
```

## Phase 3 Status — Feature Complete

All originally-scoped Phase 3 endpoints have shipped. Outstanding work is hardening / deferred items only:

| Item | Priority | Notes |
|------|----------|-------|
| Username-based public profile URLs | LOW | Currently `/users/{userId}/...`. Add when public-profile UI lands. |
| Test coverage | MEDIUM | 0% — pure-logic classes (`FormatRuleSet` impls, `DeckStatsCalculator`, `DeckTextParser`) are highest-value targets |
| `application-prod.yml` | DEFERRED | Helm/ArgoCD phase (Azure AKS) |
| Rate limiting | DEFERRED | Spring Cloud Gateway phase |
| Banned-list validation | DEFERRED | Would need per-card legality lookups |
| ai-api auth | IN PROGRESS | This service forwards the player's token. ai-api checks it from Ixian-Works/dracolich-ai-api#22 on; the `NetworkPolicy` waits with the cluster work (Ixian-Works/dracolich-ai-api#15). |

## Implementation Notes

- `audit.lastModified` is bumped via `touchLastModified()` after any composition or metadata change. PUT metadata bumps it always (simpler than per-field detection); PUT card bumps on count change; claim does NOT bump (composition unchanged, AI cache stays valid).
- `canAccess()` in `DeckServiceImpl` is hand-rolled (predates `OwnershipResolver` from forge). Could be unified.
- `MAYBE_BOARD` enum value uses underscore form. The text format uses `// Maybeboard` (no underscore) — the parser maps both.
- Reactor + Netty: blocking on event loop is the recurring trap. All tool methods that buffer must `.subscribeOn(Schedulers.boundedElastic())` or run inside `Mono.fromCallable` — `.toFuture().join()` blocks whichever thread calls `.join()`.
- Spring AI's `ChatClient` is a singleton in `AnthropicConfig` — re-registering tools per-call accumulates duplicates and crashes with "Multiple tools with the same name."
- `DmdResponseWrapper` (forge) skips wrapping for endpoints that produce `text/event-stream` or `application/x-ndjson`. SSE flux passes through unbuffered.
