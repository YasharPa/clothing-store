package client;

import common.Employee;
import common.NewEmployee;
import common.Request;
import common.RequestType;
import common.Response;
import common.Role;

import javax.swing.BorderFactory;
import javax.swing.DefaultListCellRenderer;
import javax.swing.JButton;
import javax.swing.JComboBox;
import javax.swing.JDialog;
import javax.swing.JLabel;
import javax.swing.JList;
import javax.swing.JPanel;
import javax.swing.JTextField;
import java.awt.BorderLayout;
import java.awt.Color;
import java.awt.Component;
import java.awt.FlowLayout;
import java.awt.GridLayout;
import java.awt.Window;
import java.util.List;

/**
 * The form for one employee. It works in two modes:
 * adding (all the boxes are empty and there are password boxes) and
 * editing (the boxes show the employee; the username cannot be changed and there is no password here).
 *
 * "Save" sends the form to the server. If the server refuses (a taken username, a weak password...),
 * its message is shown in the form and the form stays open, so the admin does not have to type again.
 */
@SuppressWarnings("serial") // dialogs are Serializable, but ours is never sent over the network
final class EmployeeDialog extends JDialog {

    private final ServerConnection connection;
    /** The employee being edited, or null when adding a new one. */
    private final Employee existing;

    private final JTextField usernameField = new JTextField(16);
    private final JTextField fullNameField = new JTextField(16);
    private final JTextField idNumberField = new JTextField(16);
    private final JTextField phoneField = new JTextField(16);
    private final JTextField accountNumberField = new JTextField(16);
    private final JComboBox<String> branchBox = new JComboBox<>();
    private final JComboBox<Role> roleBox = new JComboBox<>(Role.values());
    private final PasswordFields passwordFields;
    private final JButton saveButton = new JButton("Save");
    private final JButton cancelButton = new JButton("Cancel");
    private final JLabel messageLabel = new JLabel(" ");

    /** The employee as the server saved it. Null if the form was cancelled. */
    private Employee saved;

    /**
     * @param owner      the window this form belongs to (it is blocked while the form is open)
     * @param connection the open, logged-in connection
     * @param existing   the employee to edit, or null to add a new employee
     * @param branches   the branch names to offer (another name can still be typed)
     */
    EmployeeDialog(Window owner, ServerConnection connection, Employee existing, List<String> branches) {
        super(owner, existing == null ? "Add an employee" : "Edit an employee", ModalityType.APPLICATION_MODAL);
        this.connection = connection;
        this.existing = existing;
        this.passwordFields = existing == null ? new PasswordFields(connection) : null;

        // Names let the tests find the parts of the form.
        usernameField.setName("username");
        fullNameField.setName("fullName");
        idNumberField.setName("idNumber");
        phoneField.setName("phone");
        accountNumberField.setName("accountNumber");
        branchBox.setName("branch");
        roleBox.setName("role");
        saveButton.setName("save");
        messageLabel.setName("message");
        messageLabel.setForeground(new Color(0xB00020)); // dark red, like the login window

        for (String branch : branches) {
            branchBox.addItem(branch);
        }
        branchBox.setEditable(true); // a new branch can be typed
        roleBox.setRenderer(new DefaultListCellRenderer() {
            @Override
            public Component getListCellRendererComponent(JList<?> list, Object value, int index,
                                                          boolean selected, boolean focused) {
                super.getListCellRendererComponent(list, value, index, selected, focused);
                if (value instanceof Role role) {
                    setText(RoleNames.of(role)); // "Shift manager" instead of SHIFT_MANAGER
                }
                return this;
            }
        });

        if (existing == null) {
            branchBox.setSelectedItem("");
            roleBox.setSelectedItem(Role.CASHIER);
        } else {
            showEmployee(existing);
        }

        JPanel fields = new JPanel(new GridLayout(0, 2, 8, 8));
        fields.add(new JLabel("Username:"));
        fields.add(usernameField);
        fields.add(new JLabel("Full name:"));
        fields.add(fullNameField);
        fields.add(new JLabel("ID number (9 digits):"));
        fields.add(idNumberField);
        fields.add(new JLabel("Phone:"));
        fields.add(phoneField);
        fields.add(new JLabel("Bank account number:"));
        fields.add(accountNumberField);
        fields.add(new JLabel("Branch:"));
        fields.add(branchBox);
        fields.add(new JLabel("Role:"));
        fields.add(roleBox);

        JPanel form = new JPanel(new BorderLayout(0, 8));
        form.add(fields, BorderLayout.CENTER);
        if (passwordFields != null) {
            form.add(passwordFields, BorderLayout.SOUTH);
        }

        JPanel buttons = new JPanel(new FlowLayout(FlowLayout.RIGHT, 8, 0));
        buttons.add(saveButton);
        buttons.add(cancelButton);
        JPanel bottom = new JPanel(new BorderLayout(0, 8));
        bottom.add(messageLabel, BorderLayout.NORTH);
        bottom.add(buttons, BorderLayout.SOUTH);

        JPanel content = new JPanel(new BorderLayout(0, 12));
        content.setBorder(BorderFactory.createEmptyBorder(16, 16, 16, 16));
        content.add(form, BorderLayout.CENTER);
        content.add(bottom, BorderLayout.SOUTH);
        setContentPane(content);

        saveButton.addActionListener(event -> save());
        cancelButton.addActionListener(event -> dispose());
        getRootPane().setDefaultButton(saveButton); // pressing Enter = clicking "Save"
        setDefaultCloseOperation(DISPOSE_ON_CLOSE);

        pack();
        setResizable(false);
        setLocationRelativeTo(owner);
    }

