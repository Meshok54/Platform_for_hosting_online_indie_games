package ru.vlsu.myng.services;

import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import ru.vlsu.myng.dto.PublishGameVersionRequest;
import ru.vlsu.myng.entities.Game;
import ru.vlsu.myng.entities.GameVersion;
import ru.vlsu.myng.entities.ModerationVerdict;
import ru.vlsu.myng.entities.User;
import ru.vlsu.myng.repositories.GameRepository;
import ru.vlsu.myng.repositories.GameVersionRepository;
import ru.vlsu.myng.repositories.ModerationVerdictRepository;
import ru.vlsu.myng.utils.GithubException;
import ru.vlsu.myng.utils.NotFoundException;

import java.io.File;
import java.io.IOException;
import java.time.Instant;
import java.util.stream.Stream;

import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.Paths;
import java.util.Comparator;

/**
 * Сервис для управления версиями игр на платформе.<br>
 * <br>
 * Обеспечивает полный жизненный цикл версии игры:<br>
 * - публикация новой версии игры разработчиком с валидацией GitHub;<br>
 * - получение информации о версии по идентификатору;<br>
 * - определение точки входа (entry point) для запуска игры в браузере;<br>
 * - удаление версии с очисткой файлов на диске и обновлением метаданных игры.<br>
 * <br>
 * Используется в следующих сценариях:<br>
 * - разработчик публикует обновление для своей игры;<br>
 * - система определяет, какой файл запускать при открытии игры;<br>
 * - модератор или разработчик удаляет некачественную версию;<br>
 * - администратор очищает устаревшие версии игр.<br>
 * <br>
 * При публикации версии автоматически создаётся связанный
 * {@link ModerationVerdict} для отправки на модерацию.
 * Файлы версий хранятся в файловой системе по пути,
 * указанному в свойстве {@code app.storage.path}.
 */
@Slf4j
@Service
@RequiredArgsConstructor
public class GameVersionService {

    private final GameVersionRepository gameVersionRepository;
    private final ModerationVerdictRepository moderationVerdictRepository;
    private final GameRepository gameRepository;
    private final GameService gameService;
    private final GithubService githubService;

    @Value("${app.storage.path}")
    private String storagePath;

    @Value("${app.games.base-url}")
    private String gamesBaseUrl;

    /**
     * Находит версию игры по идентификатору.
     *
     * @param id идентификатор версии игры. Не должен быть null.
     *
     * @return версия игры с указанным id.
     *
     * @throws RuntimeException если версия с указанным id не найдена
     * @throws org.springframework.dao.DataAccessException при ошибке доступа к БД
     */
    @Transactional(readOnly = true)
    public GameVersion getGameVersionById(Integer id) {
        return gameVersionRepository.findById(id)
                .orElseThrow(() -> new NotFoundException("Версия игры не найдена"));
    }

    /**
     * Находит версию игры, которую можно запускать: она должна быть одобрена модератором.
     * Файлы версии скачиваются только при одобрении, а неодобренная или отклонённая
     * версия не должна быть доступна игрокам даже по прямой ссылке.
     *
     * @param id идентификатор версии игры. Не должен быть null.
     *
     * @return одобренная версия игры.
     *
     * @throws NotFoundException если версии нет или она не одобрена
     */
    @Transactional(readOnly = true)
    public GameVersion getApprovedGameVersion(Integer id) {
        GameVersion version = getGameVersionById(id);
        ModerationVerdict verdict = version.getModerationVerdict();

        if (verdict == null || !Boolean.TRUE.equals(verdict.getApproved())) {
            throw new NotFoundException("Версия игры не найдена или ещё не прошла модерацию");
        }

        return version;
    }

    /**
     * Приводит точку входа к единому виду: без ведущих {@code ./} и {@code /}.
     * Нужно, чтобы {@code ./game/index.html} и {@code game/index.html}
     * считались одной и той же точкой входа.
     *
     * @param entryPoint путь к HTML-файлу внутри репозитория.
     *
     * @return нормализованный путь.
     */
    public static String normalizeEntryPoint(String entryPoint) {
        if (entryPoint == null) {
            return null;
        }

        return entryPoint.trim().replaceFirst("^(\\./|/)+", "");
    }

