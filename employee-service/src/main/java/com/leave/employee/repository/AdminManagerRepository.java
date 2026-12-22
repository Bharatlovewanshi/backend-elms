
package com.leave.employee.repository;

import java.util.Optional;

import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.stereotype.Repository;

import com.leave.employee.entity.AdminManager;

@Repository
public interface AdminManagerRepository extends JpaRepository<AdminManager, Long> {

    Optional<AdminManager> findByEmail(String email);

    Optional<AdminManager> findByUser_Id(Long userId);

}
