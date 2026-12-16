package com.workzenhr.modules.recruitment.application;

/** Tenant block of the public careers payload ({@code {tenant:{name,slug}, rows}}). */
public record PublicTenantDTO(String name, String slug) {}
