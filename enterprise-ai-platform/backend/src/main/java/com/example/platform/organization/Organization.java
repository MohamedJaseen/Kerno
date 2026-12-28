package com.example.platform.organization;

import java.util.UUID;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Id;
import jakarta.persistence.Table;

@Entity
@Table(name = "organizations")
class Organization {
    @Id
    private UUID id;
    private String name;
    @Column(updatable = false)
    private String slug;
    @Column(updatable = false)
    private String status;

    protected Organization() {}

    void rename(String name) {
        this.name = name.strip();
    }

    OrganizationView view() {
        return new OrganizationView(id, name, slug);
    }
}
