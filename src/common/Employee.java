package common;

/**
 * An employee of the chain with all the details the admin manages (requirement 8):
 * full name, ID number, phone, bank account number, branch, employee number and role.
 *
 * An Employee IS a User (inheritance): it has the same username, role and branch, plus the personal details.
 * The server sends the full Employee only to an admin; the login answer stays a plain {@link User},
 * so personal details never travel to a computer that does not need them.
 * It never contains the password.
 */
public class Employee extends User {

    private static final long serialVersionUID = 1L;

    private final int employeeNumber;
    private final String fullName;
    private final String idNumber;
    private final String phone;
    private final String accountNumber;

    /**
     * @param username       the login name (it identifies the employee and cannot be changed later)
     * @param role           what the employee is allowed to do
     * @param branch         the store the employee works in
     * @param employeeNumber the number the server gave this employee; 0 for an employee that is not saved yet
     * @param fullName       first and last name
     * @param idNumber       the national ID number (9 digits)
     * @param phone          the phone number (9 or 10 digits)
     * @param accountNumber  the bank account number for the salary
     */
    public Employee(String username, Role role, String branch, int employeeNumber, String fullName,
                    String idNumber, String phone, String accountNumber) {
        super(username, role, branch);
        this.employeeNumber = employeeNumber;
        this.fullName = fullName;
        this.idNumber = idNumber;
        this.phone = phone;
        this.accountNumber = accountNumber;
    }

    public int getEmployeeNumber() {
        return employeeNumber;
    }

    public String getFullName() {
        return fullName;
    }

    public String getIdNumber() {
        return idNumber;
    }

    public String getPhone() {
        return phone;
    }

    public String getAccountNumber() {
        return accountNumber;
    }

    /** A copy of this employee with another employee number (the server uses it when it gives the number). */
    public Employee withEmployeeNumber(int number) {
        return new Employee(getUsername(), getRole(), getBranch(), number, fullName, idNumber, phone, accountNumber);
    }

    /** Short text for lists and logs. The ID and the account number are left out on purpose. */
    @Override
    public String toString() {
        return "#" + employeeNumber + " " + fullName + " - " + super.toString();
    }
}
