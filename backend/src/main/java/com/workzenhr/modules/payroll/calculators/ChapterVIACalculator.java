package com.workzenhr.modules.payroll.calculators;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.LocalDate;
import java.time.format.DateTimeFormatter;
import java.time.format.DateTimeParseException;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;

/**
 * VENDOR PRESET DATA (master prompt §3.8H): statutory rates ship as
 * pre-configured preset data, exactly like mainstream payroll products
 * (Zoho Payroll model) - tenant-published packs overlay them field-by-field
 * and always win. Rates are versioned data that changes when the law does;
 * no user-side certification step exists or is needed.
 *
 * <p>Port of the Chapter VI-A calculator files {@code chapter-vi-a-caps.ts},
 * {@code chapter-vi-a-age.ts}, {@code chapter-vi-a-sections-80c.ts},
 * {@code chapter-vi-a-sections-80d.ts}, {@code chapter-vi-a-sections-80tt.ts},
 * {@code chapter-vi-a-sections-80g.ts} and {@code chapter-vi-a-deductions.ts}
 * (inventory P1 #13–20). These are ported in this wave <em>only</em> because the
 * P0 engine core's TDS calculation ({@code payroll-engine-tds.ts}) calls them;
 * without them {@code computePayslip} could not reproduce its TS oracle values.
 * The TS files are merged into this one Java class (section appliers become
 * private methods over a private context), preserving the section order and
 * every cap/percent verbatim. Caps themselves live in {@link ChapterVIACaps}.</p>
 *
 * <p><b>Rounding:</b> this is the one place in the P0 pipeline that rounds to
 * paise — TS {@code round2} (Math.round((n+EPSILON)*100)/100) in
 * {@code chapter-vi-a-caps.ts}. {@link #round2(BigDecimal)} uses HALF_UP to 2
 * places, identical for the non-negative amounts handled here. The rest of the
 * engine rounds to whole rupees; do not unify them.</p>
 *
 * <p>Rule enforced here, not by callers: the NEW regime permits ONLY the
 * employer-NPS deduction (80CCD2); every other Chapter VI-A item is prohibited
 * there. Unknown declaration keys are ignored (never silently deducted).</p>
 */
public final class ChapterVIACalculator {

    /** TS {@code CHAPTER_VIA_CAPS} (canonical instance lives on {@link ChapterVIACaps}). */
    public static final ChapterVIACaps CHAPTER_VIA_CAPS = ChapterVIACaps.CHAPTER_VIA_CAPS;

    /** TS {@code CHAPTER_VIA_CAPS_META} from {@code chapter-vi-a-caps.ts}, transcribed. */
    public record CapsMeta(String taxYear, String act, String reviewed, String confidence, String note) {
    }

    public static final CapsMeta CHAPTER_VIA_CAPS_META = new CapsMeta(
            "2026-27",
            "Income-tax Act, 2025 (§123, §124, §126) from 2026-04-01; Income-tax Act, 1961 equivalents for earlier AYs",
            "2026-12-09",
            "MEDIUM",
            "Shipped vendor defaults from the Finance Act notifications; tenant-overridable per rule version. Employers verify against official notifications for their assessment year.");

    private ChapterVIACalculator() {
    }

    // ------------------------------------------------------------------
    // chapter-vi-a-caps.ts helpers
    // ------------------------------------------------------------------

    /** TS {@code round2}: paise rounding, used ONLY in this calculator. */
    public static BigDecimal round2(BigDecimal n) {
        if (n == null) {
            return BigDecimal.ZERO.setScale(2);
        }
        return n.setScale(2, RoundingMode.HALF_UP);
    }

    /** TS {@code declaredAmount}: finite positive numbers only, else 0. */
    public static BigDecimal declaredAmount(BigDecimal value) {
        return value != null && value.signum() > 0 ? value : BigDecimal.ZERO;
    }

    // ------------------------------------------------------------------
    // chapter-vi-a-age.ts
    // ------------------------------------------------------------------

