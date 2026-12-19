package server;

import common.Employee;
import common.NewEmployee;
import common.PasswordPolicy;
import common.Role;
import common.ServiceException;
import common.User;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

/** Checks the rules of employee management and the password policy (requirements 3 and 8). */
class EmployeeServiceTest {

    private final User admin = new User("root", Role.ADMIN, "HQ");
    private final User manager = new User("moshe", Role.SHIFT_MANAGER, "Tel Aviv");
    private final User cashier = new User("dana", Role.CASHIER, "Tel Aviv");

    @TempDir
    Path folder; // JUnit gives each test its own empty temporary folder

    private UserStore store;
    private LoggedInUsers loggedInUsers;
    private Database db;
    private EmployeeService service;

    @BeforeAll
    static void useATemporaryDataFolder() {
        TestEnv.init(); // the service writes log lines
    }

    @BeforeEach
    void startWithOneAdminAndOneCashier() throws IOException {
        store = new UserStore(folder.resolve("users.txt"));
        store.addUser("root", "root-pass-1", Role.ADMIN, "HQ");
        store.addUser("dana", "pass-123", Role.CASHIER, "Tel Aviv");
        loggedInUsers = new LoggedInUsers();
        db = new Database(); // a temporary database with the default policy: 8 characters, a digit, an upper-case letter
        service = new EmployeeService(store, loggedInUsers, db);
    }

    private static Employee yael() {
        return new Employee("yael", Role.CASHIER, "Haifa", 0, "Yael Peretz", "300000005", "0505555555", "100005");
    }

    /** yael with one detail replaced, to test one rule at a time. */
    private static Employee yaelWith(String fullName, String idNumber, String phone, String accountNumber) {
        return new Employee("yael", Role.CASHIER, "Haifa", 0, fullName, idNumber, phone, accountNumber);
    }

    private void assertRefused(String expectedPartOfMessage, org.junit.jupiter.api.function.Executable action) {
        ServiceException e = assertThrows(ServiceException.class, action);
        assertTrue(e.getMessage().contains(expectedPartOfMessage), "unexpected message: " + e.getMessage());
    }

    // ================================================================ who is allowed

    @Test
    void onlyAnAdminMayManageEmployees() {
        for (User notAdmin : List.of(manager, cashier)) {
            assertRefused("only an admin", () -> service.list(notAdmin));
            assertRefused("only an admin", () -> service.add(notAdmin, new NewEmployee(yael(), "Yael-pass-1")));
            assertRefused("only an admin", () -> service.update(notAdmin, yael()));
            assertRefused("only an admin", () -> service.delete(notAdmin, "dana"));
            assertRefused("only an admin", () -> service.resetPassword(notAdmin, "dana", "New-pass-1"));
            assertRefused("only an admin", () -> service.setPolicy(notAdmin, PasswordPolicy.defaults()));
        }
        assertFalse(store.exists("yael"));
        assertTrue(store.exists("dana"));
    }

    @Test
    void nobodyLoggedInIsRefused() {
        assertRefused("log in", () -> service.list(null));
    }

    // ================================================================ adding

    @Test
    void anAdminAddsAnEmployeeWhoCanThenLogIn() throws IOException {
        Employee saved = service.add(admin, new NewEmployee(yael(), "Yael-pass-1"));

        assertTrue(saved.getEmployeeNumber() > 0);
        assertEquals("Yael Peretz", store.find("yael").orElseThrow().getFullName());
        assertTrue(store.authenticate("yael", "Yael-pass-1").isPresent());
    }

    @Test
    void spacesAroundTheDetailsAreRemoved() throws IOException {
        Employee typed = new Employee(" yael ", Role.CASHIER, " Haifa ", 0,
                " Yael Peretz ", " 300000005 ", " 0505555555 ", " 100005 ");

        Employee saved = service.add(admin, new NewEmployee(typed, "Yael-pass-1"));

        assertEquals("yael", saved.getUsername());
        assertEquals("Haifa", saved.getBranch());
        assertEquals("300000005", saved.getIdNumber());
    }

