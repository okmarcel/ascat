package pl.course.ascat.tag;

import java.util.List;

import jakarta.validation.Valid;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;

import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import pl.course.ascat.web.ApiException;

@RestController
@RequestMapping("/tags")
public class TagController {

    public record TagDto(String name, long activeCount) {
    }

    public record CreateTagRequest(@NotBlank @Size(max = 50) String name) {
    }

    private final TagRepository repository;

    public TagController(TagRepository repository) {
        this.repository = repository;
    }

    @GetMapping
    public List<TagDto> list() {
        return repository.list().stream()
                .map(row -> new TagDto(row.name(), row.activeSampleCount()))
                .toList();
    }

    @PostMapping
    public ResponseEntity<TagDto> create(@Valid @RequestBody CreateTagRequest request) {
        String name = request.name().trim();
        if (name.isEmpty() || name.contains(" ")) {
            throw ApiException.badRequest("Tag name must be non-empty and contain no whitespace");
        }
        if (repository.exists(name)) {
            throw ApiException.conflict("Tag '" + name + "' already exists");
        }
        repository.insert(name);
        return ResponseEntity.status(HttpStatus.CREATED).body(new TagDto(name, 0));
    }

    @DeleteMapping("/{name}")
    public ResponseEntity<Void> delete(@PathVariable String name) {
        if (repository.delete(name) == 0) {
            throw ApiException.notFound("Tag '" + name + "' does not exist");
        }
        return ResponseEntity.noContent().build();
    }
}
