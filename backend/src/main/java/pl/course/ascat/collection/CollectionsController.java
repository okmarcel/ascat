package pl.course.ascat.collection;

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

import pl.course.ascat.sample.SampleDto;
import pl.course.ascat.security.CurrentUser;

@RestController
@RequestMapping("/collections")
public class CollectionsController {

    public record CreateCollectionRequest(@NotBlank @Size(max = 100) String name) {
    }

    private final CollectionService service;
    private final CurrentUser currentUser;

    public CollectionsController(CollectionService service, CurrentUser currentUser) {
        this.service = service;
        this.currentUser = currentUser;
    }

    @GetMapping
    public List<CollectionService.CollectionDto> list() {
        return service.listMine(currentUser.require());
    }

    @PostMapping
    public ResponseEntity<CollectionService.CollectionDto> create(@Valid @RequestBody CreateCollectionRequest request) {
        return ResponseEntity.status(HttpStatus.CREATED).body(service.create(currentUser.require(), request.name()));
    }

    @DeleteMapping("/{id}")
    public ResponseEntity<Void> delete(@PathVariable long id) {
        service.delete(currentUser.require(), id);
        return ResponseEntity.noContent().build();
    }

    @GetMapping("/{id}/samples")
    public List<SampleDto> samples(@PathVariable long id) {
        return service.samplesIn(currentUser.require(), id);
    }

    @PostMapping("/{id}/samples/{sampleId}")
    public ResponseEntity<Void> attach(@PathVariable long id, @PathVariable long sampleId) {
        service.attach(currentUser.require(), id, sampleId);
        return ResponseEntity.status(HttpStatus.CREATED).build();
    }

    @DeleteMapping("/{id}/samples/{sampleId}")
    public ResponseEntity<Void> detach(@PathVariable long id, @PathVariable long sampleId) {
        service.detach(currentUser.require(), id, sampleId);
        return ResponseEntity.noContent().build();
    }
}
