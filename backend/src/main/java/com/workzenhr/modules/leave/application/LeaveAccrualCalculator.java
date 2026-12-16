package com.workzenhr.modules.leave.application;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.LocalDate;
import java.time.format.DateTimeFormatter;
import java.time.format.DateTimeParseException;
import java.time.format.ResolverStyle;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Set;

/**
 * Pure leave calculators extracted mechanically from
 * {@link LeaveAccrualServiceImpl} (no Spring beans, no transactions, no
 * repository access): accrual amounts/dedupe inputs are computed here from
 * caller-supplied values only. Semantics are byte-identical to the former
 * facade bodies, including the NONE-default sandwich counting.
 */
final class LeaveAccrualCalculator {

    private static final DateTimeFormatter STRICT_DATE =
            DateTimeFormatter.ofPattern("uuuu-MM-dd").withResolverStyle(ResolverStyle.STRICT);

    BigDecimal accruedDaysForPeriod(LeaveAccrualInput input) {
        if (input == null) {
            return BigDecimal.ZERO.setScale(2);
        }
        LocalDate periodStart = parseOrNull(input.periodStart());
        LocalDate periodEnd = parseOrNull(input.periodEnd());
        if (periodStart == null || periodEnd == null || periodEnd.isBefore(periodStart)) {
            return BigDecimal.ZERO.setScale(2);
        }
        BigDecimal amount = input.amount();
        if (amount == null || amount.signum() <= 0) {
            return BigDecimal.ZERO.setScale(2);
        }

        LocalDate joining = parseOrNull(input.joiningDate());
        LocalDate leaving = parseOrNull(input.leavingDate());
        LocalDate empStart = joining != null ? joining : periodStart;
        LocalDate empEnd = leaving != null ? leaving : periodEnd;
        LocalDate winStart = periodStart.isAfter(empStart) ? periodStart : empStart;
        LocalDate winEnd = periodEnd.isBefore(empEnd) ? periodEnd : empEnd;
        if (winStart.isAfter(winEnd)) {
            return BigDecimal.ZERO.setScale(2);
        }

        String model = input.model() == null ? "" : input.model().trim().toUpperCase();
        double credit;
        if ("MONTHLY".equals(model)) {
            long employedDays = winEnd.toEpochDay() - winStart.toEpochDay() + 1;
            long totalDays = periodEnd.toEpochDay() - periodStart.toEpochDay() + 1;
            if (totalDays <= 0 || employedDays <= 0) {
                return BigDecimal.ZERO.setScale(2);
            }
            credit = amount.doubleValue() * employedDays / totalDays;
        } else if ("ANNIVERSARY".equals(model)) {
            if (joining == null) {
                return BigDecimal.ZERO.setScale(2);
            }
            credit = 0;
            for (int y = periodStart.getYear(); y <= periodEnd.getYear(); y++) {
                LocalDate candidate = anniversaryInYear(joining, y);
                if (candidate.isAfter(joining) && !candidate.isBefore(winStart) && !candidate.isAfter(winEnd)) {
                    credit += amount.doubleValue();
                }
            }
        } else {
            // UPFRONT and any unset/unknown model — the pre-accrual default.
            LocalDate anchor = parseOrNull(input.cycleStart());
            if (anchor == null) {
                anchor = periodStart;
            }
            credit = (!anchor.isBefore(winStart) && !anchor.isAfter(winEnd)) ? amount.doubleValue() : 0;
        }

        BigDecimal result = round2(Math.max(0, credit));
        if (input.ceiling() != null) {
            BigDecimal already = input.alreadyAccruedInCycle() == null
                    ? BigDecimal.ZERO
                    : input.alreadyAccruedInCycle().max(BigDecimal.ZERO);
            BigDecimal headroom = input.ceiling().subtract(already).max(BigDecimal.ZERO);
            result = round2(Math.min(result.doubleValue(), headroom.doubleValue()));
        }
        return result.signum() < 0 ? BigDecimal.ZERO.setScale(2) : result;
    }

