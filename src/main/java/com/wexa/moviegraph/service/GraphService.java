package com.wexa.moviegraph.service;

import com.wexa.moviegraph.exception.DatabaseUnavailableException;
import com.wexa.moviegraph.exception.NotFoundException;
import com.wexa.moviegraph.model.Dtos.*;
import org.neo4j.driver.Driver;
import org.neo4j.driver.Record;
import org.neo4j.driver.Result;
import org.neo4j.driver.Session;
import org.neo4j.driver.exceptions.Neo4jException;
import org.neo4j.driver.types.Node;
import org.neo4j.driver.types.Path;
import org.springframework.stereotype.Service;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.stream.Collectors;

/**
 * All graph access lives here, behind plain Java methods the controllers call.
 * Every query is parameterised (never string-concatenated) and every call is
 * wrapped so a driver/connection failure surfaces as DatabaseUnavailableException
 * rather than an unhandled exception bubbling up as a 500.
 */
@Service
public class GraphService {

    private final Driver driver;

    public GraphService(Driver driver) {
        this.driver = driver;
    }

    // ---------------------------------------------------------------
    // Health
    // ---------------------------------------------------------------

    public HealthStatus checkHealth() {
        try (Session session = driver.session()) {
            session.run("RETURN 1").consume();
            return new HealthStatus("UP", "Connected to CognoDB");
        } catch (Exception e) {
            return new HealthStatus("DOWN", e.getMessage());
        }
    }

    // ---------------------------------------------------------------
    // Search
    // ---------------------------------------------------------------

    public List<ActorSummary> searchActors(String query, int limit) {
        String cypher = """
                MATCH (a:Actor)
                WHERE toLower(a.name) CONTAINS toLower($query)
                RETURN a.name AS name, a.bornYear AS bornYear, a.country AS country
                ORDER BY a.name
                LIMIT $limit
                """;
        return run(session -> session.executeRead(tx -> {
            List<ActorSummary> out = new ArrayList<>();
            Result result = tx.run(cypher, Map.of("query", query, "limit", limit));
            while (result.hasNext()) {
                Record r = result.next();
                out.add(new ActorSummary(r.get("name").asString(),
                        r.get("bornYear").asInt(0), r.get("country").asString("")));
            }
            return out;
        }));
    }

    // ---------------------------------------------------------------
    // Actor detail: profile + full filmography + genres — a 1–2 hop fan-out
    // ---------------------------------------------------------------

    public ActorDetail getActorDetail(String name) {
        String cypher = """
                MATCH (a:Actor {name: $name})
                OPTIONAL MATCH (a)-[:ACTED_IN]->(m:Movie)
                OPTIONAL MATCH (m)-[:IN_GENRE]->(g:Genre)
                RETURN a.name AS name, a.bornYear AS bornYear, a.country AS country,
                       collect(DISTINCT {title: m.title, year: m.year}) AS movies,
                       collect(DISTINCT g.name) AS genres
                """;
        ActorDetail detail = run(session -> session.executeRead(tx -> {
            Result result = tx.run(cypher, Map.of("name", name));
            if (!result.hasNext()) return null;
            Record r = result.next();
            if (r.get("name").isNull()) return null;

            List<MovieSummary> filmography = r.get("movies").asList(v -> {
                Map<String, Object> m = v.asMap();
                Object title = m.get("title");
                if (title == null) return null;
                int year = m.get("year") == null ? 0 : ((Number) m.get("year")).intValue();
                return new MovieSummary((String) title, year, emojiForYear(year));
            }).stream().filter(java.util.Objects::nonNull)
                    .sorted((a1, b1) -> b1.year() - a1.year())
                    .collect(Collectors.toList());

            List<String> genres = r.get("genres").asList(v -> v.asString(null)).stream()
                    .filter(java.util.Objects::nonNull).sorted().collect(Collectors.toList());

            return new ActorDetail(r.get("name").asString(),
                    r.get("bornYear").asInt(0), r.get("country").asString(""),
                    filmography, genres);
        }));
        if (detail == null) throw new NotFoundException("No actor named '" + name + "' in the graph");
        return detail;
    }

    // ---------------------------------------------------------------
    // Movie detail: cast, genres, director
    // ---------------------------------------------------------------