    private static final DateTimeFormatter LENIENT_DATE = DateTimeFormatter.ofPattern("yyyy-M-d");

    private static LocalDate parseDateOrNull(String s) {
        if (s == null) {
            return null;
        }
        try {
            return LocalDate.parse(s);
        } catch (DateTimeParseException e) {
            try {
                return LocalDate.parse(s, LENIENT_DATE);
            } catch (DateTimeParseException e2) {
                return null;
            }
        }
    }

    /** TS {@code ageInYears(dateOfBirth, asOf)}: completed years, or null for missing/invalid DOB. */
    public static Integer ageInYears(String dateOfBirth, String asOf) {
        if (dateOfBirth == null) {
            return null;
        }
        LocalDate dob = parseDateOrNull(dateOfBirth);
        LocalDate at = parseDateOrNull(asOf);
        if (dob == null || at == null) {
            return null;
        }
        boolean beforeBirthday = at.getMonthValue() < dob.getMonthValue()
                || (at.getMonthValue() == dob.getMonthValue() && at.getDayOfMonth() < dob.getDayOfMonth());
        return at.getYear() - dob.getYear() - (beforeBirthday ? 1 : 0);
    }

    /** TS {@code isSeniorCitizen(dob, asOf)}: 60+ on the given date. */
    public static boolean isSeniorCitizen(String dateOfBirth, String asOf) {
        Integer age = ageInYears(dateOfBirth, asOf);
        return age != null && age >= 60;
    }

    /** TS {@code isVerySeniorCitizen(dob, asOf)}: 80+ on the given date. */
    public static boolean isVerySeniorCitizen(String dateOfBirth, String asOf) {
        Integer age = ageInYears(dateOfBirth, asOf);
        return age != null && age >= 80;
    }

    /** TS {@code ageBandFor(dob, asOf)}. */
    public static AgeBand ageBandFor(String dateOfBirth, String asOf) {
        Integer age = ageInYears(dateOfBirth, asOf);
        if (age == null || age < 60) {
            return AgeBand.GENERAL;
        }
        return age >= 80 ? AgeBand.VERY_SENIOR : AgeBand.SENIOR;
    }

    /**
     * TS {@code slabsForAgeBand(slabs, band, exemptions?)}: senior citizens get
     * the configured basic exemption (default ₹3,00,000; very senior ₹5,00,000)
     * replacing the nil band. A schedule whose first slab is not a 0% band, or
     * whose first cap already covers the exemption, is returned unchanged.
     */
    public static List<TaxSlab> slabsForAgeBand(List<TaxSlab> slabs, AgeBand band,
                                                 BigDecimal seniorExemption, BigDecimal verySeniorExemption) {
        if (band == AgeBand.GENERAL || slabs == null || slabs.isEmpty()) {
            return slabs;
        }
        TaxSlab first = slabs.get(0);
        if (PayrollEngineShared.orZero(first.rate()).signum() != 0) {
            return slabs;
        }
        BigDecimal exemption = band == AgeBand.VERY_SENIOR
                ? (verySeniorExemption != null ? verySeniorExemption : new BigDecimal("500000"))
                : (seniorExemption != null ? seniorExemption : new BigDecimal("300000"));
        if (!(exemption.compareTo(PayrollEngineShared.orZero(first.upToAnnualIncome())) > 0)) {
            return slabs;
        }
        List<TaxSlab> out = new ArrayList<>();
        out.add(new TaxSlab(exemption, BigDecimal.ZERO));
        for (int i = 1; i < slabs.size(); i++) {
            TaxSlab s = slabs.get(i);
            if (PayrollEngineShared.orZero(s.upToAnnualIncome()).compareTo(exemption) > 0) {
                out.add(s);
            }
        }
        return List.copyOf(out);
    }

    public static List<TaxSlab> slabsForAgeBand(List<TaxSlab> slabs, AgeBand band) {
        return slabsForAgeBand(slabs, band, null, null);
    }

    // ------------------------------------------------------------------
    // chapter-vi-a-deductions.ts orchestrator + section appliers
    // ------------------------------------------------------------------

