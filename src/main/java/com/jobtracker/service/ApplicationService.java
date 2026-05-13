package com.jobtracker.service;

import com.jobtracker.model.ApplicationStatus;
import com.jobtracker.model.JobApplication;
import com.jobtracker.model.ParsedEmail;
import com.jobtracker.repository.JobApplicationRepository;
import org.springframework.stereotype.Service;

import java.time.DayOfWeek;
import java.time.LocalDate;
import java.time.format.DateTimeFormatter;
import java.time.temporal.TemporalAdjusters;
import java.util.*;
import java.util.stream.Collectors;

@Service
public class ApplicationService {

    private final JobApplicationRepository repo;
    private static final int FOLLOW_UP_DAYS = 14;

    public ApplicationService(JobApplicationRepository repo) {
        this.repo = repo;
    }

    public List<JobApplication> getAll(String search, String status) {
        boolean hasSearch = search != null && !search.isBlank();
        boolean hasStatus = status != null && !status.isBlank();

        if (hasSearch && hasStatus) {
            return repo.searchByQueryAndStatus(search, ApplicationStatus.valueOf(status));
        } else if (hasSearch) {
            return repo.searchByQuery(search);
        } else if (hasStatus) {
            return repo.findByStatus(ApplicationStatus.valueOf(status));
        } else {
            return repo.findAllByOrderByAppliedDateDesc();
        }
    }

    public JobApplication getById(Long id) {
        return repo.findById(id).orElseThrow(() -> new NoSuchElementException("Application not found: " + id));
    }

    public JobApplication create(JobApplication app) {
        app.setId(null);
        return repo.save(app);
    }

    public JobApplication update(Long id, JobApplication updated) {
        JobApplication existing = getById(id);
        existing.setCompany(updated.getCompany());
        existing.setRole(updated.getRole());
        existing.setAppliedDate(updated.getAppliedDate());
        existing.setResumeVersion(updated.getResumeVersion());
        existing.setStatus(updated.getStatus());
        existing.setJobUrl(updated.getJobUrl());
        existing.setNotes(updated.getNotes());
        return repo.save(existing);
    }

    public void delete(Long id) {
        repo.deleteById(id);
    }

    public void bulkDelete(List<Long> ids) {
        repo.deleteAllById(ids);
    }

    public boolean existsByGmailMessageId(String gmailMessageId) {
        return repo.existsByGmailMessageId(gmailMessageId);
    }

    public JobApplication createFromParsedEmail(ParsedEmail email) {
        if (repo.existsByGmailMessageId(email.getGmailMessageId())) {
            return null;
        }
        var app = new JobApplication();
        app.setCompany(email.getCompany());
        app.setRole(email.getRole());
        app.setAppliedDate(email.getDate() != null ? email.getDate() : LocalDate.now());
        app.setStatus(ApplicationStatus.APPLIED);
        app.setGmailMessageId(email.getGmailMessageId());
        return repo.save(app);
    }

    public Map<String, Object> getStats() {
        List<JobApplication> all = repo.findAllByOrderByAppliedDateDesc();
        Map<String, Object> stats = new LinkedHashMap<>();

        stats.put("total", all.size());

        // Count by status
        Map<String, Long> byStatus = Arrays.stream(ApplicationStatus.values())
                .collect(Collectors.toMap(
                        Enum::name,
                        s -> all.stream().filter(a -> a.getStatus() == s).count(),
                        (a, b) -> a,
                        LinkedHashMap::new
                ));
        stats.put("byStatus", byStatus);

        // Response rate: applications that moved past APPLIED
        long responded = all.stream()
                .filter(a -> a.getStatus() != ApplicationStatus.APPLIED && a.getStatus() != ApplicationStatus.GHOSTED)
                .count();
        stats.put("responseRate", all.isEmpty() ? 0.0 : (double) responded / all.size());

        // Applications per week (last 12 weeks)
        stats.put("byWeek", buildWeeklyData(all));

        // Resume effectiveness
        stats.put("byResume", buildResumeData(all));

        // Needs follow-up: still APPLIED after 14 days
        LocalDate cutoff = LocalDate.now().minusDays(FOLLOW_UP_DAYS);
        stats.put("needsFollowUp", repo.findNeedsFollowUp(cutoff));

        return stats;
    }

    private List<Map<String, Object>> buildWeeklyData(List<JobApplication> all) {
        DateTimeFormatter fmt = DateTimeFormatter.ofPattern("MM/dd");
        List<Map<String, Object>> weeks = new ArrayList<>();
        LocalDate today = LocalDate.now();

        for (int i = 11; i >= 0; i--) {
            LocalDate weekStart = today.minusWeeks(i).with(TemporalAdjusters.previousOrSame(DayOfWeek.MONDAY));
            LocalDate weekEnd = weekStart.plusDays(6);
            long count = all.stream()
                    .filter(a -> a.getAppliedDate() != null
                            && !a.getAppliedDate().isBefore(weekStart)
                            && !a.getAppliedDate().isAfter(weekEnd))
                    .count();
            weeks.add(Map.of("week", weekStart.format(fmt), "count", count));
        }
        return weeks;
    }

    private List<Map<String, Object>> buildResumeData(List<JobApplication> all) {
        Map<String, List<JobApplication>> byResume = all.stream()
                .filter(a -> a.getResumeVersion() != null && !a.getResumeVersion().isBlank())
                .collect(Collectors.groupingBy(JobApplication::getResumeVersion));

        return byResume.entrySet().stream()
                .map(e -> {
                    List<JobApplication> apps = e.getValue();
                    long responses = apps.stream()
                            .filter(a -> a.getStatus() != ApplicationStatus.APPLIED && a.getStatus() != ApplicationStatus.GHOSTED)
                            .count();
                    double rate = apps.isEmpty() ? 0.0 : (double) responses / apps.size();
                    Map<String, Object> m = new LinkedHashMap<>();
                    m.put("version", e.getKey());
                    m.put("total", apps.size());
                    m.put("responses", (int) responses);
                    m.put("responseRate", rate);
                    return m;
                })
                .sorted(Comparator.comparingInt(m -> -((int) ((Map<?, ?>) m).get("total"))))
                .collect(Collectors.toList());
    }
}
