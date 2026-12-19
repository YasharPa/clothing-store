package server;

import common.Employee;
import common.Role;
import common.User;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.Optional;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

class UserStoreTest {

    @TempDir
    Path folder; // JUnit gives each test its own empty temporary folder

    private Path file;
    private UserStore store;

    @BeforeEach
    void createStoreWithOneUser() throws IOException {
        file = folder.resolve("users.txt");
        store = new UserStore(file);
        store.addUser("dana", "pass-123", Role.CASHIER, "Tel Aviv");
    }

    @Test
    void rightPasswordReturnsTheUser() {
        Optional<User> user = store.authenticate("dana", "pass-123");

        assertTrue(user.isPresent());
        assertEquals("dana", user.get().getUsername());
        assertEquals(Role.CASHIER, user.get().getRole());
        assertEquals("Tel Aviv", user.get().getBranch());
    }

    @Test
    void wrongPasswordIsRejected() {
        assertTrue(store.authenticate("dana", "wrong").isEmpty());
    }

    @Test
    void unknownUserIsRejected() {
        assertTrue(store.authenticate("nobody", "pass-123").isEmpty());
    }

    @Test
    void nullInputIsRejectedWithoutCrashing() {
        assertTrue(store.authenticate(null, "pass-123").isEmpty());
        assertTrue(store.authenticate("dana", null).isEmpty());
    }

    @Test
    void theFileDoesNotContainThePlainPassword() throws IOException {
        String content = Files.readString(file);

        assertFalse(content.contains("pass-123"));
        assertTrue(content.contains("dana"));
    }

    @Test
    void usersSurviveReloadingTheFile() throws IOException {
        UserStore reloaded = new UserStore(file);

        assertTrue(reloaded.authenticate("dana", "pass-123").isPresent());
        assertTrue(reloaded.authenticate("dana", "wrong").isEmpty());
    }

    @Test
    void duplicateUsernameIsRefused() {
        assertThrows(IllegalArgumentException.class,
                () -> store.addUser("dana", "other", Role.SALESPERSON, "Haifa"));
    }

    @Test
    void fieldsThatWouldBreakTheFileAreRefused() {
        assertThrows(IllegalArgumentException.class,
                () -> store.addUser("bad;name", "pw", Role.CASHIER, "Haifa"));
        assertThrows(IllegalArgumentException.class,
                () -> store.addUser("eli", "", Role.CASHIER, "Haifa"));
    }

    @Test
    void aUserWhoCouldNotBeSavedIsNotKeptInMemory() throws IOException {
        // The "folder" of this file is really a normal file, so saving must fail.
        Path notAFolder = folder.resolve("blocker");
        Files.writeString(notAFolder, "I am a file");
        UserStore failing = new UserStore(notAFolder.resolve("users.txt"));

        assertThrows(IOException.class, () -> failing.addUser("eli", "pw", Role.CASHIER, "Haifa"));

        assertFalse(failing.exists("eli"));
        assertTrue(failing.authenticate("eli", "pw").isEmpty());
    }

    @Test
    void aBrokenFileIsReportedInsteadOfIgnored() throws IOException {
        Path broken = folder.resolve("broken.txt");
        Files.writeString(broken, "only;three;parts\n");

        assertThrows(IOException.class, () -> new UserStore(broken));
    }

    // ================================================================ employees (requirement 8)

    private static Employee details(String username, String idNumber) {
        return new Employee(username, Role.CASHIER, "Haifa", 0, "Yael Peretz", idNumber, "0505555555", "100005");
    }

    @Test
    void aNewEmployeeGetsTheNextEmployeeNumber() throws IOException {
        int danaNumber = store.find("dana").orElseThrow().getEmployeeNumber();

        Employee yael = store.addEmployee(details("yael", "300000005"), "pass-456");

        assertEquals(danaNumber + 1, yael.getEmployeeNumber());
    }

    @Test
    void allTheDetailsSurviveReloadingTheFile() throws IOException {
        Employee saved = store.addEmployee(details("yael", "300000005"), "pass-456");

        Employee reloaded = new UserStore(file).find("yael").orElseThrow();

        assertEquals(saved.getEmployeeNumber(), reloaded.getEmployeeNumber());
        assertEquals("Yael Peretz", reloaded.getFullName());
        assertEquals("300000005", reloaded.getIdNumber());
        assertEquals("0505555555", reloaded.getPhone());
        assertEquals("100005", reloaded.getAccountNumber());
        assertEquals(Role.CASHIER, reloaded.getRole());
        assertEquals("Haifa", reloaded.getBranch());
    }

    @Test
    void loginGivesAPlainUserWithoutThePersonalDetails() throws IOException {
        store.addEmployee(details("yael", "300000005"), "pass-456");

        User user = store.authenticate("yael", "pass-456").orElseThrow();

        // The login answer travels to the employee's computer; the ID and bank account must not.
        assertFalse(user instanceof Employee);
    }

    @Test
    void theListIsOrderedByEmployeeNumber() throws IOException {
        store.addEmployee(details("yael", "300000005"), "pass-456");
        store.addEmployee(details("avi", "300000006"), "pass-789");

        List<Employee> employees = store.listEmployees();

        assertEquals(List.of("dana", "yael", "avi"), employees.stream().map(Employee::getUsername).toList());
    }

