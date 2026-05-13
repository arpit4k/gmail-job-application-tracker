package com.jobtracker.service;

import com.google.api.client.auth.oauth2.Credential;
import com.google.api.client.googleapis.auth.oauth2.GoogleAuthorizationCodeFlow;
import com.google.api.client.googleapis.auth.oauth2.GoogleClientSecrets;
import com.google.api.client.googleapis.auth.oauth2.GoogleTokenResponse;
import com.google.api.client.googleapis.javanet.GoogleNetHttpTransport;
import com.google.api.client.http.javanet.NetHttpTransport;
import com.google.api.client.json.gson.GsonFactory;
import com.google.api.client.util.store.FileDataStoreFactory;
import com.google.api.services.gmail.Gmail;
import com.google.api.services.gmail.GmailScopes;
import com.google.api.services.gmail.model.ListMessagesResponse;
import com.google.api.services.gmail.model.Message;
import com.google.api.services.gmail.model.MessagePartHeader;
import com.jobtracker.model.ParsedEmail;
import org.springframework.stereotype.Service;

import java.io.*;
import java.security.GeneralSecurityException;
import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneId;
import java.util.*;
import java.util.regex.*;

@Service
public class GmailService {

    private static final String APP_NAME = "Job Tracker";
    private static final GsonFactory JSON_FACTORY = GsonFactory.getDefaultInstance();
    private static final String DATA_DIR = System.getProperty("user.home") + "/.job-tracker";
    private static final String TOKENS_DIR = DATA_DIR + "/tokens";
    private static final String CREDENTIALS_PATH = DATA_DIR + "/credentials.json";
    private static final String REDIRECT_URI = "http://localhost:8080/api/gmail/callback";
    private static final List<String> SCOPES = List.of(GmailScopes.GMAIL_READONLY);

    private static final String GMAIL_QUERY =
            "subject:\"thank you for applying\" OR " +
            "subject:\"thank you for your application\" OR " +
            "subject:\"application received\" OR " +
            "subject:\"received your application\" OR " +
            "subject:\"application submitted\" OR " +
            "subject:\"your application to\" OR " +
            "subject:\"your application for\" OR " +
            "subject:\"application confirmation\" OR " +
            "subject:\"thank you for your interest\" OR " +
            "subject:\"we received your application\" OR " +
            "subject:\"we received your resume\" OR " +
            "subject:\"you applied to\" OR " +
            "subject:\"you applied for\" OR " +
            "subject:\"applied for the\" OR " +
            "subject:\"indeed application\" OR " +
            "subject:\"application update\"";

    private GoogleAuthorizationCodeFlow flow;
    private NetHttpTransport httpTransport;

    public GmailService() throws GeneralSecurityException, IOException {
        httpTransport = GoogleNetHttpTransport.newTrustedTransport();
    }

    public boolean isCredentialsConfigured() {
        return new File(CREDENTIALS_PATH).exists();
    }

    private GoogleAuthorizationCodeFlow getFlow() throws IOException {
        if (flow == null) {
            File credFile = new File(CREDENTIALS_PATH);
            if (!credFile.exists()) {
                throw new FileNotFoundException(
                        "credentials.json not found. Please place it at: " + CREDENTIALS_PATH);
            }
            try (var in = new FileInputStream(credFile)) {
                var secrets = GoogleClientSecrets.load(JSON_FACTORY, new InputStreamReader(in));
                flow = new GoogleAuthorizationCodeFlow.Builder(httpTransport, JSON_FACTORY, secrets, SCOPES)
                        .setDataStoreFactory(new FileDataStoreFactory(new File(TOKENS_DIR)))
                        .setAccessType("offline")
                        .build();
            }
        }
        return flow;
    }

    public String getAuthorizationUrl() throws IOException {
        return getFlow().newAuthorizationUrl()
                .setRedirectUri(REDIRECT_URI)
                .set("prompt", "consent")
                .build();
    }

