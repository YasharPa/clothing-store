package server;

import common.Employee;
import common.Role;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;

/**
 * Run this once to create data/users.txt with a few TEST accounts.
 * These passwords are for development only; real accounts are made from the admin screen.
 * They follow the default password policy (8 characters, a digit, an upper-case letter).
 */
public class SeedUsers {

    public static final Path USERS_FILE = Path.of("data", "users.txt");

    /** Creates data/users.txt with the test accounts, unless it already exists. */
    public static void main(String[] args) throws IOException {
        if (Files.exists(USERS_FILE)) {
            System.out.println(USERS_FILE + " already exists. Delete it first if you want to recreate it.");
            return;
        }

        UserStore store = new UserStore(USERS_FILE);
        // The personal details are invented, like the passwords.
        store.addEmployee(new Employee("admin", Role.ADMIN, "HQ", 0,
                "Noa Shalev", "300000001", "0501111111", "100001"), "Admin-test-1");
        store.addEmployee(new Employee("manager", Role.SHIFT_MANAGER, "Tel Aviv", 0,
                "Moshe Levi", "300000002", "0502222222", "100002"), "Manager-test-1");
        store.addEmployee(new Employee("cashier", Role.CASHIER, "Tel Aviv", 0,
                "Dana Cohen", "300000003", "0503333333", "100003"), "Cashier-test-1");
        store.addEmployee(new Employee("seller", Role.SALESPERSON, "Haifa", 0,
                "Avi Mizrahi", "300000004", "0504444444", "100004"), "Seller-test-1");

        System.out.println("Created " + USERS_FILE + " with 4 test accounts (usernames: admin, manager, cashier, seller).");
    }
}
