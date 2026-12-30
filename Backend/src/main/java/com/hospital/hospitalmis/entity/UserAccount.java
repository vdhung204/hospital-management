package com.hospital.hospitalmis.entity;

import jakarta.persistence.*;
import java.util.HashSet;
import java.util.Set;
import java.time.LocalDateTime;

@Entity
@Table(name = "user_account")
public class UserAccount {

    private static final int MAX_FAILURES = 5;

    private static final int WINDOW_MINUTES = 15;

    private static final int LOCK_MINUTES = 15;

    @Column(name = "token_version", nullable = false, updatable = false)
    @org.hibernate.annotations.ColumnDefault("0")
    private long tokenVersion;

    public long getTokenVersion() {
        return tokenVersion;
    }

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(name = "username", nullable = false, unique = true, length = 100)
    private String username;

    @Column(name = "password_hash", nullable = false, length = 200)
    private String passwordHash;
    // Nếu user này là bệnh nhân
    @Column(name = "patient_id")
    private Long patientId;

    @Column(name = "is_active", nullable = false)
    private Boolean isActive;

    @Column(name = "activation_pending", nullable = false)
    private Boolean activationPending = false;

    @Column(name = "activated_at")
    private LocalDateTime activatedAt;

    public LocalDateTime getActivatedAt() {
        return activatedAt;
    }

    public void setActivatedAt(LocalDateTime activatedAt) {
        this.activatedAt = activatedAt;
    }

    @ManyToMany(fetch = FetchType.EAGER)
    @JoinTable(name = "user_role", joinColumns = @JoinColumn(name = "user_id"), inverseJoinColumns = @JoinColumn(name = "role_id"))
    private Set<Role> roles = new HashSet<>();

    @Column(name = "failed_login_attempts", nullable = false)
    @org.hibernate.annotations.ColumnDefault("0")
    private int failedLoginAttempts;

    @Column(name = "login_window_started_at")
    private LocalDateTime loginWindowStartedAt;

    @Column(name = "login_locked_until")
    private LocalDateTime loginLockedUntil;

    // getters/setters
    public Long getId() {
        return id;
    }

    public void setId(Long id) {
        this.id = id;
    }

    public String getUsername() {
        return username;
    }

    public void setUsername(String username) {
        this.username = username;
    }

    public String getPasswordHash() {
        return passwordHash;
    }

    public void setPasswordHash(String passwordHash) {
        this.passwordHash = passwordHash;
    }

    public Long getPatientId() {
        return patientId;
    }

    public void setPatientId(Long patientId) {
        this.patientId = patientId;
    }

    public Set<Role> getRoles() {
        return roles;
    }

    public void setRoles(Set<Role> roles) {
        this.roles = roles;
    }

    public Boolean getIsActive() {
        return isActive;
    }

    public void setIsActive(Boolean active) {
        isActive = active;
    }

    public Boolean getActivationPending() {
        return activationPending;
    }

    public void setActivationPending(Boolean activationPending) {
        this.activationPending = activationPending;
    }

    public int getFailedLoginAttempts() {
        return failedLoginAttempts;
    }

    public LocalDateTime getLoginWindowStartedAt() {
        return loginWindowStartedAt;
    }

    public LocalDateTime getLoginLockedUntil() {
        return loginLockedUntil;
    }

    // Kiểm tra khóa tạm thời(nếu đang khóa = true)
    public boolean isLoginTemporarilyLocked(
            LocalDateTime now) {

        return loginLockedUntil != null
                && now.isBefore(loginLockedUntil);
    }

    // Reset
    public void clearLoginFailures() {
        failedLoginAttempts = 0;
        loginWindowStartedAt = null;
        loginLockedUntil = null;
    }

    // Ghi nhận đăng nhập sai
    public void recordLoginFailure(LocalDateTime now) {

        if (isLoginTemporarilyLocked(now)) {
            return;
        }

        if (loginLockedUntil != null
                || loginWindowStartedAt == null
                || !now.isBefore(
                        loginWindowStartedAt.plusMinutes(WINDOW_MINUTES))) {

            clearLoginFailures();

            loginWindowStartedAt = now;
        }

        failedLoginAttempts++;

        if (failedLoginAttempts >= MAX_FAILURES) {
            loginLockedUntil = now.plusMinutes(LOCK_MINUTES);
        }
    }
}
