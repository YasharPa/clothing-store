package server;

import common.Credentials;
import common.Employee;
import common.NewAccount;
import common.NewEmployee;
import common.PasswordChange;
import common.PasswordPolicy;
import common.Request;
import common.Response;
import common.ServiceException;
import common.User;

import java.io.IOException;
import java.util.ArrayList;

/**
 * Handles the requests of employee management, passwords and the password policy (requirements 3 and 8).
 * ClientHandler passes these requests here. This class only translates: it checks that the payload is the
 * right kind of object, calls {@link EmployeeService} (which holds the rules) and builds the Response.
 */
public class EmployeeHandler {

    private final EmployeeService service;

    public EmployeeHandler(EmployeeService service) {
        this.service = service;
    }

    /**
     * @param user    who is logged in on this connection (null = nobody)
     * @param request one of the employee or password policy request types
     */
    public Response handle(User user, Request request) {
        if (user == null) {
            return new Response(false, "Please log in first");
        }
        try {
            return switch (request.getType()) {
                case GET_EMPLOYEES -> new Response(true, "Employees", new ArrayList<>(service.list(user)));
                case ADD_EMPLOYEE -> addEmployee(user, request);
                case ADD_USER -> addAccount(user, request);
                case UPDATE_EMPLOYEE -> updateEmployee(user, request);
                case DELETE_EMPLOYEE -> deleteEmployee(user, request);
                case RESET_PASSWORD -> resetPassword(user, request);
                case CHANGE_MY_PASSWORD -> changeMyPassword(user, request);
                case GET_PASSWORD_POLICY -> new Response(true, "Password policy", service.getPolicy(user));
                case SET_PASSWORD_POLICY -> setPolicy(user, request);
                default -> new Response(false, "Unknown request");
            };
        } catch (ServiceException | IllegalArgumentException e) {
            // A rule was broken (not an admin, a taken username, a weak password...): tell the user why.
            return new Response(false, e.getMessage());
        } catch (IOException | RuntimeException e) {
            // The file could not be written, or something unexpected. The client gets an answer
            // and stays connected; the details go to the server's console only.
            System.err.println("Problem while handling " + request.getType() + ": " + e);
            return new Response(false, "The server ran into a problem and could not save. Please try again.");
        }
    }

    private Response addEmployee(User user, Request request) throws IOException {
        if (!(request.getPayload() instanceof NewEmployee form)) {
            return new Response(false, "Adding an employee needs the employee details");
        }
        Employee saved = service.add(user, form);
        return new Response(true, "Added the employee " + saved.getFullName() + " (employee number "
                + saved.getEmployeeNumber() + ")", saved);
    }

    /** The old ADD_USER request: an account with a username, password, role and branch only. */
    private Response addAccount(User user, Request request) throws IOException {
        if (!(request.getPayload() instanceof NewAccount account)) {
            return new Response(false, "Adding a user needs the account details");
        }
        Employee saved = service.addAccount(user, account.getUsername(), account.getPassword(),
                account.getRole(), account.getBranch());
        return new Response(true, "Added the user " + saved.getUsername());
    }

    private Response updateEmployee(User user, Request request) throws IOException {
        if (!(request.getPayload() instanceof Employee details)) {
            return new Response(false, "Updating an employee needs the employee details");
        }
        Employee saved = service.update(user, details);
        return new Response(true, "Updated the employee " + saved.getFullName(), saved);
    }

    private Response deleteEmployee(User user, Request request) throws IOException {
        if (!(request.getPayload() instanceof String username)) {
            return new Response(false, "Deleting an employee needs the username");
        }
        service.delete(user, username);
        return new Response(true, "Deleted the employee " + username.trim());
    }

    private Response resetPassword(User user, Request request) throws IOException {
        if (!(request.getPayload() instanceof Credentials credentials)) {
            return new Response(false, "A new password needs the username and the password");
        }
        service.resetPassword(user, credentials.getUsername(), credentials.getPassword());
        return new Response(true, "The password of " + credentials.getUsername() + " was changed");
    }

    private Response changeMyPassword(User user, Request request) throws IOException {
        if (!(request.getPayload() instanceof PasswordChange change)) {
            return new Response(false, "Changing the password needs the current and the new password");
        }
        service.changeOwnPassword(user, change.getCurrentPassword(), change.getNewPassword());
        return new Response(true, "Your password was changed");
    }

    private Response setPolicy(User user, Request request) {
        if (!(request.getPayload() instanceof PasswordPolicy policy)) {
            return new Response(false, "Changing the password policy needs the new policy");
        }
        service.setPolicy(user, policy);
        return new Response(true, "The password policy was saved. It applies to passwords set from now on.");
    }
}
