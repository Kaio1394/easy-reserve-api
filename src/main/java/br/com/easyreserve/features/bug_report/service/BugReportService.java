package br.com.easyreserve.features.bug_report.service;

import br.com.easyreserve.features.bug_report.dto.BugReportCreateDto;
import br.com.easyreserve.features.bug_report.dto.BugReportGetDto;
import br.com.easyreserve.features.bug_report.dto.BugReportUpdateDto;

import java.util.List;
import java.util.UUID;

public interface BugReportService {
    BugReportGetDto create(BugReportCreateDto dto);
    List<BugReportGetDto> findAll();
    List<BugReportGetDto> findMine();
    BugReportGetDto update(UUID id, BugReportUpdateDto dto);
}
