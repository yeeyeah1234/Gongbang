package com.gongbang.admin.domain;

import jakarta.persistence.*;
import java.time.LocalDateTime;
import java.util.*;
import lombok.AccessLevel;
import lombok.Getter;
import lombok.NoArgsConstructor;

@Entity
@Table(name = "admin_role_revocation")
@Getter
@NoArgsConstructor(access = AccessLevel.PROTECTED)
public class AdminRoleRevocation {
    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(name = "target_id", nullable = false)
    private Long targetId;

    @Column(name = "role_version", nullable = false)
    private long roleVersion;

    @Column(nullable = false, length = 20)
    private String status = "PENDING";

    @Column(nullable = false, length = 200)
    private String reason;

    @Column(name = "requester_id", nullable = false)
    private Long requesterId;

    @Column(name = "created_at", nullable = false)
    private LocalDateTime createdAt;

    @Column(name = "expires_at", nullable = false)
    private LocalDateTime expiresAt;

    @ElementCollection
    @CollectionTable(
            name = "admin_role_revocation_vote",
            joinColumns = @JoinColumn(name = "request_id"))
    @MapKeyColumn(name = "member_id")
    @Column(name = "decision", nullable = false, length = 10)
    private Map<Long, String> votes = new LinkedHashMap<>();

    public AdminRoleRevocation(
            Long targetId,
            long version,
            Collection<Long> voters,
            LocalDateTime now,
            Long requesterId,
            String reason) {
        this.targetId = targetId;
        this.requesterId = requesterId;
        this.reason = reason;
        this.roleVersion = version;
        this.createdAt = now;
        this.expiresAt = now.plusHours(24);
        voters.forEach(id -> votes.put(id, "PENDING"));
    }

    public void vote(Long voter, boolean approve) {
        votes.put(voter, approve ? "APPROVE" : "REJECT");
    }

    public void finish(String status) {
        this.status = status;
    }
}
