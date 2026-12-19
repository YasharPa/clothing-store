package client;

import common.Credentials;
import common.Category;
import common.Customer;
import common.CustomerType;
import common.DataTransfer.CustomerForm;
import common.DataTransfer.LogEntry;
import common.DataTransfer.ReportMode;
import common.DataTransfer.ReportRequest;
import common.DataTransfer.ReportResult;
import common.DataTransfer.SaleForm;
import common.DataTransfer.StockChange;
import common.Employee;
import common.NewEmployee;
import common.PasswordChange;
import common.Protocol;
import common.Request;
import common.RequestType;
import common.Response;
import common.Role;
import common.ServiceException;
import common.StockItem;
import common.User;

import java.io.BufferedReader;
import java.io.IOException;
import java.io.InputStreamReader;
import java.io.Serializable;
import java.io.UncheckedIOException;
import java.nio.file.Path;
import java.time.DateTimeException;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Set;

/**
 * A console menu for part 3 (customers, reports, logs) to try it against the real server.
 * Run the server first. Requests are sent the same way as in LoginWindow: connection.send(new Request(...)).
 */
public class Console {

    /** Whether the logged-in user may see every branch (a shift manager and an admin). Others see only their own. */
    private static boolean seesAllBranches = false;

    /** The branch the logged-in user belongs to. */
    private static String myBranch = "";

    /** An admin belongs to no branch, so he chooses which branch's inventory to look at. */
    private static boolean isAdmin = false;

    public static void main(String[] args) throws IOException {
        BufferedReader in = new BufferedReader(new InputStreamReader(System.in));
        try (ServerConnection connection = new ServerConnection(Protocol.HOST, Protocol.PORT)) {
            if (!logIn(connection, in)) {
                return;
            }
            boolean running = true;
            while (running) {
                System.out.println();
                System.out.println("1. Show customers");
                System.out.println("2. Register a customer");
                System.out.println("3. Reports");
                System.out.println("4. System log");
                System.out.println("5. Show the inventory of my branch");
                System.out.println("6. Sell a product");
                System.out.println("7. Buy stock");
                if (isAdmin) {
                    System.out.println("8. Show all employees");
                    System.out.println("9. Manage employees");
                }
                System.out.println("10. Change my password");
                System.out.println("0. Exit");
                System.out.print("Choice: ");
                String choice = in.readLine();
                if (choice == null || choice.equals("0")) {
                    running = false;
                } else {
                    try {
                        runChoice(choice.trim(), connection, in);
                    } catch (ServiceException e) {
                        System.out.println("Error: " + e.getMessage());
                    } catch (IllegalArgumentException | DateTimeException e) {
                        System.out.println("Error: that input is not valid (" + e.getMessage() + ")");
                    }
                }
            }
        }
    }

    private static boolean logIn(ServerConnection connection, BufferedReader in) throws IOException {
        System.out.print("Username: ");
        String username = in.readLine();
        System.out.print("Password: ");
        String password = in.readLine();
        if (username == null || password == null) {
            return false;
        }
        Response response = connection.send(new Request(RequestType.LOGIN, new Credentials(username, password)));
        System.out.println(response.getMessage());
        if (response.isSuccess()) {
            User user = (User) response.getData();
            seesAllBranches = user.getRole() == Role.ADMIN || user.getRole() == Role.SHIFT_MANAGER;
            myBranch = user.getBranch();
            isAdmin = user.getRole() == Role.ADMIN;
        }
        return response.isSuccess();
    }

