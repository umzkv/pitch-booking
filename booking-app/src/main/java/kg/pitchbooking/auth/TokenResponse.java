package kg.pitchbooking.auth;

public record TokenResponse(String accessToken, String tokenType, long expiresInSeconds, String refreshToken) {

    @Override
    public String toString() {
        return "TokenResponse[hidden]";
    }
}
