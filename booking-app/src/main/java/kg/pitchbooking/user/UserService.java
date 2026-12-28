package kg.pitchbooking.user;

import kg.pitchbooking.common.error.ApiException;
import kg.pitchbooking.common.error.ErrorCode;
import kg.pitchbooking.common.web.PageQuery;
import kg.pitchbooking.common.web.PageResponse;
import org.springframework.data.domain.Sort;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
@Transactional(readOnly = true)
public class UserService {

    private final UserRepository userRepository;

    public UserService(UserRepository userRepository) {
        this.userRepository = userRepository;
    }

    public UserResponse get(Long userId) {
        return UserResponse.from(getUser(userId));
    }

    /** A null chat id switches notifications off. */
    @Transactional
    public UserResponse setTelegramChat(Long userId, Long chatId) {
        User user = getUser(userId);
        user.setTelegramChatId(chatId);
        return UserResponse.from(user);
    }

    public PageResponse<UserResponse> findAll(PageQuery page) {
        return PageResponse.from(userRepository.findAll(page.toPageable(Sort.by("id"))).map(UserResponse::from));
    }

    @Transactional
    public UserResponse block(Long userId, Long adminId) {
        if (userId.equals(adminId)) {
            throw new ApiException(ErrorCode.SELF_BLOCK_FORBIDDEN, "Administrators cannot block themselves.");
        }
        User user = getUser(userId);
        user.setBlocked(true);
        return UserResponse.from(user);
    }

    @Transactional
    public UserResponse unblock(Long userId) {
        User user = getUser(userId);
        user.setBlocked(false);
        return UserResponse.from(user);
    }

    private User getUser(Long userId) {
        return userRepository.findById(userId)
                .orElseThrow(() -> new ApiException(ErrorCode.USER_NOT_FOUND, "User %d not found.".formatted(userId)));
    }
}
