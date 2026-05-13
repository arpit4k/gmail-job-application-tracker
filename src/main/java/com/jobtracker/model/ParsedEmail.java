package com.jobtracker.model;

import java.time.LocalDate;

public class ParsedEmail {
    private String gmailMessageId;
    private String company;
    private String role;
    private LocalDate date;
    private boolean alreadyImported;

    public ParsedEmail() {}

    public ParsedEmail(String gmailMessageId, String company, String role, LocalDate date) {
        this.gmailMessageId = gmailMessageId;
        this.company = company;
        this.role = role;
        this.date = date;
    }

    public String getGmailMessageId() { return gmailMessageId; }
    public void setGmailMessageId(String v) { this.gmailMessageId = v; }

    public String getCompany() { return company; }
    public void setCompany(String v) { this.company = v; }

    public String getRole() { return role; }
    public void setRole(String v) { this.role = v; }

    public LocalDate getDate() { return date; }
    public void setDate(LocalDate v) { this.date = v; }

    public boolean isAlreadyImported() { return alreadyImported; }
    public void setAlreadyImported(boolean v) { this.alreadyImported = v; }
}
