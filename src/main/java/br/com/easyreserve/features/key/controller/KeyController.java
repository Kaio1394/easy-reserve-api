package br.com.easyreserve.features.key.controller;

import br.com.easyreserve.features.key.dto.KeyCreateDto;
import br.com.easyreserve.features.key.dto.KeyDeleteDto;
import br.com.easyreserve.features.key.dto.KeyGetDto;
import br.com.easyreserve.features.key.dto.KeyUpdateDto;
import br.com.easyreserve.features.key.service.KeyService;
import br.com.easyreserve.features.reservation.dto.KeyScanResponseDto;
import br.com.easyreserve.features.reservation.service.ReservationService;
import jakarta.validation.Valid;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;

import java.util.List;
import java.util.UUID;

@RestController
@RequestMapping("api/v1/keys")
public class KeyController {

    private final KeyService keyService;
    private final ReservationService reservationService;

    public KeyController(KeyService keyService, ReservationService reservationService) {
        this.keyService = keyService;
        this.reservationService = reservationService;
    }

    @GetMapping("/{id}/scan")
    public ResponseEntity<KeyScanResponseDto> scanKey(@PathVariable UUID id) {
        return ResponseEntity.ok(reservationService.scanKey(id));
    }

    @PostMapping
    public ResponseEntity<KeyGetDto> add(@Valid @RequestBody KeyCreateDto dto) {
        KeyGetDto response = keyService.add(dto);
        return ResponseEntity.status(HttpStatus.CREATED).body(response);
    }

    @GetMapping
    public ResponseEntity<List<KeyGetDto>> findAll() {
        List<KeyGetDto> response = keyService.findAll();
        return ResponseEntity.ok(response);
    }

    @PutMapping
    public ResponseEntity<KeyGetDto> update(@Valid @RequestBody KeyUpdateDto dto) {
        KeyGetDto response = keyService.update(dto);
        return ResponseEntity.ok(response);
    }

    @DeleteMapping
    public ResponseEntity<Void> delete(@Valid @RequestBody KeyDeleteDto dto) {
        keyService.delete(dto);
        return ResponseEntity.noContent().build();
    }
}