    /** Mutable per-call context (TS {@code ChapterVIASectionContext}). */
    private static final class SectionContext {
        final Map<String, BigDecimal> declarations;
        final ChapterVIACaps caps;
        final ChapterVIAOptions options;
        final boolean isSeniorSelf;
        final List<ChapterVIALine> lines = new ArrayList<>();

        SectionContext(Map<String, BigDecimal> declarations, ChapterVIACaps caps,
                       ChapterVIAOptions options, boolean isSeniorSelf) {
            this.declarations = declarations;
            this.caps = caps;
            this.options = options;
            this.isSeniorSelf = isSeniorSelf;
        }

        void push(String section, BigDecimal claimed, BigDecimal cap, BigDecimal allowed, String reason) {
            if (claimed == null || claimed.signum() <= 0) {
                return;
            }
            lines.add(new ChapterVIALine(section, round2(claimed),
                    round2(PayrollEngineShared.maxZero(allowed)), cap, reason));
        }

        boolean allowedByRegime(String section) {
            return options.isOldRegime() || "80CCD2".equals(section);
        }

        BigDecimal declared(String key) {
            return declaredAmount(declarations.get(key));
        }
    }

    /**
     * TS {@code computeChapterVIADeductions(declarations, options)}: caps every
     * declared section, applies the NEW-regime prohibition, returns the allowed
     * total with per-section audit lines. Tenant caps are merged per-field over
     * the shipped defaults first (TS spread merge).
     */
    public static ChapterVIAResult computeChapterVIADeductions(Map<String, BigDecimal> declarations,
                                                               ChapterVIAOptions options) {
        ChapterVIAOptions opts = options == null ? ChapterVIAOptions.of("NEW") : options;
        Map<String, BigDecimal> decls = declarations == null ? Map.of() : declarations;
        ChapterVIACaps caps = ChapterVIACaps.mergeWithDefaults(opts.caps());
        boolean senior = Boolean.TRUE.equals(opts.isSeniorSelf());
        SectionContext ctx = new SectionContext(decls, caps, opts, senior);
        applySection80C(ctx);
        applySection80D(ctx);
        applySection80TT(ctx);
        applySection80EAnd80G(ctx);
        BigDecimal allowed = BigDecimal.ZERO;
        for (ChapterVIALine line : ctx.lines) {
            allowed = allowed.add(line.allowed());
        }
        return new ChapterVIAResult(round2(allowed), ctx.lines);
    }

    /** From {@code chapter-vi-a-sections-80c.ts}. */
    private static void applySection80C(SectionContext ctx) {
        ChapterVIACaps caps = ctx.caps;
        // 80CCD(2) employer NPS: allowed in BOTH regimes, capped at % of basic+DA.
        {
            BigDecimal claimed = ctx.declared("80CCD2");
            BigDecimal rate = Boolean.TRUE.equals(ctx.options.isGovernmentEmployee())
                    ? caps.section80CCD2EmployerRateGovt()
                    : caps.section80CCD2EmployerRate();
            BigDecimal cap = round2(PayrollEngineShared.maxZero(
                    PayrollEngineShared.orZero(ctx.options.basicPlusDAAnnual()))
                    .multiply(PayrollEngineShared.orZero(rate)));
            BigDecimal allowed = claimed.min(cap);
            ctx.push("80CCD2", claimed, cap, allowed, claimed.compareTo(cap) > 0 ? "capped" : "ok");
        }
        // 80C + 80CCC + 80CCD(1) share one aggregate ceiling, consumed in order.
        {
            BigDecimal remaining = PayrollEngineShared.orZero(caps.section80CAggregate());
            for (String section : List.of("80C", "80CCC", "80CCD1")) {
                BigDecimal claimed = ctx.declared(section);
                if (claimed.signum() <= 0) {
                    continue;
                }
                BigDecimal allowed = ctx.allowedByRegime(section) ? claimed.min(remaining) : BigDecimal.ZERO;
                remaining = PayrollEngineShared.maxZero(remaining.subtract(allowed));
                ctx.push(section, claimed, caps.section80CAggregate(), allowed,
                        !ctx.allowedByRegime(section) ? "regime" : allowed.compareTo(claimed) < 0 ? "capped" : "ok");
            }
        }
        // 80CCD(1B) is over and above the 80C aggregate.
        {
            BigDecimal claimed = ctx.declared("80CCD1B");
            BigDecimal cap = caps.section80CCD1B();
            BigDecimal allowed = ctx.allowedByRegime("80CCD1B")
                    ? claimed.min(PayrollEngineShared.orZero(cap)) : BigDecimal.ZERO;
            ctx.push("80CCD1B", claimed, cap, allowed,
                    !ctx.allowedByRegime("80CCD1B") ? "regime" : allowed.compareTo(claimed) < 0 ? "capped" : "ok");
        }
    }

