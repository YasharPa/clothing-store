package server;

import common.Employee;
import common.Role;
import common.User;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.concurrent.ConcurrentHashMap;

/**
 * The server's list of users (the employees), kept in a text file.
 *
 * The first line of the file is:  nextEmployeeNumber;NUMBER
 * Every other line is one employee:
 *   username;salt;passwordHash;ROLE;branch;employeeNumber;fullName;idNumber;phone;accountNumber
 * The first line remembers the next free employee number, so the number of a deleted employee
 * is never given to somebody else.
 * A file in the old format (no first line, only the first five fields per employee) is still read: each
 * employee gets the next free number and empty personal details, and the next save writes the new format.
 * The file never contains a plain password.
 *
 * This class only protects the file and the uniqueness rules (username, ID number, employee number).
 * Who is allowed to change employees, and what a valid phone or password looks like, is decided
 * by {@link EmployeeService}.
 */
public class UserStore {

    private static final String SEPARATOR = ";";
    private static final int OLD_FIELDS = 5;
    private static final int ALL_FIELDS = 10;
    /** The number of the first employee. */
    private static final int FIRST_EMPLOYEE_NUMBER = 1001;
    /** The first field of the line that holds the next free employee number. */
    private static final String COUNTER_NAME = "nextEmployeeNumber";

    /** What we keep for each user: the employee's details plus the secret salt and hash. */
    private record StoredUser(String salt, String passwordHash, Employee employee) {
    }

    private final Path file;
    // Several client threads can read at the same time, so we use a thread-safe map.
    // Every method that CHANGES the map is synchronized, so two changes never mix and each one is saved whole.
    private final Map<String, StoredUser> users = new ConcurrentHashMap<>();
    /** The number the next new employee gets. It only goes up, also when employees are deleted. */
    private int nextEmployeeNumber = FIRST_EMPLOYEE_NUMBER;

    /** Opens the store. If the file does not exist yet, the store starts empty. */
    public UserStore(Path file) throws IOException {
        this.file = file;
        if (Files.exists(file)) {
            load();
        }
    }

    // ================================================================ logging in

    /**
     * Checks a login.
     *
     * @return the User (username, role and branch only) if the username and password are right, otherwise empty
     */
    public Optional<User> authenticate(String username, String password) {
        if (username == null || password == null) {
            return Optional.empty();
        }
        StoredUser stored = users.get(username);
        if (stored == null) {
            return Optional.empty();
        }
        if (PasswordHasher.matches(password, stored.salt(), stored.passwordHash())) {
            // A plain User: the personal details (ID, bank account) stay on the server.
            Employee employee = stored.employee();
            return Optional.of(new User(employee.getUsername(), employee.getRole(), employee.getBranch()));
        }
        return Optional.empty();
    }

    // ================================================================ reading

    /** True if a user with this name exists. */
    public boolean exists(String username) {
        return username != null && users.containsKey(username);
    }

    /** The employee with this username, or empty if there is none. */
    public Optional<Employee> find(String username) {
        if (username == null) {
            return Optional.empty();
        }
        StoredUser stored = users.get(username);
        return stored == null ? Optional.empty() : Optional.of(stored.employee());
    }

    /** Every employee, ordered by employee number. The list is a copy: changing it does not change the store. */
    public List<Employee> listEmployees() {
        List<Employee> employees = new ArrayList<>();
        for (StoredUser stored : users.values()) {
            employees.add(stored.employee());
        }
        employees.sort(Comparator.comparingInt(Employee::getEmployeeNumber));
        return employees;
    }

    // ================================================================ changing

    /**
     * Adds a user without personal details and saves the file (used by the seed and development tools).
     *
     * @throws IllegalArgumentException if the username is taken or a field is not allowed
     */
    public synchronized void addUser(String username, String password, Role role, String branch)
            throws IOException {
        addEmployee(new Employee(username, role, branch, 0, "", "", "", ""), password);
    }

