# Three-Kid Family Challenge

A Spring Boot application for the PinkRoccade "Three-Kid Family Challenge". People are posted one at a time,
and every answer lists everybody we know who has a partner and exactly three children with that partner,
of whom at least one is under 18. People can also be deleted, after which they are ignored forever.

## Status: proof of concept

This application is a proof of concept (PoC). Its purpose is to show the customer how the solution can work. It is not
ready for production use.

The case does not describe everything, so we had to make assumptions. We kept them simple on purpose, so that the PoC
stays small and easy to understand. They are listed in "Assumptions" below. At the next meeting with the customer we
will clarify the requirements and check each assumption. Where the real requirement is different, we will change the
application.

## Time spent

I spent a little over 3 hours on the assignment in total.

## AI assistance

I used Claude (Claude Code, an AI coding assistant) while working on this assignment, for the code, the tests and the
documentation. The assumptions and the design choices are mine: I decided them and directed the work in small steps.
Commits that were made with its help carry a `Co-Authored-By: Claude` line.

## Running it

You need a JDK 25 (the Gradle toolchain is set to 25). Use `gradlew.bat` on Windows.

```
./gradlew bootRun     # starts the application on http://localhost:8080
./gradlew test        # unit and integration tests, about 25 seconds
./gradlew loadTest    # load test that prints throughput and latency, see "Performance"
```

## API

Both endpoints live at `/api/v1/people`. A person looks like this; only `id` is mandatory:

```json
{
  "id": 1,
  "name": "Ada",
  "birthDate": "1985-03-02",
  "parent1": { "id": 7 },
  "parent2": { "id": 8 },
  "partner": { "id": 2 },
  "children": [{ "id": 11 }, { "id": 12 }, { "id": 13 }]
}
```

### `POST /api/v1/people`

Stores one person, then answers with everybody who matches the pattern, not only the person that was just posted.

| Status | When | Body |
|--------|------|------|
| `200` | at least one person matches | the matching people, ordered by id, with everything we know about them: fields we do not know are `null` |
| `444` | nobody matches | none |
| `400` | there is no `id`, a referenced person has no `id`, a person is their own partner, parent or child, or the JSON cannot be read | problem detail with a `detail` |
| `409` | the person contradicts a relation that is stored already, see "Assumptions" | problem detail, for instance `Person 3 cannot have partner 2: person 2 already has partner 1`; nothing was stored |

### `DELETE /api/v1/people`

The body is a bare list of ids, for example `[17, 99, 2137]`. Those people are deleted and their ids are remembered
forever, see "Deleting".

| Status | When |
|--------|------|
| `204` | always for a list of ids, also for ids we never received and for an empty list |
| `400` | the body is not a list of numbers, or contains `null` |

```
curl -X POST   localhost:8080/api/v1/people -H 'Content-Type: application/json' -d '{"id": 1, "partner": {"id": 2}}'
curl -X DELETE localhost:8080/api/v1/people -H 'Content-Type: application/json' -d '[17, 99, 2137]'
```

## What matches

A person matches when:

1. they have a partner;
2. they have exactly three children;
3. all three children are known to us, and every one of them has that partner as a parent (`parent1` or `parent2`);
4. at least one of the children is under 18 today.

Under 18 means that the 18th birthday is after today, in the time zone of the server. A child whose birth date we do
not know is not under 18. A birth date in the future is under 18. A child who turns 18 today is no longer under 18.
Both partners of a family match when both of them list the partner and the three children.

## Assumptions

These are the choices we made for the proof of concept, where the case does not say what to do. None of them is final:
each one is a question for the customer, to be answered at the next meeting.

- **Storage is in memory.** There is no database. The one exception is the ignore list of deleted ids, see "Deleting".
- **Integrity is enforced by rejecting.** A post that contradicts what is stored is rejected with `409`. Only a
  contradiction counts: a relation that is stored already and a different one that is posted. A relation that is
  missing is not a contradiction. This applies to parent and child, and to partners.
- **Any field may be missing or `null`, except `id`.**
- **There are no sanity checks on values.** A child may be born before its parent, birth dates may be in the future,
  names may contain digits. The relations do have to make sense on their own: a person cannot be their own partner,
  parent or child, which is rejected with `400` whatever is stored.
- **Posting a person who exists already, merges.** Fields that are present replace the stored value; fields that are
  missing or `null` keep it.