    /** From {@code chapter-vi-a-sections-80d.ts}. */
    private static void applySection80D(SectionContext ctx) {
        ChapterVIACaps caps = ctx.caps;
        {
            BigDecimal claimed = ctx.declared("80D");
            BigDecimal cap = ctx.isSeniorSelf ? caps.section80DSenior() : caps.section80D();
            BigDecimal allowed = ctx.allowedByRegime("80D")
                    ? claimed.min(PayrollEngineShared.orZero(cap)) : BigDecimal.ZERO;
            ctx.push("80D", claimed, cap, allowed,
                    !ctx.allowedByRegime("80D") ? "regime" : allowed.compareTo(claimed) < 0 ? "capped" : "ok");
        }
        {
            BigDecimal claimed = ctx.declared("80D_PARENTS");
            BigDecimal cap = Boolean.TRUE.equals(ctx.options.areParentsSenior())
                    ? caps.section80DParentsSenior() : caps.section80DParents();
            BigDecimal allowed = ctx.allowedByRegime("80D_PARENTS")
                    ? claimed.min(PayrollEngineShared.orZero(cap)) : BigDecimal.ZERO;
            ctx.push("80D_PARENTS", claimed, cap, allowed,
                    !ctx.allowedByRegime("80D_PARENTS") ? "regime" : allowed.compareTo(claimed) < 0 ? "capped" : "ok");
        }
    }

    /** From {@code chapter-vi-a-sections-80tt.ts}: 80TTA/80TTB mutually exclusive by age. */
    private static void applySection80TT(SectionContext ctx) {
        ChapterVIACaps caps = ctx.caps;
        BigDecimal ttaClaimed = ctx.declared("80TTA");
        BigDecimal ttbClaimed = ctx.declared("80TTB");
        if (ctx.isSeniorSelf) {
            BigDecimal allowed = ctx.allowedByRegime("80TTB")
                    ? ttbClaimed.min(PayrollEngineShared.orZero(caps.section80TTB())) : BigDecimal.ZERO;
            ctx.push("80TTB", ttbClaimed, caps.section80TTB(), allowed,
                    !ctx.allowedByRegime("80TTB") ? "regime" : allowed.compareTo(ttbClaimed) < 0 ? "capped" : "ok");
            ctx.push("80TTA", ttaClaimed, BigDecimal.ZERO, BigDecimal.ZERO, "ineligible");
        } else {
            BigDecimal allowed = ctx.allowedByRegime("80TTA")
                    ? ttaClaimed.min(PayrollEngineShared.orZero(caps.section80TTA())) : BigDecimal.ZERO;
            ctx.push("80TTA", ttaClaimed, caps.section80TTA(), allowed,
                    !ctx.allowedByRegime("80TTA") ? "regime" : allowed.compareTo(ttaClaimed) < 0 ? "capped" : "ok");
            ctx.push("80TTB", ttbClaimed, BigDecimal.ZERO, BigDecimal.ZERO, "ineligible");
        }
    }

