package pl.course.ascat.tag;

import java.net.URI;
import java.util.List;
import jakarta.validation.Valid;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/tags")
public class TagController {
    private final TagRepository repository;

    public TagController(TagRepository repository) {
        this.repository = repository;
    }

    @GetMapping
    public List<TagDto> list() {
        return repository.findAll();
    }

    @PostMapping
    public ResponseEntity<TagDto> create(@Valid @RequestBody CreateTagRequest request) {
        TagDto created = repository.create(request.name());
        return ResponseEntity.status(HttpStatus.CREATED)
                .location(URI.create("/tags/" + created.id()))
                .body(created);
    }
}
