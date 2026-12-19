package client;

import common.Credentials;
import common.Employee;
import common.Request;
import common.RequestType;
import common.Response;

import javax.swing.BorderFactory;
import javax.swing.JButton;
import javax.swing.JLabel;
import javax.swing.JOptionPane;
import javax.swing.JPanel;
import javax.swing.JScrollPane;
import javax.swing.JTable;
import javax.swing.ListSelectionModel;
import javax.swing.SwingUtilities;
import java.awt.BorderLayout;
import java.awt.Dimension;
import java.awt.FlowLayout;
import java.util.ArrayList;
import java.util.List;

/**
 * The employee management screen (requirement 8): a table of all the employees of the chain with
 * buttons to add, edit and delete an employee and to give an employee a new password.
 *
 * It is a panel, not a window, so it can be placed in any window or tab.
 * Every request goes to the server in the background ({@link BackgroundRequest}); the server decides
 * what is allowed, and its message is shown in the line at the bottom.
 */
@SuppressWarnings("serial") // panels are Serializable, but ours is never sent over the network
final class EmployeePanel extends JPanel {

    private final ServerConnection connection;
    private final EmployeeTableModel model = new EmployeeTableModel();
    private final JTable table = new JTable(model);
    private final JButton addButton = new JButton("Add");
    private final JButton editButton = new JButton("Edit");
    private final JButton deleteButton = new JButton("Delete");
    private final JButton passwordButton = new JButton("New password");
    private final JButton refreshButton = new JButton("Refresh");
    private final JLabel messageLabel = new JLabel(" ");

    /** The branch names offered in the form: the branches of the inventory plus the employees' own branches. */
    private final List<String> branches = new ArrayList<>();

    /** @param connection the open connection of a logged-in admin */
    EmployeePanel(ServerConnection connection) {
        super(new BorderLayout(0, 8));
        this.connection = connection;
        setBorder(BorderFactory.createEmptyBorder(12, 12, 12, 12));

        // Names let the tests find the parts of the screen.
        table.setName("employees");
        addButton.setName("add");
        editButton.setName("edit");
        deleteButton.setName("delete");
        passwordButton.setName("newPassword");
        refreshButton.setName("refresh");
        messageLabel.setName("message");

        table.setSelectionMode(ListSelectionModel.SINGLE_SELECTION);
        table.setAutoCreateRowSorter(true); // clicking a column title sorts by that column
        table.setFillsViewportHeight(true);
        table.getSelectionModel().addListSelectionListener(event -> updateButtons());
        JScrollPane scroll = new JScrollPane(table);
        scroll.setPreferredSize(new Dimension(860, 300));

        JPanel buttons = new JPanel(new FlowLayout(FlowLayout.LEFT, 8, 0));
        buttons.add(addButton);
        buttons.add(editButton);
        buttons.add(deleteButton);
        buttons.add(passwordButton);
        buttons.add(refreshButton);

        add(buttons, BorderLayout.NORTH);
        add(scroll, BorderLayout.CENTER);
        add(messageLabel, BorderLayout.SOUTH);

        addButton.addActionListener(event -> openForm(null));
        editButton.addActionListener(event -> openForm(selectedEmployee()));
        deleteButton.addActionListener(event -> deleteSelected());
        passwordButton.addActionListener(event -> setNewPassword());
        refreshButton.addActionListener(event -> refresh("Loading the employees..."));

        updateButtons();
        refresh("Loading the employees...");
    }

    // ================================================================ loading

    /**
     * Loads the employees (and then the branch names) from the server again.
     *
     * @param message the text to show when the list has arrived (for example what was just saved)
     */
    @SuppressWarnings("unchecked") // the server's answer to GET_EMPLOYEES is always a list of Employee
    private void refresh(String message) {
        BackgroundRequest.send(connection, new Request(RequestType.GET_EMPLOYEES, null), response -> {
            if (!response.isSuccess()) {
                messageLabel.setText(response.getMessage());
                return;
            }
            List<Employee> employees = (List<Employee>) response.getData();
            model.setEmployees(employees);
            messageLabel.setText(message.startsWith("Loading") ? employees.size() + " employees" : message);
            updateButtons();
            loadBranches(employees);
        });
    }