- **A referenced person only contributes its `id`.** Everything else inside `parent1`, `parent2`, `partner` and
  `children` is ignored, as are properties that are not part of the API.

These are the interpretations that were needed on top of that:

- **`parent1` and `parent2` are an unordered pair.** A person has at most two parents, and the same two in the other
  order is no contradiction.
- **A partner relation goes both ways.** Person P naming Q as partner is rejected when Q already names somebody else,
  and when somebody else already names P.
- **Posted children replace the stored list** instead of being added to it. An empty list counts as missing, so a list
  of children can be replaced but never cleared. A child that is dropped from the list keeps its reference to the
  parent, see "Limitations".
- **Placeholders.** Everybody a posted person refers to is stored too, as a placeholder with only an id when we did not
  know them, and gets a reference back: a partner gets the partner, a parent gets the child, a child gets the parent,
  without ever replacing something that is known. So a partner who never posts is found and shown with what the
  others tell about them (`name` and `birthDate` are `null`). Placeholders are people like any other: they are returned
  and can match. A rejected post leaves no placeholders behind.
- **A parent who lists a child stays a parent** when that child posts only its other parent.

### Deleting

Deleted people behave as if they were never posted, and keep doing so:

- A post of a deleted person is ignored (the answer is as if it was not made), and so is every reference to a deleted
  person in other posts: no placeholder is made for it. A list of children that has only deleted people in it counts as
  missing.
- Whoever already refers to a deleted person loses that reference: as partner, as child in a list, and as parent.
  Otherwise a family would keep matching with a partner who is gone.
- Ids of people we never received can be deleted as well, and are ignored from then on.
- **The ignore list is persisted** in `data/ignored-ids.txt` (setting `tkf.ignore-list.file`), so it survives a
  restart, while the people themselves do not. This is the only thing that is not only in
  memory.

## Design

There are two layers: a controller layer that translates HTTP and a domain layer with the rules.

```
controller/
  PersonController        POST and DELETE, 409 for an integrity violation
  PersonDto               the JSON of the case, for requests and responses
domain/
  Person                  an immutable record: ids only, merging, "with" methods for the references
  PersonStore             all people by id, three indexes, save and delete
  IntegrityChecker        the contradictions of a person with the stored people, throws IntegrityViolationException
  ReferenceIndex          "who lists / names this person as child, partner, parent?"
  ThreeKidFamilyFinder    keeps the people who match up to date
  IgnoreList              the ids of deleted people, in memory and in a file
TkfApplication, TkfConfiguration   start-up and the Clock and IgnoreList beans
```

What happens at a `POST`: `PersonDto` becomes a `Person` (a missing id is a 400). `PersonStore.save`, under its lock,
ignores the post when the person was deleted, strips references to deleted people, merges with what is stored, lets
`IntegrityChecker` reject contradictions, stores the person and the references back, and tells the finder what changed.
The controller then asks the finder for the matching people and returns them.

Some choices that are worth knowing about:

- **API and domain are separate classes.** `Person` has no JSON in it and only holds ids, because related people may
  not have been received yet. `PersonDto` owns the shape of the JSON; a test makes sure that it writes exactly the
  fields of the case and nothing a getter might add.
- **`save` is all or nothing.** The checks and the storing happen in one `synchronized` step, so simultaneous posts can
  neither lose data nor slip past the checks. A rejected post changes nothing and tells nobody.
- **Everything that changes a person goes through two methods of `PersonStore`**, `put` and `remove`, which also keep
  the indexes right.
- **`Clock` is a bean**, so that tests can set the day.
- **There are no dependencies** beyond `spring-boot-starter-webmvc` and the test starters.

## Performance

A post should not cost more when more people are stored, and the case warns about a scan of all people per post. The
first version did exactly that, so it was measured and improved. The numbers below are for 10,000 families (about
38,000 posts in shuffled order), 16 concurrent clients, on a 16-core Windows machine with JDK 25,
with clients and server in the same JVM, so they say more about the proportions than about absolute speed.

| Step | Total time | Throughput | p50 | p99 |
|------|-----------:|-----------:|----:|----:|
| First version: scan all people to check for integrity and again to find the matches | 142.8 s | 267 req/s | 62 ms | 131 ms |
| Indexes: who lists a person as child, who names them as partner | 17.9 s | 2,129 req/s | | 19.5 ms |
| The matching people are kept up to date, not searched | 7.9 s | 4,844 req/s | 2.3 ms | 12.2 ms |

