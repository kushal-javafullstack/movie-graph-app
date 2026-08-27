package com.wexa.moviegraph.model;

import java.util.List;

/**
 * Plain response DTOs. Kept as simple records in one file since none of them
 * carry behaviour — they exist purely to shape JSON returned to the frontend.
 */
public class Dtos {

    public record MovieSummary(String title, int year, String posterEmoji) {}

    public record ActorSummary(String name, int bornYear, String country) {}

    public record ActorDetail(
            String name,
            int bornYear,
            String country,
            List<MovieSummary> filmography,
            List<String> genres
    ) {}

    public record MovieDetail(
            String title,
            int year,
            String tagline,
            List<String> genres,
            List<ActorSummary> cast,
            String director
    ) {}

    /** One node in a collaboration path: the actor plus the film that connects
     *  them to the next actor in the chain (null for the final node). */
    public record PathStep(String actorName, String viaMovie, Integer sharedYear) {}

    public record CollaborationPath(
            String fromActor,
            String toActor,
            int hops,
            List<PathStep> path
    ) {}

    public record Recommendation(
            String actorName,
            List<String> sharedGenres,
            int sharedGenreCount,
            List<String> connectingActors,
            String reason
    ) {}

    public record HubActor(String name, long collaboratorCount, long movieCount) {}

    public record HealthStatus(String status, String detail) {}
}
