package kg.pitchbooking.pitch;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import kg.pitchbooking.IntegrationTest;
import org.assertj.core.api.InstanceOfAssertFactories;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.dao.OptimisticLockingFailureException;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.assertj.MvcTestResult;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.TransactionTemplate;

class PitchApiIT extends IntegrationTest {

    private static final String VALID_PITCH = """
            {"name": "Dordoi Arena", "address": "Bishkek, Toktonalieva 1",
             "surfaceType": "ARTIFICIAL_GRASS", "pricePerHour": 2500.00}
            """;

    @Autowired
    private PitchRepository pitchRepository;

    @Autowired
    private PlatformTransactionManager transactionManager;

    private Long ownerId;

    @BeforeEach
    void createOwner() {
        ownerId = createUser("owner@example.com", "OWNER");
    }

    @Test
    void createsPitchWithDefaultTimeZone() {

        MvcTestResult created = create(ownerId, VALID_PITCH);

        assertThat(created).hasStatus(201).hasHeader("Location", "/api/v1/pitches/1");
        assertThat(get("/api/v1/pitches/1", ownerId))
                .hasStatusOk()
                .bodyJson()
                .isLenientlyEqualTo("""
                        {"id": 1, "name": "Dordoi Arena", "timeZone": "Asia/Bishkek",
                         "pricePerHour": 2500.00, "status": "PENDING_REVIEW"}
                        """);
    }

    @Test
    void reportsEveryInvalidField() {
        assertThat(create(ownerId, """
                {"name": " ", "address": "Somewhere", "surfaceType": "INDOOR", "pricePerHour": 0}
                """))
                .hasStatus(400)
                .hasContentType(MediaType.APPLICATION_PROBLEM_JSON)
                .bodyJson()
                .extractingPath("$.violations[*].field").asArray()
                .containsExactlyInAnyOrder("name", "pricePerHour");
    }

    @Test
    void rejectsUnknownTimeZone() {
        assertThat(create(ownerId, """
                {"name": "A", "address": "B", "surfaceType": "INDOOR", "pricePerHour": 1, "timeZone": "Mars/Base"}
                """))
                .hasStatus(400)
                .hasContentType(MediaType.APPLICATION_PROBLEM_JSON);
    }

    @Test
    void returnsProblemDetailsForMissingPitch() {
        assertThat(mvc.get().uri("/api/v1/pitches/999"))
                .hasStatus(404)
                .hasContentType(MediaType.APPLICATION_PROBLEM_JSON)
                .bodyJson()
                .extractingPath("$.code").isEqualTo("PITCH_NOT_FOUND");
    }

    @Test
    void detectsLostUpdate() {
        create(ownerId, VALID_PITCH);
        TransactionTemplate transaction = new TransactionTemplate(transactionManager);

        assertThatThrownBy(() -> transaction.executeWithoutResult(status -> {
            Pitch pitch = pitchRepository.findById(1L).orElseThrow();
            jdbc.sql("UPDATE pitches SET version = version + 1").update();
            pitch.approve();
        })).isInstanceOf(OptimisticLockingFailureException.class);
    }

    @Test
    void hidesUnapprovedPitchFromOthers() {
        create(ownerId, VALID_PITCH);

        assertThat(mvc.get().uri("/api/v1/pitches/1")).hasStatus(404);
    }

    @Test
    void ownerReplacesOpeningHours() {
        create(ownerId, VALID_PITCH);
        putOpeningHours(ownerId, """
                {"openingHours": [{"dayOfWeek": "MONDAY", "opensAt": "08:00", "closesAt": "22:00"}]}
                """);

        MvcTestResult replaced = putOpeningHours(ownerId, """
                {"openingHours": [{"dayOfWeek": "SUNDAY", "opensAt": "10:00", "closesAt": "20:00"},
                                  {"dayOfWeek": "MONDAY", "opensAt": "18:00", "closesAt": "02:00"}]}
                """);

        assertThat(replaced).hasStatusOk().bodyJson().extractingPath("$.openingHours")
                .asInstanceOf(InstanceOfAssertFactories.LIST).hasSize(2);
        assertThat(jdbc.sql("SELECT closes_at::text FROM pitch_opening_hours WHERE day_of_week = 'MONDAY'")
                .query(String.class).list()).containsExactly("02:00:00");
    }

    @Test
    void rejectsInvalidOpeningHours() {
        create(ownerId, VALID_PITCH);

        assertThat(putOpeningHours(ownerId, """
                {"openingHours": [{"dayOfWeek": "MONDAY", "opensAt": "08:15", "closesAt": "22:00"}]}
                """)).hasStatus(400);
        assertThat(putOpeningHours(ownerId, """
                {"openingHours": [{"dayOfWeek": "MONDAY", "opensAt": "08:00", "closesAt": "10:00"},
                                  {"dayOfWeek": "MONDAY", "opensAt": "12:00", "closesAt": "14:00"}]}
                """)).hasStatus(400);
        assertThat(putOpeningHours(ownerId, """
                {"openingHours": [null]}
                """)).hasStatus(400);
    }

    private MvcTestResult putOpeningHours(Long userId, String body) {
        return put("/api/v1/pitches/1/opening-hours", userId, body);
    }

    private MvcTestResult create(Long userId, String body) {
        return post("/api/v1/pitches", userId, body);
    }
}
