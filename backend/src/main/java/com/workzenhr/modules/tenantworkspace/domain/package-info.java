/**
 * tenantworkspace.domain — JPA entities + enums — purane Prisma models ka Java roop. tenant_id har jagah hoga (RLS context tenant package se).
 * Boundary: dusre business modules ko import mat karo (ArchUnit test : ModularArchitectureTest).
 * Sirf common / tenant / auth foundation packages allowed hain.
 */
package com.workzenhr.modules.tenantworkspace.domain;
