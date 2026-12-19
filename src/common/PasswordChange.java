package common;

import java.io.Serializable;

/**
 * What an employee sends to change their OWN password: the current password (to prove it is really them)
 * and the new one. Both travel to the server only here, and the server must never log or store them as they are.
 */
public class PasswordChange implements Serializable {

    private static final long serialVersionUID = 1L;

    private final String currentPassword;
    private final String newPassword;

    /**
     * @param currentPassword the password the user has now
     * @param newPassword     the password the user wants; the server checks it against the password policy
     */
    public PasswordChange(String currentPassword, String newPassword) {
        this.currentPassword = currentPassword;
        this.newPassword = newPassword;
    }

    public String getCurrentPassword() {
        return currentPassword;
    }

    public String getNewPassword() {
        return newPassword;
    }
}
