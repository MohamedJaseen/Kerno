package com.nexamind.organization.domain;

import java.util.UUID;

public record OrganizationView(UUID id, String name, String slug) {}
