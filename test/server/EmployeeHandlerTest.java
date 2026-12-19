package server;

import common.Credentials;
import common.Employee;
import common.NewEmployee;
import common.PasswordChange;
import common.PasswordPolicy;
import common.Request;
import common.RequestType;
import common.Response;
import common.Role;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.io.IOException;
import java.io.Serializable;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * Checks the employee requests the whole way a real client goes: through ClientHandler.process(),
 * with a login first, as the admin screen does. The rules themselves are checked in EmployeeServiceTest.
 */
class EmployeeHandlerTest {

    @TempDir
    Path folder;

    private UserStore store;
    private LoggedInUsers loggedInUsers;
    private Database db;
    private ClientHandler adminConnection;
    private ClientHandler cashierConnection;

    @BeforeAll
    static void useATemporaryDataFolder() {
        TestEnv.init();
    }

    @BeforeEach
    void logInAnAdminAndACashier() throws IOException {
        store = new UserStore(folder.resolve("users.txt"));
        store.addUser("root", "root-pass-1", Role.ADMIN, "HQ");
        store.addUser("dana", "pass-123", Role.CASHIER, "Tel Aviv");
        loggedInUsers = new LoggedInUsers();
        db = new Database();
        adminConnection = connectAndLogIn("root", "root-pass-1");
        cashierConnection = connectAndLogIn("dana", "pass-123");
    }

    private ClientHandler connect() {
        // process() does not use the socket, so the tests do not need a real connection.
        return new ClientHandler(null, store, loggedInUsers, db);
    }

    private ClientHandler connectAndLogIn(String username, String password) {
        ClientHandler connection = connect();
        assertTrue(send(connection, RequestType.LOGIN, new Credentials(username, password)).isSuccess());
        return connection;
    }

    private static Response send(ClientHandler connection, RequestType type, Serializable payload) {
        return connection.process(new Request(type, payload));
    }

    private static Employee yael() {
        return new Employee("yael", Role.CASHIER, "Haifa", 0, "Yael Peretz", "300000005", "0505555555", "100005");
    }

    @Test
    void theAdminGetsEveryEmployeeWithTheDetails() {
        Response response = send(adminConnection, RequestType.GET_EMPLOYEES, null);

        assertTrue(response.isSuccess());
        List<?> employees = (List<?>) response.getData();
        assertEquals(2, employees.size());
        assertTrue(employees.get(0) instanceof Employee);
    }

    @Test
    void aCashierDoesNotGetTheEmployeeList() {
        Response response = send(cashierConnection, RequestType.GET_EMPLOYEES, null);

        assertFalse(response.isSuccess());
        assertEquals("Not allowed: only an admin can manage employees", response.getMessage());
        assertNull(response.getData());
    }

    @Test
    void nobodyGetsAnythingBeforeLoggingIn() {
        ClientHandler stranger = connect();

        for (RequestType type : List.of(RequestType.GET_EMPLOYEES, RequestType.ADD_EMPLOYEE,
                RequestType.UPDATE_EMPLOYEE, RequestType.DELETE_EMPLOYEE, RequestType.RESET_PASSWORD,
                RequestType.CHANGE_MY_PASSWORD, RequestType.GET_PASSWORD_POLICY, RequestType.SET_PASSWORD_POLICY)) {
            Response response = send(stranger, type, null);
            assertFalse(response.isSuccess(), type + " must need a login");
            assertEquals("Please log in first", response.getMessage());
        }
    }

    @Test
    void anAddedEmployeeComesBackWithANumberAndCanLogInFromAnotherComputer() {
        Response added = send(adminConnection, RequestType.ADD_EMPLOYEE, new NewEmployee(yael(), "Yael-pass-1"));

        assertTrue(added.isSuccess());
        assertTrue(((Employee) added.getData()).getEmployeeNumber() > 0);
        assertTrue(send(connect(), RequestType.LOGIN, new Credentials("yael", "Yael-pass-1")).isSuccess());
    }

    @Test
    void aRefusedEmployeeGetsTheReasonAsTheMessage() {
        Response response = send(adminConnection, RequestType.ADD_EMPLOYEE, new NewEmployee(yael(), "weak"));

        assertFalse(response.isSuccess());
        assertTrue(response.getMessage().startsWith("The password does not follow the policy"));
        assertFalse(store.exists("yael"));
    }

    @Test
    void aTakenIdNumberGivesAnAnswerInsteadOfBreakingTheConnection() {
        send(adminConnection, RequestType.ADD_EMPLOYEE, new NewEmployee(yael(), "Yael-pass-1"));
        Employee sameId = new Employee("avi", Role.CASHIER, "Haifa", 0, "Avi Mizrahi", "300000005", "0504444444", "100004");

        Response response = send(adminConnection, RequestType.ADD_EMPLOYEE, new NewEmployee(sameId, "Avi-pass-11"));

        assertFalse(response.isSuccess());
        assertTrue(response.getMessage().contains("ID number"));
    }

