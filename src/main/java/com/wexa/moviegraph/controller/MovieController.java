package com.wexa.moviegraph.controller;

import com.wexa.moviegraph.model.Dtos.MovieDetail;
import com.wexa.moviegraph.service.GraphService;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/movies")
public class MovieController {

    private final GraphService graphService;

    public MovieController(GraphService graphService) {
        this.graphService = graphService;
    }

    /** GET /api/movies/{title} */
    @GetMapping("/{title}")
    public MovieDetail detail(@PathVariable String title) {
        return graphService.getMovieDetail(title);
    }
}