    int leaveYearStartMonth(String leaveYearType, Integer leaveYearStartMonthParam) {
        if ("FINANCIAL".equals(leaveYearType)) {
            return 4;
        }
        if ("CUSTOM".equals(leaveYearType)) {
            int m = leaveYearStartMonthParam == null ? 1 : leaveYearStartMonthParam;
            return (m >= 1 && m <= 12) ? m : 1;
        }
        return 1;
    }

    int leaveYearOf(String dateStr, String leaveYearType, Integer leaveYearStartMonthParam) {
        LocalDate date = parseOrNull(dateStr);
        if (date == null) {
            return 0;
        }
        int startMonth = leaveYearStartMonth(leaveYearType, leaveYearStartMonthParam);
        return date.getMonthValue() >= startMonth ? date.getYear() : date.getYear() - 1;
    }

    LeaveYearBounds leaveYearBounds(int year, String leaveYearType, Integer leaveYearStartMonthParam) {
        int startMonth = leaveYearStartMonth(leaveYearType, leaveYearStartMonthParam);
        LocalDate start = LocalDate.of(year, startMonth, 1);
        LocalDate nextStart = LocalDate.of(year + 1, startMonth, 1);
        return new LeaveYearBounds(start.toString(), nextStart.minusDays(1).toString());
    }

    List<LeaveYearSegmentRange> splitDateRangeByLeaveYear(
            String startDate, String endDate, String leaveYearType, Integer leaveYearStartMonthParam) {
        LocalDate start = parseOrNull(startDate);
        LocalDate end = parseOrNull(endDate);
        List<LeaveYearSegmentRange> out = new ArrayList<>();
        if (start == null || end == null || start.isAfter(end)) {
            return out;
        }
        LocalDate cursor = start;
        while (!cursor.isAfter(end)) {
            int year = leaveYearOf(cursor.toString(), leaveYearType, leaveYearStartMonthParam);
            LeaveYearBounds bounds = leaveYearBounds(year, leaveYearType, leaveYearStartMonthParam);
            LocalDate yearEnd = LocalDate.parse(bounds.end());
            LocalDate segEnd = end.isBefore(yearEnd) ? end : yearEnd;
            out.add(new LeaveYearSegmentRange(year, cursor.toString(), segEnd.toString()));
            if (!segEnd.isBefore(end)) {
                break;
            }
            cursor = segEnd.plusDays(1);
        }
        return out;
    }

    int countWorkingDays(
            String startDate, String endDate, List<String> holidayDates, List<Integer> weeklyOffDays) {
        LocalDate start = parseOrNull(startDate);
        LocalDate end = parseOrNull(endDate);
        if (start == null || end == null || end.isBefore(start)) {
            return 0;
        }
        // TS: countLeaveDays defaults weekly offs to Sunday-only when the
        // argument is absent; a present-but-empty normalized list stays empty
        // (callers that normalize via normalizeWeeklyOffDays pass the list).
        Set<Integer> weeklyOff = new HashSet<>();
        if (weeklyOffDays == null) {
            weeklyOff.add(0);
        } else {
            for (Integer d : weeklyOffDays) {
                if (d != null && d >= 0 && d <= 6) {
                    weeklyOff.add(d);
                }
            }
        }
        Set<String> holidays = holidayDates == null ? Set.of() : new HashSet<>(holidayDates);
        int count = 0;
        for (LocalDate d = start; !d.isAfter(end); d = d.plusDays(1)) {
            int dow = d.getDayOfWeek().getValue() % 7; // Java Sunday=7 -> TS 0; Mon=1..Sat=6
            if (!weeklyOff.contains(dow) && !holidays.contains(d.toString())) {
                count++;
            }
        }
        return count;
    }

