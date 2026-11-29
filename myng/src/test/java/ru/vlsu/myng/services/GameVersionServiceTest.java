package ru.vlsu.myng.services;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.mockito.ArgumentCaptor;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.security.access.AccessDeniedException;
import ru.vlsu.myng.entities.User;
import ru.vlsu.myng.utils.GithubException;
import ru.vlsu.myng.utils.NotFoundException;
import org.springframework.test.util.ReflectionTestUtils;
import ru.vlsu.myng.dto.PublishGameVersionRequest;
import ru.vlsu.myng.entities.Game;
import ru.vlsu.myng.entities.GameVersion;
import ru.vlsu.myng.entities.ModerationVerdict;
import ru.vlsu.myng.repositories.GameRepository;
import ru.vlsu.myng.repositories.GameVersionRepository;
import ru.vlsu.myng.repositories.ModerationVerdictRepository;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Instant;
import java.util.List;
import java.util.Optional;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.*;

import org.junit.jupiter.api.extension.ExtendWith;

@ExtendWith(MockitoExtension.class)
class GameVersionServiceTest {

    @Mock
    private GameVersionRepository gameVersionRepository;

    @Mock
    private ModerationVerdictRepository moderationVerdictRepository;

    @Mock
    private GameRepository gameRepository;

    @Mock
    private GameService gameService;

    @Mock
    private GithubService githubService;

    @InjectMocks
    private GameVersionService gameVersionService;

    @TempDir
    Path tempDir;

    @BeforeEach
    void setUp() {
        ReflectionTestUtils.setField(
                gameVersionService,
                "storagePath",
                tempDir.toString()
        );

        ReflectionTestUtils.setField(
                gameVersionService,
                "gamesBaseUrl",
                "http://127.0.0.1:8082"
        );
    }

    @Test
    void shouldResolveEntryPointOnGamesOrigin() {
        Game game = new Game();
        game.setId(7);

        GameVersion version = new GameVersion();
        version.setId(14);
        version.setGame(game);
        version.setEntryPoint("index.html");

        assertEquals(
                "http://127.0.0.1:8082/static/gamefiles/game_7/ver_14/index.html",
                gameVersionService.resolveEntryPoint(version)
        );
    }

    @Test
    void shouldDeleteVersionFilesFromStoragePath() throws IOException {
        User developer = new User();
        developer.setId(1);

        Game game = new Game();
        game.setId(7);
        game.setDeveloper(developer);

        GameVersion version = new GameVersion();
        version.setId(14);
        version.setGame(game);

        Path versionDir = tempDir
                .resolve("gamefiles")
                .resolve("game_7")
                .resolve("ver_14");

        Files.createDirectories(versionDir.resolve("assets"));
        Files.writeString(versionDir.resolve("index.html"), "<html></html>");
        Files.writeString(versionDir.resolve("assets").resolve("main.js"), "// game");

        when(gameVersionRepository.findById(14))
                .thenReturn(Optional.of(version));

        when(gameVersionRepository.findByGameIdOrderByCreatedAtAsc(7))
                .thenReturn(List.of());

        gameVersionService.deleteGameVersion(7, 14, developer);

        assertFalse(Files.exists(versionDir), "Файлы версии должны удаляться из app.storage.path");
    }