    public MovieDetail getMovieDetail(String title) {
        String cypher = """
                MATCH (m:Movie {title: $title})
                OPTIONAL MATCH (a:Actor)-[:ACTED_IN]->(m)
                OPTIONAL MATCH (m)-[:IN_GENRE]->(g:Genre)
                OPTIONAL MATCH (d:Director)-[:DIRECTED]->(m)
                RETURN m.title AS title, m.year AS year, m.tagline AS tagline,
                       collect(DISTINCT {name: a.name, bornYear: a.bornYear, country: a.country}) AS cast,
                       collect(DISTINCT g.name) AS genres,
                       d.name AS director
                """;
        MovieDetail detail = run(session -> session.executeRead(tx -> {
            Result result = tx.run(cypher, Map.of("title", title));
            if (!result.hasNext()) return null;
            Record r = result.next();
            if (r.get("title").isNull()) return null;

            List<ActorSummary> cast = r.get("cast").asList(v -> {
                Map<String, Object> m = v.asMap();
                if (m.get("name") == null) return null;
                int born = m.get("bornYear") == null ? 0 : ((Number) m.get("bornYear")).intValue();
                return new ActorSummary((String) m.get("name"), born, (String) m.getOrDefault("country", ""));
            }).stream().filter(java.util.Objects::nonNull).collect(Collectors.toList());

            List<String> genres = r.get("genres").asList(v -> v.asString(null)).stream()
                    .filter(java.util.Objects::nonNull).sorted().collect(Collectors.toList());

            return new MovieDetail(r.get("title").asString(), r.get("year").asInt(0),
                    r.get("tagline").asString(""), genres, cast, r.get("director").asString(""));
        }));
        if (detail == null) throw new NotFoundException("No movie titled '" + title + "' in the graph");
        return detail;
    }

    // ---------------------------------------------------------------
    // Collaboration path finder — the multi-hop traversal (2+ hops),
    // the kind of query a relational database handles only with recursive
    // CTEs and repeated self-joins. Here it's one shortestPath() call.
    // ---------------------------------------------------------------

    public CollaborationPath findCollaborationPath(String fromActor, String toActor) {
        String cypher = """
                MATCH (a:Actor {name: $from}), (b:Actor {name: $to})
                MATCH path = shortestPath((a)-[:ACTED_IN*..10]-(b))
                RETURN path
                """;
        CollaborationPath result = run(session -> session.executeRead(tx -> {
            Result res = tx.run(cypher, Map.of("from", fromActor, "to", toActor));
            if (!res.hasNext()) return null;
            Path path = res.next().get("path").asPath();
            return toCollaborationPath(fromActor, toActor, path);
        }));
        if (result == null) {
            // Distinguish "actors don't exist" from "no connecting path" for a clearer UI message.
            boolean bothExist = run(session -> session.executeRead(tx -> {
                Result r = tx.run(
                        "MATCH (a:Actor {name:$from}), (b:Actor {name:$to}) RETURN count(*) AS c",
                        Map.of("from", fromActor, "to", toActor));
                return r.next().get("c").asLong() > 0;
            }));
            if (!bothExist) {
                throw new NotFoundException("One or both actors were not found: '" + fromActor + "', '" + toActor + "'");
            }
            throw new NotFoundException("No collaboration path found between '" + fromActor + "' and '" + toActor + "'");
        }
        return result;
    }

    private CollaborationPath toCollaborationPath(String from, String to, Path path) {
        List<Node> nodes = new ArrayList<>();
        path.nodes().forEach(nodes::add);

        List<PathStep> steps = new ArrayList<>();
        for (int i = 0; i < nodes.size(); i += 2) {
            Node actorNode = nodes.get(i);
            String movieTitle = null;
            Integer year = null;
            if (i + 1 < nodes.size()) {
                Node movieNode = nodes.get(i + 1);
                movieTitle = movieNode.get("title").asString(null);
                year = movieNode.get("year").isNull() ? null : movieNode.get("year").asInt();
            }
            steps.add(new PathStep(actorNode.get("name").asString(), movieTitle, year));
        }
        int hops = steps.size() - 1; // number of actor-to-actor hops
        return new CollaborationPath(from, to, hops, steps);
    }

