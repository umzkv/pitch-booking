package kg.pitchbooking;

import static org.assertj.core.api.Assertions.assertThat;

import java.math.BigDecimal;
import java.time.DayOfWeek;
import java.time.Instant;
import kg.pitchbooking.auth.AccessTokenIssuer;
import kg.pitchbooking.user.UserRole;
import org.junit.jupiter.api.BeforeEach;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.context.TestConfiguration;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Import;
import org.springframework.context.annotation.Primary;
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.test.web.servlet.assertj.MockMvcTester;
import org.springframework.test.web.servlet.assertj.MockMvcTester.MockMvcRequestBuilder;
import org.springframework.test.web.servlet.assertj.MvcTestResult;

@SpringBootTest(properties = {
        "app.scheduling.enabled=false",
        "spring.rabbitmq.password=unused",
        "spring.rabbitmq.port=1",
        "spring.cache.type=none",
        "app.security.jwt-secret=integration-test-secret-integration-test"
})
@AutoConfigureMockMvc
@Import({TestcontainersConfiguration.class, IntegrationTest.ClockConfiguration.class})
public abstract class IntegrationTest {

    /** Monday, 12:00 in Bishkek. */
    protected static final Instant NOW = Instant.parse("2026-06-01T06:00:00Z");

    @Autowired
    protected MockMvcTester mvc;

    @Autowired
    protected JdbcClient jdbc;

    @Autowired
    protected MutableClock clock;

    @Autowired
    private AccessTokenIssuer accessTokenIssuer;

    @BeforeEach
    void resetState() {
        clock.set(NOW);
        jdbc.sql("TRUNCATE users, outbox_events RESTART IDENTITY CASCADE").update();
    }

    protected MockMvcRequestBuilder authorized(MockMvcRequestBuilder request, Long userId) {
        UserRole role = UserRole.valueOf(
                jdbc.sql("SELECT role FROM users WHERE id = ?").param(userId).query(String.class).single());
        return request.header("Authorization", "Bearer " + accessTokenIssuer.issue(userId, role));
    }

    protected MvcTestResult get(String uri, Long userId) {
        return authorized(mvc.get().uri(uri), userId).exchange();
    }

    protected MvcTestResult post(String uri, Long userId, String body) {
        return authorized(mvc.post().uri(uri), userId)
                .contentType(MediaType.APPLICATION_JSON).content(body).exchange();
    }

    protected MvcTestResult put(String uri, Long userId, String body) {
        return authorized(mvc.put().uri(uri), userId)
                .contentType(MediaType.APPLICATION_JSON).content(body).exchange();
    }

    protected void assertProblem(MvcTestResult result, int status, String code) {
        assertThat(result)
                .hasStatus(status)
                .hasContentType(MediaType.APPLICATION_PROBLEM_JSON)
                .bodyJson().extractingPath("$.code").isEqualTo(code);
    }

    protected Long createUser(String email, String role) {
        return jdbc.sql("""
                        INSERT INTO users (email, password_hash, full_name, role, created_at)
                        VALUES (:email, 'not-a-real-hash', :email, :role, now())
                        RETURNING id
                        """)
                .param("email", email)
                .param("role", role)
                .query(Long.class)
                .single();
    }

    /** An approved pitch, open from 08:00 to 02:00 of the next day every day of the week. */
    protected Long createApprovedPitch(Long ownerId, String name, String pricePerHour) {
        Long pitchId = jdbc.sql("""
                        INSERT INTO pitches (owner_id, name, address, surface_type, price_per_hour, status, version, created_at)
                        VALUES (:ownerId, :name, 'Bishkek', 'INDOOR', :price, 'APPROVED', 0, now())
                        RETURNING id
                        """)
                .param("ownerId", ownerId)
                .param("name", name)
                .param("price", new BigDecimal(pricePerHour))
                .query(Long.class)
                .single();
        for (DayOfWeek day : DayOfWeek.values()) {
            jdbc.sql("INSERT INTO pitch_opening_hours VALUES (:pitchId, :day, '08:00', '02:00')")
                    .param("pitchId", pitchId)
                    .param("day", day.name())
                    .update();
        }
        return pitchId;
    }

    @TestConfiguration(proxyBeanMethods = false)
    static class ClockConfiguration {

        @Bean
        @Primary
        MutableClock testClock() {
            return new MutableClock(NOW);
        }
    }
}
