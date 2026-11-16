package pl.course.ascat.report;

import java.util.List;

import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import pl.course.ascat.AscatProperties;
import pl.course.ascat.security.AuthPrincipal;
import pl.course.ascat.security.CurrentUser;
import pl.course.ascat.web.ApiException;

/** Requirement 4.0: reports are plain reads over the SQL views - no aggregation repeated in Java. */
@RestController
@RequestMapping("/reports")
public class ReportsController {

    private final ReportRepository repository;
    private final CurrentUser currentUser;
    private final boolean activityAdminOnly;

    public ReportsController(ReportRepository repository, CurrentUser currentUser, AscatProperties properties) {
        this.repository = repository;
        this.currentUser = currentUser;
        this.activityAdminOnly = properties.reports().activityAdminOnly();
    }

    @GetMapping("/popularity")
    public List<ReportRepository.PopularityRow> popularity() {
        currentUser.require();
        return repository.popularity();
    }

    @GetMapping("/activity")
    public List<ReportRepository.ActivityRow> activity() {
        AuthPrincipal caller = currentUser.require();
        if (activityAdminOnly && !caller.isAdmin()) {
            throw ApiException.forbidden("The activity report is restricted to administrators");
        }
        return repository.activity();
    }

    @GetMapping("/tags")
    public List<ReportRepository.TagUsageRow> tags() {
        currentUser.require();
        return repository.tagUsage();
    }
}
