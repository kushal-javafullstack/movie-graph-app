package com.wexa.moviegraph.config;

import org.neo4j.driver.AuthTokens;
import org.neo4j.driver.Config;
import org.neo4j.driver.Driver;
import org.neo4j.driver.GraphDatabase;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.context.annotation.DependsOn;
import jakarta.annotation.PreDestroy;

import java.time.Duration;

/**
 * Wires up the official Neo4j Java driver against a CognoDB Cloud instance.
 * CognoDB speaks openCypher over Bolt 5.x, so the stock driver works unmodified —
 * only the connection URI, username and password differ, and those come from
 * environment variables (see application.properties / .env.example).
 *
 * Startup deliberately does NOT crash the whole application if CognoDB is
 * unreachable: we log a clear warning instead, and every repository call
 * downstream fails with a translated, user-facing 503 (see GlobalExceptionHandler).
 * That way the UI still loads and can show a proper "database unreachable" state
 * rather than the app refusing to boot.
 */
@Configuration
public class Neo4jConfig {

    private static final Logger log = LoggerFactory.getLogger(Neo4jConfig.class);

    private Driver driver;

    @Bean
    public Driver neo4jDriver(
            @Value("${cognodb.uri}") String uri,
            @Value("${cognodb.username}") String username,
            @Value("${cognodb.password}") String password) {

        if (uri == null || uri.isBlank()) {
            log.warn("COGNODB_URI is not set. The app will start, but every graph " +
                    "query will fail until the environment variable is configured. " +
                    "See .env.example.");
        }

        Config driverConfig = Config.builder()
                .withMaxConnectionPoolSize(20)
                .withConnectionAcquisitionTimeout(10, java.util.concurrent.TimeUnit.SECONDS)
                .withConnectionTimeout(10, java.util.concurrent.TimeUnit.SECONDS)
                .withMaxTransactionRetryTime(15, java.util.concurrent.TimeUnit.SECONDS)
                .build();

        driver = GraphDatabase.driver(uri, AuthTokens.basic(username, password), driverConfig);

        try {
            driver.verifyConnectivity();
            log.info("Connected to CognoDB successfully.");
        } catch (Exception e) {
            log.warn("Could not verify connectivity to CognoDB at startup ({}). " +
                    "The app will keep running; queries will return a 503 until the " +
                    "database is reachable.", e.getMessage());
        }

        return driver;
    }

    @PreDestroy
    public void closeDriver() {
        if (driver != null) {
            driver.close();
        }
    }
}
