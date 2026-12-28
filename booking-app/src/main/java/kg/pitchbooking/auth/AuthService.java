package kg.pitchbooking.auth;

import java.time.Clock;
import kg.pitchbooking.common.db.SqlState;
import kg.pitchbooking.common.error.ApiException;
import kg.pitchbooking.common.error.ErrorCode;
import kg.pitchbooking.user.User;
import kg.pitchbooking.user.UserRepository;
import kg.pitchbooking.user.UserResponse;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Service;

@Service
public class AuthService {

    private final UserRepository userRepository;
    private final RefreshTokenService refreshTokenService;
    private final AccessTokenIssuer accessTokenIssuer;
    private final PasswordEncoder passwordEncoder;
    private final SecurityProperties properties;
    private final Clock clock;
    private final String unknownUserHash;

    public AuthService(
            UserRepository userRepository,
            RefreshTokenService refreshTokenService,
            AccessTokenIssuer accessTokenIssuer,
            PasswordEncoder passwordEncoder,
            SecurityProperties properties,
            Clock clock) {
        this.userRepository = userRepository;
        this.refreshTokenService = refreshTokenService;
        this.accessTokenIssuer = accessTokenIssuer;
        this.passwordEncoder = passwordEncoder;
        this.properties = properties;
        this.clock = clock;
        this.unknownUserHash = passwordEncoder.encode("unknown-user");
    }

    public UserResponse register(RegisterRequest request) {
        User user = new User(
                request.email(),
                passwordEncoder.encode(request.password()),
                request.fullName(),
                request.role().toUserRole(),
                clock.instant());
        try {
            return UserResponse.from(userRepository.save(user));
        } catch (DataIntegrityViolationException ex) {
            if (SqlState.of(ex).equals(SqlState.UNIQUE_VIOLATION)) {
                throw new ApiException(ErrorCode.EMAIL_ALREADY_USED, "The email is already registered.");
            }
            throw ex;
        }
    }

    public TokenResponse login(LoginRequest request) {
        User user = userRepository.findByEmail(request.email()).orElse(null);
        // The hash is compared for unknown emails too, otherwise response time reveals registered ones.
        String expectedHash = user == null ? unknownUserHash : user.getPasswordHash();
        boolean passwordMatches = passwordEncoder.matches(request.password(), expectedHash);
        if (user == null || !passwordMatches || user.isBlocked()) {
            throw new ApiException(ErrorCode.INVALID_CREDENTIALS, "Invalid email or password.");
        }
        return toResponse(refreshTokenService.issue(user));
    }

    public TokenResponse refresh(RefreshTokenRequest request) {
        return toResponse(refreshTokenService.rotate(request.refreshToken()));
    }

    public void logout(RefreshTokenRequest request) {
        refreshTokenService.revoke(request.refreshToken());
    }

    private TokenResponse toResponse(RefreshTokenService.IssuedToken refreshToken) {
        User user = refreshToken.user();
        return new TokenResponse(
                accessTokenIssuer.issue(user.getId(), user.getRole()),
                "Bearer",
                properties.accessTokenTtl().toSeconds(),
                refreshToken.value());
    }
}
