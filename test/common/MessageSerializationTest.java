package common;

import org.junit.jupiter.api.Test;

import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.ObjectInputStream;
import java.io.ObjectOutputStream;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

/** Checks that our messages survive being turned into bytes and back (what a socket does). */
class MessageSerializationTest {

    /** Writes the object to bytes and reads it back, like sending it over the network. */
    private static Object sendAndReceive(Object message) throws IOException, ClassNotFoundException {
        ByteArrayOutputStream bytes = new ByteArrayOutputStream();
        try (ObjectOutputStream out = new ObjectOutputStream(bytes)) {
            out.writeObject(message);
        }
        try (ObjectInputStream in = new ObjectInputStream(new ByteArrayInputStream(bytes.toByteArray()))) {
            return in.readObject();
        }
    }

    @Test
    void requestWithATextSurvivesTheTrip() throws Exception {
        Request received = (Request) sendAndReceive(new Request(RequestType.ECHO, "hello"));

        assertEquals(RequestType.ECHO, received.getType());
        assertEquals("hello", received.getPayload());
    }

    @Test
    void loginRequestSurvivesTheTrip() throws Exception {
        Request received = (Request) sendAndReceive(
                new Request(RequestType.LOGIN, new Credentials("dana", "pass-123")));

        assertEquals(RequestType.LOGIN, received.getType());
        Credentials credentials = (Credentials) received.getPayload();
        assertEquals("dana", credentials.getUsername());
        assertEquals("pass-123", credentials.getPassword());
    }

    @Test
    void addUserRequestSurvivesTheTrip() throws Exception {
        Request received = (Request) sendAndReceive(new Request(RequestType.ADD_USER,
                new NewAccount("eli", "eli-pass-1", Role.SALESPERSON, "Haifa")));

        NewAccount account = (NewAccount) received.getPayload();
        assertEquals("eli", account.getUsername());
        assertEquals("eli-pass-1", account.getPassword());
        assertEquals(Role.SALESPERSON, account.getRole());
        assertEquals("Haifa", account.getBranch());
    }

    @Test
    void responseWithoutDataSurvivesTheTrip() throws Exception {
        Response received = (Response) sendAndReceive(new Response(true, "ok"));

        assertTrue(received.isSuccess());
        assertEquals("ok", received.getMessage());
        assertNull(received.getData());
    }

    @Test
    void responseCarryingAUserSurvivesTheTrip() throws Exception {
        User user = new User("dana", Role.CASHIER, "Tel Aviv");

        Response received = (Response) sendAndReceive(new Response(true, "Welcome", user));

        User receivedUser = (User) received.getData();
        assertEquals("dana", receivedUser.getUsername());
        assertEquals(Role.CASHIER, receivedUser.getRole());
        assertEquals("Tel Aviv", receivedUser.getBranch());
    }

    @Test
    void userSurvivesTheTrip() throws Exception {
        User received = (User) sendAndReceive(new User("dana", Role.CASHIER, "Tel Aviv"));

        assertEquals("dana", received.getUsername());
        assertEquals(Role.CASHIER, received.getRole());
        assertEquals("Tel Aviv", received.getBranch());
    }

    @Test
    void newEmployeeRequestSurvivesTheTrip() throws Exception {
        Employee details = new Employee("yael", Role.CASHIER, "Haifa", 0,
                "Yael Peretz", "300000005", "0505555555", "100005");

        Request received = (Request) sendAndReceive(
                new Request(RequestType.ADD_EMPLOYEE, new NewEmployee(details, "Yael-pass-1")));

        NewEmployee form = (NewEmployee) received.getPayload();
        assertEquals("Yael-pass-1", form.getPassword());
        // The fields of User (the parent class) must arrive too, not only the fields Employee adds.
        assertEquals("yael", form.getDetails().getUsername());
        assertEquals(Role.CASHIER, form.getDetails().getRole());
        assertEquals("Haifa", form.getDetails().getBranch());
        assertEquals("Yael Peretz", form.getDetails().getFullName());
        assertEquals("300000005", form.getDetails().getIdNumber());
        assertEquals("0505555555", form.getDetails().getPhone());
        assertEquals("100005", form.getDetails().getAccountNumber());
    }

    @Test
    void responseCarryingAnEmployeeSurvivesTheTrip() throws Exception {
        Employee employee = new Employee("yael", Role.CASHIER, "Haifa", 1005,
                "Yael Peretz", "300000005", "0505555555", "100005");

        Response received = (Response) sendAndReceive(new Response(true, "Added", employee));

        assertEquals(1005, ((Employee) received.getData()).getEmployeeNumber());
        assertEquals("yael", ((Employee) received.getData()).getUsername());
    }

    @Test
    void passwordPolicySurvivesTheTrip() throws Exception {
        PasswordPolicy policy = new PasswordPolicy(10, true, false, true);

        Request received = (Request) sendAndReceive(new Request(RequestType.SET_PASSWORD_POLICY, policy));

        assertEquals(policy, received.getPayload());
    }

    @Test
    void passwordChangeSurvivesTheTrip() throws Exception {
        Request received = (Request) sendAndReceive(
                new Request(RequestType.CHANGE_MY_PASSWORD, new PasswordChange("old-pass-1", "New-pass-1")));

        PasswordChange change = (PasswordChange) received.getPayload();
        assertEquals("old-pass-1", change.getCurrentPassword());
        assertEquals("New-pass-1", change.getNewPassword());
    }
}
