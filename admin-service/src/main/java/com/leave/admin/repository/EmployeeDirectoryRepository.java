package com.leave.admin.repository;

import java.util.Optional;

import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.stereotype.Repository;

import com.leave.admin.entity.EmployeeDirectory;

@Repository
public interface EmployeeDirectoryRepository
        extends JpaRepository<EmployeeDirectory, Long> {

    Optional<EmployeeDirectory> findByEmail(String email);

    Optional<EmployeeDirectory> findByUserId(Long userId);

    boolean existsByEmail(String email);

    boolean existsByEmployeeCode(String employeeCode);
}
