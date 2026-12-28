package kg.pitchbooking.auth;

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.security.SecureRandom;
import java.time.Clock;
import java.time.Instant;
import java.util.Base64;
import java.util.HexFormat;
import java.util.UUID;
import kg.pitchbooking.common.error.ApiException;
import kg.pitchbooking.common.error.ErrorCode;
import kg.pitchbooking.user.User;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
public class RefreshTokenService {

    private static final Logger log = LoggerFactory.getLogger(RefreshTokenService.class);
    private static final int TOKEN_BYTES = 32;

    private final RefreshTokenRepository repository;
    private final SecurityProperties properties;
    private final Clock clock;
    private final SecureRandom random = new SecureRandom();

    public RefreshTokenService(RefreshTokenRepository repository, SecurityProperties properties, Clock clock) {
        this.repository = repository;
        this.properties = properties;
        this.clock = clock;
    }

    public record IssuedToken(User user, String value) {
    }

    @Transactional
    public IssuedToken issue(User user) {
        return issue(user, UUID.randomUUID());
    }

    /**
     * A revoked token can only be presented by someone who kept an old copy, so the whole family is revoked:
     * it is impossible to tell the thief from the victim. The exception must not roll that revocation back.
     */
    @Transactional(noRollbackFor = ApiException.class)
    public IssuedToken rotate(String value) {
        Instant now = clock.instant();
        RefreshToken token = repository.findByTokenHashForUpdate(hash(value))
                .orElseThrow(RefreshTokenService::invalidToken);
        if (token.isRevoked()) {
            log.warn("Refresh token reuse detected for user {}", token.getUser().getId());
            repository.revokeFamily(token.getFamilyId(), now);
            throw invalidToken();
        }
        if (token.isExpired(now) || token.getUser().isBlocked()) {
            throw invalidToken();
        }
        token.revoke(now);
        return issue(token.getUser(), token.getFamilyId());
    }

    @Transactional
    public void revoke(String value) {
        repository.findByTokenHashForUpdate(hash(value))
                .ifPresent(token -> repository.revokeFamily(token.getFamilyId(), clock.instant()));
    }

    @Scheduled(cron = "${app.security.refresh-token-cleanup-cron}", zone = "UTC")
    @Transactional
    public void deleteExpired() {
        log.info("Deleted {} expired refresh tokens", repository.deleteExpired(clock.instant()));
    }

    private IssuedToken issue(User user, UUID familyId) {
        byte[] bytes = new byte[TOKEN_BYTES];
        random.nextBytes(bytes);
        String value = Base64.getUrlEncoder().withoutPadding().encodeToString(bytes);
        Instant now = clock.instant();
        repository.save(new RefreshToken(user, familyId, hash(value), now, now.plus(properties.refreshTokenTtl())));
        return new IssuedToken(user, value);
    }

    // The token is 256 random bits, so unlike a password it needs neither salt nor a slow hash.
    private static String hash(String value) {
        try {
            byte[] digest = MessageDigest.getInstance("SHA-256").digest(value.getBytes(StandardCharsets.UTF_8));
            return HexFormat.of().formatHex(digest);
        } catch (NoSuchAlgorithmException ex) {
            throw new IllegalStateException(ex);
        }
    }

    private static ApiException invalidToken() {
        return new ApiException(ErrorCode.INVALID_REFRESH_TOKEN, "The refresh token is invalid or expired.");
    }
}
