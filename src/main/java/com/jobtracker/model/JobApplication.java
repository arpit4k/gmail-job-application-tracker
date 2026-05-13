package com.jobtracker.model;

import jakarta.persistence.*;
import java.time.LocalDate;
import java.time.LocalDateTime;

@Entity
@Table(name = "job_applications")
public class JobApplication {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(nullable = false)
    private String company;

    @Column(nullable = false)
    private String role;

    private LocalDate appliedDate;

    private String resumeVersion;

    @Enumerated(EnumType.STRING)
    private ApplicationStatus status = ApplicationStatus.APPLIED;

    @Column(length = 2048)
    private String jobUrl;

    @Column(length = 4096)
    private String notes;

    @Column(unique = true)
    private String gmailMessageId;

    private LocalDateTime createdAt;
    private LocalDateTime updatedAt;

    @PrePersist
    protected void onCreate() {
        createdAt = LocalDateTime.now();
        updatedAt = LocalDateTime.now();
        if (appliedDate == null) appliedDate = LocalDate.now();
    }

    @PreUpdate
    protected void onUpdate() {
        updatedAt = LocalDateTime.now();
    }

    public Long getId() { return id; }
    public void setId(Long v) { this.id = v; }

    public String getCompany() { return company; }
    public void setCompany(String v) { this.company = v; }

    public String getRole() { return role; }
    public void setRole(String v) { this.role = v; }

    public LocalDate getAppliedDate() { return appliedDate; }
    public void setAppliedDate(LocalDate v) { this.appliedDate = v; }

    public String getResumeVersion() { return resumeVersion; }
    public void setResumeVersion(String v) { this.resumeVersion = v; }

    public ApplicationStatus getStatus() { return status; }
    public void setStatus(ApplicationStatus v) { this.status = v; }

    public String getJobUrl() { return jobUrl; }
    public void setJobUrl(String v) { this.jobUrl = v; }

    public String getNotes() { return notes; }
    public void setNotes(String v) { this.notes = v; }

    public String getGmailMessageId() { return gmailMessageId; }
    public void setGmailMessageId(String v) { this.gmailMessageId = v; }

    public LocalDateTime getCreatedAt() { return createdAt; }
    public LocalDateTime getUpdatedAt() { return updatedAt; }
}
