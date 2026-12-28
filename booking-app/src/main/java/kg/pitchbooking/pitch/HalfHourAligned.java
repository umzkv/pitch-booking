package kg.pitchbooking.pitch;

import jakarta.validation.Constraint;
import jakarta.validation.ConstraintValidator;
import jakarta.validation.ConstraintValidatorContext;
import jakarta.validation.Payload;
import java.lang.annotation.ElementType;
import java.lang.annotation.Retention;
import java.lang.annotation.RetentionPolicy;
import java.lang.annotation.Target;
import java.time.LocalTime;

@Target({ElementType.FIELD, ElementType.PARAMETER})
@Retention(RetentionPolicy.RUNTIME)
@Constraint(validatedBy = HalfHourAligned.Validator.class)
public @interface HalfHourAligned {

    String message() default "must be aligned to 30 minutes";

    Class<?>[] groups() default {};

    Class<? extends Payload>[] payload() default {};

    class Validator implements ConstraintValidator<HalfHourAligned, LocalTime> {

        private static final long HALF_HOUR_NANOS = 30L * 60 * 1_000_000_000;

        @Override
        public boolean isValid(LocalTime value, ConstraintValidatorContext context) {
            return value == null || value.toNanoOfDay() % HALF_HOUR_NANOS == 0;
        }
    }
}
