package server;

import common.Employee;
import common.LogType;
import common.NewEmployee;
import common.PasswordPolicy;
import common.Permission;
import common.Role;
import common.ServiceException;
import common.User;

import java.io.IOException;
import java.util.List;

/**
 * The rules of employee management (requirements 3 and 8): who may do it, what valid details look like,
 * the password policy, and what must never happen (for example a chain left without an admin).
 * {@link UserStore} keeps the employees in the file; this class decides whether a change is allowed.
 *
 * Every public method first checks that the acting user has {@link Permission#MANAGE_EMPLOYEES}.
 * Two things are open to every logged-in user: reading the password policy and changing their own password.
 * A broken rule is reported with a {@link ServiceException} whose message is shown to the admin
 * (the UserStore reports its own rules with an IllegalArgumentException, which is shown the same way).
 *
 * Many client threads use the same UserStore at the same time. Every method that changes something does
 * its checks and the change inside synchronized (userStore), the same lock the UserStore itself uses,
 * so a check ("is there another admin?") and the change that follows it cannot be split by another thread.
 */
public class EmployeeService {

    private final UserStore userStore;
    private final LoggedInUsers loggedInUsers;
    private final Database db;
    private final LogService log = LogService.getInstance();

    /**
     * @param userStore     the employees and their password hashes
     * @param loggedInUsers who is logged in right now (an employee who is logged in cannot be deleted)
     * @param db            where the password policy is kept (settings.txt)
     */
    public EmployeeService(UserStore userStore, LoggedInUsers loggedInUsers, Database db) {
        this.userStore = userStore;
        this.loggedInUsers = loggedInUsers;
        this.db = db;
    }

    // ================================================================ employees

    /** Every employee with all the details, ordered by employee number. */
    public List<Employee> list(User actor) {
        requireManager(actor);
        return userStore.listEmployees();
    }

    /**
     * Creates an employee account. The details and the password are checked first.
     *
     * @return the new employee, with the employee number the server gave it
     */
    public Employee add(User actor, NewEmployee form) throws IOException {
        requireManager(actor);
        if (form == null || form.getDetails() == null) {
            throw new ServiceException("The employee details are needed");
        }
        Employee details = cleaned(form.getDetails());
        checkUsername(details.getUsername());
        checkDetails(details);
        Employee saved;
        synchronized (userStore) {
            if (userStore.exists(details.getUsername())) {
                throw new ServiceException("The username already exists: " + details.getUsername());
            }
            checkPassword(form.getPassword());
            saved = userStore.addEmployee(details, form.getPassword());
        }
        log.log(LogType.EMPLOYEE_REGISTRATION, actor.getUsername(), "Added the employee " + describe(saved));
        return saved;
    }

    /**
     * Creates an account from a username, password, role and branch only (the old ADD_USER request of the
     * text client). The personal details stay empty until an admin fills them in on the employee screen.
     */
    public Employee addAccount(User actor, String username, String password, Role role, String branch)
            throws IOException {
        requireManager(actor);
        Employee details = cleaned(new Employee(username, role, branch, 0, "", "", "", ""));
        checkUsername(details.getUsername());
        checkRoleAndBranch(details);
        Employee saved;
        synchronized (userStore) {
            if (userStore.exists(details.getUsername())) {
                throw new ServiceException("The username already exists: " + details.getUsername());
            }
            checkPassword(password);
            saved = userStore.addEmployee(details, password);
        }
        log.log(LogType.EMPLOYEE_REGISTRATION, actor.getUsername(), "Added the user " + saved.getUsername()
                + " (" + saved.getRole() + ", " + saved.getBranch() + ")");
        return saved;
    }

