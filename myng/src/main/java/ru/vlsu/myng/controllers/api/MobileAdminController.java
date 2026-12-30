package ru.vlsu.myng.controllers.api;

import jakarta.validation.Valid;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Positive;
import jakarta.validation.constraints.Size;
import lombok.RequiredArgsConstructor;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Sort;
import org.springframework.http.HttpStatus;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.*;
import ru.vlsu.myng.entities.User;
import ru.vlsu.myng.repositories.BanRepository;
import ru.vlsu.myng.services.MobileAuthService.Account;
import ru.vlsu.myng.services.UserListService;
import ru.vlsu.myng.services.UserService;
import ru.vlsu.myng.utils.PageLimits;

import java.time.Instant;
import java.util.List;

import static ru.vlsu.myng.config.MobileAuthConfig.PROFILE_PATH;

@RestController
@RequiredArgsConstructor
@RequestMapping(PROFILE_PATH + "/admin/users")
public class MobileAdminController {
    private final UserListService userList;
    private final UserService users;
    private final BanRepository bans;

    @GetMapping
    public UserPage list(@AuthenticationPrincipal Account account,
                         @RequestParam(required = false) String search,
                         @RequestParam(required = false) User.Role role,
                         @RequestParam(required = false) String status,
                         @RequestParam(defaultValue = "0") int page) {
        var sort = Sort.by(Sort.Direction.DESC, "registeredAt", "id");
        var data = userList.getUserListWithBannedStatus(PageRequest.of(PageLimits.page(page), 20, sort),
                search == null ? null : search.trim(), role, status);
        return new UserPage(data.getUsers().stream()
                .map(user -> item(user, account.id(), Boolean.TRUE.equals(data.getBannedMap().get(user.getId()))))
                .toList(), data.getUsers().hasNext());
    }

    @GetMapping("/{id}")
    public Item detail(@AuthenticationPrincipal Account account, @PathVariable Integer id) {
        User user = users.findById(id);
        Instant now = Instant.now();
        return item(user, account.id(), bans.existsByUser_IdAndStartTimeBeforeAndEndTimeAfter(id, now, now));
    }

    private static Item item(User user, Integer accountId, boolean banned) {
        return new Item(user.getId(), user.getUsername(), user.getEmail(), user.getRole(), banned,
                user.getId().equals(accountId));
    }

    @PostMapping("/{id}/ban")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    public void ban(@AuthenticationPrincipal Account account, @PathVariable Integer id, @Valid @RequestBody Ban request) {
        userList.banUser(id, request.reason().strip(), request.durationHours(), users.findById(account.id()));
    }

    @PostMapping("/{id}/unban")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    public void unban(@PathVariable Integer id) {
        userList.unbanUser(id);
    }

    @PostMapping("/{id}/warning")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    public void warn(@AuthenticationPrincipal Account account, @PathVariable Integer id,
                     @Valid @RequestBody Warning request) {
        userList.issueWarning(id, request.reason().strip(), users.findById(account.id()));
    }

    @PutMapping("/{id}/role")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    public void changeRole(@AuthenticationPrincipal Account account, @PathVariable Integer id,
                           @Valid @RequestBody Role request) {
        userList.changeUserRole(id, request.role(), users.findById(account.id()));
    }

    public record Item(Integer id, String username, String email, User.Role role, boolean banned, boolean self) {}
    public record UserPage(List<Item> items, boolean hasNext) {}

    public record Ban(@NotBlank(message = "Укажите причину блокировки")
                      @Size(max = 255, message = "Причина должна содержать не более 255 символов") String reason,
                      @Positive(message = "Укажите положительный срок блокировки") Integer durationHours) {}

    public record Warning(@NotBlank(message = "Укажите причину предупреждения")
                          @Size(max = 255, message = "Причина должна содержать не более 255 символов") String reason) {}

    public record Role(@NotNull(message = "Выберите роль") User.Role role) {}
}