    /** From {@code chapter-vi-a-sections-80g.ts}: 80E, home-loan interest (§24b), 80G buckets. */
    private static void applySection80EAnd80G(SectionContext ctx) {
        ChapterVIACaps caps = ctx.caps;
        // Remaining simple sections (80E cap null = uncapped, TS Infinity).
        String[] simpleSections = {"80E", "HOME_LOAN_INTEREST"};
        BigDecimal[] simpleCaps = {caps.section80E(), caps.section24B()};
        for (int i = 0; i < simpleSections.length; i++) {
            String section = simpleSections[i];
            BigDecimal cap = simpleCaps[i];
            BigDecimal claimed = ctx.declared(section);
            BigDecimal allowed;
            if (!ctx.allowedByRegime(section)) {
                allowed = BigDecimal.ZERO;
            } else if (cap == null) {
                allowed = claimed;
            } else {
                allowed = claimed.min(cap);
            }
            ctx.push(section, claimed, cap, allowed,
                    !ctx.allowedByRegime(section) ? "regime" : allowed.compareTo(claimed) < 0 ? "capped" : "ok");
        }

        // 80G donations: four buckets; bare "80G" is the legacy 50%-with-limit bucket.
        record Bucket(String key, BigDecimal pct, boolean withLimit) {
        }
        List<Bucket> buckets = List.of(
                new Bucket("80G_100_NOLIMIT", new BigDecimal("1"), false),
                new Bucket("80G_50_NOLIMIT", new BigDecimal("0.5"), false),
                new Bucket("80G_100_LIMIT", new BigDecimal("1"), true),
                new Bucket("80G_50_LIMIT", new BigDecimal("0.5"), true),
                new Bucket("80G", new BigDecimal("0.5"), true));
        BigDecimal claimedTotal = BigDecimal.ZERO;
        for (Bucket b : buckets) {
            claimedTotal = claimedTotal.add(ctx.declared(b.key()));
        }
        if (claimedTotal.signum() > 0) {
            BigDecimal rateRaw = caps.section80GQualifyingLimitRate();
            BigDecimal qualifyingRate = rateRaw != null
                    && rateRaw.signum() >= 0
                    && rateRaw.compareTo(BigDecimal.ONE) <= 0
                    ? rateRaw : new BigDecimal("0.1");
            BigDecimal non80GAllowed = BigDecimal.ZERO;
            for (ChapterVIALine l : ctx.lines) {
                non80GAllowed = non80GAllowed.add(l.allowed());
            }
            BigDecimal gti = ctx.options.grossTotalIncomeAnnual();
            // null qualifyingLimit = TS Number.POSITIVE_INFINITY (no GTI estimate).
            BigDecimal qualifyingLimit = gti == null ? null
                    : PayrollEngineShared.maxZero(gti.subtract(non80GAllowed)).multiply(qualifyingRate);
            BigDecimal allowed = BigDecimal.ZERO;
            BigDecimal capTotal = BigDecimal.ZERO;
            boolean capIsInfinite = false;
            for (Bucket b : buckets) {
                BigDecimal claimed = ctx.declared(b.key());
                if (claimed.signum() <= 0) {
                    continue;
                }
                BigDecimal ceiling;
                if (b.withLimit()) {
                    if (qualifyingLimit == null) {
                        ceiling = null;
                        capIsInfinite = true;
                    } else {
                        ceiling = qualifyingLimit.multiply(b.pct());
                        capTotal = capTotal.add(ceiling);
                    }
                } else {
                    ceiling = claimed.multiply(b.pct());
                    capTotal = capTotal.add(ceiling);
                }
                BigDecimal bucketAllowed = ceiling == null
                        ? claimed.multiply(b.pct())
                        : claimed.multiply(b.pct()).min(ceiling);
                allowed = allowed.add(bucketAllowed);
            }
            if (!ctx.allowedByRegime("80G")) {
                allowed = BigDecimal.ZERO;
            }
            ctx.push("80G", claimedTotal, capIsInfinite ? null : capTotal, allowed,
                    !ctx.allowedByRegime("80G") ? "regime" : allowed.compareTo(claimedTotal) < 0 ? "capped" : "ok");
        }
    }
}
