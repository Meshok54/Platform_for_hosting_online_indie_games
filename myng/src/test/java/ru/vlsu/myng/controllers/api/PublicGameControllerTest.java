package ru.vlsu.myng.controllers.api;

import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.WebMvcTest;
import org.springframework.boot.test.mock.mockito.MockBean;
import org.springframework.context.annotation.Import;
import org.springframework.data.domain.PageImpl;
import org.springframework.data.domain.PageRequest;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.MockMvc;
import ru.vlsu.myng.config.BanFilter;
import ru.vlsu.myng.config.SecurityConfig;
import ru.vlsu.myng.dto.CatalogGameDTO;
import ru.vlsu.myng.dto.GameFilterDTO;
import ru.vlsu.myng.dto.PublicGameDTO;
import ru.vlsu.myng.entities.Game;
import ru.vlsu.myng.repositories.BanRepository;
import ru.vlsu.myng.repositories.UserRepository;
import ru.vlsu.myng.services.CustomUserDetailsService;
import ru.vlsu.myng.services.GameService;
import ru.vlsu.myng.utils.NotFoundException;

import java.util.List;
import java.util.Set;

import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.content;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@WebMvcTest(controllers = PublicGameController.class)
@Import({SecurityConfig.class, BanFilter.class, CustomUserDetailsService.class})
class PublicGameControllerTest {

    @Autowired private MockMvc mvc;
    @MockBean private GameService games;
    @MockBean private UserRepository userRepository;
    @MockBean private BanRepository banRepository;

    @Test
    void anonymousCatalogPassesFiltersAndReturnsPage() throws Exception {
        GameFilterDTO expected = new GameFilterDTO();
        expected.setSearch("runner");
        expected.setGenre(Game.Genre.platformer);
        expected.setTags(Set.of("2d", "retro"));
        expected.setDeveloperId(4);
        expected.setMinRating(3.0);
        expected.setSort("popular_by_views");
        PageRequest page = PageRequest.of(1, 2);
        CatalogGameDTO game = CatalogGameDTO.builder().id(42).name("Space Runner").build();
        when(games.getFilteredGames(expected, page)).thenReturn(new PageImpl<>(List.of(game), page, 3));

        mvc.perform(get("/api/v1/games")
                        .param("search", " runner ").param("genre", "platformer")
                        .param("tags", "2d", "retro").param("developerId", "4").param("minRating", "3")
                        .param("sort", "popular").param("page", "1").param("size", "2"))
                .andExpect(status().isOk())
                .andExpect(content().contentTypeCompatibleWith(MediaType.APPLICATION_JSON))
                .andExpect(jsonPath("$.items[0].id").value(42))
                .andExpect(jsonPath("$.page").value(1))
                .andExpect(jsonPath("$.totalPages").value(2));
    }

    @Test
    void anonymousGameReturnsPublicJson() throws Exception {
        when(games.getPublicGame(42)).thenReturn(new PublicGameDTO(
                42, "Space Runner", "Description", Game.Genre.platformer,
                new PublicGameDTO.Developer(4, "author"), List.of("2d"), null,
                0.0, 0, 0, 0, null, null, List.of()));

        mvc.perform(get("/api/v1/games/42"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.developer.username").value("author"))
                .andExpect(jsonPath("$.developer.email").doesNotExist());
    }

    @Test
    void unavailableGameReturnsJson404() throws Exception {
        when(games.getPublicGame(42)).thenThrow(new NotFoundException("Игра не найдена"));
        mvc.perform(get("/api/v1/games/42"))
                .andExpect(status().isNotFound())
                .andExpect(jsonPath("$.message").value("Игра не найдена"));
    }

    @Test
    void invalidFilterReturnsJson400() throws Exception {
        mvc.perform(get("/api/v1/games").param("genre", "unknown"))
                .andExpect(status().isBadRequest())
                .andExpect(content().contentTypeCompatibleWith(MediaType.APPLICATION_JSON));
    }
}