    public void handleCallback(String code) throws IOException {
        GoogleTokenResponse response = getFlow().newTokenRequest(code)
                .setRedirectUri(REDIRECT_URI)
                .execute();
        getFlow().createAndStoreCredential(response, "user");
    }

    public boolean isConnected() {
        try {
            if (!isCredentialsConfigured()) return false;
            Credential cred = getFlow().loadCredential("user");
            return cred != null && cred.getAccessToken() != null;
        } catch (Exception e) {
            return false;
        }
    }

    public String getConnectedEmail() {
        try {
            Credential cred = getFlow().loadCredential("user");
            if (cred == null || cred.getAccessToken() == null) return null;
            Gmail gmail = new Gmail.Builder(httpTransport, JSON_FACTORY, cred)
                    .setApplicationName(APP_NAME).build();
            return gmail.users().getProfile("me").execute().getEmailAddress();
        } catch (Exception e) {
            return null;
        }
    }

    public void disconnect() {
        try {
            if (flow != null) {
                flow.getCredentialDataStore().delete("user");
            }
        } catch (Exception ignored) {}
        flow = null;
    }

    public List<ParsedEmail> syncEmails() throws IOException {
        Credential cred = getFlow().loadCredential("user");
        if (cred == null) throw new IllegalStateException("Gmail not connected");

        // Refresh token if needed
        if (cred.getExpiresInSeconds() != null && cred.getExpiresInSeconds() < 60) {
            cred.refreshToken();
        }

        Gmail gmail = new Gmail.Builder(httpTransport, JSON_FACTORY, cred)
                .setApplicationName(APP_NAME)
                .build();

        ListMessagesResponse listResp = gmail.users().messages()
                .list("me")
                .setQ(GMAIL_QUERY)
                .setMaxResults(200L)
                .execute();

        List<ParsedEmail> results = new ArrayList<>();
        if (listResp.getMessages() == null) return results;

        for (var msgRef : listResp.getMessages()) {
            try {
                Message msg = gmail.users().messages().get("me", msgRef.getId())
                        .setFormat("metadata")
                        .setMetadataHeaders(List.of("Subject", "From", "Date"))
                        .execute();
                ParsedEmail parsed = parseMessage(msg);
                if (parsed != null) results.add(parsed);
            } catch (Exception ignored) {}
        }
        return results;
    }

    private ParsedEmail parseMessage(Message msg) {
        String subject = getHeader(msg, "Subject");
        String from = getHeader(msg, "From");
        String dateHeader = getHeader(msg, "Date");

        if (subject == null || subject.isBlank()) return null;
        if (!isJobApplicationEmail(subject)) return null;

        String company = extractCompany(subject, from);
        String role = extractRole(subject);
        LocalDate date = parseDate(msg.getInternalDate(), dateHeader);

        return new ParsedEmail(msg.getId(), company, role, date);
    }

    private boolean isJobApplicationEmail(String subject) {
        String s = subject.toLowerCase();
        return s.contains("thank you for applying")
                || s.contains("thank you for your application")
                || s.contains("application received")
                || s.contains("received your application")
                || s.contains("application submitted")
                || s.contains("application confirmation")
                || s.contains("your application to")
                || s.contains("thank you for your interest")
                || s.contains("we received your resume")
                || s.contains("application for");
    }

