package kg.pitchbooking.user;

import java.time.Instant;

public record UserResponse(
        Long id,
        String email,
        String fullName,
        UserRole role,
        boolean blocked,
        boolean telegramLinked,
        Instant createdAt) {

    public static UserResponse from(User user) {
        return new UserResponse(
                user.getId(),
                user.getEmail(),
                user.getFullName(),
                user.getRole(),
                user.isBlocked(),
                user.getTelegramChatId() != null,
                user.getCreatedAt());
    }
}
