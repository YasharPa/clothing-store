package common;

import java.io.Serializable;

/**
 * What the admin screen sends to create an employee account: the employee's details and a first password.
 * The password travels to the server only here, and the server must never log or store it as it is.
 */
public class NewEmployee implements Serializable {

    private static final long serialVersionUID = 1L;

    private final Employee details;
    private final String password;

    /**
     * @param details  the employee's details; its employee number is ignored, the server chooses the number
     * @param password the first password (plain text; the server checks it against the password policy
     *                 and stores only a salted hash)
     */
    public NewEmployee(Employee details, String password) {
        this.details = details;
        this.password = password;
    }

    public Employee getDetails() {
        return details;
    }

    public String getPassword() {
        return password;
    }
}
