package kg.pitchbooking.pitch;

import static org.assertj.core.api.Assertions.assertThat;

import kg.pitchbooking.IntegrationTest;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Qualifier;
import org.springframework.boot.test.context.TestConfiguration;
import org.springframework.boot.testcontainers.service.connection.ServiceConnection;
import org.springframework.cache.CacheManager;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Import;
import org.springframework.test.context.TestPropertySource;
import org.testcontainers.containers.GenericContainer;

@TestPropertySource(properties = "spring.cache.type=redis")
@Import(PitchSearchCacheIT.RedisConfiguration.class)
class PitchSearchCacheIT extends IntegrationTest {

    @Autowired
    private CacheManager cacheManager;

    @Autowired
    @Qualifier("redisContainer")
    private GenericContainer<?> redis;

    private Long ownerId;
    private Long pitchId;

    @BeforeEach
    void createPitch() {
        cacheManager.getCache(PitchSearchCacheConfig.PITCH_SEARCH).clear();
        ownerId = createUser("owner@example.com", "OWNER");
        pitchId = createApprovedPitch(ownerId, "Arena", "2000.00");
    }

    @Test
    void servesRepeatedSearchFromCache() {
        assertFirstName("", "Arena");
        renameBypassingApplication("Renamed");

        assertFirstName("", "Arena");
        assertFirstName("?size=5", "Renamed");
        assertThat(mvc.get().uri("/api/v1/pitches")).bodyJson()
                .isLenientlyEqualTo("""
                        {"content": [{"pricePerHour": 2000.00, "timeZone": "Asia/Bishkek", "surfaceType": "INDOOR"}]}
                        """)
                .extractingPath("$.content[0].openingHours.length()").isEqualTo(7);
    }

    @Test
    void doesNotCacheFreeTextSearch() {
        assertFirstName("?name=re", "Arena");
        renameBypassingApplication("Renamed");

        assertFirstName("?name=re", "Renamed");
    }

    @Test
    void ownerUpdateEvictsCache() {
        assertFirstName("", "Arena");

        assertThat(put("/api/v1/pitches/" + pitchId, ownerId, """
                {"name": "Renamed", "address": "Bishkek", "surfaceType": "INDOOR", "pricePerHour": 1}
                """)).hasStatusOk();

        assertFirstName("", "Renamed");
    }

    @Test
    void moderationEvictsCache() {
        assertFirstName("", "Arena");
        Long adminId = createUser("admin@example.com", "ADMIN");

        assertThat(post("/api/v1/admin/pitches/" + pitchId + "/reject", adminId, "{\"reason\": \"x\"}")).hasStatusOk();

        assertThat(mvc.get().uri("/api/v1/pitches")).bodyJson().extractingPath("$.totalElements").isEqualTo(0);
    }

    @Test
    void keepsWorkingWhenRedisHangs() {
        assertFirstName("", "Arena");
        redis.getDockerClient().pauseContainerCmd(redis.getContainerId()).exec();
        try {
            renameBypassingApplication("Renamed");
            assertFirstName("", "Renamed");
            assertThat(put("/api/v1/pitches/" + pitchId, ownerId, """
                    {"name": "Again", "address": "Bishkek", "surfaceType": "INDOOR", "pricePerHour": 1}
                    """)).hasStatusOk();
        } finally {
            redis.getDockerClient().unpauseContainerCmd(redis.getContainerId()).exec();
        }
    }

    private void renameBypassingApplication(String name) {
        jdbc.sql("UPDATE pitches SET name = ?").param(name).update();
    }

    private void assertFirstName(String query, String name) {
        assertThat(mvc.get().uri("/api/v1/pitches" + query)).hasStatusOk().bodyJson()
                .extractingPath("$.content[0].name").isEqualTo(name);
    }

    @TestConfiguration(proxyBeanMethods = false)
    static class RedisConfiguration {

        @Bean
        @ServiceConnection(name = "redis")
        GenericContainer<?> redisContainer() {
            return new GenericContainer<>("redis:8-alpine").withExposedPorts(6379);
        }
    }
}