    BigDecimal countLeaveDays(
            String startDate, String endDate, List<String> holidayDates, List<Integer> weeklyOffDays,
            String sandwichPolicy, Integer sandwichMaxDays) {
        LocalDate start = parseOrNull(startDate);
        LocalDate end = parseOrNull(endDate);
        if (start == null || end == null || end.isBefore(start)) {
            return BigDecimal.ZERO.setScale(2);
        }
        String policy = sandwichPolicy == null ? "NONE" : sandwichPolicy.trim().toUpperCase();
        boolean includeWeekends = policy.equals("INCLUDE_WEEKENDS") || policy.equals("INCLUDE_BOTH");
        boolean includeHolidays = policy.equals("INCLUDE_HOLIDAYS") || policy.equals("INCLUDE_BOTH");
        // Unknown policies count like NONE (write path validates the enum).
        Set<Integer> weeklyOff = new HashSet<>();
        if (weeklyOffDays == null) {
            weeklyOff.add(0);
        } else {
            for (Integer d : weeklyOffDays) {
                if (d != null && d >= 0 && d <= 6) {
                    weeklyOff.add(d);
                }
            }
        }
        Set<String> holidays = holidayDates == null ? Set.of() : new HashSet<>(holidayDates);

        // Classify: 0 = working, 1 = weekly-off, 2 = holiday (weekly-off wins ties).
        List<Integer> kinds = new ArrayList<>();
        int working = 0;
        int firstWorking = -1;
        int lastWorking = -1;
        for (LocalDate d = start; !d.isAfter(end); d = d.plusDays(1)) {
            int dow = d.getDayOfWeek().getValue() % 7;
            int kind;
            if (weeklyOff.contains(dow)) {
                kind = 1;
            } else if (holidays.contains(d.toString())) {
                kind = 2;
            } else {
                kind = 0;
            }
            if (kind == 0) {
                if (firstWorking < 0) {
                    firstWorking = kinds.size();
                }
                lastWorking = kinds.size();
                working++;
            }
            kinds.add(kind);
        }
        long total = working;
        if (firstWorking >= 0 && (includeWeekends || includeHolidays)) {
            int i = firstWorking;
            while (i <= lastWorking) {
                if (kinds.get(i) == 0) {
                    i++;
                    continue;
                }
                // One consecutive non-working run bounded by working days.
                int includable = 0;
                while (i <= lastWorking && kinds.get(i) != 0) {
                    if ((kinds.get(i) == 1 && includeWeekends) || (kinds.get(i) == 2 && includeHolidays)) {
                        includable++;
                    }
                    i++;
                }
                if (includable > 0 && (sandwichMaxDays == null || includable <= sandwichMaxDays)) {
                    total += includable;
                }
            }
        }
        return BigDecimal.valueOf(total).setScale(2);
    }

    static LocalDate parseOrNull(String value) {
        if (value == null || !value.matches("\\d{4}-\\d{2}-\\d{2}")) {
            return null;
        }
        try {
            return LocalDate.parse(value, STRICT_DATE);
        } catch (DateTimeParseException ex) {
            return null;
        }
    }

    private static LocalDate anniversaryInYear(LocalDate joining, int year) {
        int month = joining.getMonthValue();
        int day = joining.getDayOfMonth();
        if (month == 2 && day == 29 && !isLeapYear(year)) {
            day = 28;
        }
        return LocalDate.of(year, month, day);
    }

    private static boolean isLeapYear(int year) {
        return (year % 4 == 0 && year % 100 != 0) || year % 400 == 0;
    }

    /** TS round2: {@code Math.round((n + EPSILON) * 100) / 100}, pinned to 2dp. */
    static BigDecimal round2(double n) {
        double rounded = Math.round((n + 2.220446049250313e-16) * 100) / 100.0;
        return BigDecimal.valueOf(rounded).setScale(2, RoundingMode.HALF_UP);
    }
}
