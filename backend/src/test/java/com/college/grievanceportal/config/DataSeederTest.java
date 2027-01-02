package com.college.grievanceportal.config;

import com.college.grievanceportal.model.entity.Department;
import com.college.grievanceportal.model.entity.User;
import com.college.grievanceportal.model.enums.Role;
import com.college.grievanceportal.repository.DepartmentRepository;
import com.college.grievanceportal.repository.UserRepository;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.NullAndEmptySource;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.security.crypto.password.PasswordEncoder;

import java.util.Optional;

import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

class DataSeederTest {

    private final DepartmentRepository departments = mock(DepartmentRepository.class);
    private final UserRepository users = mock(UserRepository.class);
    private final PasswordEncoder passwordEncoder = mock(PasswordEncoder.class);

    @BeforeEach
    void departmentsExist() {
        Department department = new Department();
        department.setName("Department");
        when(departments.findByName(anyString())).thenReturn(Optional.of(department));
        when(users.save(any(User.class))).thenAnswer(invocation -> invocation.getArgument(0));
    }

    @ParameterizedTest
    @NullAndEmptySource
    @ValueSource(strings = {"short", "GroPassword123!"})
    @DisplayName("Officer accounts are never created with a missing, short or published password")
    void guessablePassword_isRefused(String password) {
        assertThrows(IllegalStateException.class, () -> seeder(password).run());
        verify(users, never()).save(any());
    }

    @Test
    @DisplayName("A private password creates all five officer accounts")
    void privatePassword_createsOfficers() {
        seeder("a-private-password").run();
        verify(users, times(5)).save(any());
    }

    @Test
    @DisplayName("Once the officer accounts exist, the password is not needed any more")
    void existingOfficers_needNoPassword() {
        when(users.findByEmail(anyString())).thenReturn(Optional.of(User.builder().role(Role.GRO).build()));
        seeder("").run();
        verify(users, never()).save(any());
    }

    private DataSeeder seeder(String password) {
        return new DataSeeder(departments, users, passwordEncoder, password);
    }
}
