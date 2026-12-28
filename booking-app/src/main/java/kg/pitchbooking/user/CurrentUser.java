package kg.pitchbooking.user;

/** The caller, taken from a verified access token and never from request data. */
public record CurrentUser(Long id, UserRole role) {
}
