package kg.pitchbooking.user;

import jakarta.validation.Valid;
import kg.pitchbooking.common.web.PageQuery;
import kg.pitchbooking.common.web.PageResponse;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/v1")
public class UserController {

    private final UserService userService;

    public UserController(UserService userService) {
        this.userService = userService;
    }

    @GetMapping("/users/me")
    public UserResponse getMe(@AuthenticationPrincipal CurrentUser user) {
        return userService.get(user.id());
    }

    @PutMapping("/users/me/telegram")
    public UserResponse linkTelegram(
            @AuthenticationPrincipal CurrentUser user, @Valid @RequestBody TelegramChatRequest request) {
        return userService.setTelegramChat(user.id(), request.chatId());
    }

    @DeleteMapping("/users/me/telegram")
    public UserResponse unlinkTelegram(@AuthenticationPrincipal CurrentUser user) {
        return userService.setTelegramChat(user.id(), null);
    }

    @GetMapping("/admin/users")
    public PageResponse<UserResponse> findAll(@Valid PageQuery page) {
        return userService.findAll(page);
    }

    @PostMapping("/admin/users/{id}/block")
    public UserResponse block(@PathVariable Long id, @AuthenticationPrincipal CurrentUser admin) {
        return userService.block(id, admin.id());
    }

    @PostMapping("/admin/users/{id}/unblock")
    public UserResponse unblock(@PathVariable Long id) {
        return userService.unblock(id);
    }
}
