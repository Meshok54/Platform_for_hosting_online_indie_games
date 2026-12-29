package ru.vlsu.myng.controllers.api;

import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpStatus;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.bind.annotation.*;
import ru.vlsu.myng.dto.GameEditRequestDTO;
import ru.vlsu.myng.dto.PublicGameDTO;
import ru.vlsu.myng.utils.ImageType;
import ru.vlsu.myng.entities.Game;
import ru.vlsu.myng.entities.GameVersion;
import ru.vlsu.myng.repositories.GameRepository;
import ru.vlsu.myng.services.GameService;
import ru.vlsu.myng.services.GameVersionService;
import ru.vlsu.myng.services.MobileAuthService.Account;
import ru.vlsu.myng.services.UserService;
import ru.vlsu.myng.utils.NotFoundException;

import java.io.IOException;
import java.time.Instant;
import java.util.Comparator;
import java.util.List;

import static ru.vlsu.myng.config.MobileAuthConfig.PROFILE_PATH;

@RestController
@RequiredArgsConstructor
@RequestMapping(PROFILE_PATH + "/developer/games")
public class MobileDeveloperController {
    private final GameService games;
    private final GameVersionService versions;
    private final GameRepository gameRepository;
    private final UserService users;

    @GetMapping
    @Transactional(readOnly = true)
    public Games list(@AuthenticationPrincipal Account account) {
        return new Games(games.getDeveloperGames(account.id()).stream()
                .sorted(Comparator.comparing(Game::getName, String.CASE_INSENSITIVE_ORDER).thenComparing(Game::getId))
                .map(MobileDeveloperController::summary).toList());
    }

    @GetMapping("/{gameId}")
    @Transactional(readOnly = true)
    public Details details(@AuthenticationPrincipal Account account, @PathVariable Integer gameId) {
        Game game = games.getGameById(gameId);
        requireOwner(game, account);
        return new Details(summary(game), game.getDescr(), game.getVersions().stream()
                .sorted(Comparator.comparing(GameVersion::getCreatedAt, Comparator.nullsLast(Comparator.reverseOrder()))
                        .thenComparing(GameVersion::getId, Comparator.reverseOrder()))
                .map(MobileDeveloperController::version).toList());
    }

    @GetMapping("/{gameId}/card")
    @Transactional(readOnly = true)
    public PublicGameDTO card(@AuthenticationPrincipal Account account, @PathVariable Integer gameId) {
        requireOwner(games.getGameById(gameId), account);
        return PublicGameDTO.from(games.getGamePageData(gameId));
    }

    @PutMapping("/{gameId}")
    @Transactional(rollbackFor = IOException.class)
    @ResponseStatus(HttpStatus.NO_CONTENT)
    public void edit(@AuthenticationPrincipal Account account, @PathVariable Integer gameId,
                     @RequestBody Metadata metadata) throws IOException {
        lockOwnedGame(gameId, account);
        if (metadata.name() == null || metadata.name().isBlank()) {
            throw new IllegalArgumentException("Введите название игры");
        }
        var request = new GameEditRequestDTO();
        request.setName(metadata.name());
        request.setDescription(metadata.description());
        games.updateGame(gameId, request);
    }

    @DeleteMapping("/{gameId}/versions/{versionId}")
    @Transactional
    @ResponseStatus(HttpStatus.NO_CONTENT)
    public void deleteVersion(@AuthenticationPrincipal Account account, @PathVariable Integer gameId,
                              @PathVariable Integer versionId) {
        lockOwnedGame(gameId, account);
        versions.deleteGameVersion(gameId, versionId, users.findById(account.id()));
    }

    private void lockOwnedGame(Integer gameId, Account account) {
        Game game = gameRepository.findByIdForUpdate(gameId)
                .orElseThrow(() -> new NotFoundException("Игра не найдена"));
        requireOwner(game, account);
    }

    private static void requireOwner(Game game, Account account) {
        if (game.getDeveloper() == null || !account.id().equals(game.getDeveloper().getId())) {
            throw new AccessDeniedException("Игра принадлежит другому разработчику");
        }
    }

    private static Summary summary(Game game) {
        return new Summary(game.getId(), game.getName(), game.getTotalViews(), game.getTotalLaunches(),
                game.getAverageRating(), game.getReviewCount(), ImageType.toDataUri(game.getImage()));
    }

    private static Version version(GameVersion version) {
        var verdict = version.getModerationVerdict();
        Boolean approved = verdict == null ? null : verdict.getApproved();
        return new Version(version.getId(), version.getName(), version.getCreatedAt(), approved);
    }

    public record Games(List<Summary> items) {}
    public record Summary(Integer id, String name, int views, int launches, double rating, int reviewCount, String base64Image) {}
    public record Details(Summary game, String description, List<Version> versions) {}
    public record Version(Integer id, String name, Instant createdAt, Boolean approved) {}
    public record Metadata(String name, String description) {}
}
