package com.thenu.inventory.entity;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import jakarta.persistence.GenerationType;

@Entity // tells JPA that this class maps to a table
@Table(name = "categories") // gives the table name, which differs from the class name.
public class Category {
    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY) // MySQL's AUTO_INCREMENT assigns the id
    private Integer id;

    @Column(nullable = false, length = 50) // tells JPA that this field maps to a column in the table, and specifies the column's properties.
    private String name;

    public Integer getId() {
        return id;
    }

    public String getName() {
        return name;
    }

    public void setName(String name) {
        this.name = name;
    }
}
