package ru.vlsu.myng.controllers.api;

import jakarta.validation.Valid;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;
import lombok.RequiredArgsConstructor;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.*;
import ru.vlsu.myng.dto.CollectionDTO;
import ru.vlsu.myng.dto.CollectionDetails;
import ru.vlsu.myng.services.CollectionService;
import ru.vlsu.myng.services.GameService;
import ru.vlsu.myng.services.MobileAuthService.Account;
import ru.vlsu.myng.services.UserService;
import ru.vlsu.myng.utils.NotFoundException;

import java.util.Comparator;
import java.util.List;
import java.util.Map;

import static ru.vlsu.myng.config.MobileAuthConfig.COLLECTIONS_PATH;

@RestController
@RequestMapping(value = COLLECTIONS_PATH, produces = MediaType.APPLICATION_JSON_VALUE)
@RequiredArgsConstructor
public class MobileCollectionController {

    private final CollectionService collections;
    private final GameService games;
    private final UserService users;

    @GetMapping
    public CollectionIndex list(@AuthenticationPrincipal Account account,
                                @RequestParam(required = false) Integer gameId) {
        List<CollectionDetails> items = gameId == null
                ? collections.getUserCollectionPreviews(account.id())
                : collections.findAllByUserGameNotIn(account.id(), gameId).stream()
                        .map(c -> new CollectionDetails(c.getId(), c.getName(), List.of()))
                        .toList();
        return new CollectionIndex(items.stream()
                .sorted(Comparator.comparing(CollectionDetails::name, String.CASE_INSENSITIVE_ORDER)
                        .thenComparing(CollectionDetails::id))
                .toList());
    }

    @GetMapping("/{id}")
    public CollectionDetails detail(@AuthenticationPrincipal Account account, @PathVariable Integer id) {
        return collections.getOwnCollectionDetails(id, account.id());
    }

    @PostMapping(consumes = MediaType.APPLICATION_JSON_VALUE)
    public ResponseEntity<?> create(@AuthenticationPrincipal Account account,
                                    @Valid @RequestBody CollectionName request) {
        try {
            var created = collections.createCollection(users.findById(account.id()), request.name());
            return ResponseEntity.status(HttpStatus.CREATED)
                    .body(new CollectionDTO(created.getId(), created.getName()));
        } catch (DataIntegrityViolationException error) {
            if (!collections.existsByName(account.id(), request.name())) {
                throw error;
            }
            return ResponseEntity.status(HttpStatus.CONFLICT)
                    .body(Map.of("message", "Коллекция с таким названием уже есть"));
        }
    }

    @DeleteMapping("/{id}")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    public void delete(@AuthenticationPrincipal Account account, @PathVariable Integer id) {
        collections.deleteCollection(id, users.findById(account.id()));
    }

    @PutMapping("/{id}/games/{gameId}")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    public void addGame(@AuthenticationPrincipal Account account, @PathVariable Integer id,
                        @PathVariable Integer gameId) {
        if (!games.isPublished(gameId)) {
            throw new NotFoundException("Игра недоступна");
        }
        collections.addGameToCollection(id, gameId, users.findById(account.id()));
    }

    @DeleteMapping("/{id}/games/{gameId}")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    public void removeGame(@AuthenticationPrincipal Account account, @PathVariable Integer id,
                           @PathVariable Integer gameId) {
        collections.removeGameFromCollection(id, gameId, users.findById(account.id()));
    }

    public record CollectionIndex(List<CollectionDetails> items) {}

    public record CollectionName(
            @NotBlank(message = "Введите название коллекции")
            @Size(max = 255, message = "Название длиннее 255 символов")
            String name) {
        public CollectionName {
            name = name == null ? null : name.strip();
        }
    }
}