    /**
     * Changes the details of an employee (found by the username, which cannot be changed).
     * The role and the branch of somebody who is logged in right now cannot be changed, because their open
     * session would keep the old ones; and the last admin cannot be turned into something else.
     */
    public Employee update(User actor, Employee changed) throws IOException {
        requireManager(actor);
        if (changed == null) {
            throw new ServiceException("The employee details are needed");
        }
        Employee details = cleaned(changed);
        checkDetails(details);
        Employee saved;
        synchronized (userStore) {
            Employee old = find(details.getUsername());
            boolean roleOrBranchChanged = old.getRole() != details.getRole()
                    || !old.getBranch().equals(details.getBranch());
            if (roleOrBranchChanged && loggedInUsers.isLoggedIn(old.getUsername())) {
                throw new ServiceException(old.getUsername() + " is logged in right now. The role and the branch "
                        + "can be changed only after they log out.");
            }
            if (isLastAdmin(old) && !details.getRole().can(Permission.MANAGE_EMPLOYEES)) {
                throw new ServiceException("This is the only admin. Make another employee an admin first.");
            }
            saved = userStore.updateEmployee(details);
        }
        log.log(LogType.EMPLOYEE_UPDATED, actor.getUsername(), "Updated the employee " + describe(saved));
        return saved;
    }

    /** Deletes an employee account. Not allowed for somebody who is logged in right now, or for the last admin. */
    public void delete(User actor, String username) throws IOException {
        requireManager(actor);
        Employee old;
        synchronized (userStore) {
            old = find(username);
            if (loggedInUsers.isLoggedIn(old.getUsername())) {
                // This also stops an admin from deleting their own account: they are logged in.
                throw new ServiceException(old.getUsername() + " is logged in right now and cannot be deleted.");
            }
            if (isLastAdmin(old)) {
                throw new ServiceException("This is the only admin and cannot be deleted.");
            }
            userStore.removeEmployee(old.getUsername());
        }
        log.log(LogType.EMPLOYEE_DELETED, actor.getUsername(), "Deleted the employee " + describe(old));
    }

    /** Gives an employee a new password. The new password must follow the password policy. */
    public void resetPassword(User actor, String username, String newPassword) throws IOException {
        requireManager(actor);
        Employee employee;
        synchronized (userStore) {
            employee = find(username);
            checkPassword(newPassword);
            userStore.changePassword(employee.getUsername(), newPassword);
        }
        // Only WHO got a new password is logged, never the password itself.
        log.log(LogType.EMPLOYEE_UPDATED, actor.getUsername(), "Set a new password for " + employee.getUsername());
    }

    /**
     * Lets a logged-in user change their OWN password. They must give the current password,
     * so somebody who finds an open, logged-in window cannot take over the account.
     */
    public void changeOwnPassword(User actor, String currentPassword, String newPassword) throws IOException {
        requireLogin(actor);
        synchronized (userStore) {
            if (userStore.authenticate(actor.getUsername(), currentPassword).isEmpty()) {
                throw new ServiceException("The current password is wrong");
            }
            if (currentPassword.equals(newPassword)) {
                throw new ServiceException("The new password must be different from the current one");
            }
            checkPassword(newPassword);
            userStore.changePassword(actor.getUsername(), newPassword);
        }
        log.log(LogType.EMPLOYEE_UPDATED, actor.getUsername(), "Changed their own password");
    }

    // ================================================================ password policy

    /** The password policy in force. Every logged-in user may read it: they need the rules to choose a password. */
    public PasswordPolicy getPolicy(User actor) {
        requireLogin(actor);
        return currentPolicy();
    }

    /** Replaces the password policy. It applies to passwords that are set from now on. */
    public void setPolicy(User actor, PasswordPolicy policy) {
        requireManager(actor);
        if (policy == null) {
            throw new ServiceException("The password policy is needed");
        }
        if (policy.minLength() < PasswordPolicy.SHORTEST_MIN_LENGTH
                || policy.minLength() > PasswordPolicy.LONGEST_MIN_LENGTH) {
            throw new ServiceException("The minimum length must be between " + PasswordPolicy.SHORTEST_MIN_LENGTH
                    + " and " + PasswordPolicy.LONGEST_MIN_LENGTH);
        }
        synchronized (db) {
            PasswordPolicy old = db.store().policy;
            db.store().policy = policy;
            try {
                db.save();
            } catch (RuntimeException e) {
                db.store().policy = old; // the file still has the old policy, so memory must have it too
                throw e;
            }
        }
        log.log(LogType.POLICY_CHANGED, actor.getUsername(), "New password policy: " + policy.describe());
    }

