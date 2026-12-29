package ru.vlsu.myng.controllers.api;

import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.multipart.MultipartFile;
import ru.vlsu.myng.dto.DevApplicationDto;
import ru.vlsu.myng.dto.ReviewUpdate;
import ru.vlsu.myng.entities.Notification;
import ru.vlsu.myng.entities.Review;
import ru.vlsu.myng.entities.User;
import ru.vlsu.myng.services.DevApplicationService;
import ru.vlsu.myng.services.MobileAuthService.Account;
import ru.vlsu.myng.services.NotificationService;
import ru.vlsu.myng.services.ReviewService;
import ru.vlsu.myng.services.UserService;
import ru.vlsu.myng.utils.ImageType;

import java.time.Instant;
import java.util.Base64;
import java.util.Comparator;
import java.util.List;

import static java.nio.charset.StandardCharsets.UTF_8;
import static ru.vlsu.myng.config.MobileAuthConfig.DEVELOPER_APPLICATION_PATH;
import static ru.vlsu.myng.config.MobileAuthConfig.PROFILE_PATH;

@RestController
@RequestMapping(value = PROFILE_PATH, produces = MediaType.APPLICATION_JSON_VALUE)
@RequiredArgsConstructor
public class MobileProfileController {

    private final UserService users;
    private final ReviewService reviews;
    private final NotificationService notifications;
    private final DevApplicationService devApplications;

    @GetMapping
    public Profile profile(@AuthenticationPrincipal Account account) {
        return Profile.from(users.findById(account.id()));
    }

    @PostMapping(consumes = MediaType.MULTIPART_FORM_DATA_VALUE)
    public Profile update(@AuthenticationPrincipal Account account, @RequestParam String username,
                          @RequestParam String about, @RequestParam(required = false) MultipartFile avatar) {
        User user = users.findById(account.id());
        return Profile.from(users.updateProfile(user, username, about, avatar));
    }

    @GetMapping(DEVELOPER_APPLICATION_PATH)
    public ApplicationStatus developerApplication(@AuthenticationPrincipal Account account) {
        return new ApplicationStatus(devApplications.hasPendingApplication(users.findById(account.id())));
    }

    @PostMapping(value = DEVELOPER_APPLICATION_PATH, consumes = MediaType.APPLICATION_JSON_VALUE)
    @ResponseStatus(HttpStatus.CREATED)
    public ApplicationStatus submitDeveloperApplication(@AuthenticationPrincipal Account account,
                                                        @RequestBody DevApplicationDto request) {
        String githubUsername = request.getGithubUsername() == null ? "" : request.getGithubUsername().strip();
        String text = request.getText() == null ? "" : request.getText().strip();
        if (githubUsername.isEmpty() || githubUsername.length() > 255) {
            throw new IllegalArgumentException("Укажите имя пользователя GitHub (до 255 символов)");
        }
        if (text.isEmpty() || text.getBytes(UTF_8).length > 65_535) {
            throw new IllegalArgumentException("Добавьте описание заявки. Слишком длинный текст нужно сократить");
        }
        devApplications.submit(users.findById(account.id()), githubUsername, text);
        return new ApplicationStatus(true);
    }

    @GetMapping("/reviews")
    public Items<OwnReview> reviews(@AuthenticationPrincipal Account account) {
        return new Items<>(reviews.getByUser(account.id()).stream()
                .sorted(Comparator.comparing(Review::getCreatedAt, Comparator.nullsLast(Comparator.reverseOrder()))
                        .thenComparing(Review::getId, Comparator.reverseOrder()))
                .map(OwnReview::from)
                .toList());
    }

    @PutMapping(value = "/reviews/{reviewId}", consumes = MediaType.APPLICATION_JSON_VALUE)
    @ResponseStatus(HttpStatus.NO_CONTENT)
    public void editReview(@AuthenticationPrincipal Account account, @PathVariable Integer reviewId,
                           @RequestBody ReviewUpdate request) {
        reviews.updateReview(reviewId, request, users.findById(account.id()));
    }

    @DeleteMapping("/reviews/{reviewId}")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    public void removeReview(@AuthenticationPrincipal Account account, @PathVariable Integer reviewId) {
        reviews.deleteOwnReview(reviewId, users.findById(account.id()));
    }

    @GetMapping("/notifications")
    public Items<ProfileNotification> notifications(@AuthenticationPrincipal Account account) {
        return new Items<>(notifications.getByUser(account.id()).stream()
                .map(item -> new ProfileNotification(item.getId(), item.getType(), item.getText(), item.getCreatedAt()))
                .toList());
    }

    public record Profile(Integer id, String username, String email, User.Role role, String about, String avatar) {
        static Profile from(User user) {
            byte[] picture = user.getProfilePic();
            String avatar = ImageType.detect(picture) == null ? null : Base64.getEncoder().encodeToString(picture);
            return new Profile(user.getId(), user.getUsername(), user.getEmail(), user.getRole(),
                    user.getBio(), avatar);
        }
    }

    public record OwnReview(Integer id, Integer gameId, String gameName, Byte rating, String text,
                            Instant createdAt, boolean hidden, String base64Image) {
        static OwnReview from(Review review) {
            return new OwnReview(review.getId(), review.getGame().getId(), review.getGame().getName(),
                    review.getRating(), review.getText(), review.getCreatedAt(), ReviewService.isHidden(review),
                    ImageType.toDataUri(review.getGame().getImage()));
        }
    }

    public record ProfileNotification(Integer id, Notification.Type type, String text, Instant createdAt) {}

    public record ApplicationStatus(boolean pending) {}

    public record Items<T>(List<T> items) {}
}
