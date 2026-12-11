package com.workzenhr.modules.auth.application;

import com.workzenhr.common.BusinessException;
import com.workzenhr.common.ErrorCodes;

/**
 * Password-rotation validation extracted from {@link AuthServiceImpl}:
 * verify current password, strength check on the new password, and
 * differ-from-current check. Hashing/persisting and session revocation stay
 * in the facade's {@code changePassword} orchestration.
 *
 * <p>Deliberately a plain package-private helper, not a Spring bean and not
 * {@code @Transactional}: {@code AuthServiceImpl} instantiates it from its
 * already-injected {@link PasswordHasher} and calls it inside its own
 * transaction, exactly as the former private method behaved.
 */
final class PasswordChangeService {

    private final PasswordHasher passwordHasher;

    PasswordChangeService(PasswordHasher passwordHasher) {
        this.passwordHasher = passwordHasher;
    }

    void rotatePassword(ChangePasswordRequest request, String storedHash) {
        if (request == null || !passwordHasher.matches(request.currentPassword(), storedHash)) {
            throw new BusinessException(ErrorCodes.VALIDATION_FAILED, 422,
                    "The current password is incorrect.");
        }
        String newPassword = request.newPassword();
        assertPasswordStrength(newPassword);
        if (passwordHasher.matches(newPassword, storedHash)) {
            throw new BusinessException(ErrorCodes.VALIDATION_FAILED, 422,
                    "New password must differ from the current password.");
        }
    }

    private static void assertPasswordStrength(String password) {
        boolean hasLetter = false;
        boolean hasDigit = false;
        if (password != null) {
            for (int i = 0; i < password.length(); i++) {
                char c = password.charAt(i);
                if (Character.isLetter(c)) {
                    hasLetter = true;
                } else if (Character.isDigit(c)) {
                    hasDigit = true;
                }
            }
        }
        if (password == null || password.length() < 8 || !hasLetter || !hasDigit) {
            throw new BusinessException(ErrorCodes.VALIDATION_FAILED, 422,
                    "Password must be at least 8 characters and contain letters and numbers.");
        }
    }
}
