package com.gongbang.admin.domain;

import jakarta.persistence.*;
import java.time.LocalDateTime;
import java.util.*;
import lombok.AccessLevel;
import lombok.Getter;
import lombok.NoArgsConstructor;

@Entity
@Table(name = "admin_login_unlock")
@Getter
@NoArgsConstructor(access = AccessLevel.PROTECTED)
public class AdminLoginUnlock {
    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(name = "target_id", nullable = false)
    private Long targetId;

    @Column(name = "restriction_version", nullable = false)
    private long restrictionVersion;

    @Column(nullable = false, length = 20)
    private String status = "PENDING";

    @Column(name = "created_at", nullable = false)
    private LocalDateTime createdAt;

    @Column(name = "expires_at", nullable = false)
    private LocalDateTime expiresAt;

    @ElementCollection
    @CollectionTable(
            name = "admin_login_unlock_vote",
            joinColumns = @JoinColumn(name = "request_id"))
    @MapKeyColumn(name = "member_id")
    @Column(name = "decision", nullable = false, length = 10)
    private Map<Long, String> votes = new LinkedHashMap<>();

    public AdminLoginUnlock(
            Long targetId, long version, Collection<Long> voters, LocalDateTime now) {
        this.targetId = targetId;
        this.restrictionVersion = version;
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
