package com.workzenhr.modules.payroll.calculators;

import java.math.BigDecimal;

/**
 * VENDOR PRESET DATA (master prompt §3.8H): statutory rates ship as
 * pre-configured preset data, exactly like mainstream payroll products
 * (Zoho Payroll model) - tenant-published packs overlay them field-by-field
 * and always win. Rates are versioned data that changes when the law does;
 * no user-side certification step exists or is needed.
 *
 * <p>Port of {@code ChapterVIACaps} + {@code CHAPTER_VIA_CAPS} from
 * {@code chapter-vi-a-caps.ts} (a P1 prerequisite ported here because the P0
 * engine core's TDS calculation depends on it; see {@code PayrollEngineTds}).
 * Field names mirror TS exactly. A {@code null} field in a tenant-supplied
 * caps object means "not overridden" and is filled from {@link #CHAPTER_VIA_CAPS}
 * by {@link #filledFromDefaults()} — mirroring the TS spread merge
 * {@code {...CHAPTER_VIA_CAPS, ...options.caps}} for JSON configs that carry
 * only some sections. {@code section80E} is {@code null} in the shipped caps:
 * TS uses {@code Number.POSITIVE_INFINITY} ("no statutory ceiling"), which
 * {@code BigDecimal} cannot represent; null here means uncapped.</p>
 */
public record ChapterVIACaps(
        BigDecimal section80CAggregate,
        BigDecimal section80CCD1B,
        BigDecimal section80CCD2EmployerRate,
        BigDecimal section80CCD2EmployerRateGovt,
        BigDecimal section80D,
        BigDecimal section80DSenior,
        BigDecimal section80DParents,
        BigDecimal section80DParentsSenior,
        BigDecimal section80TTA,
        BigDecimal section80TTB,
        BigDecimal section80E,
        BigDecimal section80GQualifyingLimitRate,
        BigDecimal section24B) {

    /** TS {@code CHAPTER_VIA_CAPS} — transcribed exactly, no rate changes. */
    public static final ChapterVIACaps CHAPTER_VIA_CAPS = new ChapterVIACaps(
            new BigDecimal("150000"),
            new BigDecimal("50000"),
            new BigDecimal("0.1"),
            new BigDecimal("0.14"),
            new BigDecimal("25000"),
            new BigDecimal("50000"),
            new BigDecimal("25000"),
            new BigDecimal("50000"),
            new BigDecimal("10000"),
            new BigDecimal("50000"),
            null, // TS Number.POSITIVE_INFINITY — 80E has no statutory ceiling
            new BigDecimal("0.1"),
            new BigDecimal("200000"));

    /** TS {@code CHAPTER_VIA_CAPS_META} note fields, transcribed as constants are kept in the calculator javadoc; see ChapterVIACalculator. */

    /** Fill every null field from {@link #CHAPTER_VIA_CAPS} (TS spread merge over shipped defaults). */
    public ChapterVIACaps filledFromDefaults() {
        ChapterVIACaps d = CHAPTER_VIA_CAPS;
        return new ChapterVIACaps(
                section80CAggregate != null ? section80CAggregate : d.section80CAggregate,
                section80CCD1B != null ? section80CCD1B : d.section80CCD1B,
                section80CCD2EmployerRate != null ? section80CCD2EmployerRate : d.section80CCD2EmployerRate,
                section80CCD2EmployerRateGovt != null ? section80CCD2EmployerRateGovt : d.section80CCD2EmployerRateGovt,
                section80D != null ? section80D : d.section80D,
                section80DSenior != null ? section80DSenior : d.section80DSenior,
                section80DParents != null ? section80DParents : d.section80DParents,
                section80DParentsSenior != null ? section80DParentsSenior : d.section80DParentsSenior,
                section80TTA != null ? section80TTA : d.section80TTA,
                section80TTB != null ? section80TTB : d.section80TTB,
                // section80E: null in defaults means "uncapped", so a null here
                // correctly stays null (uncapped) rather than being filled.
                section80E,
                section80GQualifyingLimitRate != null ? section80GQualifyingLimitRate : d.section80GQualifyingLimitRate,
                section24B != null ? section24B : d.section24B);
    }

    /** Merge a possibly-null partial caps object over the shipped defaults. */
    public static ChapterVIACaps mergeWithDefaults(ChapterVIACaps partial) {
        return partial == null ? CHAPTER_VIA_CAPS : partial.filledFromDefaults();
    }

    public ChapterVIACaps withSection80CAggregate(BigDecimal v) {
        return new ChapterVIACaps(v, section80CCD1B, section80CCD2EmployerRate, section80CCD2EmployerRateGovt,
                section80D, section80DSenior, section80DParents, section80DParentsSenior, section80TTA, section80TTB,
                section80E, section80GQualifyingLimitRate, section24B);
    }
}
