package by.ticketflow.ticket.common.validation;

import jakarta.validation.Constraint;
import jakarta.validation.Payload;

import java.lang.annotation.Documented;
import java.lang.annotation.ElementType;
import java.lang.annotation.Retention;
import java.lang.annotation.RetentionPolicy;
import java.lang.annotation.Target;

@Documented
@Constraint(validatedBy = PasswordPolicyValidator.class)
@Target(ElementType.FIELD)
@Retention(RetentionPolicy.RUNTIME)
public @interface PasswordPolicy {

    String message() default "Пароль должен содержать от 8 до 64 символов, минимум одну букву и одну цифру";

    Class<?>[] groups() default {};

    Class<? extends Payload>[] payload() default {};
}
