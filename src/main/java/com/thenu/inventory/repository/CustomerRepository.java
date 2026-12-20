package com.thenu.inventory.repository;

import java.util.List;

import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import com.thenu.inventory.entity.Customer;

public interface CustomerRepository extends JpaRepository<Customer, Integer> {

    // Customer list, sorted by reading (フリガナ順), the way Japanese systems sort names
    List<Customer> findAllByOrderByCompanyNameKanaAsc();

    // Only active customers, for the customer dropdown on the order form later
    List<Customer> findByIsActiveTrueOrderByCompanyNameKanaAsc();

    // Search by company name (anywhere in the name), reading (prefix) or customer code (prefix).
    // The prefix searches can use the index on company_name_kana / the unique key on customer_code.
    @Query("""
            SELECT c FROM Customer c
            WHERE c.companyName LIKE CONCAT('%', :keyword, '%')
               OR c.companyNameKana LIKE CONCAT(:keyword, '%')
               OR c.customerCode LIKE CONCAT(:keyword, '%')
            ORDER BY c.companyNameKana
            """)
    List<Customer> search(@Param("keyword") String keyword);

    boolean existsByCustomerCode(String customerCode); // for create

    boolean existsByCustomerCodeAndIdNot(String customerCode, Integer id); // for update
}
