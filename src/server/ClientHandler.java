package server;

import common.Credentials;
import common.LogType;
import common.Request;
import common.Response;
import common.User;

import java.io.EOFException;
import java.io.IOException;
import java.io.ObjectInputStream;
import java.io.ObjectOutputStream;
import java.net.Socket;
import java.net.SocketException;
import java.util.Optional;

/**
 * The worker that talks to ONE client. The server creates one ClientHandler
 * (running in its own thread) for every client that connects.
 */
public class ClientHandler implements Runnable {

    private final Socket socket;
    private final UserStore userStore;
    private final LoggedInUsers loggedInUsers;
    private final PartThreeHandler partThree = new PartThreeHandler();
    private final EmployeeHandler employees;
    private final LogService log = LogService.getInstance();

    /** Who is logged in on this connection. Null until a login succeeds. */
    private User user;

    /**
     * @param socket        the connection to this one client
     * @param userStore     the server's users (shared by all handlers), used to check logins
     * @param loggedInUsers who is logged in right now (shared by all handlers), used to block double logins
     */
    public ClientHandler(Socket socket, UserStore userStore, LoggedInUsers loggedInUsers) {
        this(socket, userStore, loggedInUsers, Database.getInstance());
    }

    /**
     * The same, with the Database that holds the password policy given from outside
     * (the tests pass a temporary one, so they never depend on the real data folder).
     */
    ClientHandler(Socket socket, UserStore userStore, LoggedInUsers loggedInUsers, Database db) {
        this.socket = socket;
        this.userStore = userStore;
        this.loggedInUsers = loggedInUsers;
        this.employees = new EmployeeHandler(new EmployeeService(userStore, loggedInUsers, db));
    }

    /** The job of the thread: talk to the client until it disconnects. */
    @Override
    public void run() {
        String client = String.valueOf(socket.getRemoteSocketAddress());
        // try (socket): closes the socket automatically when this client is done.
        try (socket) {
            System.out.println("Client connected: " + client);
            handleClient();
            System.out.println("Client disconnected: " + client);
        } catch (SocketException e) {
            // The connection broke (client crashed, window killed, network dropped).
            System.out.println("Lost connection to " + client + ": " + e.getMessage());
        } catch (IOException | ClassNotFoundException e) {
            // A problem with ONE client must not stop the server or the other clients.
            System.err.println("Problem with client " + client + ": " + e);
        } finally {
            // Runs however the connection ended (goodbye, crash, error), so the user is never stuck "logged in".
            logOut();
        }
    }

    /**
     * Removes this connection's user from the list of logged-in users. Safe to call when nobody is logged in.
     * Not private so that the tests can pretend the connection ended.
     */
    void logOut() {
        if (user != null) {
            loggedInUsers.logOut(user.getUsername());
            log.log(LogType.LOGOUT, user.getUsername(), "Logged out");
            System.out.println("Logged out: " + user);
            user = null;
        }
    }

    /** Reads Requests from the client and sends back a Response for each, until the client disconnects. */
    private void handleClient() throws IOException, ClassNotFoundException {
        // The output stream must be created BEFORE the input stream (on both sides),
        // otherwise the two programs wait for each other forever.
        ObjectOutputStream out = new ObjectOutputStream(socket.getOutputStream());
        ObjectInputStream in = new ObjectInputStream(socket.getInputStream());

        while (true) {
            Object message;
            try {
                message = in.readObject();
            } catch (EOFException e) {
                return; // the client hung up normally
            }

            Response response;
            if (message instanceof Request request) {
                // Only the type is logged: a LOGIN request contains a password.
                System.out.println("Received from " + socket.getRemoteSocketAddress() + ": " + request.getType());
                response = process(request);
            } else {
                // Something that is not a Request arrived: answer with an error, don't crash.
                response = new Response(false, "Unknown message");
            }
            // reset() makes the stream forget the objects it already sent. Without it, an object that was sent
            // before (a Customer whose purchases changed since) is sent again only as "the same object as
            // before", and the client keeps showing the old values.
            out.reset();
            out.writeObject(response);
            out.flush();
        }
    }

    /**
     * Decides what to do with a request, based on its type.
     * Not private so that the tests in the same package can call it.
     */
    Response process(Request request) {
        if (request.getType() == null) {
            return new Response(false, "The request has no type");
        }
        return switch (request.getType()) {
            case LOGIN -> login(request);
            case LOGOUT -> handleLogout();
            case ECHO -> echo(request);
            case GET_CUSTOMERS, GET_CUSTOMER, ADD_CUSTOMER, UPDATE_CUSTOMER, GET_REPORT, GET_LOGS,
                 GET_INVENTORY, SELL_ITEM, RESTOCK_ITEM, GET_BRANCHES -> partThree.handle(user, request);
            case ADD_USER, GET_EMPLOYEES, ADD_EMPLOYEE, UPDATE_EMPLOYEE, DELETE_EMPLOYEE, RESET_PASSWORD,
                 CHANGE_MY_PASSWORD, GET_PASSWORD_POLICY, SET_PASSWORD_POLICY -> employees.handle(user, request);
        };
    }

    private Response login(Request request) {
        if (user != null) {
            return new Response(false, "Already logged in");
        }
        if (!(request.getPayload() instanceof Credentials credentials)) {
            return new Response(false, "A login needs a username and a password");
        }

        User found = null;
        boolean alreadyLoggedIn = false;
        // Checking the password and marking the user as logged in happen under the lock of the UserStore,
        // the same lock EmployeeService holds while it deletes an employee or changes their role or branch.
        // So such a change happens either before this login (the login then sees the new details, or fails)
        // or after it (the change then sees that the user is logged in and is refused). It can never fall
        // in between and leave a deleted user, or a user with their old role, logged in.
        synchronized (userStore) {
            Optional<User> result = userStore.authenticate(credentials.getUsername(), credentials.getPassword());
            if (result.isPresent()) {
                found = result.get();
                // The password is right. Only now do we check whether this user is already on another computer
                // (checking first would tell anyone which users are online, without knowing a password).
                alreadyLoggedIn = !loggedInUsers.logIn(found.getUsername());
            }
        }
        if (found == null) {
            System.out.println("Failed login for \"" + credentials.getUsername() + "\"");
            log.log(LogType.LOGIN_FAILED, credentials.getUsername(), "Wrong username or password");
            // Same message for a wrong username and a wrong password, so nobody can find out which users exist.
            return new Response(false, "Wrong username or password");
        }
        if (alreadyLoggedIn) {
            System.out.println("Refused a second login for \"" + found.getUsername() + "\"");
            return new Response(false, "This user is already logged in on another computer");
        }

        user = found;
        System.out.println("Logged in: " + user);
        log.log(LogType.LOGIN, user.getUsername(), "Logged in");
        return new Response(true, "Welcome, " + user.getUsername(), user);
    }

    /** The client asked to log out (for example the "Log out" button). The connection itself stays open. */
    private Response handleLogout() {
        if (user == null) {
            return new Response(false, "Not logged in");
        }
        logOut();
        return new Response(true, "Logged out");
    }

    private Response echo(Request request) {
        if (user == null) {
            return new Response(false, "Please log in first");
        }
        if (!(request.getPayload() instanceof String text)) {
            return new Response(false, "An echo needs a text");
        }
        return new Response(true, "Echo: " + text);
    }
}