    private String extractCompany(String subject, String from) {
        // Try subject patterns: "applying to/at Company", "application to/at Company", "interest in Company"
        Pattern[] subjectPatterns = {
                Pattern.compile("(?:applying (?:to|at)|application (?:to|at|for)|interest in)\\s+([A-Z][\\w&.,'-]{1,40}(?:\\s+[A-Z][\\w&.,'-]{1,30}){0,4}?)(?=\\s+\\d{4}\\b|\\s+(?:MBA|MS|PhD|MiM|MPA|MPP|Events?|Program|Intern|Fellowship|Cohort|Class|Round|Season)\\b|\\s*[!.,]|\\s*-|\\s*$)", Pattern.CASE_INSENSITIVE),
                Pattern.compile("(?:\\bat\\b)\\s+([A-Z][\\w&.,'-]{1,30}(?:\\s+[A-Z][\\w&.,'-]{1,20}){0,3}?)(?=\\s+\\d{4}\\b|\\s+(?:MBA|MS|PhD|Events?|Program|Intern|Fellowship)\\b|\\s*[!.,]|\\s*$)", Pattern.CASE_INSENSITIVE),
        };
        for (Pattern p : subjectPatterns) {
            Matcher m = p.matcher(subject);
            if (m.find()) {
                String name = m.group(1).trim().replaceAll("[.,!]+$", "");
                if (!name.isBlank() && name.length() > 1) return capitalize(name);
            }
        }

        // Try display name from "From" header: "Google Recruiting <jobs@google.com>"
        Matcher displayName = Pattern.compile("^([^<@]+?)(?:\\s+<|$)").matcher(from != null ? from : "");
        if (displayName.find()) {
            String name = displayName.group(1).trim()
                    .replaceAll("(?i)\\s*(recruiting|talent|careers|hiring|noreply|no-reply).*", "")
                    .trim();
            if (!name.isBlank() && name.length() > 1) return capitalize(name);
        }

        // Fall back to email domain
        Matcher emailMatcher = Pattern.compile("@([\\w.-]+)").matcher(from != null ? from : "");
        if (emailMatcher.find()) {
            String domain = emailMatcher.group(1);
            String[] parts = domain.split("\\.");
            if (parts.length >= 2) {
                String company = parts[parts.length - 2];
                // Skip generic ATS domains
                Set<String> ats = Set.of("greenhouse", "lever", "workday", "taleo", "icims", "smartrecruiters", "ashbyhq");
                if (!ats.contains(company.toLowerCase())) {
                    return capitalize(company);
                }
            }
        }

        return "Unknown Company";
    }

    private String extractRole(String subject) {
        Pattern[] patterns = {
                Pattern.compile("(?:application for|applying for|position of|role of)\\s+([\\w\\s/-]{2,50}?)(?:\\s+at\\b|\\s*[.,!]|\\s*$)", Pattern.CASE_INSENSITIVE),
                Pattern.compile("application received[:\\s-]+([\\w\\s/-]{2,50}?)(?:\\s+at\\b|\\s*[-,.]|\\s*$)", Pattern.CASE_INSENSITIVE),
        };
        for (Pattern p : patterns) {
            Matcher m = p.matcher(subject);
            if (m.find()) {
                String role = m.group(1).trim().replaceAll("[.,!]+$", "");
                if (!role.isBlank()) return capitalize(role);
            }
        }
        return "Position Applied";
    }

    private LocalDate parseDate(Long internalDateMs, String dateHeader) {
        if (internalDateMs != null && internalDateMs > 0) {
            return Instant.ofEpochMilli(internalDateMs).atZone(ZoneId.systemDefault()).toLocalDate();
        }
        return LocalDate.now();
    }

    private String getHeader(Message msg, String name) {
        if (msg.getPayload() == null || msg.getPayload().getHeaders() == null) return "";
        return msg.getPayload().getHeaders().stream()
                .filter(h -> h.getName().equalsIgnoreCase(name))
                .map(MessagePartHeader::getValue)
                .findFirst().orElse("");
    }

    private String capitalize(String s) {
        if (s == null || s.isBlank()) return s;
        String[] words = s.trim().split("\\s+");
        StringBuilder sb = new StringBuilder();
        for (String w : words) {
            if (!w.isEmpty()) {
                sb.append(Character.toUpperCase(w.charAt(0)));
                if (w.length() > 1) sb.append(w.substring(1));
                sb.append(' ');
            }
        }
        return sb.toString().trim();
    }
}
