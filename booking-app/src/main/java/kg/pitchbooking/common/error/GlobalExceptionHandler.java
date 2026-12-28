package kg.pitchbooking.common.error;

import java.util.List;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.context.MessageSourceResolvable;
import org.springframework.dao.OptimisticLockingFailureException;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpStatus;
import org.springframework.http.HttpStatusCode;
import org.springframework.http.ProblemDetail;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.security.core.AuthenticationException;
import org.springframework.validation.FieldError;
import org.springframework.web.bind.MethodArgumentNotValidException;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.RestControllerAdvice;
import org.springframework.web.context.request.WebRequest;
import org.springframework.web.method.annotation.HandlerMethodValidationException;
import org.springframework.web.servlet.mvc.method.annotation.ResponseEntityExceptionHandler;

@RestControllerAdvice
public class GlobalExceptionHandler extends ResponseEntityExceptionHandler {

    private static final Logger log = LoggerFactory.getLogger(GlobalExceptionHandler.class);

    public record Violation(String field, String message) {
    }

    @ExceptionHandler
    ProblemDetail handleApiException(ApiException ex) {
        return problem(ex.code(), ex.getMessage());
    }

    @ExceptionHandler
    ProblemDetail handleAuthentication(AuthenticationException ex) {
        return problem(ErrorCode.UNAUTHENTICATED, "A valid access token is required.");
    }

    @ExceptionHandler
    ProblemDetail handleAccessDenied(AccessDeniedException ex) {
        return problem(ErrorCode.ACCESS_DENIED, "You do not have permission to perform this action.");
    }

    @ExceptionHandler
    ProblemDetail handleOptimisticLock(OptimisticLockingFailureException ex) {
        return problem(ErrorCode.CONCURRENT_MODIFICATION,
                "The resource was changed by another request. Reload it and try again.");
    }

    @ExceptionHandler
    ProblemDetail handleUnexpected(Exception ex) {
        log.error("Unhandled exception", ex);
        return ProblemDetail.forStatusAndDetail(HttpStatus.INTERNAL_SERVER_ERROR, "Unexpected server error.");
    }

    @Override
    protected ResponseEntity<Object> handleMethodArgumentNotValid(
            MethodArgumentNotValidException ex, HttpHeaders headers, HttpStatusCode status, WebRequest request) {
        List<Violation> violations = ex.getBindingResult().getAllErrors().stream()
                .map(error -> new Violation(
                        error instanceof FieldError fieldError ? fieldError.getField() : error.getObjectName(),
                        error.getDefaultMessage()))
                .toList();
        return handleExceptionInternal(ex, validationProblem(violations), headers, status, request);
    }

    @Override
    protected ResponseEntity<Object> handleHandlerMethodValidationException(
            HandlerMethodValidationException ex, HttpHeaders headers, HttpStatusCode status, WebRequest request) {
        List<Violation> violations = ex.getParameterValidationResults().stream()
                .flatMap(result -> result.getResolvableErrors().stream()
                        .map(MessageSourceResolvable::getDefaultMessage)
                        .map(message -> new Violation(result.getMethodParameter().getParameterName(), message)))
                .toList();
        return handleExceptionInternal(ex, validationProblem(violations), headers, status, request);
    }

    private static ProblemDetail validationProblem(List<Violation> violations) {
        ProblemDetail problem = problem(ErrorCode.VALIDATION_FAILED, "Request validation failed.");
        problem.setProperty("violations", violations);
        return problem;
    }

    private static ProblemDetail problem(ErrorCode code, String detail) {
        ProblemDetail problem = ProblemDetail.forStatusAndDetail(code.status(), detail);
        problem.setProperty("code", code);
        return problem;
    }
}