    @SuppressWarnings("unchecked")
    private static void runChoice(String choice, ServerConnection connection, BufferedReader in) throws IOException {
        if (choice.equals("1")) {
            List<Customer> customers = (List<Customer>) send(connection, RequestType.GET_CUSTOMERS, null).getData();
            for (Customer c : customers) {
                System.out.println(c + "  purchases: " + c.getPurchaseCount() + ", spent: " + c.getTotalSpent());
            }
        } else if (choice.equals("2")) {
            System.out.print("ID (9 digits): ");
            String id = in.readLine();
            System.out.print("Full name: ");
            String name = in.readLine();
            System.out.print("Phone: ");
            String phone = in.readLine();
            CustomerForm form = new CustomerForm(CustomerType.NEW, id, name, phone);
            System.out.println(send(connection, RequestType.ADD_CUSTOMER, form).getMessage());
        } else if (choice.equals("3")) {
            runReport(connection, in);
        } else if (choice.equals("4")) {
            new LogsMenu(in, System.out, query -> {
                try {
                    return (List<LogEntry>) send(connection, RequestType.GET_LOGS, query).getData();
                } catch (IOException e) {
                    throw new UncheckedIOException(e);
                }
            }).run();
        } else if (choice.equals("5")) {
            String branchName = null;
            if (isAdmin) {
                branchName = askBranchName(connection, in);
            }
            for (StockItem item : getInventory(connection, branchName)) {
                System.out.println(item.product() + "  in stock: " + item.quantity());
            }
        } else if (choice.equals("6")) {
            System.out.print("Product number: ");
            int productId = Integer.parseInt(in.readLine().trim());
            System.out.print("Quantity: ");
            int quantity = Integer.parseInt(in.readLine().trim());
            System.out.print("Customer ID (empty = no customer): ");
            String customerId = in.readLine().trim();
            if (customerId.isEmpty()) {
                customerId = null;
            }
            SaleForm sale = new SaleForm(productId, quantity, customerId);
            System.out.println(send(connection, RequestType.SELL_ITEM, sale).getMessage());
        } else if (choice.equals("7")) {
            System.out.print("Product number: ");
            int productId = Integer.parseInt(in.readLine().trim());
            System.out.print("Quantity: ");
            int quantity = Integer.parseInt(in.readLine().trim());
            StockChange change = new StockChange(productId, quantity);
            System.out.println(send(connection, RequestType.RESTOCK_ITEM, change).getMessage());
        } else if (choice.equals("8") && isAdmin) {
            showEmployees(connection);
        } else if (choice.equals("9") && isAdmin) {
            manageEmployees(connection, in);
        } else if (choice.equals("10")) {
            System.out.print("Current password: ");
            String current = in.readLine();
            System.out.print("New password: ");
            String next = in.readLine();
            System.out.println(send(connection, RequestType.CHANGE_MY_PASSWORD,
                    new PasswordChange(current, next)).getMessage());
        } else {
            System.out.println("Please choose from the menu");
        }
    }
    /** Asks what kind of report, for which branch, which products or categories and which date; then shows it. */
    @SuppressWarnings("unchecked")
    private static void runReport(ServerConnection connection, BufferedReader in) throws IOException {
        System.out.println("1. By branch");
        System.out.println("2. By product");
        System.out.println("3. By category");
        System.out.print("Report type: ");
        String type = in.readLine().trim();
        ReportMode mode = ReportMode.BY_BRANCH;
        if (type.equals("2")) {
            mode = ReportMode.BY_PRODUCT;
        } else if (type.equals("3")) {
            mode = ReportMode.BY_CATEGORY;
        }

        List<String> branches = (List<String>) send(connection, RequestType.GET_BRANCHES, null).getData();
        int branchId = 0;
        if (seesAllBranches) {
            System.out.println("0 - the whole network");
            for (String branch : branches) {
                System.out.println(branch);
            }
            System.out.print("Branch number: ");
            branchId = Integer.parseInt(in.readLine().trim());
        } else {
            // A cashier and a salesperson see only the branch they belong to.
            for (String branch : branches) {
                if (branch.endsWith(" - " + myBranch)) {
                    System.out.println(branch);
                    branchId = Integer.parseInt(branch.substring(0, branch.indexOf(' ')));
                }
            }
            System.out.print("Branch number: ");
            String typed = in.readLine().trim();
            if (!typed.equals(String.valueOf(branchId))) {
                throw new ServiceException("This branch does not exist");
            }
        }

        List<Integer> productIds = new ArrayList<>();
        List<String> categories = new ArrayList<>();
        if (mode == ReportMode.BY_PRODUCT) {
            for (StockItem item : getInventory(connection, null)) {
                System.out.println(item.product());
            }
            System.out.print("Product numbers, separated by commas (empty = all the products): ");
            for (String number : in.readLine().split(",")) {
                if (!number.isBlank()) {
                    productIds.add(Integer.parseInt(number.trim()));
                }
            }
        } else if (mode == ReportMode.BY_CATEGORY) {
            Set<Category> known = new LinkedHashSet<>();
            for (StockItem item : getInventory(connection, null)) {
                known.add(item.product().getCategory());
            }
            List<Category> list = new ArrayList<>(known);
            for (int i = 0; i < list.size(); i++) {
                System.out.println((i + 1) + ". " + list.get(i));
            }
            System.out.print("Category number: ");
            int number = Integer.parseInt(in.readLine().trim());
            if (number < 1 || number > list.size()) {
                throw new ServiceException("Please choose a category from the list");
            }
            categories.add(list.get(number - 1).name());
        }

        System.out.print("Date yyyy-MM-dd (empty = the whole period): ");
        String dateText = in.readLine().trim();
        LocalDate date = null;
        if (!dateText.isEmpty()) {
            date = LocalDate.parse(dateText);
        }

        ReportRequest request = new ReportRequest(mode, branchId, date, productIds, categories);
        ReportResult report = (ReportResult) send(connection, RequestType.GET_REPORT, request).getData();
        System.out.println();
        System.out.println(report.asText());

        Path file = ReportExporter.save(report);
        System.out.println("The report was saved to " + file);
        System.out.print("Open the report in Notepad? (y/n): ");
        if (in.readLine().trim().equalsIgnoreCase("y")) {
            ReportExporter.openInNotepad(file);
        }
    }
    /** The inventory of a branch (null = the logged-in user's own branch). */
    @SuppressWarnings("unchecked")
    private static List<StockItem> getInventory(ServerConnection connection, String branchName) throws IOException {
        return (List<StockItem>) send(connection, RequestType.GET_INVENTORY, branchName).getData();
    }

