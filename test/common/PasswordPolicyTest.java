package common;

import org.junit.jupiter.api.Test;

import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

class PasswordPolicyTest {

    private final PasswordPolicy everything = new PasswordPolicy(8, true, true, true);

    @Test
    void aPasswordThatFollowsEveryRuleHasNoProblems() {
        assertTrue(everything.problemsWith("Good-pass-1").isEmpty());
    }

    @Test
    void aShortPasswordIsReported() {
        List<String> problems = everything.problemsWith("Ab-1");

        assertEquals(List.of("at least 8 characters"), problems);
    }

    @Test
    void theLengthRuleCountsExactly() {
        PasswordPolicy onlyLength = new PasswordPolicy(8, false, false, false);

        assertFalse(onlyLength.problemsWith("1234567").isEmpty());
        assertTrue(onlyLength.problemsWith("12345678").isEmpty());
    }

    @Test
    void aMissingDigitUpperCaseLetterOrSpecialCharacterIsReported() {
        assertEquals(List.of("a digit"), everything.problemsWith("Good-pass-x"));
        assertEquals(List.of("an upper-case letter"), everything.problemsWith("good-pass-1"));
        assertEquals(List.of("a special character (for example ! or #)"), everything.problemsWith("Goodpass11"));
    }

    @Test
    void everyBrokenRuleIsReportedTogether() {
        assertEquals(4, everything.problemsWith("abc").size());
    }

    @Test
    void aRuleThatIsSwitchedOffIsNotChecked() {
        PasswordPolicy onlyLength = new PasswordPolicy(4, false, false, false);

        assertTrue(onlyLength.problemsWith("abcd").isEmpty());
    }

    @Test
    void anEmptyOrMissingPasswordIsAlwaysAProblem() {
        PasswordPolicy onlyLength = new PasswordPolicy(4, false, false, false);

        assertFalse(onlyLength.problemsWith("").isEmpty());
        assertFalse(onlyLength.problemsWith(null).isEmpty());
    }

    @Test
    void aSpaceCountsAsASpecialCharacterButALetterOfAnotherLanguageDoesNot() {
        PasswordPolicy onlySpecial = new PasswordPolicy(4, false, false, true);

        assertTrue(onlySpecial.problemsWith("ab cd").isEmpty());
        assertFalse(onlySpecial.problemsWith("abשלום").isEmpty());
    }

    @Test
    void theDescriptionListsOnlyTheRulesThatAreOn() {
        assertEquals("At least 8 characters, a digit, an upper-case letter",
                PasswordPolicy.defaults().describe());
        assertEquals("At least 6 characters", new PasswordPolicy(6, false, false, false).describe());
    }
}
