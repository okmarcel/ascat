package pl.course.ascat.sample;

import java.net.URI;
import java.util.Map;

import jakarta.validation.Valid;

import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.multipart.MultipartFile;

import pl.course.ascat.security.CurrentUser;
import pl.course.ascat.web.ApiException;

@RestController
@RequestMapping("/samples")
public class SampleController {

    private final SampleService service;
    private final CurrentUser currentUser;

    public SampleController(SampleService service, CurrentUser currentUser) {
        this.service = service;
        this.currentUser = currentUser;
    }

    @GetMapping
    public SamplePage list(@RequestParam Map<String, String> params) {
        return service.list(params);
    }

    @PostMapping(consumes = org.springframework.http.MediaType.MULTIPART_FORM_DATA_VALUE)
    public ResponseEntity<SampleDetailDto> create(
            @RequestParam("file") MultipartFile file,
            @RequestParam("name") String name,
            @RequestParam(value = "bpm", required = false) String bpm,
            @RequestParam(value = "length_seconds", required = false) String lengthSeconds,
            @RequestParam(value = "tags", required = false) String tags) {

        SampleDetailDto created = service.create(
                currentUser.require(),
                file,
                name,
                parseInteger(bpm, "bpm"),
                parseDouble(lengthSeconds, "length_seconds"),
                SampleService.splitTags(tags));

        return ResponseEntity.status(HttpStatus.CREATED)
                .location(URI.create("/samples/" + created.id()))
                .body(created);
    }

    @GetMapping("/{id}")
    public SampleDetailDto detail(@PathVariable long id) {
        return service.detail(id);
    }

    @PutMapping("/{id}")
    public SampleDetailDto update(@PathVariable long id, @Valid @RequestBody EditSampleRequest request) {
        return service.update(currentUser.require(), id, request);
    }

    @DeleteMapping("/{id}")
    public ResponseEntity<Void> delete(@PathVariable long id) {
        service.softDelete(currentUser.require(), id);
        return ResponseEntity.noContent().build();
    }

    /** Streams the audio file; the download event is recorded before the body is sent. */
    @GetMapping("/{id}/download")
    public ResponseEntity<org.springframework.core.io.Resource> download(@PathVariable long id) {
        DownloadResponse response = service.download(currentUser.require(), id);
        org.springframework.core.io.Resource resource =
                new org.springframework.core.io.FileSystemResource(response.file());
        return ResponseEntity.ok()
                .contentType(MediaType.parseMediaType(response.contentType()))
                .header(HttpHeaders.CONTENT_DISPOSITION, "attachment; filename=\"" + response.filename() + "\"")
                .contentLength(response.size())
                .body(resource);
    }

    @PostMapping("/{id}/tags")
    public SampleDetailDto addTags(@PathVariable long id, @Valid @RequestBody TagAttachRequest request) {
        return service.attachTags(currentUser.require(), id, request.tags());
    }

    @DeleteMapping("/{id}/tags/{name}")
    public SampleDetailDto removeTag(@PathVariable long id, @PathVariable String name) {
        return service.detachTag(currentUser.require(), id, name);
    }

    @PostMapping("/{id}/ratings")
    public ResponseEntity<SampleDetailDto> rate(@PathVariable long id, @Valid @RequestBody RatingRequest request) {
        SampleDetailDto updated = service.rate(currentUser.require(), id, request.rating());
        return ResponseEntity.status(HttpStatus.CREATED).location(URI.create("/samples/" + id)).body(updated);
    }

    private Integer parseInteger(String raw, String field) {
        if (raw == null || raw.isBlank()) {
            return null;
        }
        try {
            return Integer.valueOf(raw.trim());
        } catch (NumberFormatException ex) {
            throw ApiException.badRequest("Field '" + field + "' must be an integer");
        }
    }

    private Double parseDouble(String raw, String field) {
        if (raw == null || raw.isBlank()) {
            return null;
        }
        try {
            return Double.valueOf(raw.trim());
        } catch (NumberFormatException ex) {
            throw ApiException.badRequest("Field '" + field + "' must be a number");
        }
    }
}
