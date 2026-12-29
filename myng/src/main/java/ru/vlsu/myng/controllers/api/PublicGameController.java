package ru.vlsu.myng.controllers.api;

import lombok.RequiredArgsConstructor;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageRequest;
import org.springframework.http.MediaType;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;
import ru.vlsu.myng.dto.CatalogGameDTO;
import ru.vlsu.myng.dto.GameFilterDTO;
import ru.vlsu.myng.dto.PublicGameDTO;
import ru.vlsu.myng.entities.Game;
import ru.vlsu.myng.services.GameService;
import ru.vlsu.myng.utils.PageLimits;

import java.util.List;
import java.util.Set;

@RestController
@RequestMapping(value = "/api/v1/games", produces = MediaType.APPLICATION_JSON_VALUE)
@RequiredArgsConstructor
public class PublicGameController {

    private static final Set<String> SORTS =
            Set.of("newest", "oldest", "rating_high", "rating_low", "popular");

    private final GameService gameService;

    @GetMapping
    public CatalogPage catalog(
            @RequestParam(required = false) String search,
            @RequestParam(required = false) Game.Genre genre,
            @RequestParam(required = false) Set<String> tags,
            @RequestParam(required = false) Integer developerId,
            @RequestParam(required = false) String developerUsername,
            @RequestParam(required = false) Double minRating,
            @RequestParam(defaultValue = "newest") String sort,
            @RequestParam(defaultValue = "0") int page,
            @RequestParam(defaultValue = "12") int size) {

        if (!SORTS.contains(sort)) {
            throw new IllegalArgumentException("Неизвестный способ сортировки");
        }
        if (minRating != null && (!Double.isFinite(minRating) || minRating < 0 || minRating > 5)) {
            throw new IllegalArgumentException("Минимальный рейтинг должен быть от 0 до 5");
        }

        GameFilterDTO filter = new GameFilterDTO();
        filter.setSearch(search == null ? null : search.trim());
        filter.setGenre(genre);
        filter.setTags(tags == null || tags.isEmpty() ? null : tags);
        filter.setDeveloperId(developerId);
        filter.setDeveloperUsername(developerUsername);
        filter.setMinRating(minRating);
        filter.setSort("popular".equals(sort) ? "popular_by_views" : sort);

        Page<CatalogGameDTO> result = gameService.getFilteredGames(
                filter, PageRequest.of(PageLimits.page(page), PageLimits.size(size)));
        return new CatalogPage(result.getContent(), result.getNumber(), result.getSize(),
                result.getTotalElements(), result.getTotalPages());
    }

    @GetMapping("/tags")
    public Suggestions tags(@RequestParam(defaultValue = "") String query) {
        return new Suggestions(gameService.searchCatalogTags(query.trim()));
    }

    @GetMapping("/developers")
    public Suggestions developers(@RequestParam(defaultValue = "") String query) {
        return new Suggestions(gameService.searchCatalogDevelopers(query.trim()));
    }

    public record Suggestions(List<String> items) {}

    @GetMapping("/{id}")
    public PublicGameDTO game(@PathVariable Integer id) {
        return gameService.getPublicGame(id);
    }

    public record CatalogPage(
            List<CatalogGameDTO> items, int page, int size, long totalElements, int totalPages) {
    }
}
