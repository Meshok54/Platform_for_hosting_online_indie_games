package ru.vlsu.myng.repositories;

import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.data.domain.PageRequest;
import ru.vlsu.myng.entities.GameVersion;

import java.util.List;

import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.junit.jupiter.api.Assumptions.assumeFalse;

/**
 * Проверка дубликата «тот же репозиторий + та же точка входа» на реальной БД.
 * Тест только читает данные.
 */
@SpringBootTest
class DuplicateEntryPointQueryTest {

    @Autowired
    private GameVersionRepository gameVersionRepository;

    @Test
    void existsActiveVersion_FindsPublishedGameWithSameEntryPointOnly() {
        List<GameVersion> versions = gameVersionRepository.findLatestApproved(PageRequest.of(0, 1));
        assumeFalse(versions.isEmpty(), "В локальной БД нет опубликованной игры");

        GameVersion version = versions.get(0);
        String repo = version.getGame().getRepo();

        assertTrue(gameVersionRepository.existsActiveVersion(repo, version.getEntryPoint(), null),
                "Та же точка входа в том же репозитории — дубликат");

        assertFalse(gameVersionRepository.existsActiveVersion(repo, "another-game/index.html", null),
                "Другая точка входа в том же репозитории — другая игра");
    }
}
