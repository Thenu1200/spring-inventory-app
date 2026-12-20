package com.thenu.inventory.service;

import java.util.List;

import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import com.thenu.inventory.entity.Customer;
import com.thenu.inventory.exception.CustomerNotFoundException;
import com.thenu.inventory.exception.DuplicateCustomerCodeException;
import com.thenu.inventory.form.CustomerForm;
import com.thenu.inventory.repository.CustomerRepository;

@Service
@Transactional(readOnly = true)
public class CustomerService {

    private final CustomerRepository customerRepository;

    public CustomerService(CustomerRepository customerRepository) {
        this.customerRepository = customerRepository;
    }

    public List<Customer> findAll() {
        return customerRepository.findAllByOrderByCompanyNameKanaAsc();
    }

    // For the order form's customer dropdown: inactive customers can't receive new orders
    public List<Customer> findActive() {
        return customerRepository.findByIsActiveTrueOrderByCompanyNameKanaAsc();
    }

    // A blank keyword shows every customer
    public List<Customer> search(String keyword) {
        if (keyword == null || keyword.isBlank()) {
            return findAll();
        }
        return customerRepository.search(keyword.trim());
    }

    public Customer findById(Integer id) {
        return customerRepository.findById(id)
                .orElseThrow(() -> new CustomerNotFoundException(id));
    }

    @Transactional
    public Customer create(CustomerForm form) {
        if (customerRepository.existsByCustomerCode(form.getCustomerCode())) {
            throw new DuplicateCustomerCodeException(form.getCustomerCode());
        }
        Customer customer = new Customer();
        applyForm(customer, form);
        return customerRepository.save(customer);
    }

    @Transactional
    public void update(Integer id, CustomerForm form) {
        Customer customer = findById(id);
        if (customerRepository.existsByCustomerCodeAndIdNot(form.getCustomerCode(), id)) {
            throw new DuplicateCustomerCodeException(form.getCustomerCode());
        }
        applyForm(customer, form);
        // No save() needed: the entity is managed inside this transaction,
        // so Hibernate writes the changes automatically when it commits (dirty checking)
    }

    // Customers are never deleted (orders reference them with ON DELETE RESTRICT).
    // They are deactivated instead (論理削除).
    @Transactional
    public void activate(Integer id) {
        findById(id).setIsActive(true);
    }

    @Transactional
    public void deactivate(Integer id) {
        findById(id).setIsActive(false);
    }

    private void applyForm(Customer customer, CustomerForm form) {
        customer.setCustomerCode(form.getCustomerCode());
        customer.setCompanyName(form.getCompanyName());
        customer.setCompanyNameKana(form.getCompanyNameKana());
        customer.setDepartment(form.getDepartment());
        customer.setContactLastName(form.getContactLastName());
        customer.setContactFirstName(form.getContactFirstName());
        customer.setContactLastNameKana(form.getContactLastNameKana());
        customer.setContactFirstNameKana(form.getContactFirstNameKana());
        customer.setPostalCode(form.getPostalCode());
        customer.setPrefecture(form.getPrefecture());
        customer.setCity(form.getCity());
        customer.setAddressLine(form.getAddressLine());
        customer.setBuilding(form.getBuilding());
        customer.setPhone(form.getPhone());
        customer.setEmail(form.getEmail());
    }
}