    @Test
    void twoEmployeesCannotHaveTheSameIdNumber() throws IOException {
        store.addEmployee(details("yael", "300000005"), "pass-456");

        assertThrows(IllegalArgumentException.class,
                () -> store.addEmployee(details("avi", "300000005"), "pass-789"));
        assertFalse(store.exists("avi"));
    }

    @Test
    void updatingKeepsTheNumberAndThePassword() throws IOException {
        Employee saved = store.addEmployee(details("yael", "300000005"), "pass-456");
        Employee changed = new Employee("yael", Role.SHIFT_MANAGER, "Tel Aviv", 999,
                "Yael Levi", "300000005", "0507777777", "200005");

        Employee updated = store.updateEmployee(changed);

        assertEquals(saved.getEmployeeNumber(), updated.getEmployeeNumber()); // the 999 is ignored
        assertEquals("Yael Levi", updated.getFullName());
        assertEquals(Role.SHIFT_MANAGER, new UserStore(file).find("yael").orElseThrow().getRole());
        assertTrue(store.authenticate("yael", "pass-456").isPresent());
    }

    @Test
    void updatingAnUnknownEmployeeIsRefused() {
        assertThrows(IllegalArgumentException.class, () -> store.updateEmployee(details("nobody", "300000009")));
    }

    @Test
    void afterAPasswordChangeOnlyTheNewPasswordWorks() throws IOException {
        store.changePassword("dana", "new-pass-9");

        assertTrue(store.authenticate("dana", "pass-123").isEmpty());
        assertTrue(store.authenticate("dana", "new-pass-9").isPresent());
        assertTrue(new UserStore(file).authenticate("dana", "new-pass-9").isPresent());
        assertFalse(Files.readString(file).contains("new-pass-9"));
    }

    @Test
    void aRemovedEmployeeCannotLogInAndIsGoneFromTheFile() throws IOException {
        store.removeEmployee("dana");

        assertFalse(store.exists("dana"));
        assertTrue(store.authenticate("dana", "pass-123").isEmpty());
        assertFalse(new UserStore(file).exists("dana"));
    }

    @Test
    void removingAnUnknownEmployeeIsRefused() {
        assertThrows(IllegalArgumentException.class, () -> store.removeEmployee("nobody"));
    }

    @Test
    void aFileInTheOldFormatIsStillReadAndEveryoneGetsANumber() throws IOException {
        // Two lines as the previous version wrote them: username;salt;hash;ROLE;branch
        String salt = PasswordHasher.newSalt();
        Path old = folder.resolve("old-users.txt");
        Files.writeString(old, "moshe;" + salt + ";" + PasswordHasher.hash("pw-1", salt) + ";SHIFT_MANAGER;Tel Aviv\n"
                + "avi;" + salt + ";" + PasswordHasher.hash("pw-2", salt) + ";SALESPERSON;Haifa\n");

        UserStore loaded = new UserStore(old);

        assertTrue(loaded.authenticate("moshe", "pw-1").isPresent());
        Employee moshe = loaded.find("moshe").orElseThrow();
        Employee avi = loaded.find("avi").orElseThrow();
        assertEquals(moshe.getEmployeeNumber() + 1, avi.getEmployeeNumber());
        assertEquals("", moshe.getFullName());
    }

    @Test
    void aChangeThatCouldNotBeSavedIsUndoneInMemory() throws IOException {
        // Turn the users file into a folder: writing to it must fail from now on.
        Files.delete(file);
        Files.createDirectory(file);

        assertThrows(IOException.class, () -> store.changePassword("dana", "new-pass-9"));
        assertThrows(IOException.class, () -> store.removeEmployee("dana"));

        assertTrue(store.authenticate("dana", "pass-123").isPresent());
    }

    @Test
    void anEmployeeNumberIsNeverGivenTwiceAlsoAfterDeletingAndRestarting() throws IOException {
        Employee yael = store.addEmployee(details("yael", "300000005"), "pass-456");
        store.removeEmployee("yael");

        // A new UserStore on the same file is what the server has after a restart.
        Employee avi = new UserStore(file).addEmployee(details("avi", "300000006"), "pass-789");

        assertEquals(yael.getEmployeeNumber() + 1, avi.getEmployeeNumber());
    }

    @Test
    void aCounterLineThatIsTooLowCannotCauseADuplicateNumber() throws IOException {
        // Somebody edited the file by hand and wrote a counter below a number that is in use.
        List<String> lines = new java.util.ArrayList<>(Files.readAllLines(file));
        int danaNumber = store.find("dana").orElseThrow().getEmployeeNumber();
        lines.set(0, "nextEmployeeNumber;1");
        Files.write(file, lines);

        Employee yael = new UserStore(file).addEmployee(details("yael", "300000005"), "pass-456");

        assertEquals(danaNumber + 1, yael.getEmployeeNumber());
    }

    @Test
    void aNumberIsNotUsedUpWhenSavingFails() throws IOException {
        Files.delete(file);
        Files.createDirectory(file); // writing must fail from now on
        assertThrows(IOException.class, () -> store.addEmployee(details("yael", "300000005"), "pass-456"));
        Files.delete(file); // writing works again

        Employee avi = store.addEmployee(details("avi", "300000006"), "pass-789");

        assertEquals(store.find("dana").orElseThrow().getEmployeeNumber() + 1, avi.getEmployeeNumber());
    }
}