    /**
     * Adds a new employee, gives it the next employee number, and saves the file.
     *
     * @param details  the employee's details (its employee number is ignored)
     * @param password the first password; only its salted hash is kept
     * @return the employee as saved, with its new employee number
     * @throws IllegalArgumentException if the username or ID number is taken, or a field is not allowed
     */
    public synchronized Employee addEmployee(Employee details, String password) throws IOException {
        checkFields(details);
        checkPassword(password);
        String username = details.getUsername();
        if (users.containsKey(username)) {
            throw new IllegalArgumentException("username already exists: " + username);
        }
        checkIdNumberIsFree(details);

        Employee employee = details.withEmployeeNumber(nextEmployeeNumber);
        String salt = PasswordHasher.newSalt();
        users.put(username, new StoredUser(salt, PasswordHasher.hash(password, salt), employee));
        nextEmployeeNumber++;
        try {
            save();
        } catch (IOException e) {
            // Do not keep a user in memory that is not in the file: it would vanish at the next restart.
            users.remove(username);
            nextEmployeeNumber--;
            throw e;
        }
        return employee;
    }

    /**
     * Replaces the details of an existing employee and saves the file.
     * The username, the employee number and the password stay as they were.
     *
     * @return the employee as saved
     * @throws IllegalArgumentException if there is no such employee, the ID number belongs to somebody else,
     *                                  or a field is not allowed
     */
    public synchronized Employee updateEmployee(Employee details) throws IOException {
        checkFields(details);
        StoredUser old = users.get(details.getUsername());
        if (old == null) {
            throw new IllegalArgumentException("There is no employee with the username " + details.getUsername());
        }
        checkIdNumberIsFree(details);

        Employee employee = details.withEmployeeNumber(old.employee().getEmployeeNumber());
        replaceAndSave(old, new StoredUser(old.salt(), old.passwordHash(), employee));
        return employee;
    }

    /**
     * Gives an existing employee a new password (with a new salt) and saves the file.
     *
     * @throws IllegalArgumentException if there is no such employee or the password is empty
     */
    public synchronized void changePassword(String username, String newPassword) throws IOException {
        checkPassword(newPassword);
        StoredUser old = username == null ? null : users.get(username);
        if (old == null) {
            throw new IllegalArgumentException("There is no employee with the username " + username);
        }
        String salt = PasswordHasher.newSalt();
        replaceAndSave(old, new StoredUser(salt, PasswordHasher.hash(newPassword, salt), old.employee()));
    }

    /**
     * Deletes an employee and saves the file.
     *
     * @return the employee that was deleted
     * @throws IllegalArgumentException if there is no such employee
     */
    public synchronized Employee removeEmployee(String username) throws IOException {
        StoredUser old = username == null ? null : users.remove(username);
        if (old == null) {
            throw new IllegalArgumentException("There is no employee with the username " + username);
        }
        try {
            save();
        } catch (IOException e) {
            users.put(username, old); // the file still has the employee, so memory must have it too
            throw e;
        }
        return old.employee();
    }

    /** Puts the new version in the map and saves; if saving fails, puts the old version back. */
    private void replaceAndSave(StoredUser old, StoredUser replacement) throws IOException {
        String username = old.employee().getUsername();
        users.put(username, replacement);
        try {
            save();
        } catch (IOException e) {
            users.put(username, old);
            throw e;
        }
    }

    // ================================================================ checks

    /** Two employees cannot have the same ID number. An empty ID (an old account without details) is skipped. */
    private void checkIdNumberIsFree(Employee details) {
        if (details.getIdNumber().isEmpty()) {
            return;
        }
        for (StoredUser stored : users.values()) {
            Employee other = stored.employee();
            if (other.getIdNumber().equals(details.getIdNumber())
                    && !other.getUsername().equals(details.getUsername())) {
                throw new IllegalArgumentException("Another employee already has the ID number "
                        + details.getIdNumber());
            }
        }
    }

    private static void checkPassword(String password) {
        if (password == null || password.isEmpty()) {
            throw new IllegalArgumentException("password must not be empty");
        }
    }