    @Test
    void everyDetailIsChecked() {
        assertRefused("full name", () -> service.add(admin,
                new NewEmployee(yaelWith("", "300000005", "0505555555", "100005"), "Yael-pass-1")));
        assertRefused("ID number", () -> service.add(admin,
                new NewEmployee(yaelWith("Yael Peretz", "12345", "0505555555", "100005"), "Yael-pass-1")));
        assertRefused("phone", () -> service.add(admin,
                new NewEmployee(yaelWith("Yael Peretz", "300000005", "050-555", "100005"), "Yael-pass-1")));
        assertRefused("account number", () -> service.add(admin,
                new NewEmployee(yaelWith("Yael Peretz", "300000005", "0505555555", "abc"), "Yael-pass-1")));
        assertFalse(store.exists("yael"));
    }

    @Test
    void aBadUsernameOrMissingRoleOrBranchIsRefused() {
        Employee badName = new Employee("y;", Role.CASHIER, "Haifa", 0, "Yael Peretz", "300000005", "0505555555", "100005");
        Employee noRole = new Employee("yael", null, "Haifa", 0, "Yael Peretz", "300000005", "0505555555", "100005");
        Employee noBranch = new Employee("yael", Role.CASHIER, " ", 0, "Yael Peretz", "300000005", "0505555555", "100005");

        assertRefused("username", () -> service.add(admin, new NewEmployee(badName, "Yael-pass-1")));
        assertRefused("role", () -> service.add(admin, new NewEmployee(noRole, "Yael-pass-1")));
        assertRefused("branch", () -> service.add(admin, new NewEmployee(noBranch, "Yael-pass-1")));
    }

    @Test
    void aTakenUsernameIsRefused() {
        Employee dana = new Employee("dana", Role.CASHIER, "Haifa", 0, "Dana Two", "300000007", "0505555555", "100005");

        assertRefused("already exists", () -> service.add(admin, new NewEmployee(dana, "Dana-pass-1")));
    }

    @Test
    void aTakenIdNumberIsRefused() throws IOException {
        service.add(admin, new NewEmployee(yael(), "Yael-pass-1"));
        Employee sameId = new Employee("avi", Role.CASHIER, "Haifa", 0, "Avi Mizrahi", "300000005", "0504444444", "100004");

        // The UserStore reports this one itself, with an IllegalArgumentException.
        IllegalArgumentException e = assertThrows(IllegalArgumentException.class,
                () -> service.add(admin, new NewEmployee(sameId, "Avi-pass-11")));
        assertTrue(e.getMessage().contains("ID number"));
        assertFalse(store.exists("avi"));
    }

    @Test
    void missingDetailsAreRefused() {
        assertRefused("details", () -> service.add(admin, null));
        assertRefused("details", () -> service.add(admin, new NewEmployee(null, "Yael-pass-1")));
    }

    // ================================================================ password policy

    @Test
    void aPasswordThatBreaksThePolicyIsRefusedAndSaysWhatIsMissing() {
        assertRefused("at least 8 characters", () -> service.add(admin, new NewEmployee(yael(), "Ab1")));
        assertRefused("a digit", () -> service.add(admin, new NewEmployee(yael(), "Yael-pass-x")));
        assertRefused("an upper-case letter", () -> service.add(admin, new NewEmployee(yael(), "yael-pass-1")));
        assertFalse(store.exists("yael"));
    }

    @Test
    void theAdminCanChangeThePolicyAndItIsEnforcedFromThenOn() throws IOException {
        service.setPolicy(admin, new PasswordPolicy(4, false, false, false));

        service.add(admin, new NewEmployee(yael(), "abcd")); // would have been refused by the default policy

        assertTrue(store.authenticate("yael", "abcd").isPresent());
        assertEquals(new PasswordPolicy(4, false, false, false), service.getPolicy(admin));
    }

    @Test
    void aStricterPolicyDoesNotLockOutExistingPasswords() {
        service.setPolicy(admin, new PasswordPolicy(20, true, true, true));

        assertTrue(store.authenticate("dana", "pass-123").isPresent());
    }

    @Test
    void theNewPolicyIsWrittenToTheSettingsFile() throws IOException {
        Path dataFolder = folder.resolve("data");
        Database fileDb = new Database(dataFolder);
        EmployeeService fileService = new EmployeeService(store, loggedInUsers, fileDb);

        fileService.setPolicy(admin, new PasswordPolicy(12, true, false, true));

        // A new Database on the same folder is what the server sees after a restart.
        assertEquals(new PasswordPolicy(12, true, false, true), new Database(dataFolder).store().policy);
        assertTrue(Files.readString(dataFolder.resolve("settings.txt")).contains("policy|12|true|false|true"));
    }

