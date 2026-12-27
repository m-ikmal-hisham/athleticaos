package com.athleticaos.backend.controllers;

import com.athleticaos.backend.config.PublicHttpCache;
import com.athleticaos.backend.dtos.public_api.TeamMatchesPageResponse;
import com.athleticaos.backend.services.TeamMatchesService;
import jakarta.persistence.EntityNotFoundException;
import lombok.RequiredArgsConstructor;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import java.util.UUID;

@RestController
@RequestMapping("/api/public/teams")
@RequiredArgsConstructor
public class PublicTeamMatchController {

    private final TeamMatchesService teamMatchesService;

    @GetMapping("/{idOrSlug}/matches")
    public ResponseEntity<TeamMatchesPageResponse> getPublicTeamMatches(
            @PathVariable String idOrSlug,
            @RequestParam(required = false) String view,
            @RequestParam(required = false) UUID tournamentId,
            @RequestParam(required = false, defaultValue = "0") int page,
            @RequestParam(required = false) Integer size) {
        try {
            TeamMatchesPageResponse response = teamMatchesService.getPublicTeamMatches(
                    idOrSlug, view, tournamentId, page, size);
            return PublicHttpCache.ok(response);
        } catch (EntityNotFoundException e) {
            return ResponseEntity.notFound().build();
        }
    }
}
