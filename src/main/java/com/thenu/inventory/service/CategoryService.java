package com.thenu.inventory.service;

import java.util.List;

import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.stereotype.Service;

import com.thenu.inventory.entity.Category;
import com.thenu.inventory.exception.CategoryInUseException;
import com.thenu.inventory.exception.CategoryNotFoundException;
import com.thenu.inventory.exception.DuplicateCategoryNameException;
import com.thenu.inventory.form.CategoryForm;
import com.thenu.inventory.repository.CategoryRepository;

import org.springframework.transaction.annotation.Transactional;

@Service
@Transactional(readOnly = true)
public class CategoryService {
    
    private final CategoryRepository categoryRepository;

    public CategoryService(CategoryRepository categoryRepository) {
        this.categoryRepository = categoryRepository;
    }
    
    public List<Category> findAll() {
        return categoryRepository.findAllByOrderByIdAsc();
    }

    public Category findById(Integer id) {
        return categoryRepository.findById(id)
                .orElseThrow(() -> new CategoryNotFoundException(id));
    }

    @Transactional
    public Category create(CategoryForm form) {
        if (categoryRepository.existsByName(form.getName())) {
            throw new DuplicateCategoryNameException(form.getName());
        }
        Category category = new Category();
        category.setName(form.getName());
        return categoryRepository.save(category);
    }

    @Transactional
    public void update(Integer id, CategoryForm form) {
        Category category = findById(id);
        if (categoryRepository.existsByNameAndIdNot(form.getName(), id)) {
            throw new DuplicateCategoryNameException(form.getName());
        }
        category.setName(form.getName());
    }

    @Transactional
    public void delete(Integer id) {
        Category category = findById(id);
        try {
            categoryRepository.delete(category);
            categoryRepository.flush();
        } catch (DataIntegrityViolationException e) {
            throw new CategoryInUseException(id);
        }
    }
}
