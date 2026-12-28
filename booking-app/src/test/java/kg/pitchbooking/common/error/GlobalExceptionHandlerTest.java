package kg.pitchbooking.common.error;

import static org.assertj.core.api.Assertions.assertThat;

import java.sql.SQLException;
import java.util.List;
import org.junit.jupiter.api.Test;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.dao.OptimisticLockingFailureException;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.assertj.MockMvcTester;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RestController;

class GlobalExceptionHandlerTest {

    private final MockMvcTester mvc = MockMvcTester.of(
            List.of(new FailingController()),
            builder -> builder.setControllerAdvice(new GlobalExceptionHandler()).build());

    @Test
    void hidesInternalDetailsOfUnexpectedErrors() {
        assertThat(mvc.get().uri("/sql-error"))
                .hasStatus(500)
                .hasContentType(MediaType.APPLICATION_PROBLEM_JSON)
                .bodyText()
                .doesNotContain("INSERT", "secret_table", "Exception", "\tat ");
    }

    @Test
    void reportsConcurrentModificationAsConflict() {
        assertThat(mvc.get().uri("/stale"))
                .hasStatus(409)
                .hasContentType(MediaType.APPLICATION_PROBLEM_JSON)
                .bodyText().contains("CONCURRENT_MODIFICATION");
    }

    @RestController
    static class FailingController {

        @GetMapping("/sql-error")
        void failWithSql() {
            throw new DataIntegrityViolationException(
                    "could not execute [INSERT INTO secret_table]", new SQLException("duplicate", "23502"));
        }

        @GetMapping("/stale")
        void failWithStaleVersion() {
            throw new OptimisticLockingFailureException("Row was updated");
        }
    }
}
