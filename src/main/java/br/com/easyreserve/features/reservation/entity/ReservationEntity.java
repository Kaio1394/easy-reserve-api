package br.com.easyreserve.features.reservation.entity;

import br.com.easyreserve.common.entity.BaseEntity;
import br.com.easyreserve.features.environment.entity.EnvironmentEntity;
import br.com.easyreserve.features.key.entity.KeyEntity;
import br.com.easyreserve.features.reservation.enums.KeyCustodyStatus;
import br.com.easyreserve.features.reservation.enums.ReservationStatus;
import br.com.easyreserve.features.user.entity.UserEntity;
import br.com.easyreserve.features.workspace.entity.WorkspaceEntity;
import jakarta.persistence.*;
import lombok.Getter;
import lombok.Setter;

import java.time.LocalDateTime;

@Entity
@Getter
@Setter
@Table(name = "tb_reservations")
public class ReservationEntity extends BaseEntity {

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "workspace_id", nullable = false)
    private WorkspaceEntity workspace;

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "environment_id", nullable = false)
    private EnvironmentEntity environment;

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "key_id", nullable = false)
    private KeyEntity key;

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "user_id", nullable = false)
    private UserEntity user;

    @Column(name = "purpose")
    private String purpose;

    @Column(name = "start_time", nullable = false)
    private LocalDateTime startTime = LocalDateTime.now();

    @Column(name = "end_time")
    private LocalDateTime endTime;

    @Enumerated(EnumType.STRING)
    @Column(name = "status", nullable = false)
    private ReservationStatus status = ReservationStatus.ACTIVE;

    @Column(name = "reminder_sent", nullable = false)
    private Boolean reminderSent = false;

    @Enumerated(EnumType.STRING)
    @Column(name = "key_custody_status", nullable = false, length = 30)
    private KeyCustodyStatus keyCustodyStatus = KeyCustodyStatus.AUTOMATIC;

    @Column(name = "pickup_pin", length = 10)
    private String pickupPin;

    @Column(name = "picked_up_at")
    private LocalDateTime pickedUpAt;

    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "picked_up_by_user_id")
    private UserEntity pickedUpBy;

    @Column(name = "returned_at")
    private LocalDateTime returnedAt;

    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "returned_by_user_id")
    private UserEntity returnedBy;

    @Column(name = "overdue_notified", nullable = false)
    private Boolean overdueNotified = false;

    @Column(nullable = false)
    private Boolean active = true;
}
