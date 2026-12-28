package kg.pitchbooking.pitch;

import static org.assertj.core.api.Assertions.assertThat;

import jakarta.persistence.EntityManagerFactory;
import kg.pitchbooking.IntegrationTest;
import kg.pitchbooking.common.web.PageQuery;
import org.hibernate.SessionFactory;
import org.hibernate.stat.Statistics;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.MediaType;

class PitchSearchIT extends IntegrationTest {

    @Autowired
    private PitchService pitchService;

    @Autowired
    private EntityManagerFactory entityManagerFactory;

    private Long ownerId;

    @BeforeEach
    void createPitches() {
        ownerId = createUser("owner@example.com", "OWNER");
        createApprovedPitch(ownerId, "Dordoi Arena", "3000");
        createApprovedPitch(ownerId, "Alga 100%", "1500");
        createApprovedPitch(ownerId, "Spartak Arena", "2000");
        Long hidden = createApprovedPitch(ownerId, "Hidden Arena", "1000");
        jdbc.sql("UPDATE pitches SET status = 'PENDING_REVIEW' WHERE id = ?").param(hidden).update();
    }

    @Test
    void returnsOnlyApprovedPitchesSortedByName() {
        assertNames("/api/v1/pitches", "Alga 100%", "Dordoi Arena", "Spartak Arena");
    }

    @Test
    void filtersByNameIgnoringCase() {
        assertNames("/api/v1/pitches?name=aReNa", "Dordoi Arena", "Spartak Arena");
    }

    @Test
    void treatsLikeWildcardsAsPlainText() {
        assertNames("/api/v1/pitches?name=%", "Alga 100%");
        assertNames("/api/v1/pitches?name=_");
    }

    @Test
    void filtersByInclusivePriceRangeAndSorts() {
        assertNames("/api/v1/pitches?minPrice=2000&maxPrice=3000&sort=PRICE_DESC", "Dordoi Arena", "Spartak Arena");
    }

    @Test
    void filtersBySurface() {
        jdbc.sql("UPDATE pitches SET surface_type = 'NATURAL_GRASS' WHERE name = 'Dordoi Arena'").update();

        assertNames("/api/v1/pitches?surfaceType=NATURAL_GRASS", "Dordoi Arena");
    }

    @Test
    void splitsResultIntoPages() {
        assertThat(mvc.get().uri("/api/v1/pitches?page=1&size=2"))
                .hasStatusOk()
                .bodyJson()
                .isLenientlyEqualTo("""
                        {"content": [{"name": "Spartak Arena"}], "page": 1, "size": 2, "totalElements": 3, "totalPages": 2}
                        """);
    }

    @ParameterizedTest
    @ValueSource(strings = {"size=51", "size=0", "page=-1", "sort=OWNER", "minPrice=-5"})
    void rejectsInvalidParameters(String query) {
        assertThat(mvc.get().uri("/api/v1/pitches?" + query))
                .hasStatus(400)
                .hasContentType(MediaType.APPLICATION_PROBLEM_JSON);
    }

    @Test
    void loadsOpeningHoursWithoutQueryPerPitch() {
        Statistics statistics = entityManagerFactory.unwrap(SessionFactory.class).getStatistics();
        statistics.setStatisticsEnabled(true);
        statistics.clear();

        var page = pitchService.search(
                new PitchSearchCriteria(null, null, null, null, null), new PageQuery(0, 20));

        assertThat(page.content()).hasSize(3).allSatisfy(pitch -> assertThat(pitch.openingHours()).hasSize(7));
        assertThat(statistics.getPrepareStatementCount())
                .as("one query for the page and one for all opening hours")
                .isEqualTo(2);
    }

    private void assertNames(String uri, String... names) {
        assertThat(mvc.get().uri(uri)).hasStatusOk().bodyJson()
                .extractingPath("$.content[*].name").asArray().containsExactly((Object[]) names);
    }
}
