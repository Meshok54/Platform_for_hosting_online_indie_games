package ru.vlsu.myng.dto;

import ru.vlsu.myng.entities.Game;
import ru.vlsu.myng.entities.Review;
import ru.vlsu.myng.entities.Tag;
import ru.vlsu.myng.entities.User;
import ru.vlsu.myng.utils.ImageType;

import java.time.Instant;
import java.util.List;

public record PublicGameDTO(
        Integer id,
        String name,
        String description,
        Game.Genre genre,
        Developer developer,
        List<String> tags,
        String base64Image,
        Double averageRating,
        Integer reviewsCount,
        Integer totalViews,
        Integer totalLaunches,
        Instant firstReleaseDate,
        Instant lastUpdateDate,
        List<RecentReview> recentReviews) {

    public static PublicGameDTO from(GamePageDTO game) {
        User developer = game.getDeveloper();
        return new PublicGameDTO(game.getId(), game.getName(), game.getDescription(), game.getGenre(),
                developer == null ? null : new Developer(developer.getId(), developer.getUsername()),
                game.getTags().stream().map(Tag::getName).sorted().toList(),
                game.getBase64Image(), game.getAverageRating(), game.getReviewsCount(),
                game.getTotalViews(), game.getTotalLaunches(),
                game.getFirstReleaseDate(), game.getLastUpdateDate(),
                game.getRecentReviews().stream().map(RecentReview::from).toList());
    }

    public record Developer(Integer id, String username) {
    }

    public record RecentReview(Integer id, String authorUsername, Byte rating, String text, Instant createdAt, String authorAvatar) {
        private static RecentReview from(Review review) {
            User author = review.getUser();
            return new RecentReview(review.getId(), author == null ? null : author.getUsername(),
                    review.getRating(), review.getText(), review.getCreatedAt(),
                    author == null ? null : ImageType.toDataUri(author.getProfilePic()));
        }
    }
}
