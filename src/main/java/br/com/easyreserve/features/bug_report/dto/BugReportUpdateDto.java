package br.com.easyreserve.features.bug_report.dto;

public record BugReportUpdateDto(
        String status,
        String adminNotes
) {
}
