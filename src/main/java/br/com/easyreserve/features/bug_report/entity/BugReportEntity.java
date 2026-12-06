package br.com.easyreserve.features.bug_report.entity;

import br.com.easyreserve.common.entity.BaseEntity;
import br.com.easyreserve.features.user.entity.UserEntity;
import br.com.easyreserve.features.workspace.entity.WorkspaceEntity;
import jakarta.persistence.*;
import lombok.Getter;
import lombok.Setter;

@Entity
@Getter
@Setter
@Table(name = "tb_bug_reports")
public class BugReportEntity extends BaseEntity {

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "workspace_id", nullable = false)
    private WorkspaceEntity workspace;

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "user_id", nullable = false)
    private UserEntity user;

    @Column(nullable = false, length = 200)
    private String title;

    @Column(nullable = false, length = 50)
    private String category = "BUG";

    @Column(nullable = false, length = 30)
    private String severity = "MEDIUM";

    @Column(nullable = false, columnDefinition = "TEXT")
    private String description;

    @Column(name = "page_url", length = 500)
    private String pageUrl;

    @Column(nullable = false, length = 30)
    private String status = "OPEN";

    @Column(name = "admin_notes", columnDefinition = "TEXT")
    private String adminNotes;

    @Column(nullable = false)
    private Boolean active = true;
}
