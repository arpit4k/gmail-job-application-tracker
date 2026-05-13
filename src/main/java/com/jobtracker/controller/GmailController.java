package com.jobtracker.controller;

import com.jobtracker.model.JobApplication;
import com.jobtracker.model.ParsedEmail;
import com.jobtracker.service.ApplicationService;
import com.jobtracker.service.GmailService;
import jakarta.servlet.http.HttpServletResponse;
import org.springframework.web.bind.annotation.*;

import java.io.IOException;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

@RestController
@RequestMapping("/api/gmail")
public class GmailController {

    private final GmailService gmailService;
    private final ApplicationService appService;

    public GmailController(GmailService gmailService, ApplicationService appService) {
        this.gmailService = gmailService;
        this.appService = appService;
    }

    @GetMapping("/status")
    public Map<String, Object> getStatus() {
        Map<String, Object> result = new HashMap<>();
        boolean connected = gmailService.isConnected();
        result.put("connected", connected);
        result.put("credentialsConfigured", gmailService.isCredentialsConfigured());
        if (connected) result.put("email", gmailService.getConnectedEmail());
        return result;
    }

    @GetMapping("/auth")
    public void auth(HttpServletResponse response) throws IOException {
        if (!gmailService.isCredentialsConfigured()) {
            response.sendRedirect("/?gmail=no-credentials");
            return;
        }
        String authUrl = gmailService.getAuthorizationUrl();
        response.sendRedirect(authUrl);
    }

    @GetMapping("/callback")
    public void callback(@RequestParam(required = false) String code,
                         @RequestParam(required = false) String error,
                         HttpServletResponse response) throws IOException {
        if (error != null || code == null) {
            response.sendRedirect("/?gmail=error");
            return;
        }
        try {
            gmailService.handleCallback(code);
            response.sendRedirect("/?gmail=connected");
        } catch (Exception e) {
            response.sendRedirect("/?gmail=error");
        }
    }

    @PostMapping("/sync")
    public Map<String, Object> sync() throws IOException {
        List<ParsedEmail> emails = gmailService.syncEmails();
        int imported = 0;
        int skipped = 0;
        for (ParsedEmail email : emails) {
            JobApplication created = appService.createFromParsedEmail(email);
            if (created != null) imported++;
            else skipped++;
        }
        return Map.of("imported", imported, "skipped", skipped, "total", emails.size());
    }

    @GetMapping("/preview")
    public List<Map<String, Object>> preview() throws IOException {
        List<ParsedEmail> emails = gmailService.syncEmails();
        return emails.stream().map(e -> {
            boolean duplicate = appService.existsByGmailMessageId(e.getGmailMessageId());
            Map<String, Object> m = new java.util.LinkedHashMap<>();
            m.put("company", e.getCompany());
            m.put("role", e.getRole());
            m.put("date", e.getDate());
            m.put("gmailMessageId", e.getGmailMessageId());
            m.put("duplicate", duplicate);
            return m;
        }).collect(java.util.stream.Collectors.toList());
    }

    @DeleteMapping("/disconnect")
    public Map<String, Object> disconnect() {
        gmailService.disconnect();
        return Map.of("disconnected", true);
    }

    @ExceptionHandler(IllegalStateException.class)
    public Map<String, String> handleIllegalState(IllegalStateException e) {
        return Map.of("error", e.getMessage());
    }

    @ExceptionHandler(IOException.class)
    public Map<String, String> handleIOException(IOException e) {
        return Map.of("error", "Gmail error: " + e.getMessage());
    }
}
