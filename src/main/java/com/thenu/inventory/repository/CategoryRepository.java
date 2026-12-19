package com.thenu.inventory.repository;

import java.util.List;

import org.springframework.data.jpa.repository.JpaRepository;

import com.thenu.inventory.entity.Category;

// this interface extends JpaRepository which gives findAll(), findById(), save(), deleteById() etc.
public interface CategoryRepository extends JpaRepository<Category, Integer> {
    boolean existsByName(String name); // for create

    boolean existsByNameAndIdNot(String name, Integer id); // for update

    List<Category> findAllByOrderByIdAsc(); // for the list page
}