    /** Shows the branches with their numbers and returns the name of the one the user chooses. */
    @SuppressWarnings("unchecked")
    private static String askBranchName(ServerConnection connection, BufferedReader in) throws IOException {
        List<String> branches = (List<String>) send(connection, RequestType.GET_BRANCHES, null).getData();
        for (String branch : branches) {
            System.out.println(branch);
        }
        System.out.print("Branch number: ");
        String number = in.readLine().trim();
        for (String branch : branches) {
            if (branch.startsWith(number + " - ")) {
                return branch.substring(branch.indexOf(" - ") + 3);
            }
        }
        throw new ServiceException("Please choose a branch from the list");
    }

    /** Sends one request. A failed answer becomes a ServiceException with the server's message. */
    private static Response send(ServerConnection connection, RequestType type, Serializable payload)
            throws IOException {
        Response response = connection.send(new Request(type, payload));
        if (!response.isSuccess()) {
            throw new ServiceException(response.getMessage());
        }
        return response;
    }
    /** The employee menu of the admin: show, add, update, delete, and set a new password. */
    private static void manageEmployees(ServerConnection connection, BufferedReader in) throws IOException {
        System.out.println("1. Show all employees");
        System.out.println("2. Add an employee");
        System.out.println("3. Update an employee");
        System.out.println("4. Delete an employee");
        System.out.println("5. Change a password");
        System.out.print("Choice: ");
        String choice = in.readLine().trim();
        if (choice.equals("1")) {
            showEmployees(connection);
        } else if (choice.equals("2")) {
            System.out.print("Username: ");
            String username = in.readLine().trim();
            Employee details = askDetails(in, new Employee(username, null, "", 0, "", "", "", ""));
            System.out.print("Password: ");
            String password = in.readLine();
            System.out.println(send(connection, RequestType.ADD_EMPLOYEE,
                    new NewEmployee(details, password)).getMessage());
        } else if (choice.equals("3")) {
            Employee old = findEmployee(connection, askUsername(in));
            System.out.println("Press Enter to keep the value in [brackets].");
            System.out.println(send(connection, RequestType.UPDATE_EMPLOYEE, askDetails(in, old)).getMessage());
        } else if (choice.equals("4")) {
            Employee old = findEmployee(connection, askUsername(in));
            System.out.print("Delete " + old + "? (yes/no): ");
            if (in.readLine().trim().equalsIgnoreCase("yes")) {
                System.out.println(send(connection, RequestType.DELETE_EMPLOYEE, old.getUsername()).getMessage());
            } else {
                System.out.println("Nothing was deleted.");
            }
        } else if (choice.equals("5")) {
            String username = askUsername(in);
            System.out.print("New password: ");
            String password = in.readLine();
            System.out.println(send(connection, RequestType.RESET_PASSWORD,
                    new Credentials(username, password)).getMessage());
        } else {
            System.out.println("Please choose 1-5");
        }
    }

    /** Prints every employee with all the details (admin only). */
    @SuppressWarnings("unchecked")
    private static void showEmployees(ServerConnection connection) throws IOException {
        List<Employee> employees = (List<Employee>) send(connection, RequestType.GET_EMPLOYEES, null).getData();
        for (Employee e : employees) {
            System.out.println(e + "  ID: " + e.getIdNumber() + ", phone: " + e.getPhone()
                    + ", account: " + e.getAccountNumber());
        }
    }

    private static String askUsername(BufferedReader in) throws IOException {
        System.out.print("Username of the employee: ");
        return in.readLine().trim();
    }

    /** Gets one employee from the server's list, so an update can start from the current details. */
    @SuppressWarnings("unchecked")
    private static Employee findEmployee(ServerConnection connection, String username) throws IOException {
        List<Employee> employees = (List<Employee>) send(connection, RequestType.GET_EMPLOYEES, null).getData();
        for (Employee employee : employees) {
            if (employee.getUsername().equals(username)) {
                return employee;
            }
        }
        throw new ServiceException("There is no employee with the username " + username);
    }

    /** Asks for every detail of an employee. An empty answer keeps the value of {@code old}. */
    private static Employee askDetails(BufferedReader in, Employee old) throws IOException {
        String fullName = ask(in, "Full name", old.getFullName());
        String idNumber = ask(in, "ID number (9 digits)", old.getIdNumber());
        String phone = ask(in, "Phone", old.getPhone());
        String account = ask(in, "Bank account number", old.getAccountNumber());
        String branch = ask(in, "Branch", old.getBranch());
        String roleText = ask(in, "Role " + Arrays.toString(Role.values()),
                old.getRole() == null ? "" : old.getRole().name());
        // An unknown role makes valueOf throw; the menu shows that as "that input is not valid".
        Role role = Role.valueOf(roleText.toUpperCase());
        return new Employee(old.getUsername(), role, branch, 0, fullName, idNumber, phone, account);
    }

    /** Asks one question and shows the current value in brackets; an empty answer keeps it. */
    private static String ask(BufferedReader in, String label, String current) throws IOException {
        System.out.print(current.isEmpty() ? label + ": " : label + " [" + current + "]: ");
        String answer = in.readLine().trim();
        return answer.isEmpty() ? current : answer;
    }
}
