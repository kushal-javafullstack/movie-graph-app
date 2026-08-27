package com.wexa.moviegraph.controller;

import com.wexa.moviegraph.model.Dtos.ActorDetail;
import com.wexa.moviegraph.model.Dtos.ActorSummary;
import com.wexa.moviegraph.service.GraphService;
import org.springframework.web.bind.annotation.*;

import java.util.List;

@RestController
@RequestMapping("/api/actors")
public class ActorController {

    private final GraphService graphService;

    public ActorController(GraphService graphService) {
        this.graphService = graphService;
    }

    /**
     * GET /api/actors/search?q=tom&limit=10
     * An empty or missing 'q' returns actors alphabetically (used by the
     * frontend to prime its autocomplete list), rather than an error —
     * "no filter" is a valid search, not a bad request.
     */
    @GetMapping("/search")
    public List<ActorSummary> search(
            @RequestParam(value = "q", defaultValue = "") String query,
            @RequestParam(value = "limit", defaultValue = "10") int limit) {
        return graphService.searchActors(query.trim(), Math.min(Math.max(limit, 1), 50));
    }

    /** GET /api/actors/{name} */
    @GetMapping("/{name}")
    public ActorDetail detail(@PathVariable String name) {
        return graphService.getActorDetail(name);
    }
}
