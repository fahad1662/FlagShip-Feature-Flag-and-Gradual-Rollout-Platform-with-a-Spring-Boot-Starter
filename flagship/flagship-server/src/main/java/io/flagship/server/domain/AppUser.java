package io.flagship.server.domain;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.Id;
import jakarta.persistence.Table;

@Entity
@Table(name = "app_user")
public class AppUser {
    @Id
    @GeneratedValue
    private Long id;

    @Column(nullable = false, unique = true, length = 100)
    private String username;

    @Column(nullable = false)
    private String passwordHash;

    private String displayName;

    /** System administrators can create projects and act as ADMIN in every project. */
    private boolean systemAdmin;

    protected AppUser() {
    }

    public AppUser(String username, String passwordHash, String displayName, boolean systemAdmin) {
        this.username = username;
        this.passwordHash = passwordHash;
        this.displayName = displayName;
        this.systemAdmin = systemAdmin;
    }

    public Long getId() { return id; }
    public String getUsername() { return username; }
    public String getPasswordHash() { return passwordHash; }
    public void setPasswordHash(String passwordHash) { this.passwordHash = passwordHash; }
    public String getDisplayName() { return displayName == null ? username : displayName; }
    public boolean isSystemAdmin() { return systemAdmin; }
}
