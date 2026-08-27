# Reel Paths

A movie & actor collaboration graph, explorable through a small web app.
Search an actor, browse their filmography and genre-matched recommendations,
find the shortest chain of shared films between any two actors, and see who
the most-connected people in the graph are.

Built for the Wexa AI CognoDB take-home assignment. Backend: Java 17 +
Spring Boot, talking to **CognoDB** through the official Neo4j Java driver.
Frontend: a single static page (vanilla HTML/CSS/JS) served by the same app.

**[Live demo →](#)** · **[Screen recording →](#)**

> The dataset (actors, films, directors) is entirely fictional — invented for
> this assignment so the graph has real, explorable structure without
> depending on any licensed filmography data.

---

## Contents

- [Why a graph database?](#why-a-graph-database)
- [Data model](#data-model)
- [Screenshots](#screenshots)
- [Project structure](#project-structure)
- [Running it locally](#running-it-locally)
- [Deploying](#deploying-for-the-hosted-demo-link)
- [The main queries](#the-main-queries)
- [A note on AI assistance](#a-note-on-ai-assistance)

---

## Why a graph database?

The interesting questions in this domain are all about **paths and
proximity between people**, not row lookups:

- *"What's the shortest chain of shared films connecting two actors who've
  never worked together?"* — a variable-length, unbounded-depth traversal.
  In SQL this needs a recursive CTE, and you don't know how many `JOIN`s
  deep the answer is until you've found it. In Cypher it's one
  `shortestPath()` pattern.
- *"Who should this actor work with next?"* — actors who share a genre,
  have **never** directly co-starred, but are **one bridge actor away**
  through a mutual collaborator. That's three different relationship hops
  (genre overlap, a negative existence check across a bridge table, and a
  second bridge-table self-join for mutual connections) combined in a
  single pass. In a relational schema that's a `movies` / `movie_cast` /
  `movie_genres` junction-table maze with a correlated `NOT EXISTS`
  subquery and a self-join — technically possible, but the query plan
  degrades fast as the graph grows, and the SQL stops reading anything
  like the question being asked.
- *"Who are the hub actors?"* — ranking by *distinct co-star count* means
  counting neighbors-of-neighbors, which is native to a graph
  (`(a)-[:ACTED_IN]->()<-[:ACTED_IN]-(b)`) and a multi-join aggregation
  in SQL.

None of this is contrived to favor a graph database — it's the natural
shape of "who is connected to whom, and how." A relational schema *can*
model actors and films fine (that part's just a join table), but the
moment the question becomes "how far apart" or "through whom" rather than
"which rows match," the graph model and Cypher's pattern-matching stop
fighting the question and start answering it directly.

---

## Data model

```
(:Actor {name, bornYear, country})
(:Movie {title, year, tagline})
(:Genre {name})
(:Director {name})

(:Actor)    -[:ACTED_IN]->  (:Movie)
(:Director) -[:DIRECTED]->  (:Movie)
(:Movie)    -[:IN_GENRE]->  (:Genre)
```

```mermaid
graph LR
    A[Actor] -- ACTED_IN --> M[Movie]
    D[Director] -- DIRECTED --> M
    M -- IN_GENRE --> G[Genre]
```

Two actors are "connected" whenever a path of `ACTED_IN` edges links them
through one or more `Movie` nodes — that's the core relationship the whole
app is built around.

Seed dataset: 24 actors, 16 films, 6 genres, 10 directors — small enough to
sit comfortably inside the free CognoDB (c0) tier, structured with a couple
of hub actors, a few long collaboration chains with no direct link, and
genre overlap without direct co-starring, so every feature in the app has
something real to show.

---

## Screenshots

| Search | Path Finder |
|---|---|
| ![Search an actor and see their filmography](images/Search.png) | ![Shortest collaboration path between two actors](images/Path%20Finder.png) |

| Most Connected | CognoDB instance |
|---|---|
| ![Hub actor leaderboard by co-star count](images/Most%20Connected.png) | ![CognoDB Cloud console showing the running instance](images/CognoDB.png) |

---

## Project structure

```
movie-graph-app/
├── pom.xml
├── .env.example
├── images/                        # Screenshots used above
├── src/main/java/com/wexa/moviegraph/
│   ├── MovieGraphApplication.java
│   ├── config/
│   │   ├── Neo4jConfig.java       # Driver bean, connects to CognoDB via bolt+s
│   │   └── DataSeeder.java        # Optional startup seeding
│   ├── controller/                # REST endpoints (thin — no Cypher here)
│   ├── service/GraphService.java  # Every Cypher query, parameterised
│   ├── model/Dtos.java            # Response shapes
│   └── exception/                 # 404 / 503 translation
└── src/main/resources/
    ├── application.properties
    ├── data/seed.cypher           # Idempotent seed script (MERGE-based)
    └── static/                    # index.html, css/style.css, js/app.js
```

---

## Running it locally

### 1. Set up CognoDB Cloud

1. Sign up at [console.cognodb.com/signup](https://console.cognodb.com/signup)
   — free tier, no credit card.
2. Create a free (**c0**) instance and pick a region. Provisioning takes
   under a minute.
3. Copy the connection URI (`bolt+s://<instance-id>.databases.cognodb.cloud`)
   and the generated password for the `cognodb` user — **the password is
   shown once**, so save it immediately.

### 2. Configure the app

```bash
cp .env.example .env
# then edit .env with your COGNODB_URI and COGNODB_PASSWORD
```

The app reads `COGNODB_URI`, `COGNODB_USERNAME`, `COGNODB_PASSWORD` and
`SEED_ON_STARTUP` from environment variables only — nothing is hard-coded,
and `.env` is git-ignored.

### 3. Load the seed data

Easiest: export the variables from `.env` and start the app with
`SEED_ON_STARTUP=true` (the default in `.env.example`) — it loads
`src/main/resources/data/seed.cypher` automatically on first boot and skips
it on later restarts once the graph has data.

Alternative: open the Neo4j Browser (or `cypher-shell`) against your
CognoDB instance and paste the contents of
`src/main/resources/data/seed.cypher` directly — it's plain, idempotent
Cypher (`MERGE` throughout), so running it more than once is harmless.

### 4. Run it

```bash
export $(cat .env | xargs)   # or otherwise export the variables in .env
./mvnw spring-boot:run
```

Then open **http://localhost:8080**.

If CognoDB is unreachable (wrong password, instance paused, no network),
the app still starts — the UI shows a "can't reach the database" banner
instead of a stack trace, and every API call returns a clean `503` with a
JSON error body rather than crashing the server.

---

## Deploying (for the hosted demo link)

Any host that runs a Java 17 process works (Render, Railway, Fly.io,
Heroku, etc.):

```bash
./mvnw clean package
java -jar target/movie-graph-app-1.0.0.jar
```

Set the same four environment variables (`COGNODB_URI`, `COGNODB_USERNAME`,
`COGNODB_PASSWORD`, `SEED_ON_STARTUP`) in the host's config. CognoDB Cloud
is reachable over the public internet, so no special networking is
required.

---

## The main queries

All queries live in `GraphService.java`, are parameterised through the
Neo4j driver (no string concatenation), and run inside explicit read
transactions.

**Shortest collaboration path** — multi-hop traversal (`GET /api/path`)

```cypher
MATCH (a:Actor {name: $from}), (b:Actor {name: $to})
MATCH path = shortestPath((a)-[:ACTED_IN*..10]-(b))
RETURN path
```

Walks outward from both actors simultaneously and returns the shortest
alternating actor → movie → actor → … chain between them, however many
hops that takes.

**Recommendations** — 2+ hop, relationally awkward
(`GET /api/actors/{name}/recommendations`)

```cypher
MATCH (target:Actor {name: $name})-[:ACTED_IN]->(:Movie)-[:IN_GENRE]->(g:Genre)
WITH target, collect(DISTINCT g) AS targetGenres
MATCH (candidate:Actor)-[:ACTED_IN]->(:Movie)-[:IN_GENRE]->(g2:Genre)
WHERE candidate <> target AND g2 IN targetGenres
  AND NOT EXISTS {
        MATCH (target)-[:ACTED_IN]->(:Movie)<-[:ACTED_IN]-(candidate)
  }
WITH target, candidate, collect(DISTINCT g2.name) AS sharedGenres
OPTIONAL MATCH (target)-[:ACTED_IN]->(:Movie)<-[:ACTED_IN]-(mutual:Actor)-[:ACTED_IN]->(:Movie)<-[:ACTED_IN]-(candidate)
WHERE mutual <> target AND mutual <> candidate
WITH candidate, sharedGenres, collect(DISTINCT mutual.name) AS mutuals
RETURN candidate.name AS name, sharedGenres, size(sharedGenres) AS sharedCount,
       mutuals[0..3] AS mutualSample
ORDER BY sharedCount DESC, size(mutuals) DESC
LIMIT $limit
```

Finds actors who share genres with the target but have never directly
co-starred with them, ranked by genre overlap and by how many mutual
co-stars would bridge them.

**Hub leaderboard** (`GET /api/hubs`)

```cypher
MATCH (a:Actor)
OPTIONAL MATCH (a)-[:ACTED_IN]->(:Movie)<-[:ACTED_IN]-(co:Actor)
WHERE co <> a
RETURN a.name AS name, count(DISTINCT co) AS collaboratorCount
ORDER BY collaboratorCount DESC
```

Ranks actors by distinct co-star count — the most-connected people in the
graph, computed by counting neighbors-of-neighbors.

### API reference

| Endpoint | Description |
|---|---|
| `GET /api/actors/search?q=&limit=` | Search actors by (partial, case-insensitive) name |
| `GET /api/actors/{name}` | Actor profile, filmography, and genres |
| `GET /api/movies/{title}` | Movie detail: cast, genres, director |
| `GET /api/path?from=&to=` | Shortest collaboration path between two actors |
| `GET /api/actors/{name}/recommendations?limit=` | Genre-affinity co-star suggestions |
| `GET /api/hubs?limit=` | Most-connected actors, ranked by distinct co-star count |
| `GET /api/health` | CognoDB connectivity check, used to drive the UI's error state |

---

## A note on AI assistance

This project was scaffolded with AI assistance per the assignment's terms.
Every part of the data model, query design, and architecture decisions
above can be walked through and defended in the follow-up interview.