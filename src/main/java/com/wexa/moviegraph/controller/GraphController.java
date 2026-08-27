package com.wexa.moviegraph.controller;

import com.wexa.moviegraph.model.Dtos.CollaborationPath;
import com.wexa.moviegraph.model.Dtos.HealthStatus;
import com.wexa.moviegraph.model.Dtos.HubActor;
import com.wexa.moviegraph.model.Dtos.Recommendation;
import com.wexa.moviegraph.service.GraphService;
import org.springframework.web.bind.annotation.*;

import java.util.List;

@RestController
@RequestMapping("/api")
public class GraphController {

    private final GraphService graphService;

    public GraphController(GraphService graphService) {
        this.graphService = graphService;
    }

    /** GET /api/path?from=Actor+One&to=Actor+Two — shortest collaboration path (2+ hop traversal). */
    @GetMapping("/path")
    public CollaborationPath path(@RequestParam String from, @RequestParam String to) {
        if (from.equalsIgnoreCase(to)) {
            throw new IllegalArgumentException("Pick two different actors to find a path between them");
        }
        return graphService.findCollaborationPath(from, to);
    }

    /** GET /api/actors/{name}/recommendations — genre-affinity co-star suggestions. */
    @GetMapping("/actors/{name}/recommendations")
    public List<Recommendation> recommendations(
            @PathVariable String name,
            @RequestParam(defaultValue = "6") int limit) {
        return graphService.recommendCoStars(name, Math.min(Math.max(limit, 1), 20));
    }

    /** GET /api/hubs — the most-connected actors in the graph. */
    @GetMapping("/hubs")
    public List<HubActor> hubs(@RequestParam(defaultValue = "10") int limit) {
        return graphService.topHubActors(Math.min(Math.max(limit, 1), 50));
    }

    /** GET /api/health — used by the frontend to show a clear "database unreachable" state. */
    @GetMapping("/health")
    public HealthStatus health() {
        return graphService.checkHealth();
    }
}
