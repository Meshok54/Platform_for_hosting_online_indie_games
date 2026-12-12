package ru.vlsu.myng.controllers.api;

import com.fasterxml.jackson.annotation.JsonAlias;
import jakarta.validation.Valid;
import jakarta.validation.constraints.Email;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;
import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;
import ru.vlsu.myng.services.MobileAuthService;
import ru.vlsu.myng.utils.RegistrationConflictException;

import java.util.Map;

import static ru.vlsu.myng.config.MobileAuthConfig.AUTH_PATH;

@RestController
@RequestMapping(value = AUTH_PATH, produces = MediaType.APPLICATION_JSON_VALUE)
@RequiredArgsConstructor
public class MobileAuthController {

    private final MobileAuthService auth;

    @PostMapping(value = "/register", consumes = MediaType.APPLICATION_JSON_VALUE)
    @ResponseStatus(HttpStatus.CREATED)
    public MobileAuthService.Account register(@Valid @RequestBody Registration request) {
        return auth.register(request.username(), request.email(), request.password(), request.confirmPassword());
    }

    @PostMapping(value = "/login", consumes = MediaType.APPLICATION_JSON_VALUE)
    public MobileAuthService.Session login(@Valid @RequestBody Login request) {
        return auth.login(request.login(), request.password());
    }

    @GetMapping("/me")
    public MobileAuthService.Account me(@AuthenticationPrincipal MobileAuthService.Account account) {
        return account;
    }

    @ExceptionHandler(RegistrationConflictException.class)
    public ResponseEntity<Map<String, String>> conflict(RegistrationConflictException error) {
        return ResponseEntity.status(HttpStatus.CONFLICT).body(Map.of("message", error.getMessage()));
    }

    @ExceptionHandler(MobileAuthService.LoginRejectedException.class)
    @ResponseStatus(HttpStatus.UNAUTHORIZED)
    public Map<String, String> invalidCredentials() {
        return Map.of("message", "Неверный логин или пароль");
    }

    @ExceptionHandler(MobileAuthService.AccountBannedException.class)
    @ResponseStatus(HttpStatus.FORBIDDEN)
    public Map<String, String> banned() {
        return Map.of("message", "Аккаунт заблокирован");
    }

    public record Registration(
            @NotBlank(message = "Введите имя пользователя")
            @Size(max = 20, message = "Имя должно содержать не более 20 символов")
            String username,
            @NotBlank(message = "Введите почту")
            @Email(message = "Проверьте адрес почты")
            @Size(max = 100, message = "Адрес почты слишком длинный")
            String email,
            @NotBlank(message = "Введите пароль")
            @Size(min = 8, max = 72, message = "Введите от 8 до 72 символов")
            String password,
            @NotBlank(message = "Повторите пароль")
            @Size(max = 72, message = "Пароль слишком длинный")
            String confirmPassword) {

        public Registration {
            username = username == null ? null : username.strip();
            email = email == null ? null : email.strip();
        }
    }

    public record Login(
            @JsonAlias("email")
            @NotBlank(message = "Введите ник или почту")
            @Size(max = 255, message = "Логин слишком длинный")
            String login,
            @NotBlank(message = "Введите пароль")
            @Size(max = 1024, message = "Пароль слишком длинный")
            String password) {

        public Login {
            login = login == null ? null : login.strip();
        }
    }
}
