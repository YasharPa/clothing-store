package client;

import common.PasswordPolicy;
import common.Request;
import common.RequestType;

import javax.swing.JLabel;
import javax.swing.JPanel;
import javax.swing.JPasswordField;
import java.awt.BorderLayout;
import java.awt.Color;
import java.awt.GridLayout;

/**
 * Two hidden password boxes (the password and the same password again) with the password rules under them.
 * Used wherever a new password is typed: creating an account, an admin setting a new password for an
 * employee, and an employee changing their own password.
 * The rules shown are loaded from the server, so they are always the policy in force.
 * The server checks the password against the policy; here we only check that the two boxes match.
 */
@SuppressWarnings("serial") // panels are Serializable, but ours is never sent over the network
final class PasswordFields extends JPanel {

    private final JPasswordField passwordField = new JPasswordField(16);
    private final JPasswordField repeatField = new JPasswordField(16);
    private final JLabel rulesLabel = new JLabel("Password rules: loading...");

    /** The usual labels: "Password:" and "Repeat password:". */
    PasswordFields(ServerConnection connection) {
        this(connection, "Password:", "Repeat password:");
    }

    /**
     * @param connection  the open, logged-in connection (to load the password rules)
     * @param label       the text next to the first box
     * @param repeatLabel the text next to the second box
     */
    PasswordFields(ServerConnection connection, String label, String repeatLabel) {
        super(new BorderLayout(0, 6));
        passwordField.setName("password");
        repeatField.setName("repeatPassword");
        rulesLabel.setName("passwordRules");
        rulesLabel.setForeground(Color.GRAY);

        JPanel boxes = new JPanel(new GridLayout(2, 2, 8, 8));
        boxes.add(new JLabel(label));
        boxes.add(passwordField);
        boxes.add(new JLabel(repeatLabel));
        boxes.add(repeatField);
        add(boxes, BorderLayout.CENTER);
        add(rulesLabel, BorderLayout.SOUTH);

        BackgroundRequest.send(connection, new Request(RequestType.GET_PASSWORD_POLICY, null), response -> {
            if (response.isSuccess() && response.getData() instanceof PasswordPolicy policy) {
                rulesLabel.setText("Password rules: " + policy.describe());
            } else {
                rulesLabel.setText("Password rules: could not be loaded");
            }
        });
    }

    /** True if both boxes hold the same text. */
    boolean match() {
        return getPassword().equals(new String(repeatField.getPassword()));
    }

    /** The password as typed in the first box. */
    String getPassword() {
        return new String(passwordField.getPassword());
    }

    /** Empties both boxes (after a failed attempt, like the login window does). */
    void clear() {
        passwordField.setText("");
        repeatField.setText("");
    }
}