    @Test
    void updateDeleteAndNewPasswordWorkThroughRequests() {
        send(adminConnection, RequestType.ADD_EMPLOYEE, new NewEmployee(yael(), "Yael-pass-1"));
        Employee changed = new Employee("yael", Role.SALESPERSON, "Tel Aviv", 0,
                "Yael Levi", "300000005", "0507777777", "200005");

        Response updated = send(adminConnection, RequestType.UPDATE_EMPLOYEE, changed);
        Response newPassword = send(adminConnection, RequestType.RESET_PASSWORD, new Credentials("yael", "Yael-pass-2"));

        assertTrue(updated.isSuccess());
        assertEquals("Yael Levi", ((Employee) updated.getData()).getFullName());
        assertTrue(newPassword.isSuccess());
        assertFalse(send(connect(), RequestType.LOGIN, new Credentials("yael", "Yael-pass-1")).isSuccess());

        assertTrue(send(adminConnection, RequestType.DELETE_EMPLOYEE, "yael").isSuccess());
        assertFalse(send(connect(), RequestType.LOGIN, new Credentials("yael", "Yael-pass-2")).isSuccess());
    }

    @Test
    void anAdminCannotDeleteTheirOwnAccountOrAnEmployeeWhoIsLoggedIn() {
        assertFalse(send(adminConnection, RequestType.DELETE_EMPLOYEE, "root").isSuccess());
        assertFalse(send(adminConnection, RequestType.DELETE_EMPLOYEE, "dana").isSuccess());

        // After dana logs out she can be deleted.
        send(cashierConnection, RequestType.LOGOUT, null);
        assertTrue(send(adminConnection, RequestType.DELETE_EMPLOYEE, "dana").isSuccess());
    }

    @Test
    void theAdminReadsAndChangesThePasswordPolicy() {
        PasswordPolicy stricter = new PasswordPolicy(12, true, true, true);

        assertEquals(PasswordPolicy.defaults(), send(adminConnection, RequestType.GET_PASSWORD_POLICY, null).getData());
        assertTrue(send(adminConnection, RequestType.SET_PASSWORD_POLICY, stricter).isSuccess());
        assertEquals(stricter, send(adminConnection, RequestType.GET_PASSWORD_POLICY, null).getData());

        // The new policy is enforced straight away, also for a second admin connection.
        Response response = send(adminConnection, RequestType.ADD_EMPLOYEE, new NewEmployee(yael(), "Yael-pass-1"));
        assertFalse(response.isSuccess());
        assertTrue(response.getMessage().contains("at least 12 characters"));
    }

    @Test
    void aCashierCannotChangeThePolicyOrAnybodysPassword() {
        assertFalse(send(cashierConnection, RequestType.SET_PASSWORD_POLICY,
                new PasswordPolicy(4, false, false, false)).isSuccess());
        assertFalse(send(cashierConnection, RequestType.RESET_PASSWORD,
                new Credentials("root", "Hacked-pass-1")).isSuccess());

        assertEquals(PasswordPolicy.defaults(), db.store().policy);
        assertTrue(store.authenticate("root", "root-pass-1").isPresent());
    }

    @Test
    void aCashierReadsThePolicyAndChangesTheirOwnPassword() {
        assertEquals(PasswordPolicy.defaults(), send(cashierConnection, RequestType.GET_PASSWORD_POLICY, null).getData());

        Response changed = send(cashierConnection, RequestType.CHANGE_MY_PASSWORD,
                new PasswordChange("pass-123", "New-pass-1"));

        assertTrue(changed.isSuccess());
        // She stays logged in; after logging out only the new password lets her in.
        send(cashierConnection, RequestType.LOGOUT, null);
        assertFalse(send(connect(), RequestType.LOGIN, new Credentials("dana", "pass-123")).isSuccess());
        assertTrue(send(connect(), RequestType.LOGIN, new Credentials("dana", "New-pass-1")).isSuccess());
    }

    @Test
    void changingYourPasswordWithAWrongCurrentPasswordIsRefused() {
        Response response = send(cashierConnection, RequestType.CHANGE_MY_PASSWORD,
                new PasswordChange("guess", "New-pass-1"));

        assertFalse(response.isSuccess());
        assertEquals("The current password is wrong", response.getMessage());
        assertTrue(store.authenticate("dana", "pass-123").isPresent());
    }

    @Test
    void aRequestWithTheWrongKindOfPayloadIsRefused() {
        assertFalse(send(adminConnection, RequestType.CHANGE_MY_PASSWORD, "not a password change").isSuccess());
        assertFalse(send(adminConnection, RequestType.ADD_EMPLOYEE, "not an employee").isSuccess());
        assertFalse(send(adminConnection, RequestType.UPDATE_EMPLOYEE, "not an employee").isSuccess());
        assertFalse(send(adminConnection, RequestType.DELETE_EMPLOYEE, 42).isSuccess());
        assertFalse(send(adminConnection, RequestType.RESET_PASSWORD, "not credentials").isSuccess());
        assertFalse(send(adminConnection, RequestType.SET_PASSWORD_POLICY, "not a policy").isSuccess());
    }

    @Test
    void aFileThatCannotBeWrittenGivesAnAnswerAndKeepsTheConnection() throws IOException {
        // Turn the users file into a folder: writing to it must fail from now on.
        Files.delete(folder.resolve("users.txt"));
        Files.createDirectory(folder.resolve("users.txt"));

        Response response = send(adminConnection, RequestType.ADD_EMPLOYEE, new NewEmployee(yael(), "Yael-pass-1"));

        assertFalse(response.isSuccess());
        assertTrue(response.getMessage().startsWith("The server ran into a problem"));
        assertFalse(store.exists("yael"));
        // The admin is still logged in on this connection and can go on working.
        assertTrue(send(adminConnection, RequestType.GET_EMPLOYEES, null).isSuccess());
    }
}