    @Test
    void shouldPublishGameVersion() {

        User developer = new User();
        developer.setId(1);

        Game game = new Game();
        game.setId(10);
        game.setRepo("https://github.com/test/repo");
        game.setDeveloper(developer);

        PublishGameVersionRequest dto = new PublishGameVersionRequest();
        dto.setGameId(10);
        dto.setCommitHash("abc123");
        dto.setFiles("index.html");
        dto.setGameVerName("v1.0");
        dto.setChangelog("Initial release");

        String fullSha = "abc123" + "0".repeat(34);

        when(gameService.getGameById(10)).thenReturn(game);

        // GitHub по сокращённому хэшу возвращает полный
        when(githubService.validateCommitExists(game.getRepo(), "abc123"))
                .thenReturn(fullSha);

        when(gameVersionRepository.save(any(GameVersion.class)))
                .thenAnswer(invocation -> invocation.getArgument(0));

        when(moderationVerdictRepository.save(any(ModerationVerdict.class)))
                .thenAnswer(invocation -> invocation.getArgument(0));

        gameVersionService.publishGameVersion(dto, developer);

        verify(githubService).validateFilesExistInCommit(
                game.getRepo(),
                fullSha,
                "index.html"
        );

        ArgumentCaptor<GameVersion> saved = ArgumentCaptor.forClass(GameVersion.class);
        verify(gameVersionRepository).save(saved.capture());
        assertEquals(fullSha, saved.getValue().getCommitHash(), "В БД сохраняется полный хэш коммита");

        verify(gameVersionRepository).save(any(GameVersion.class));

        verify(moderationVerdictRepository)
                .save(any(ModerationVerdict.class));
    }

    @Test
    void shouldDeleteGameVersion() {

        User developer = new User();
        developer.setId(1);

        Game game = new Game();
        game.setId(7);
        game.setDeveloper(developer);

        ModerationVerdict verdict = new ModerationVerdict();

        GameVersion version = new GameVersion();
        version.setId(14);
        version.setGame(game);
        version.setModerationVerdict(verdict);

        when(gameVersionRepository.findById(14))
                .thenReturn(Optional.of(version));

        when(gameVersionRepository.findByGameIdOrderByCreatedAtAsc(7))
                .thenReturn(List.of());

        gameVersionService.deleteGameVersion(7, 14, developer);

        verify(moderationVerdictRepository).delete(verdict);

        verify(gameVersionRepository).delete(version);

        verify(gameRepository).save(game);

        assertNull(game.getFirstReleaseDate());
    }

    @Test
    void shouldThrow_WhenDeletingVersionFromWrongGame() {

        Game game = new Game();
        game.setId(999);

        GameVersion version = new GameVersion();
        version.setId(14);
        version.setGame(game);

        when(gameVersionRepository.findById(14))
                .thenReturn(Optional.of(version));

        IllegalArgumentException ex = assertThrows(
                IllegalArgumentException.class,
                () -> gameVersionService.deleteGameVersion(7, 14, new User())
        );

        assertEquals(
                "Версия не принадлежит данной игре",
                ex.getMessage()
        );
    }

    @Test
    void shouldUpdateFirstReleaseDateAfterDeletion() {

        User developer = new User();
        developer.setId(1);

        Game game = new Game();
        game.setId(7);
        game.setDeveloper(developer);

        GameVersion deletedVersion = new GameVersion();
        deletedVersion.setId(14);
        deletedVersion.setGame(game);

        GameVersion remainingVersion = new GameVersion();
        remainingVersion.setCreatedAt(
                Instant.parse("2024-01-01T00:00:00Z")
        );

        when(gameVersionRepository.findById(14))
                .thenReturn(Optional.of(deletedVersion));

        when(gameVersionRepository.findByGameIdOrderByCreatedAtAsc(7))
                .thenReturn(List.of(remainingVersion));

        gameVersionService.deleteGameVersion(7, 14, developer);

        assertEquals(
                Instant.parse("2024-01-01T00:00:00Z"),
                game.getFirstReleaseDate()
        );

        verify(gameRepository).save(game);
    }

    // ==========================================
    // Проверка разработчика игры
    // ==========================================

    @Test
    void shouldNotPublishVersion_ForForeignGame() {
        User developer = new User();
        developer.setId(1);
        User otherUser = new User();
        otherUser.setId(2);

        Game game = new Game();
        game.setId(10);
        game.setDeveloper(developer);

        PublishGameVersionRequest dto = new PublishGameVersionRequest();
        dto.setGameId(10);

        when(gameService.getGameById(10)).thenReturn(game);

        assertThrows(AccessDeniedException.class,
                () -> gameVersionService.publishGameVersion(dto, otherUser));

        verifyNoInteractions(githubService);
        verify(gameVersionRepository, never()).save(any());
    }

