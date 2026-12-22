
package com.leave.employee.repository;

import java.util.Collection;
import java.util.List;
import java.util.Optional;

import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.stereotype.Repository;

import com.leave.employee.entity.LeaveApplication;
import com.leave.employee.enums.LeaveStatus;

@Repository
public interface LeaveRepository
        extends JpaRepository<LeaveApplication, Long> {

    // Employee leave history
    List<LeaveApplication> findByEmployeeUserIdOrderByAppliedAtDesc(
            Long employeeUserId);

    // Find a specific leave belonging to an employee
    Optional<LeaveApplication> findByIdAndEmployeeUserId(
            Long id,
            Long employeeUserId);

    // Employee leave counts
    long countByEmployeeUserId(Long employeeUserId);

    long countByEmployeeUserIdAndStatus(
            Long employeeUserId,
            LeaveStatus status);

    // Manager: get leaves belonging to assigned employees
    List<LeaveApplication> findByEmployeeUserIdInAndStatusOrderByAppliedAtDesc(
            Collection<Long> employeeUserIds,
            LeaveStatus status);

    // Manager: find a leave only if it belongs to an assigned employee
    Optional<LeaveApplication> findByIdAndEmployeeUserIdIn(
            Long id,
            Collection<Long> employeeUserIds);
}
