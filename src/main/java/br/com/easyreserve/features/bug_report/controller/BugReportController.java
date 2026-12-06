package br.com.easyreserve.features.bug_report.controller;

import br.com.easyreserve.features.bug_report.dto.BugReportCreateDto;
import br.com.easyreserve.features.bug_report.dto.BugReportGetDto;
import br.com.easyreserve.features.bug_report.service.BugReportService;
import jakarta.validation.Valid;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;

import java.util.List;

@RestController
@RequestMapping("api/v1/bug-reports")
public class BugReportController {

    private final BugReportService bugReportService;

    public BugReportController(BugReportService bugReportService) {
        this.bugReportService = bugReportService;
    }

    @PostMapping
    public ResponseEntity<BugReportGetDto> create(@Valid @RequestBody BugReportCreateDto dto) {
        return ResponseEntity.status(HttpStatus.CREATED).body(bugReportService.create(dto));
    }

    @GetMapping("/mine")
    public ResponseEntity<List<BugReportGetDto>> findMine() {
        return ResponseEntity.ok(bugReportService.findMine());
    }
}