    @Test
    void aPolicyWithAnImpossibleLengthIsRefused() {
        assertRefused("between", () -> service.setPolicy(admin, new PasswordPolicy(0, false, false, false)));
        assertRefused("between", () -> service.setPolicy(admin, new PasswordPolicy(500, false, false, false)));
        assertRefused("needed", () -> service.setPolicy(admin, null));
        assertEquals(PasswordPolicy.defaults(), service.getPolicy(admin));
    }

    // ================================================================ updating

    @Test
    void anAdminUpdatesTheDetails() throws IOException {
        Employee added = service.add(admin, new NewEmployee(yael(), "Yael-pass-1"));
        Employee changed = new Employee("yael", Role.SHIFT_MANAGER, "Tel Aviv", 0,
                "Yael Levi", "300000005", "0507777777", "200005");

        Employee saved = service.update(admin, changed);

        assertEquals(added.getEmployeeNumber(), saved.getEmployeeNumber());
        assertEquals("Yael Levi", saved.getFullName());
        assertEquals(Role.SHIFT_MANAGER, store.find("yael").orElseThrow().getRole());
        assertTrue(store.authenticate("yael", "Yael-pass-1").isPresent()); // the password is untouched
    }

    @Test
    void updatingChecksTheDetailsToo() throws IOException {
        service.add(admin, new NewEmployee(yael(), "Yael-pass-1"));

        assertRefused("phone", () -> service.update(admin, yaelWith("Yael Peretz", "300000005", "12", "100005")));
        assertEquals("0505555555", store.find("yael").orElseThrow().getPhone());
    }

    @Test
    void updatingAnUnknownEmployeeIsRefused() {
        assertRefused("no employee", () -> service.update(admin, yael()));
    }

    @Test
    void theRoleAndBranchOfSomeoneWhoIsLoggedInCannotChange() throws IOException {
        service.add(admin, new NewEmployee(yael(), "Yael-pass-1"));
        loggedInUsers.logIn("yael");
        Employee promoted = new Employee("yael", Role.SHIFT_MANAGER, "Haifa", 0,
                "Yael Peretz", "300000005", "0505555555", "100005");

        assertRefused("logged in", () -> service.update(admin, promoted));

        // Other details can still change, and after logging out the role can too.
        service.update(admin, yaelWith("Yael Peretz", "300000005", "0507777777", "100005"));
        loggedInUsers.logOut("yael");
        assertEquals(Role.SHIFT_MANAGER, service.update(admin, promoted).getRole());
    }

    @Test
    void theOnlyAdminCannotBeTurnedIntoSomethingElse() {
        Employee demoted = new Employee("root", Role.CASHIER, "HQ", 0, "Root Admin", "300000001", "0501111111", "100001");

        assertRefused("only admin", () -> service.update(admin, demoted));
        assertEquals(Role.ADMIN, store.find("root").orElseThrow().getRole());
    }

    @Test
    void anAdminCanBeTurnedIntoSomethingElseWhenThereIsAnother() throws IOException {
        Employee second = new Employee("noa", Role.ADMIN, "HQ", 0, "Noa Shalev", "300000008", "0508888888", "100008");
        service.add(admin, new NewEmployee(second, "Noa-pass-11"));
        Employee demoted = new Employee("noa", Role.CASHIER, "HQ", 0, "Noa Shalev", "300000008", "0508888888", "100008");

        assertEquals(Role.CASHIER, service.update(admin, demoted).getRole());
    }

    // ================================================================ deleting

    @Test
    void anAdminDeletesAnEmployee() throws IOException {
        service.delete(admin, "dana");

        assertFalse(store.exists("dana"));
        assertTrue(store.authenticate("dana", "pass-123").isEmpty());
    }

    @Test
    void theNumberOfADeletedEmployeeIsNotGivenToTheNextOne() throws IOException {
        Employee first = service.add(admin, new NewEmployee(yael(), "Yael-pass-1"));
        service.delete(admin, "yael");

        Employee second = service.add(admin, new NewEmployee(yael(), "Yael-pass-1"));

        assertEquals(first.getEmployeeNumber() + 1, second.getEmployeeNumber());
    }

