package common;

import java.io.Serializable;
import java.util.ArrayList;
import java.util.List;

/**
 * The rules every new password must follow (requirement 3). The admin can change them.
 * The policy is checked when a password is set; passwords that were set earlier stay valid.
 *
 * @param minLength      the smallest number of characters allowed
 * @param requireDigit   true if the password must contain a digit (0-9)
 * @param requireUpper   true if the password must contain an upper-case letter (A-Z)
 * @param requireSpecial true if the password must contain a character that is not a letter or a digit
 */
public record PasswordPolicy(int minLength, boolean requireDigit, boolean requireUpper,
                             boolean requireSpecial) implements Serializable {

    /** The shortest and longest value the admin may choose for the minimum length. */
    public static final int SHORTEST_MIN_LENGTH = 4;
    public static final int LONGEST_MIN_LENGTH = 64;

    public static PasswordPolicy defaults() {
        return new PasswordPolicy(8, true, true, false);
    }

    /**
     * Checks a password against this policy.
     *
     * @return what is missing, one text per broken rule; an empty list if the password is fine
     */
    public List<String> problemsWith(String password) {
        List<String> problems = new ArrayList<>();
        if (password == null || password.isEmpty()) {
            problems.add("the password must not be empty");
            return problems;
        }
        if (password.length() < minLength) {
            problems.add("at least " + minLength + " characters");
        }
        boolean hasDigit = false;
        boolean hasUpper = false;
        boolean hasSpecial = false;
        for (char c : password.toCharArray()) {
            if (Character.isDigit(c)) {
                hasDigit = true;
            } else if (Character.isUpperCase(c)) {
                hasUpper = true;
            } else if (!Character.isLetter(c)) {
                hasSpecial = true;
            }
        }
        if (requireDigit && !hasDigit) {
            problems.add("a digit");
        }
        if (requireUpper && !hasUpper) {
            problems.add("an upper-case letter");
        }
        if (requireSpecial && !hasSpecial) {
            problems.add("a special character (for example ! or #)");
        }
        return problems;
    }

    /** The rules as one sentence, to show next to a password box. */
    public String describe() {
        StringBuilder text = new StringBuilder("At least " + minLength + " characters");
        if (requireDigit) {
            text.append(", a digit");
        }
        if (requireUpper) {
            text.append(", an upper-case letter");
        }
        if (requireSpecial) {
            text.append(", a special character");
        }
        return text.toString();
    }
}
