package com.workzenhr.modules.platformadmin.domain;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.Table;

import java.time.Instant;

/** Platform-owned global holiday repository (V74). */
@Entity
@Table(name = "platform_global_holiday")
public class PlatformGlobalHoliday {

    @Id
    @GeneratedValue(strategy = GenerationType.UUID)
    @Column(name = "id", length = 64, nullable = false)
    private String id;

    @Column(name = "holiday_key", length = 96, nullable = false)
    private String holidayKey;

    @Column(name = "name", length = 160, nullable = false)
    private String name;

    @Column(name = "holiday_date", length = 16, nullable = false)
    private String holidayDate;

    @Column(name = "holiday_year", nullable = false)
    private int holidayYear;

    @Column(name = "country_code", length = 8, nullable = false)
    private String countryCode = "IN";

    @Column(name = "type", length = 32, nullable = false)
    private String type = "NATIONAL";

    @Column(name = "description", length = 512)
    private String description;

    @Column(name = "created_at", nullable = false)
    private Instant createdAt;

    @Column(name = "updated_at", nullable = false)
    private Instant updatedAt;

    public String getId() { return id; }
    public void setId(String id) { this.id = id; }
    public String getHolidayKey() { return holidayKey; }
    public void setHolidayKey(String holidayKey) { this.holidayKey = holidayKey; }
    public String getName() { return name; }
    public void setName(String name) { this.name = name; }
    public String getHolidayDate() { return holidayDate; }
    public void setHolidayDate(String holidayDate) { this.holidayDate = holidayDate; }
    public int getHolidayYear() { return holidayYear; }
    public void setHolidayYear(int holidayYear) { this.holidayYear = holidayYear; }
    public String getCountryCode() { return countryCode; }
    public void setCountryCode(String countryCode) { this.countryCode = countryCode; }
    public String getType() { return type; }
    public void setType(String type) { this.type = type; }
    public String getDescription() { return description; }
    public void setDescription(String description) { this.description = description; }
    public Instant getCreatedAt() { return createdAt; }
    public void setCreatedAt(Instant createdAt) { this.createdAt = createdAt; }
    public Instant getUpdatedAt() { return updatedAt; }
    public void setUpdatedAt(Instant updatedAt) { this.updatedAt = updatedAt; }
}
