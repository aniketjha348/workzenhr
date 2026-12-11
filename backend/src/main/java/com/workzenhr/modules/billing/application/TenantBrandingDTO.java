package com.workzenhr.modules.billing.application;

/** Tenant branding slice of the single-payment view ({@code getPayment}). */
public record TenantBrandingDTO(String name, String slug, String logoText, String brandColor) {
}