    // ---------------------------------------------------------------
    // Recommendations — actors who share genres with the target but have
    // never directly worked with them, ranked by shared genres and mutual
    // co-stars. This is the query that's awkward in SQL: it needs a
    // self-join through a bridge table for "shared genre", a NOT EXISTS
    // correlated subquery for "never co-starred", and another self-join
    // through the bridge table for "mutual connections" — three different
    // multi-hop relationships combined in one pass over the graph.
    // ---------------------------------------------------------------

    public List<Recommendation> recommendCoStars(String actorName, int limit) {
        String cypher = """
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
                ORDER BY sharedCount DESC, size(mutuals) DESC, candidate.name ASC
                LIMIT $limit
                """;
        List<Recommendation> recs = run(session -> session.executeRead(tx -> {
            List<Recommendation> out = new ArrayList<>();
            Result result = tx.run(cypher, Map.of("name", actorName, "limit", limit));
            while (result.hasNext()) {
                Record r = result.next();
                List<String> sharedGenres = r.get("sharedGenres").asList(v -> v.asString(null)).stream()
                        .filter(java.util.Objects::nonNull).collect(Collectors.toList());
                // The OPTIONAL MATCH for mutual connections can yield a null entry
                // per candidate when no mutual co-star exists — filter it out.
                List<String> mutuals = r.get("mutualSample").asList(v -> v.asString(null)).stream()
                        .filter(java.util.Objects::nonNull).collect(Collectors.toList());
                String reason = mutuals.isEmpty()
                        ? "Shares " + sharedGenres.size() + " genre(s), no mutual co-stars yet"
                        : "Connected via " + String.join(", ", mutuals);
                out.add(new Recommendation(r.get("name").asString(), sharedGenres,
                        sharedGenres.size(), mutuals, reason));
            }
            return out;
        }));
        if (recs.isEmpty()) {
            // Confirm the actor exists so we can give a precise error instead of a silent empty list.
            getActorDetail(actorName);
        }
        return recs;
    }

    // ---------------------------------------------------------------
    // Hub leaderboard — most-connected actors by distinct co-star count.
    // ---------------------------------------------------------------

    public List<HubActor> topHubActors(int limit) {
        String cypher = """
                MATCH (a:Actor)
                OPTIONAL MATCH (a)-[:ACTED_IN]->(m:Movie)
                WITH a, count(DISTINCT m) AS movieCount
                OPTIONAL MATCH (a)-[:ACTED_IN]->(:Movie)<-[:ACTED_IN]-(co:Actor)
                WHERE co <> a
                WITH a, movieCount, count(DISTINCT co) AS collaboratorCount
                RETURN a.name AS name, collaboratorCount, movieCount
                ORDER BY collaboratorCount DESC
                LIMIT $limit
                """;
        return run(session -> session.executeRead(tx -> {
            List<HubActor> out = new ArrayList<>();
            Result result = tx.run(cypher, Map.of("limit", limit));
            while (result.hasNext()) {
                Record r = result.next();
                out.add(new HubActor(r.get("name").asString(),
                        r.get("collaboratorCount").asLong(0),
                        r.get("movieCount").asLong(0)));
            }
            return out;
        }));
    }

    public long countActors() {
        return run(session -> session.executeRead(tx ->
                tx.run("MATCH (a:Actor) RETURN count(a) AS c").next().get("c").asLong()));
    }

    // ---------------------------------------------------------------
    // Helpers
    // ---------------------------------------------------------------

    private <T> T run(java.util.function.Function<Session, T> work) {
        try (Session session = driver.session()) {
            return work.apply(session);
        } catch (org.neo4j.driver.exceptions.ServiceUnavailableException e) {
            throw new DatabaseUnavailableException("CognoDB is unreachable: " + e.getMessage(), e);
        } catch (Neo4jException e) {
            throw new DatabaseUnavailableException("CognoDB query failed: " + e.getMessage(), e);
        }
    }

    private String emojiForYear(int year) {
        if (year == 0) return "\uD83C\uDFAC"; // clapper board fallback
        return "\uD83C\uDFA5";
    }
}
