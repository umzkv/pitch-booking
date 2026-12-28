package kg.pitchbooking.user;

import static org.assertj.core.api.Assertions.assertThat;

import kg.pitchbooking.IntegrationTest;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.security.crypto.password.PasswordEncoder;

class AdminInitializerIT extends IntegrationTest {

    @Autowired
    private UserRepository userRepository;

    @Autowired
    private PasswordEncoder passwordEncoder;

    @Test
    void createsAdministratorOnce() {
        AdminInitializer initializer = initializer("Admin@Example.com", "admin-password");

        initializer.run(null);
        initializer.run(null);

        assertThat(userRepository.findAll()).singleElement().satisfies(admin -> {
            assertThat(admin.getEmail()).isEqualTo("admin@example.com");
            assertThat(admin.getRole()).isEqualTo(UserRole.ADMIN);
            assertThat(passwordEncoder.matches("admin-password", admin.getPasswordHash())).isTrue();
        });
    }

    @Test
    void doesNothingWithoutConfiguration() {
        initializer("", "").run(null);

        assertThat(userRepository.count()).isZero();
    }

    private AdminInitializer initializer(String email, String password) {
        return new AdminInitializer(new AdminProperties(email, password), userRepository, passwordEncoder, clock);
    }
}