    /** The employee as the server saved it, or null if the form was cancelled. */
    Employee getSaved() {
        return saved;
    }

    private void showEmployee(Employee employee) {
        usernameField.setText(employee.getUsername());
        usernameField.setEditable(false); // the username identifies the employee, so it cannot change
        fullNameField.setText(employee.getFullName());
        idNumberField.setText(employee.getIdNumber());
        phoneField.setText(employee.getPhone());
        accountNumberField.setText(employee.getAccountNumber());
        branchBox.setSelectedItem(employee.getBranch());
        roleBox.setSelectedItem(employee.getRole());
    }

    /** Runs when "Save" is clicked: sends the form to the server and waits for the answer in the background. */
    private void save() {
        if (passwordFields != null && !passwordFields.match()) {
            passwordFields.clear();
            showMessage("The two passwords are not the same. Please type them again.");
            return;
        }

        // The employee number is 0 here: the server chooses it (when adding) or keeps the old one (when editing).
        Object branch = branchBox.getEditor().getItem();
        Employee details = new Employee(usernameField.getText(), (Role) roleBox.getSelectedItem(),
                branch == null ? "" : branch.toString(), 0, fullNameField.getText(), idNumberField.getText(),
                phoneField.getText(), accountNumberField.getText());
        Request request;
        if (existing == null) {
            request = new Request(RequestType.ADD_EMPLOYEE, new NewEmployee(details, passwordFields.getPassword()));
        } else {
            request = new Request(RequestType.UPDATE_EMPLOYEE, details);
        }

        setBusy(true);
        showMessage("Saving...");
        BackgroundRequest.send(connection, request, this::showAnswer);
    }

    private void showAnswer(Response response) {
        setBusy(false);
        if (response.isSuccess()) {
            saved = (Employee) response.getData();
            dispose();
        } else {
            showMessage(response.getMessage());
        }
    }

    /** While waiting for the server the buttons are disabled (no double clicks). */
    private void setBusy(boolean busy) {
        saveButton.setEnabled(!busy);
        cancelButton.setEnabled(!busy);
    }

    private void showMessage(String text) {
        // HTML makes a long message wrap inside the form instead of stretching the window.
        // The text comes from the server, so the characters that mean something in HTML are replaced first.
        String safe = text.replace("&", "&amp;").replace("<", "&lt;").replace(">", "&gt;");
        messageLabel.setText("<html><body style='width: 300px'>" + safe + "</body></html>");
        pack();
    }
}
