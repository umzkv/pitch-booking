package kg.pitchbooking.user;

import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Positive;

/** Only private chats, whose ids are positive. */
public record TelegramChatRequest(@NotNull @Positive Long chatId) {
}
