package ru.vlsu.myng.controllers.api;

import com.fasterxml.jackson.databind.ObjectMapper;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.WebMvcTest;
import org.springframework.boot.test.mock.mockito.MockBean;
import org.springframework.context.annotation.Import;
import org.springframework.http.MediaType;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder;
import ru.vlsu.myng.config.BanFilter;
import ru.vlsu.myng.config.MobileAuthConfig;
import ru.vlsu.myng.config.SecurityConfig;
import ru.vlsu.myng.entities.User;
import ru.vlsu.myng.repositories.BanRepository;
import ru.vlsu.myng.repositories.UserRepository;
import ru.vlsu.myng.services.CustomUserDetailsService;
import ru.vlsu.myng.services.MobileAuthService;
import ru.vlsu.myng.services.UserService;
import ru.vlsu.myng.utils.RegistrationConflictException;

import java.time.Instant;
import java.util.Optional;

import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.header;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@WebMvcTest(controllers = MobileAuthController.class)
@Import({SecurityConfig.class, MobileAuthConfig.class, BanFilter.class, CustomUserDetailsService.class,
        MobileAuthService.class})
class MobileAuthControllerTest {

    private static final String AUTH = "/api/v1/auth";
    private static final String EMAIL = "mobile@example.test";
    private static final String PASSWORD = "testPassword9";
    private static final String REGISTRATION = """
            {"username":"mobile","email":"mobile@example.test",
             "password":"testPassword9","confirmPassword":"testPassword9"}
            """;

    @Autowired private MockMvc mvc;
    @Autowired private PasswordEncoder passwords;
    @Autowired private ObjectMapper json;
    @MockBean private UserService users;
    @MockBean private UserRepository userRepository;
    @MockBean private BanRepository banRepository;

    private User user;

    @BeforeEach
    void setUp() {
        user = new User();
        user.setId(42);
        user.setUsername("mobile");
        user.setEmail(EMAIL);
        user.setPasswordHash(passwords.encode(PASSWORD));
        when(userRepository.findByEmail(EMAIL)).thenReturn(Optional.of(user));
        when(userRepository.findById(user.getId())).thenReturn(Optional.of(user));
    }

    @Test
    void registrationUsesSharedServiceAndReturnsPublicAccount() throws Exception {
        when(users.registerNewUser(any())).thenReturn(user);
        mvc.perform(post(AUTH + "/register").contentType(MediaType.APPLICATION_JSON).content(REGISTRATION))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.id").value(42))
                .andExpect(jsonPath("$.role").value("user"))
                .andExpect(jsonPath("$.passwordHash").doesNotExist())
                .andExpect(jsonPath("$.accessToken").doesNotExist());
    }

    @Test
    void duplicateRegistrationReturnsConflict() throws Exception {
        when(users.registerNewUser(any())).thenThrow(new RegistrationConflictException("Email уже используется"));
        mvc.perform(post(AUTH + "/register").contentType(MediaType.APPLICATION_JSON).content(REGISTRATION))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.message").value("Email уже используется"));
    }

    @Test
    void validJwtAuthenticatesAndAccountUsesCurrentRole() throws Exception {
        String token = login();
        user.setRole(User.Role.dev);

        mvc.perform(get(AUTH + "/me").header("Authorization", "Bearer " + token))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.email").value(EMAIL))
                .andExpect(jsonPath("$.role").value("dev"))
                .andExpect(jsonPath("$.passwordHash").doesNotExist());
    }

    @Test
    void loginAndExistingTokenStopWorkingWhileBanned() throws Exception {
        String token = login();
        when(banRepository.existsByUser_IdAndStartTimeBeforeAndEndTimeAfter(
                eq(user.getId()), any(Instant.class), any(Instant.class))).thenReturn(true);
        mvc.perform(loginRequest(PASSWORD)).andExpect(status().isForbidden());
        mvc.perform(get(AUTH + "/me").header("Authorization", "Bearer " + token))
                .andExpect(status().isUnauthorized());
    }

    @Test
    void loginAcceptsUsername() throws Exception {
        when(userRepository.findByUsername(user.getUsername())).thenReturn(Optional.of(user));

        mvc.perform(post(AUTH + "/login").contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {"login":" %s ","password":"%s"}
                                """.formatted(user.getUsername(), PASSWORD)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.accessToken").isNotEmpty());
    }

    @Test
    void rejectedCredentialsAndMissingTokenAreUnauthorized() throws Exception {
        mvc.perform(loginRequest("wrong-password")).andExpect(status().isUnauthorized());
        mvc.perform(get(AUTH + "/me")).andExpect(status().isUnauthorized());
        mvc.perform(get(AUTH + "/me").header("Authorization", "Bearer invalid"))
                .andExpect(status().isUnauthorized());
    }

    private MockHttpServletRequestBuilder loginRequest(String password) {
        return post(AUTH + "/login").contentType(MediaType.APPLICATION_JSON)
                .content("""
                        {"email":"%s","password":"%s"}
                        """.formatted(EMAIL, password));
    }

    private String login() throws Exception {
        var response = mvc.perform(loginRequest(PASSWORD)).andExpect(status().isOk())
                .andExpect(header().doesNotExist("Set-Cookie"))
                .andExpect(jsonPath("$.tokenType").value("Bearer"))
                .andExpect(jsonPath("$.expiresIn").value(1800))
                .andReturn().getResponse();
        return json.readTree(response.getContentAsString()).get("accessToken").asText();
    }
}
