package com.college.grievanceportal.dto;

import jakarta.validation.Validation;
import jakarta.validation.Validator;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

import static org.junit.jupiter.api.Assertions.assertEquals;

class RegisterRequestDtoTest {

    private final Validator validator = Validation.buildDefaultValidatorFactory().getValidator();

    @ParameterizedTest
    @ValueSource(strings = {"9876543210", "+91 98765 43210", "919876543210", "098765-43210", " (+91) 98765.43210 "})
    @DisplayName("Every usual way of writing an Indian mobile number is saved as the same 10 digits")
    void phone_isTidied(String typed) {
        RegisterRequestDto request = requestWithPhone(typed);

        assertEquals("9876543210", request.getPhoneNumber());
        assertEquals(0, validator.validate(request).size());
    }

    @ParameterizedTest
    @ValueSource(strings = {"", "   ", "abcdefghij", "12345", "1234567890", "+1 555 234 5678", "98765432101"})
    @DisplayName("Anything else is refused with one clear message")
    void phone_isChecked(String typed) {
        assertEquals(1, validator.validate(requestWithPhone(typed)).size());
    }

    @Test
    @DisplayName("A number that happens to start with 91 is kept whole")
    void phoneStartingWith91_isKept() {
        assertEquals("9198765432", requestWithPhone("9198765432").getPhoneNumber());
    }

    private RegisterRequestDto requestWithPhone(String phone) {
        RegisterRequestDto request = new RegisterRequestDto();
        request.setName(" Asha Sharma ");
        request.setEmail(" Asha@Example.com ");
        request.setPassword("RawPassword123");
        request.setPhoneNumber(phone);
        assertEquals("Asha Sharma", request.getName());
        assertEquals("asha@example.com", request.getEmail());
        return request;
    }
}
