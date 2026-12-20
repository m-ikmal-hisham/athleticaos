package com.athleticaos.backend.controllers;

import com.athleticaos.backend.config.PublicHttpCache;
import com.athleticaos.backend.dtos.public_api.PlayerMatchesPageResponse;
import com.athleticaos.backend.services.PlayerMatchesService;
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
@RequestMapping("/api/public/players")
@RequiredArgsConstructor
public class PublicPlayerMatchController {

    private final PlayerMatchesService playerMatchesService;

    @GetMapping("/{idOrSlug}/matches")
    public ResponseEntity<PlayerMatchesPageResponse> getPublicPlayerMatches(
            @PathVariable String idOrSlug,
            @RequestParam(required = false) UUID tournamentId,
            @RequestParam(required = false, defaultValue = "0") int page,
            @RequestParam(required = false) Integer size) {
        try {
            PlayerMatchesPageResponse response = playerMatchesService.getPublicPlayerMatches(
                    idOrSlug, tournamentId, page, size);
            return PublicHttpCache.ok(response);
        } catch (EntityNotFoundException e) {
            return ResponseEntity.notFound().build();
        }
    }
}
