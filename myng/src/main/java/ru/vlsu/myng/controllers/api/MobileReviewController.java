package ru.vlsu.myng.controllers.api;

import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpStatus;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.server.ResponseStatusException;
import ru.vlsu.myng.dto.ReviewUpdate;
import ru.vlsu.myng.entities.Game;
import ru.vlsu.myng.entities.Review;
import ru.vlsu.myng.repositories.GameRepository;
import ru.vlsu.myng.repositories.ReviewReportRepository;
import ru.vlsu.myng.services.GameService;
import ru.vlsu.myng.services.MobileAuthService.Account;
import ru.vlsu.myng.services.ReviewService;
import ru.vlsu.myng.services.UserService;
import ru.vlsu.myng.utils.NotFoundException;

import java.util.List;

import static ru.vlsu.myng.config.MobileAuthConfig.PROFILE_PATH;

@RestController
@RequiredArgsConstructor
@RequestMapping(PROFILE_PATH + "/games/{gameId}/reviews")
public class MobileReviewController {
    private final GameService games;
    private final GameRepository gameRepository;
    private final ReviewService reviews;
    private final UserService users;
    private final ReviewReportRepository reports;

    public record ReviewStatus(boolean developer, Integer ownReviewId, List<Integer> reportedIds) {}

    @GetMapping
    @Transactional(readOnly = true)
    public ReviewStatus status(@AuthenticationPrincipal Account account, @PathVariable Integer gameId) {
        requirePublished(gameId);
        Game game = games.getGameById(gameId);
        Integer ownId = reviews.getUserGameReview(users.findById(account.id()), game)
                .map(Review::getId).orElse(null);
        return new ReviewStatus(game.getDeveloper().getId().equals(account.id()), ownId,
                reports.reportedIds(account.id(), gameId));
    }

    @PostMapping
    @Transactional
    @ResponseStatus(HttpStatus.NO_CONTENT)
    public void publish(@AuthenticationPrincipal Account account, @PathVariable Integer gameId,
                        @RequestBody ReviewUpdate request) {
        Game game = lockPublishedGame(gameId);
        var user = users.findById(account.id());
        if (game.getDeveloper().getId().equals(account.id())) {
            throw new IllegalArgumentException("Нельзя оценить собственную игру");
        }
        if (reviews.hasUserReviewedGame(game, user)) {
            throw new ResponseStatusException(HttpStatus.CONFLICT);
        }
        reviews.createReview(game, user, request.getRating(), request.getText());
    }

    @PostMapping("/{reviewId}/report")
    @Transactional
    @ResponseStatus(HttpStatus.NO_CONTENT)
    public void report(@AuthenticationPrincipal Account account, @PathVariable Integer gameId,
                       @PathVariable Integer reviewId) {
        lockPublishedGame(gameId);
        Review review = reviews.getReviewById(reviewId);
        if (!gameId.equals(review.getGame().getId()) || ReviewService.isHidden(review)) {
            throw new NotFoundException("Отзыв недоступен");
        }
        if (!reviews.reportReview(reviewId, users.findById(account.id()))) {
            throw new ResponseStatusException(HttpStatus.CONFLICT);
        }
    }

    // Сериализуем изменение рейтинга и проверку повторных запросов для одной игры.
    private Game lockPublishedGame(Integer gameId) {
        Game game = gameRepository.findByIdForUpdate(gameId)
                .orElseThrow(() -> new NotFoundException("Игра не найдена"));
        requirePublished(gameId);
        return game;
    }

    private void requirePublished(Integer gameId) {
        if (!games.isPublished(gameId)) throw new NotFoundException("Игра недоступна");
    }
}