    private static void checkFields(Employee details) {
        if (details == null) {
            throw new IllegalArgumentException("the employee details are missing");
        }
        if (details.getRole() == null) {
            throw new IllegalArgumentException("role must not be null");
        }
        checkField("username", details.getUsername(), true);
        checkField("branch", details.getBranch(), true);
        checkField("full name", details.getFullName(), false);
        checkField("ID number", details.getIdNumber(), false);
        checkField("phone", details.getPhone(), false);
        checkField("account number", details.getAccountNumber(), false);
    }

    /** A field must not break the file format. A required field must also have some text. */
    private static void checkField(String name, String value, boolean required) {
        if (value == null || (required && value.isBlank())) {
            throw new IllegalArgumentException(name + " must not be empty");
        }
        if (value.contains(SEPARATOR) || value.contains("\n") || value.contains("\r")) {
            throw new IllegalArgumentException(name + " must not contain ';' or a line break");
        }
    }

    // ================================================================ the file

    private void load() throws IOException {
        List<String> lines = Files.readAllLines(file, StandardCharsets.UTF_8);
        // Lines in the old format have no employee number. They get one after all the lines were read,
        // so a new number can never collide with a number that is already in the file.
        List<StoredUser> withoutNumber = new ArrayList<>();
        for (int i = 0; i < lines.size(); i++) {
            String line = lines.get(i);
            if (line.isBlank()) {
                continue;
            }
            String[] parts = line.split(SEPARATOR, -1);
            try {
                if (parts.length == 2 && parts[0].equals(COUNTER_NAME)) {
                    nextEmployeeNumber = Math.max(nextEmployeeNumber, Integer.parseInt(parts[1]));
                    continue;
                }
                if (parts.length != OLD_FIELDS && parts.length != ALL_FIELDS) {
                    throw new IOException("Bad line " + (i + 1) + " in " + file);
                }
                Role role = Role.valueOf(parts[3]);
                if (parts.length == OLD_FIELDS) {
                    Employee employee = new Employee(parts[0], role, parts[4], 0, "", "", "", "");
                    withoutNumber.add(new StoredUser(parts[1], parts[2], employee));
                } else {
                    Employee employee = new Employee(parts[0], role, parts[4], Integer.parseInt(parts[5]),
                            parts[6], parts[7], parts[8], parts[9]);
                    users.put(parts[0], new StoredUser(parts[1], parts[2], employee));
                    // A file without the counter line (or with a counter that is too low) must still
                    // never give a number that is in use.
                    nextEmployeeNumber = Math.max(nextEmployeeNumber, employee.getEmployeeNumber() + 1);
                }
            } catch (IllegalArgumentException e) {
                // Role.valueOf and Integer.parseInt both throw an IllegalArgumentException.
                throw new IOException("Unknown role or bad number on line " + (i + 1) + " in " + file, e);
            }
        }
        for (StoredUser old : withoutNumber) {
            Employee employee = old.employee().withEmployeeNumber(nextEmployeeNumber);
            nextEmployeeNumber++;
            users.put(employee.getUsername(), new StoredUser(old.salt(), old.passwordHash(), employee));
        }
    }

    private void save() throws IOException {
        List<String> lines = new ArrayList<>();
        lines.add(COUNTER_NAME + SEPARATOR + nextEmployeeNumber);
        for (Employee employee : listEmployees()) {
            StoredUser stored = users.get(employee.getUsername());
            lines.add(String.join(SEPARATOR, employee.getUsername(), stored.salt(), stored.passwordHash(),
                    employee.getRole().name(), employee.getBranch(),
                    String.valueOf(employee.getEmployeeNumber()), employee.getFullName(), employee.getIdNumber(),
                    employee.getPhone(), employee.getAccountNumber()));
        }
        if (file.getParent() != null) {
            Files.createDirectories(file.getParent());
        }
        Files.write(file, lines, StandardCharsets.UTF_8);
    }
}
