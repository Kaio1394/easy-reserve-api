package br.com.easyreserve.features.admin.controller;

import br.com.easyreserve.features.admin.dto.AdminOverviewDto;
import br.com.easyreserve.features.admin.dto.AdminPendingApprovalDto;
import br.com.easyreserve.features.admin.dto.AdminStatusUpdateDto;
import br.com.easyreserve.features.admin.dto.AdminWorkspaceSummaryDto;
import br.com.easyreserve.features.admin.service.AdminService;
import br.com.easyreserve.features.bug_report.dto.BugReportGetDto;
import br.com.easyreserve.features.bug_report.dto.BugReportUpdateDto;
import br.com.easyreserve.features.user.dto.UserGetDto;
import br.com.easyreserve.features.workspace.dto.WorkspaceKeySettingsDto;
import jakarta.validation.Valid;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;

import java.util.List;
import java.util.UUID;

@RestController
@RequestMapping("api/v1/admin")
public class AdminController {

    private final AdminService adminService;

    public AdminController(AdminService adminService) {
        this.adminService = adminService;
    }

    @GetMapping("/overview")
    public ResponseEntity<AdminOverviewDto> getOverview() {
        return ResponseEntity.ok(adminService.getOverview());
    }

    @GetMapping("/users")
    public ResponseEntity<List<UserGetDto>> findAllUsers() {
        return ResponseEntity.ok(adminService.findAllUsers());
    }

    @PutMapping("/workspaces/{id}/status")
    public ResponseEntity<AdminWorkspaceSummaryDto> updateWorkspaceStatus(
            @PathVariable UUID id,
            @Valid @RequestBody AdminStatusUpdateDto dto
    ) {
        return ResponseEntity.ok(adminService.updateWorkspaceStatus(id, Boolean.TRUE.equals(dto.active())));
    }

    @PutMapping("/workspaces/{id}/key-settings")
    public ResponseEntity<AdminWorkspaceSummaryDto> updateWorkspaceKeySettings(
            @PathVariable UUID id,
            @RequestBody WorkspaceKeySettingsDto dto
    ) {
        return ResponseEntity.ok(adminService.updateWorkspaceKeySettings(id, dto));
    }

    @PutMapping("/users/{id}/status")
    public ResponseEntity<UserGetDto> updateUserStatus(
            @PathVariable UUID id,
            @Valid @RequestBody AdminStatusUpdateDto dto
    ) {
        return ResponseEntity.ok(adminService.updateUserStatus(id, Boolean.TRUE.equals(dto.active())));
    }

    @GetMapping("/approvals/pending")
    public ResponseEntity<List<AdminPendingApprovalDto>> findPendingApprovals() {
        return ResponseEntity.ok(adminService.findPendingApprovals());
    }

    @PostMapping("/approvals/users/{id}/approve")
    public ResponseEntity<UserGetDto> approveUserRegistration(@PathVariable UUID id) {
        return ResponseEntity.ok(adminService.approveUserRegistration(id));
    }

    @PostMapping("/approvals/users/{id}/reject")
    public ResponseEntity<UserGetDto> rejectUserRegistration(@PathVariable UUID id) {
        return ResponseEntity.ok(adminService.rejectUserRegistration(id));
    }

    @GetMapping("/bugs")
    public ResponseEntity<List<BugReportGetDto>> findAllBugs() {
        return ResponseEntity.ok(adminService.findAllBugReports());
    }

    @PutMapping("/bugs/{id}")
    public ResponseEntity<BugReportGetDto> updateBug(
            @PathVariable UUID id,
            @RequestBody BugReportUpdateDto dto
    ) {
        return ResponseEntity.ok(adminService.updateBugReport(id, dto));
    }

    @PostMapping("/bugs/{id}/resend-email")
    public ResponseEntity<Void> resendBugEmail(@PathVariable UUID id) {
        adminService.resendBugReportEmail(id);
        return ResponseEntity.accepted().build();
    }
}
