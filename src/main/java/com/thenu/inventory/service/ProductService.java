package com.thenu.inventory.service;

import java.util.List;

import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import com.thenu.inventory.entity.Category;
import com.thenu.inventory.entity.Product;
import com.thenu.inventory.exception.DuplicateSkuException;
import com.thenu.inventory.exception.ProductNotFoundException;
import com.thenu.inventory.form.ProductForm;
import com.thenu.inventory.repository.ProductRepository;

@Service
@Transactional(readOnly = true)
public class ProductService {
    
    private final ProductRepository productRepository;
    private final CategoryService categoryService;

    public ProductService(ProductRepository productRepository, CategoryService categoryService) {
        this.productRepository = productRepository;
        this.categoryService = categoryService;
    }

    public Product findById(Integer id) {
        return productRepository.findById(id)
                .orElseThrow(() -> new ProductNotFoundException(id));
    }

    public List<Product> findAllWithCategory() {
        return productRepository.findAllWithCategory();
    }

    public List<Product> findActiveWithCategory() {
        return productRepository.findActiveWithCategory();
    }

    @Transactional
    public Product create(ProductForm form) {
        if (productRepository.existsBySku(form.getSku())) {
            throw new DuplicateSkuException(form.getSku());
        }
        Product product = new Product();
        applyForm(product, form);
        product.setReorderLevel(form.getReorderLevel());
        product.setNameKana(form.getNameKana());

        return productRepository.save(product);
    }

    @Transactional
    public void update(Integer id, ProductForm form) {
        Product product = findById(id);
        if (productRepository.existsBySkuAndIdNot(form.getSku(), id)) {
            throw new DuplicateSkuException(form.getSku());
        }
        applyForm(product, form);
    }

    @Transactional
    public void activate(Integer id) {
        Product product = findById(id);
        product.setIsActive(true);
    }

    @Transactional
    public void deactivate(Integer id) {
        Product product = findById(id);
        product.setIsActive(false);
    }

     private void applyForm(Product product, ProductForm form) {
        product.setName(form.getName());
        product.setSku(form.getSku());
        product.setUnitPrice(form.getUnitPrice());
        product.setTaxRate(form.getTaxRate());
        Category category = categoryService.findById(form.getCategoryId());
        product.setCategory(category);
        product.setReorderLevel(form.getReorderLevel());
        product.setNameKana(form.getNameKana());
    }

}