    /** Builds the list of branch names for the form. The server sends each branch as "number - name". */
    @SuppressWarnings("unchecked") // the server's answer to GET_BRANCHES is always a list of String
    private void loadBranches(List<Employee> employees) {
        BackgroundRequest.send(connection, new Request(RequestType.GET_BRANCHES, null), response -> {
            branches.clear();
            if (response.isSuccess()) {
                for (String branch : (List<String>) response.getData()) {
                    addBranch(branch.substring(branch.indexOf(" - ") + 3));
                }
            }
            for (Employee employee : employees) {
                addBranch(employee.getBranch()); // for example "HQ", which has no inventory
            }
        });
    }

    private void addBranch(String name) {
        if (!branches.contains(name)) {
            branches.add(name);
        }
    }

    // ================================================================ the buttons

    /** Edit, Delete and New password need a selected row. */
    private void updateButtons() {
        boolean selected = table.getSelectedRow() >= 0;
        editButton.setEnabled(selected);
        deleteButton.setEnabled(selected);
        passwordButton.setEnabled(selected);
    }

    /** The employee of the selected row, or null if no row is selected. */
    private Employee selectedEmployee() {
        int row = table.getSelectedRow();
        if (row < 0) {
            return null;
        }
        // The table can be sorted, so the row on the screen is not always the same row in the model.
        return model.getEmployee(table.convertRowIndexToModel(row));
    }

    /** Opens the form to add (employee == null) or edit an employee, and reloads the table if it was saved. */
    private void openForm(Employee employee) {
        EmployeeDialog dialog = new EmployeeDialog(SwingUtilities.getWindowAncestor(this), connection,
                employee, branches);
        dialog.setVisible(true); // waits here until the form is closed
        Employee saved = dialog.getSaved();
        if (saved != null) {
            refresh((employee == null ? "Added " : "Updated ") + saved.getFullName()
                    + " (employee number " + saved.getEmployeeNumber() + ")");
        }
    }

    private void deleteSelected() {
        Employee employee = selectedEmployee();
        if (employee == null) {
            return;
        }
        int answer = JOptionPane.showConfirmDialog(this,
                "Delete the employee " + employee.getFullName() + " (" + employee.getUsername() + ")?\n"
                        + "The account is removed and they will not be able to log in.",
                "Delete an employee", JOptionPane.YES_NO_OPTION, JOptionPane.WARNING_MESSAGE);
        if (answer != JOptionPane.YES_OPTION) {
            return;
        }
        BackgroundRequest.send(connection, new Request(RequestType.DELETE_EMPLOYEE, employee.getUsername()),
                this::showAnswerAndRefresh);
    }

    /** Asks for a new password (twice) for the selected employee and sends it to the server. */
    private void setNewPassword() {
        Employee employee = selectedEmployee();
        if (employee == null) {
            return;
        }
        PasswordFields fields = new PasswordFields(connection);
        int answer = JOptionPane.showConfirmDialog(this, fields, "New password for " + employee.getUsername(),
                JOptionPane.OK_CANCEL_OPTION, JOptionPane.PLAIN_MESSAGE);
        if (answer != JOptionPane.OK_OPTION) {
            return;
        }
        if (!fields.match()) {
            messageLabel.setText("The two passwords were not the same. The password was not changed.");
            return;
        }
        Credentials credentials = new Credentials(employee.getUsername(), fields.getPassword());
        BackgroundRequest.send(connection, new Request(RequestType.RESET_PASSWORD, credentials),
                response -> messageLabel.setText(response.getMessage()));
    }

    private void showAnswerAndRefresh(Response response) {
        if (response.isSuccess()) {
            refresh(response.getMessage());
        } else {
            messageLabel.setText(response.getMessage());
        }
    }
}
