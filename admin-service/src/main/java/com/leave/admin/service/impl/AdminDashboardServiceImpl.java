
package com.leave.admin.service.impl;

import jakarta.persistence.EntityManager;
import jakarta.persistence.PersistenceContext;

import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import com.leave.admin.dto.AdminDashboardResponse;
import com.leave.admin.service.AdminDashboardService;

@Service
public class AdminDashboardServiceImpl
        implements AdminDashboardService {

    @PersistenceContext
    private EntityManager entityManager;

    @Override
    @Transactional(readOnly = true)
    public AdminDashboardResponse getDashboardSummary() {

        long totalEmployees = count("""
                SELECT COUNT(*)
                FROM admin_employees
                """);

        long totalManagers = count("""
                SELECT COUNT(*)
                FROM admin_managers m
                JOIN users u ON u.id = m.user_id
                WHERE u.role = 'MANAGER'
                  AND u.enabled = 1
                """);

        long totalLeaveRequests = count("""
                SELECT COUNT(*)
                FROM leave_applications
                """);

        long approvedLeaves = count("""
                SELECT COUNT(*)
                FROM leave_applications
                WHERE status = 'APPROVED'
                """);

        long pendingLeaves = count("""
                SELECT COUNT(*)
                FROM leave_applications
                WHERE status = 'PENDING'
                """);

        long rejectedLeaves = count("""
                SELECT COUNT(*)
                FROM leave_applications
                WHERE status = 'REJECTED'
                """);

        long cancelledLeaves = count("""
                SELECT COUNT(*)
                FROM leave_applications
                WHERE status = 'CANCELLED'
                """);

        return new AdminDashboardResponse(
                totalEmployees,
                totalManagers,
                totalLeaveRequests,
                approvedLeaves,
                pendingLeaves,
                rejectedLeaves,
                cancelledLeaves
        );
    }

    private long count(String query) {

        Number result = (Number) entityManager
                .createNativeQuery(query)
                .getSingleResult();

        return result != null ? result.longValue() : 0L;
    }
}