    @Test
    void someoneWhoIsLoggedInCannotBeDeleted() {
        loggedInUsers.logIn("dana");

        assertRefused("logged in", () -> service.delete(admin, "dana"));
        assertTrue(store.exists("dana"));
    }

    @Test
    void theOnlyAdminCannotBeDeleted() {
        assertRefused("only admin", () -> service.delete(admin, "root"));
        assertTrue(store.exists("root"));
    }

    @Test
    void deletingAnUnknownEmployeeIsRefused() {
        assertRefused("no employee", () -> service.delete(admin, "nobody"));
        assertRefused("no employee", () -> service.delete(admin, null));
    }

    // ================================================================ new password

    @Test
    void anAdminSetsANewPasswordThatFollowsThePolicy() throws IOException {
        service.resetPassword(admin, "dana", "New-pass-1");

        assertTrue(store.authenticate("dana", "pass-123").isEmpty());
        assertTrue(store.authenticate("dana", "New-pass-1").isPresent());
    }

    @Test
    void aNewPasswordThatBreaksThePolicyIsRefusedAndTheOldOneStays() {
        assertRefused("policy", () -> service.resetPassword(admin, "dana", "weak"));
        assertTrue(store.authenticate("dana", "pass-123").isPresent());
    }

    @Test
    void aNewPasswordForAnUnknownEmployeeIsRefused() {
        assertRefused("no employee", () -> service.resetPassword(admin, "nobody", "New-pass-1"));
    }

    // ================================================================ changing your own password

    @Test
    void everyEmployeeCanReadThePolicyButNobodyWhoIsNotLoggedIn() {
        assertEquals(PasswordPolicy.defaults(), service.getPolicy(cashier));
        assertRefused("log in", () -> service.getPolicy(null));
    }

    @Test
    void anEmployeeChangesTheirOwnPassword() throws IOException {
        service.changeOwnPassword(cashier, "pass-123", "New-pass-1");

        assertTrue(store.authenticate("dana", "pass-123").isEmpty());
        assertTrue(store.authenticate("dana", "New-pass-1").isPresent());
    }

    @Test
    void aWrongCurrentPasswordIsRefused() {
        assertRefused("current password is wrong", () -> service.changeOwnPassword(cashier, "guess", "New-pass-1"));
        assertRefused("current password is wrong", () -> service.changeOwnPassword(cashier, null, "New-pass-1"));
        assertTrue(store.authenticate("dana", "pass-123").isPresent());
    }

    @Test
    void theirNewPasswordMustFollowThePolicyAndBeDifferent() {
        assertRefused("policy", () -> service.changeOwnPassword(cashier, "pass-123", "weak"));
        assertRefused("different", () -> service.changeOwnPassword(cashier, "pass-123", "pass-123"));
        assertTrue(store.authenticate("dana", "pass-123").isPresent());
    }

    @Test
    void changingYourOwnPasswordNeedsALogin() {
        assertRefused("log in", () -> service.changeOwnPassword(null, "pass-123", "New-pass-1"));
    }

    // ================================================================ listing and the log

    @Test
    void theListHoldsEveryEmployeeWithTheDetails() throws IOException {
        service.add(admin, new NewEmployee(yael(), "Yael-pass-1"));

        List<Employee> employees = service.list(admin);

        assertEquals(3, employees.size());
        assertEquals("300000005", employees.get(2).getIdNumber());
    }

    @Test
    void theLogNeverContainsPasswordsIdNumbersOrAccountNumbers() throws IOException {
        Employee secret = new Employee("secret", Role.CASHIER, "Haifa", 0,
                "Secret Person", "399999991", "0509999991", "777777771");
        service.add(admin, new NewEmployee(secret, "Secret-pass-91"));
        service.update(admin, secret);
        service.resetPassword(admin, "secret", "Secret-pass-92");
        service.changeOwnPassword(new User("secret", Role.CASHIER, "Haifa"), "Secret-pass-92", "Secret-pass-93");
        service.delete(admin, "secret");

        String log = Files.readString(Path.of(System.getProperty("data.dir"), "system.log"));

        assertTrue(log.contains("Added the employee secret"));
        assertTrue(log.contains("Deleted the employee secret"));
        assertFalse(log.contains("Secret-pass-9"));
        assertFalse(log.contains("399999991"));
        assertFalse(log.contains("777777771"));
    }
}
