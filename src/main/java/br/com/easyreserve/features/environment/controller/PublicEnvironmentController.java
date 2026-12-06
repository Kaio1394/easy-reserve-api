package br.com.easyreserve.features.environment.controller;

import br.com.easyreserve.features.environment.dto.PublicEnvironmentTodayDto;
import br.com.easyreserve.features.environment.service.EnvironmentService;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import java.util.UUID;

@RestController
@RequestMapping("api/v1/public/environments")
public class PublicEnvironmentController {

    private final EnvironmentService environmentService;

    public PublicEnvironmentController(EnvironmentService environmentService) {
        this.environmentService = environmentService;
    }

    @GetMapping("/{id}/today")
    public ResponseEntity<PublicEnvironmentTodayDto> getTodaySchedule(@PathVariable UUID id) {
        return ResponseEntity.ok(environmentService.getPublicTodaySchedule(id));
    }
}
