package ru.vlsu.myng.controllers;

import jakarta.persistence.EntityManager;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.data.domain.PageRequest;
import org.springframework.mock.web.MockHttpSession;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.transaction.annotation.Transactional;
import ru.vlsu.myng.entities.Game;
import ru.vlsu.myng.entities.GameVersion;
import ru.vlsu.myng.repositories.GameRepository;
import ru.vlsu.myng.repositories.GameVersionRepository;

import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assumptions.assumeFalse;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/**
 * Просмотры и запуски засчитываются один раз за браузерную сессию.
 *
 * <p>
 * Тест работает с опубликованной игрой из локальной БД внутри транзакции,
 * которая откатывается после теста, поэтому счётчики в БД не меняются.
 * </p>
 */
@SpringBootTest
@AutoConfigureMockMvc
@Transactional
class GameCountersTest {

    @Autowired
    private MockMvc mockMvc;

    @Autowired
    private GameRepository gameRepository;

    @Autowired
    private GameVersionRepository gameVersionRepository;

    @Autowired
    private EntityManager entityManager;

    private GameVersion publishedVersion() {
        List<GameVersion> versions = gameVersionRepository.findLatestApproved(PageRequest.of(0, 1));
        assumeFalse(versions.isEmpty(), "В локальной БД нет опубликованной игры");
        return versions.get(0);
    }

    private Game reload(Integer gameId) {
        entityManager.flush();
        entityManager.clear();
        return gameRepository.findById(gameId).orElseThrow();
    }

    @Test
    void gamePage_RefreshInSameSession_CountsOneView() throws Exception {
        Integer gameId = publishedVersion().getGame().getId();
        int viewsBefore = reload(gameId).getTotalViews();

        MockHttpSession session = new MockHttpSession();
        for (int i = 0; i < 3; i++) {
            mockMvc.perform(get("/games/" + gameId).session(session))
                    .andExpect(status().isOk());
        }

        assertEquals(viewsBefore + 1, reload(gameId).getTotalViews(),
                "Три открытия в одной сессии — один просмотр");

        mockMvc.perform(get("/games/" + gameId).session(new MockHttpSession()))
                .andExpect(status().isOk());

        assertEquals(viewsBefore + 2, reload(gameId).getTotalViews(),
                "Новая сессия засчитывает ещё один просмотр");
    }

    @Test
    void runningGame_RelaunchInSameSession_CountsOneLaunch() throws Exception {
        GameVersion version = publishedVersion();
        Integer gameId = version.getGame().getId();
        int launchesBefore = reload(gameId).getTotalLaunches();

        MockHttpSession session = new MockHttpSession();
        for (int i = 0; i < 3; i++) {
            mockMvc.perform(get("/running-game/" + version.getId()).session(session))
                    .andExpect(status().isOk());
        }

        assertEquals(launchesBefore + 1, reload(gameId).getTotalLaunches(),
                "Три запуска в одной сессии — один запуск");
    }
}
