package com.thenu.inventory.validation;

import java.lang.annotation.Documented;
import java.lang.annotation.ElementType;
import java.lang.annotation.Retention;
import java.lang.annotation.RetentionPolicy;
import java.lang.annotation.Target;

import jakarta.validation.Constraint;
import jakarta.validation.Payload;
import jakarta.validation.ReportAsSingleViolation;
import jakarta.validation.constraints.Pattern;

/**
 * The value must be full-width katakana (全角カタカナ), for reading fields (フリガナ).
 *
 * Allowed: katakana including small ones (ャ, ッ) and ヴ, the long-vowel mark ー,
 * and full-width or half-width spaces. An empty string passes, so combine it with
 * {@code @NotBlank} when the field is required.
 *
 * This is a composed constraint: {@code @Pattern} does the actual check, and
 * {@code @ReportAsSingleViolation} makes the error use this annotation's message.
 */
@Documented
@Pattern(regexp = "^[ァ-ヶー　 ]*$")
@ReportAsSingleViolation
@Constraint(validatedBy = {})
@Target(ElementType.FIELD)
@Retention(RetentionPolicy.RUNTIME)
public @interface Katakana {

    String message() default "{validation.katakana}";

    Class<?>[] groups() default {};

    Class<? extends Payload>[] payload() default {};
}
