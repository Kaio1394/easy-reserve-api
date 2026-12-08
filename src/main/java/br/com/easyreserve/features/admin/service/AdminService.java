package br.com.easyreserve.features.admin.service;

import br.com.easyreserve.features.admin.dto.AdminOverviewDto;
import br.com.easyreserve.features.admin.dto.AdminPendingApprovalDto;
import br.com.easyreserve.features.admin.dto.AdminWorkspaceSummaryDto;
import br.com.easyreserve.features.bug_report.dto.BugReportGetDto;
import br.com.easyreserve.features.bug_report.dto.BugReportUpdateDto;
import br.com.easyreserve.features.user.dto.UserGetDto;
import br.com.easyreserve.features.workspace.dto.WorkspaceKeySettingsDto;

import java.util.List;
import java.util.UUID;

public interface AdminService {
    AdminOverviewDto getOverview();
    List<UserGetDto> findAllUsers();
    AdminWorkspaceSummaryDto updateWorkspaceStatus(UUID workspaceId, boolean active);
    AdminWorkspaceSummaryDto updateWorkspaceKeySettings(UUID workspaceId, WorkspaceKeySettingsDto dto);
    UserGetDto updateUserStatus(UUID userId, boolean active);
    List<AdminPendingApprovalDto> findPendingApprovals();
    UserGetDto approveUserRegistration(UUID userId);
    UserGetDto rejectUserRegistration(UUID userId);
    List<BugReportGetDto> findAllBugReports();
    BugReportGetDto updateBugReport(UUID bugId, BugReportUpdateDto dto);
    void resendBugReportEmail(UUID bugId);
}
