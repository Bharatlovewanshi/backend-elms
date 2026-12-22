
package com.leave.employee.repository;

import java.util.List;
import java.util.Optional;

import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.stereotype.Repository;

import com.leave.employee.entity.AdminEmployee;

@Repository
public interface AdminEmployeeRepository extends JpaRepository<AdminEmployee, Long> {

    Optional<AdminEmployee> findByEmail(String email);

    Optional<AdminEmployee> findByUser_Id(Long userId);

    List<AdminEmployee> findByManagerId(Long managerId);

}