    private PasswordPolicy currentPolicy() {
        synchronized (db) {
            return db.store().policy;
        }
    }

    // ================================================================ checks

    private static void requireLogin(User actor) {
        if (actor == null) {
            throw new ServiceException("Please log in first");
        }
    }

    private static void requireManager(User actor) {
        requireLogin(actor);
        if (!actor.getRole().can(Permission.MANAGE_EMPLOYEES)) {
            System.out.println(actor.getUsername() + " tried to manage employees but is not allowed");
            throw new ServiceException("Not allowed: only an admin can manage employees");
        }
    }

    private Employee find(String username) {
        return userStore.find(username == null ? null : username.trim())
                .orElseThrow(() -> new ServiceException("There is no employee with the username " + username));
    }

    /** True if this employee is an admin and no other employee is. */
    private boolean isLastAdmin(Employee employee) {
        if (!employee.getRole().can(Permission.MANAGE_EMPLOYEES)) {
            return false;
        }
        for (Employee other : userStore.listEmployees()) {
            if (other.getRole().can(Permission.MANAGE_EMPLOYEES)
                    && !other.getUsername().equals(employee.getUsername())) {
                return false;
            }
        }
        return true;
    }

    private void checkPassword(String password) {
        List<String> problems = currentPolicy().problemsWith(password);
        if (!problems.isEmpty()) {
            throw new ServiceException("The password does not follow the policy. It needs: "
                    + String.join(", ", problems));
        }
    }

    private static void checkUsername(String username) {
        if (!username.matches("[A-Za-z0-9._-]{3,20}")) {
            throw new ServiceException("The username must be 3 to 20 characters: English letters, digits, . _ or -");
        }
    }

    private static void checkRoleAndBranch(Employee details) {
        if (details.getRole() == null) {
            throw new ServiceException("Please choose a role");
        }
        if (details.getBranch().isEmpty() || details.getBranch().length() > 40) {
            throw new ServiceException("The branch must be 1 to 40 characters");
        }
    }

    /** The same rules for the ID and the phone as for customers (CustomerService), so the system is consistent. */
    private static void checkDetails(Employee details) {
        checkRoleAndBranch(details);
        if (details.getFullName().length() < 2 || details.getFullName().length() > 60) {
            throw new ServiceException("The full name must be 2 to 60 characters");
        }
        if (!details.getIdNumber().matches("\\d{9}")) {
            throw new ServiceException("The ID number must be 9 digits");
        }
        if (!details.getPhone().matches("\\d{9,10}")) {
            throw new ServiceException("The phone number must be 9 or 10 digits");
        }
        if (!details.getAccountNumber().matches("\\d{5,20}")) {
            throw new ServiceException("The account number must be 5 to 20 digits");
        }
    }

    /** A copy with the spaces around every text removed and null texts turned into empty ones. */
    private static Employee cleaned(Employee e) {
        return new Employee(clean(e.getUsername()), e.getRole(), clean(e.getBranch()), e.getEmployeeNumber(),
                clean(e.getFullName()), clean(e.getIdNumber()), clean(e.getPhone()), clean(e.getAccountNumber()));
    }

    private static String clean(String text) {
        return text == null ? "" : text.trim();
    }

    /** For the log: who the employee is, without the ID and the account number. */
    private static String describe(Employee e) {
        return e.getUsername() + " (#" + e.getEmployeeNumber() + ", " + e.getRole() + ", " + e.getBranch() + ")";
    }
}