    /**
     * Сообщение об ошибке, когда игра с такой точкой входа в репозитории уже есть.
     */
    public static String duplicateEntryPointMessage(String entryPoint) {
        return "Игра из этого репозитория с точкой входа «" + entryPoint
                + "» уже опубликована или ждёт модерации. Выберите другой HTML-файл";
    }

    /**
     * Проверяет, что пользователь — разработчик указанной игры.
     *
     * @throws AccessDeniedException если игра принадлежит другому разработчику
     */
    private void checkIsDeveloper(Game game, User currentUser) {
        User developer = game.getDeveloper();

        if (developer == null || !developer.getId().equals(currentUser.getId())) {
            throw new AccessDeniedException("Вы не являетесь разработчиком этой игры");
        }
    }

    /**
     * Определяет URL для запуска игры в браузере.
     *
     * <p>
     * Файлы версии лежат в директории:
     * </p>
     * <pre>
     * {storagePath}/gamefiles/game_{gameId}/ver_{versionId}/
     * </pre>
     *
     * <p>
     * и раздаются через {@code /static/**} (см. {@code WebConfig})
     * только с отдельного origin для игр ({@code app.games.base-url},
     * см. {@code GameServerConfig}):
     * </p>
     * <pre>
     * {gamesBaseUrl}/static/gamefiles/game_{gameId}/ver_{versionId}/{entryPoint}
     * </pre>
     *
     * @param version версия игры. Не должна быть null.
     *
     * @return URL точки входа игры.
     */
    public String resolveEntryPoint(GameVersion version) {
        return gamesBaseUrl
                + "/static/gamefiles/game_" + version.getGame().getId()
                + "/ver_" + version.getId()
                + "/" + version.getEntryPoint();
    }

    /**
     * URL точки входа версии, скачанной для предпросмотра модератором.
     *
     * @param version    версия игры на модерации.
     * @param previewKey ключ предпросмотра из {@link GithubService#downloadPreview}.
     *
     * @return URL точки входа на origin игр.
     */
    public String resolvePreviewEntryPoint(GameVersion version, String previewKey) {
        return gamesBaseUrl + "/static/preview/" + previewKey + "/" + version.getEntryPoint();
    }

    /**
     * Публикует новую версию игры на платформе.
     *
     * <p>
     * Процесс публикации включает:
     * </p>
     * <ol>
     *   <li>Поиск игры по идентификатору;</li>
     *   <li>Валидацию существования коммита в GitHub-репозитории;</li>
     *   <li>Валидацию наличия указанных файлов в коммите;</li>
     *   <li>Создание сущности {@link GameVersion} с метаданными;</li>
     *   <li>Создание {@link ModerationVerdict} для отправки на модерацию.</li>
     * </ol>
     *
     * <p>
     * Требования к входным данным:
     * </p>
     * <ul>
     *   <li>gameId — идентификатор существующей игры;</li>
     *   <li>gameVerName — имя версии (например, "v1.2.0");</li>
     *   <li>commitHash — хеш коммита в GitHub-репозитории;</li>
     *   <li>files — список имён файлов через запятую;</li>
     *   <li>changelog — описание изменений (опционально).</li>
     * </ul>
     *
     * <p>
     * Валидация выполняется через {@link GithubService}:
     * </p>
     * <ul>
     *   <li>проверка существования коммита в репозитории;</li>
     *   <li>проверка наличия всех указанных файлов в коммите.</li>
     * </ul>
     *
     * @param dto         запрос на публикацию версии игры. Не должен быть null.
     * @param currentUser пользователь, публикующий версию.
     *                    Должен быть разработчиком этой игры.
     *
     * @throws AccessDeniedException если игра принадлежит другому разработчику
     * @throws RuntimeException если:
     *         <ul>
     *           <li>игра с указанным id не найдена;</li>
     *           <li>валидация GitHub не пройдена.</li>
     *         </ul>
     * @throws org.springframework.dao.DataAccessException при ошибке доступа к БД
     */
    @Transactional
    public void publishGameVersion(PublishGameVersionRequest dto, User currentUser) {
        var game = gameService.getGameById(dto.getGameId());

        checkIsDeveloper(game, currentUser);

        // та же точка входа в том же репозитории уже занята другой игрой
        String entryPoint = normalizeEntryPoint(dto.getEntryPoint());
        if (gameVersionRepository.existsActiveVersion(game.getRepo(), entryPoint, game.getId())) {
            throw new GithubException("entryPoint", duplicateEntryPointMessage(entryPoint));
        }

        String commitSha = githubService.validateCommitExists(game.getRepo(), dto.getCommitHash());
        githubService.validateFilesExistInCommit(game.getRepo(), commitSha, dto.getFiles());

        GameVersion version = new GameVersion();
        version.setGame(game);
        version.setCommitHash(commitSha);
        version.setName(dto.getGameVerName());
        version.setCreatedAt(Instant.now());
        version.setFiles(dto.getFiles());
        version.setChangelog(dto.getChangelog());
        version.setEntryPoint(entryPoint);

        gameVersionRepository.save(version);

        ModerationVerdict verdict = new ModerationVerdict();
        verdict.setGameVersion(version);
        verdict.setApproved(null);
        verdict.setReason(null);
        verdict.setModerator(null);

        moderationVerdictRepository.save(verdict);

        version.setModerationVerdict(verdict);
    }