    @Test
    void shouldNotDeleteVersion_OfForeignGame() {
        User developer = new User();
        developer.setId(1);
        User otherUser = new User();
        otherUser.setId(2);

        Game game = new Game();
        game.setId(7);
        game.setDeveloper(developer);

        GameVersion version = new GameVersion();
        version.setId(14);
        version.setGame(game);

        when(gameVersionRepository.findById(14))
                .thenReturn(Optional.of(version));

        assertThrows(AccessDeniedException.class,
                () -> gameVersionService.deleteGameVersion(7, 14, otherUser));

        verify(gameVersionRepository, never()).delete(any());
    }

    // ==========================================
    // Запуск только одобренных версий
    // ==========================================

    private GameVersion versionWithVerdict(Boolean approved) {
        GameVersion version = new GameVersion();
        version.setId(14);
        version.setGame(new Game());

        ModerationVerdict verdict = new ModerationVerdict();
        verdict.setApproved(approved);
        version.setModerationVerdict(verdict);

        return version;
    }

    @Test
    void getApprovedGameVersion_ShouldReturnApprovedVersion() {
        GameVersion version = versionWithVerdict(true);
        when(gameVersionRepository.findById(14)).thenReturn(Optional.of(version));

        assertSame(version, gameVersionService.getApprovedGameVersion(14));
    }

    @Test
    void getApprovedGameVersion_ShouldHidePendingAndRejectedVersions() {
        GameVersion pending = versionWithVerdict(null);
        when(gameVersionRepository.findById(14)).thenReturn(Optional.of(pending));
        assertThrows(NotFoundException.class, () -> gameVersionService.getApprovedGameVersion(14));

        GameVersion rejected = versionWithVerdict(false);
        when(gameVersionRepository.findById(15)).thenReturn(Optional.of(rejected));
        assertThrows(NotFoundException.class, () -> gameVersionService.getApprovedGameVersion(15));
    }

    // ==========================================
    // Несколько игр из одного репозитория
    // ==========================================

    @Test
    void normalizeEntryPoint_RemovesLeadingDotSlash() {
        assertEquals("game/index.html", GameVersionService.normalizeEntryPoint("./game/index.html"));
        assertEquals("game/index.html", GameVersionService.normalizeEntryPoint("/game/index.html"));
        assertEquals("index.html", GameVersionService.normalizeEntryPoint(" index.html "));
    }

    @Test
    void publishGameVersion_ShouldReject_WhenAnotherGameUsesSameEntryPoint() {
        User developer = new User();
        developer.setId(1);

        Game game = new Game();
        game.setId(10);
        game.setRepo("https://github.com/test/many-games");
        game.setDeveloper(developer);

        PublishGameVersionRequest dto = new PublishGameVersionRequest();
        dto.setGameId(10);
        dto.setCommitHash("abc1234");
        dto.setEntryPoint("./snake/index.html");

        when(gameService.getGameById(10)).thenReturn(game);
        when(gameVersionRepository.existsActiveVersion(game.getRepo(), "snake/index.html", 10))
                .thenReturn(true);

        GithubException ex = assertThrows(GithubException.class,
                () -> gameVersionService.publishGameVersion(dto, developer));

        assertEquals("entryPoint", ex.getField());
        verifyNoInteractions(githubService);
        verify(gameVersionRepository, never()).save(any());
    }

    @Test
    void resolvePreviewEntryPoint_PointsToPreviewFolderOnGamesOrigin() {
        GameVersion version = new GameVersion();
        version.setEntryPoint("index.html");

        assertEquals(
                "http://127.0.0.1:8082/static/preview/14-abc/index.html",
                gameVersionService.resolvePreviewEntryPoint(version, "14-abc"));
    }
}
