package com.wexa.moviegraph.config;

import org.neo4j.driver.Driver;
import org.neo4j.driver.Session;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.ApplicationArguments;
import org.springframework.boot.ApplicationRunner;
import org.springframework.core.io.ClassPathResource;
import org.springframework.stereotype.Component;

import java.io.BufferedReader;
import java.io.InputStreamReader;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.List;

/**
 * Loads data/seed.cypher (packaged on the classpath) into CognoDB on startup,
 * but only when SEED_ON_STARTUP=true and the graph looks empty — so restarts
 * don't repeatedly re-seed. The same file can also be pasted straight into
 * the Neo4j Browser or run with cypher-shell; this runner is a convenience,
 * not the only path (see README "Load the seed data").
 */
@Component
public class DataSeeder implements ApplicationRunner {

    private static final Logger log = LoggerFactory.getLogger(DataSeeder.class);

    private final Driver driver;
    private final boolean seedOnStartup;

    public DataSeeder(Driver driver, @Value("${cognodb.seed-on-startup}") boolean seedOnStartup) {
        this.driver = driver;
        this.seedOnStartup = seedOnStartup;
    }

    @Override
    public void run(ApplicationArguments args) {
        if (!seedOnStartup) {
            log.info("SEED_ON_STARTUP is false — skipping automatic seeding.");
            return;
        }

        try (Session session = driver.session()) {
            long existing = session.run("MATCH (a:Actor) RETURN count(a) AS c")
                    .next().get("c").asLong();
            if (existing > 0) {
                log.info("Graph already has {} Actor node(s) — skipping seeding.", existing);
                return;
            }

            List<String> statements = readStatements();
            for (String statement : statements) {
                session.executeWrite(tx -> tx.run(statement).consume());
            }
            log.info("Seeded the graph with {} statement(s) from data/seed.cypher.", statements.size());
        } catch (Exception e) {
            log.error("Seeding failed — the app will still start, but the graph may be empty. " +
                    "You can load data/seed.cypher manually instead. Cause: {}", e.getMessage());
        }
    }

    private List<String> readStatements() throws Exception {
        List<String> statements = new ArrayList<>();
        StringBuilder current = new StringBuilder();

        try (BufferedReader reader = new BufferedReader(new InputStreamReader(
                new ClassPathResource("data/seed.cypher").getInputStream(), StandardCharsets.UTF_8))) {
            String line;
            while ((line = reader.readLine()) != null) {
                String trimmed = line.trim();
                if (trimmed.startsWith("//") || trimmed.isEmpty()) continue;
                current.append(line).append('\n');
                if (trimmed.endsWith(";")) {
                    statements.add(current.toString());
                    current.setLength(0);
                }
            }
        }
        if (!current.toString().isBlank()) {
            statements.add(current.toString());
        }
        return statements;
    }
}