    /**
     * Удаляет версию игры вместе с файлами на диске.
     *
     * <p>
     * Процесс удаления включает:
     * </p>
     * <ol>
     *   <li>Проверку принадлежности версии указанной игре;</li>
     *   <li>Удаление директории с файлами версии из файловой системы;</li>
     *   <li>Удаление связанного {@link ModerationVerdict} (если есть);</li>
     *   <li>Удаление записи о версии из базы данных;</li>
     *   <li>Обновление даты первого релиза игры:
     *     <ul>
     *       <li>если удалена единственная версия — дата сбрасывается в null;</li>
     *       <li>иначе — устанавливается дата самой старой из оставшихся версий.</li>
     *     </ul>
     *   </li>
     * </ol>
     *
     * <p>
     * Директория с файлами версии находится по пути:
     * </p>
     * <pre>
     * {storagePath}/gamefiles/game_{gameId}/ver_{versionId}/
     * </pre>
     *
     * <p>
     * Удаление директории выполняется рекурсивно:
     * сначала удаляются все файлы и поддиректории,
     * затем — сама директория версии.
     * </p>
     *
     * @param gameId      идентификатор игры. Не должен быть null.
     * @param versionId   идентификатор версии. Не должен быть null.
     * @param currentUser пользователь, удаляющий версию.
     *                    Должен быть разработчиком этой игры.
     *
     * @throws NotFoundException        если версия с указанным id не найдена
     * @throws IllegalArgumentException если версия не принадлежит указанной игре
     * @throws AccessDeniedException    если игра принадлежит другому разработчику
     * @throws RuntimeException если не удалось удалить файлы с диска
     * @throws org.springframework.dao.DataAccessException при ошибке доступа к БД
     */
    @Transactional
    public void deleteGameVersion(Integer gameId, Integer versionId, User currentUser) {
        GameVersion version = gameVersionRepository.findById(versionId)
                .orElseThrow(() -> new NotFoundException("Версия не найдена"));

        if (!version.getGame().getId().equals(gameId)) {
            throw new IllegalArgumentException("Версия не принадлежит данной игре");
        }

        checkIsDeveloper(version.getGame(), currentUser);

        Path versionPath = Paths.get(storagePath, "gamefiles", "game_" + gameId, "ver_" + versionId);

        if (Files.exists(versionPath)) {
            try (Stream<Path> paths = Files.walk(versionPath)) {
                paths.sorted(Comparator.reverseOrder())
                        .map(Path::toFile)
                        .forEach(File::delete);
                log.info("Удалены файлы версии игры: {}", versionPath.toAbsolutePath());
            } catch (IOException e) {
                throw new RuntimeException("Не удалось удалить файлы версии с сервера: " + e.getMessage());
            }
        }

        githubService.deletePreview(version);

        if (version.getModerationVerdict() != null) {
            moderationVerdictRepository.delete(version.getModerationVerdict());
        }
        gameVersionRepository.delete(version);

        Game game = version.getGame();
        var remainingVersions = gameVersionRepository.findByGameIdOrderByCreatedAtAsc(gameId);

        if (remainingVersions.isEmpty()) {
            game.setFirstReleaseDate(null);
        } else {
            Instant oldestVersionDate = remainingVersions.get(0).getCreatedAt();
            game.setFirstReleaseDate(oldestVersionDate);
        }

        gameRepository.save(game);
    }
}