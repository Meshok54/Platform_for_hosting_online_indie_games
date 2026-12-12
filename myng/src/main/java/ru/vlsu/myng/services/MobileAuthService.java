package ru.vlsu.myng.services;

import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.authority.SimpleGrantedAuthority;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.security.oauth2.jose.jws.MacAlgorithm;
import org.springframework.security.oauth2.jwt.JwsHeader;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.security.oauth2.jwt.JwtClaimsSet;
import org.springframework.security.oauth2.jwt.JwtEncoder;
import org.springframework.security.oauth2.jwt.JwtEncoderParameters;
import org.springframework.security.oauth2.server.resource.InvalidBearerTokenException;
import org.springframework.stereotype.Service;
import ru.vlsu.myng.dto.UserRegistrationDto;
import ru.vlsu.myng.entities.User;
import ru.vlsu.myng.repositories.BanRepository;
import ru.vlsu.myng.repositories.UserRepository;
import ru.vlsu.myng.utils.RegistrationConflictException;

import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.time.Instant;
import java.util.List;
import java.util.Locale;
import java.util.UUID;

import static ru.vlsu.myng.config.MobileAuthConfig.ISSUER;

@Service
public class MobileAuthService {

    private static final Duration TOKEN_LIFETIME = Duration.ofMinutes(30);
    private final UserService users;
    private final UserRepository userRepository;
    private final BanRepository banRepository;
    private final PasswordEncoder passwords;
    private final JwtEncoder jwtEncoder;
    private final String dummyHash;

    public MobileAuthService(UserService users, UserRepository userRepository, BanRepository banRepository,
                             PasswordEncoder passwords, JwtEncoder jwtEncoder) {
        this.users = users;
        this.userRepository = userRepository;
        this.banRepository = banRepository;
        this.passwords = passwords;
        this.jwtEncoder = jwtEncoder;
        this.dummyHash = passwords.encode(UUID.randomUUID().toString());
    }

    public Account register(String username, String email, String password, String confirmation) {
        if (password.getBytes(StandardCharsets.UTF_8).length > 72) {
            throw new IllegalArgumentException("Пароль слишком длинный для BCrypt");
        }
        try {
            return Account.from(users.registerNewUser(new UserRegistrationDto(username, email, password, confirmation)));
        } catch (DataIntegrityViolationException error) {
            // The database also enforces uniqueness if two registrations race each other.
            if (users.isUsernameTaken(username)) {
                throw new RegistrationConflictException("Имя пользователя уже занято");
            }
            if (users.isEmailTaken(email)) {
                throw new RegistrationConflictException("Email уже используется");
            }
            throw error;
        }
    }

    public Session login(String login, String password) {
        User user = userRepository.findByEmail(login)
                .or(() -> userRepository.findByUsername(login))
                .orElse(null);
        boolean matches = passwords.matches(password, user == null ? dummyHash : user.getPasswordHash());
        if (!matches || user == null) {
            throw new LoginRejectedException();
        }
        if (isBanned(user)) {
            throw new AccountBannedException();
        }
        Instant now = Instant.now();
        JwtClaimsSet claims = JwtClaimsSet.builder()
                .issuer(ISSUER)
                .subject(user.getId().toString())
                .issuedAt(now)
                .expiresAt(now.plus(TOKEN_LIFETIME))
                .id(UUID.randomUUID().toString())
                .build();
        var header = JwsHeader.with(MacAlgorithm.HS256).build();
        String token = jwtEncoder.encode(JwtEncoderParameters.from(header, claims)).getTokenValue();
        return new Session(token, "Bearer", TOKEN_LIFETIME.toSeconds());
    }

    public UsernamePasswordAuthenticationToken authenticateToken(Jwt jwt) {
        Integer id;
        try {
            id = Integer.valueOf(jwt.getSubject());
        } catch (NumberFormatException e) {
            throw new InvalidBearerTokenException("Invalid JWT subject", e);
        }
        User user = userRepository.findById(id)
                .orElseThrow(() -> new InvalidBearerTokenException("Account unavailable"));
        if (isBanned(user)) {
            throw new InvalidBearerTokenException("Account unavailable");
        }
        var authority = new SimpleGrantedAuthority("ROLE_" + user.getRole().name().toUpperCase(Locale.ROOT));
        return UsernamePasswordAuthenticationToken.authenticated(Account.from(user), null, List.of(authority));
    }

    private boolean isBanned(User user) {
        Instant now = Instant.now();
        return banRepository.existsByUser_IdAndStartTimeBeforeAndEndTimeAfter(user.getId(), now, now);
    }

    public record Account(Integer id, String username, String email, User.Role role) {
        static Account from(User user) {
            return new Account(user.getId(), user.getUsername(), user.getEmail(), user.getRole());
        }
    }

    public record Session(String accessToken, String tokenType, long expiresIn) {}

    public static class LoginRejectedException extends RuntimeException {}

    public static class AccountBannedException extends RuntimeException {}
}