How it works now:

- **Indexes.** `PersonStore` keeps `ReferenceIndex` objects that answer "who lists this person as child / names them as
  partner or parent?" directly, so a post costs the same with 10 or 100,000 people stored.
- **Incremental matching.** Whether a person matches only depends on that person and their children. After a save,
  `ThreeKidFamilyFinder` checks only the people who changed and the people who list them as a child. Because "under 18"
  depends on the date, everybody is checked again the first time after midnight.
- **Snapshots.** The finder publishes the matching people as one immutable list per change, so a request never sees half
  of what one save did, and asking costs no work at all.
- **Deleting does not slow posting down.** Asking whether an id is ignored only looks in memory. A `DELETE` appends to
  the file once for all its ids and waits until it is on disk: about 1.7 ms for one id against 1.0 ms for a post on the
  development machine.

Current numbers, with more families that have exactly three children, and with a store that is three times
bigger:

| Scenario | Posts | Total time | Throughput | p50 | p99 | Average answer |
|----------|------:|-----------:|-----------:|----:|----:|---------------:|
| 10,000 families, 2% match | 38,068 | 7.8 s | 4,855 req/s | 2.5 ms | 10.9 ms | 50 KB |
| 10,000 families, 15% match | 39,562 | 15.1 s | 2,617 req/s | 5.3 ms | 14.7 ms | 194 KB |
| 30,000 families, 2% match | 114,074 | 30.3 s | 3,759 req/s | 3.9 ms | 11.8 ms | 159 KB |

The latency does not grow with the number of stored people. What is left is the size of the answer: the case wants
**all** matching people with every post, so a post costs roughly as much as the answer is long. Caching the JSON of the
answer was tried and did not help (38% of the lookups missed, because the matching people change all the time while
families are still being completed) and was reverted. Compression or cached JSON per person would be the next things
to try.

To measure yourself:

```
./gradlew loadTest -Dload.families=10000 -Dload.clients=16 -Dload.threeKidShare=0.02
./gradlew loadTest -Pprofile      # also records build/load.jfr, to look at with JDK Mission Control or `jfr`
```

The load test starts the application, posts shuffled families from concurrent clients, prints throughput and latency
overall and per tenth of the run (a growing number would mean that the cost grows with the store), and at the end
checks that the people who match are exactly the ones its generator expects.

## Tests

`./gradlew test` runs everything except the load test.

- **Unit tests** for the domain classes; the integrity checks and the indexes are tested through `PersonStore`. Two of
  them compare the indexes and the finder against a slow but obvious full scan, over thousands of random posts that
  include posts that contradict each other, and for the indexes also random deletes.
- **Controller tests** with the domain mocked: what is sent, what is replied.
- **Integration tests** that start the whole application on a random port and use real HTTP. They cover the flows of
  the case from the outside: no match until a family is complete, any order of posting, partners that never post,
  merging, a fourth child, rejected posts that store nothing, deleting, bad requests, and many families posted at once.
  Every test gets its own application and its own ignore list file.
- **A restart test** stops the application and starts a new one on the same ignore list file.
- **The load test**, see above.

The tests were also checked by breaking the code on purpose (no integrity check, no locking, forgetting the file) and
seeing that they fail.

## Limitations

- This is a proof of concept, see "Status: proof of concept". The assumptions are not confirmed by the customer yet.
- **A shorter list of children does not repair the other side.** Posting a person with fewer children replaces the
  stored list, but a child that is dropped keeps naming that person as a parent. The two records then disagree, and
  nothing repairs that: a partner who still lists all three children keeps matching, because all three still name
  the other partner as a parent, even though that parent's own list has two children now. We only add references
  to the other side, we do not take them away. Whether a dropped child should lose its parent, or the post should be
  rejected, is a question for the customer.
- The people are lost when the application stops. Only the ignore list is kept, as one line per deleted id; it is read
  completely at start-up and never shrinks.
- It is one instance. Saves are serialized by one lock, which showed up as about 0.5% of the CPU time in a profile.
- The size of an answer grows with the number of matches, see "Performance".
- "Today" is the date in the time zone of the server.
