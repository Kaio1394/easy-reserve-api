package br.com.easyreserve.features.environment_resources.entity;

import br.com.easyreserve.common.entity.BaseEntity;
import br.com.easyreserve.features.workspace.entity.WorkspaceEntity;
import jakarta.persistence.*;
import lombok.Getter;
import lombok.Setter;

@Entity
@Getter
@Setter
@Table(name = "tb_resources")
public class ResourceEntity extends BaseEntity {

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "workspace_id", nullable = false)
    private WorkspaceEntity workspace;

    @Column(nullable = false)
    private String name;

    @Column(nullable = false)
    private Double weight = 1.0;

    @Column(nullable = false)
    private Boolean active = true;
}

