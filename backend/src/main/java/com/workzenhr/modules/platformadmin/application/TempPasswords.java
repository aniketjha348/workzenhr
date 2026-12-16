package com.workzenhr.modules.platformadmin.application;

import java.security.SecureRandom;

/**
 * One-time temporary-password generation for platform-user invites/resets and
 * tenant-admin resets (TS {@code generateTempPassword}). 16 characters drawn
 * from an unambiguous alphabet with at least one upper-case letter, one
 * lower-case letter and one digit guaranteed. Callers must hash the result
 * via auth's {@code PasswordHasher} before storage and return it exactly
 * once in the response DTO  -  it is never persisted in plaintext.
 */
final class TempPasswords {

    private static final SecureRandom RANDOM = new SecureRandom();
    private static final String UPPER = "ABCDEFGHJKLMNPQRSTUVWXYZ";
    private static final String LOWER = "abcdefghijkmnpqrstuvwxyz";
    private static final String DIGITS = "23456789";
    private static final String ALL = UPPER + LOWER + DIGITS;
    private static final int LENGTH = 16;

    private TempPasswords() {
    }

    static String generate() {
        char[] chars = new char[LENGTH];
        chars[0] = UPPER.charAt(RANDOM.nextInt(UPPER.length()));
        chars[1] = LOWER.charAt(RANDOM.nextInt(LOWER.length()));
        chars[2] = DIGITS.charAt(RANDOM.nextInt(DIGITS.length()));
        for (int i = 3; i < LENGTH; i++) {
            chars[i] = ALL.charAt(RANDOM.nextInt(ALL.length()));
        }
        // Fisher-Yates shuffle so the guaranteed classes are not positional.
        for (int i = LENGTH - 1; i > 0; i--) {
            int j = RANDOM.nextInt(i + 1);
            char tmp = chars[i];
            chars[i] = chars[j];
            chars[j] = tmp;
        }
        return new String(chars);
    }
}
