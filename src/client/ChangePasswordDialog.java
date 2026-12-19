package client;

import common.PasswordChange;
import common.Request;
import common.RequestType;
import common.Response;

import javax.swing.BorderFactory;
import javax.swing.JButton;
import javax.swing.JDialog;
import javax.swing.JLabel;
import javax.swing.JOptionPane;
import javax.swing.JPanel;
import javax.swing.JPasswordField;
import java.awt.BorderLayout;
import java.awt.Color;
import java.awt.FlowLayout;
import java.awt.GridLayout;
import java.awt.Window;

/**
 * Lets the logged-in user change their own password: the current password, then the new one twice.
 * Every employee has it (not only the admin). The server checks the current password and the password policy;
 * if it refuses, its message is shown here and the form stays open.
 */
@SuppressWarnings("serial") // dialogs are Serializable, but ours is never sent over the network
final class ChangePasswordDialog extends JDialog {

    private final ServerConnection connection;
    private final JPasswordField currentField = new JPasswordField(16);
    private final PasswordFields newFields;
    private final JButton saveButton = new JButton("Change password");
    private final JButton cancelButton = new JButton("Cancel");
    private final JLabel messageLabel = new JLabel(" ");

    /**
     * @param owner      the window this form belongs to (it is blocked while the form is open)
     * @param connection the open, logged-in connection
     */
    ChangePasswordDialog(Window owner, ServerConnection connection) {
        super(owner, "Change my password", ModalityType.APPLICATION_MODAL);
        this.connection = connection;
        this.newFields = new PasswordFields(connection, "New password:", "Repeat new password:");

        // Names let the tests find the parts of the form.
        currentField.setName("currentPassword");
        saveButton.setName("save");
        messageLabel.setName("message");
        messageLabel.setForeground(new Color(0xB00020)); // dark red, like the login window

        JPanel current = new JPanel(new GridLayout(1, 2, 8, 8));
        current.add(new JLabel("Current password:"));
        current.add(currentField);
        JPanel form = new JPanel(new BorderLayout(0, 8));
        form.add(current, BorderLayout.NORTH);
        form.add(newFields, BorderLayout.CENTER);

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
        getRootPane().setDefaultButton(saveButton); // pressing Enter = clicking the button
        setDefaultCloseOperation(DISPOSE_ON_CLOSE);

        pack();
        setResizable(false);
        setLocationRelativeTo(owner);
    }

    private void save() {
        if (!newFields.match()) {
            newFields.clear();
            showMessage("The two new passwords are not the same. Please type them again.");
            return;
        }
        PasswordChange change = new PasswordChange(new String(currentField.getPassword()), newFields.getPassword());
        setBusy(true);
        showMessage("Saving...");
        BackgroundRequest.send(connection, new Request(RequestType.CHANGE_MY_PASSWORD, change), this::showAnswer);
    }

    private void showAnswer(Response response) {
        setBusy(false);
        if (response.isSuccess()) {
            JOptionPane.showMessageDialog(this, response.getMessage(), getTitle(), JOptionPane.INFORMATION_MESSAGE);
            dispose();
        } else {
            currentField.setText("");
            newFields.clear();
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
