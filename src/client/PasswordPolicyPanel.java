package client;

import common.PasswordPolicy;
import common.Request;
import common.RequestType;
import common.Response;

import javax.swing.BorderFactory;
import javax.swing.JButton;
import javax.swing.JCheckBox;
import javax.swing.JLabel;
import javax.swing.JPanel;
import javax.swing.JSpinner;
import javax.swing.SpinnerNumberModel;
import java.awt.BorderLayout;
import java.awt.FlowLayout;
import java.awt.GridLayout;

/**
 * The password policy screen (requirement 3): the admin chooses the minimum length of a password and
 * which kinds of characters it must contain. The policy is kept on the server and is checked there
 * every time a password is set.
 */
@SuppressWarnings("serial") // panels are Serializable, but ours is never sent over the network
final class PasswordPolicyPanel extends JPanel {

    private final ServerConnection connection;
    private final JSpinner minLengthSpinner = new JSpinner(new SpinnerNumberModel(
            PasswordPolicy.defaults().minLength(), PasswordPolicy.SHORTEST_MIN_LENGTH,
            PasswordPolicy.LONGEST_MIN_LENGTH, 1));
    private final JCheckBox digitBox = new JCheckBox("Must contain a digit (0-9)");
    private final JCheckBox upperBox = new JCheckBox("Must contain an upper-case letter (A-Z)");
    private final JCheckBox specialBox = new JCheckBox("Must contain a special character (for example ! or #)");
    private final JButton saveButton = new JButton("Save the policy");
    private final JLabel messageLabel = new JLabel(" ");

    /** @param connection the open connection of a logged-in admin */
    PasswordPolicyPanel(ServerConnection connection) {
        super(new BorderLayout(0, 12));
        this.connection = connection;
        setBorder(BorderFactory.createEmptyBorder(12, 12, 12, 12));

        // Names let the tests find the parts of the screen.
        minLengthSpinner.setName("minLength");
        digitBox.setName("requireDigit");
        upperBox.setName("requireUpper");
        specialBox.setName("requireSpecial");
        saveButton.setName("savePolicy");
        messageLabel.setName("message");

        JPanel lengthRow = new JPanel(new FlowLayout(FlowLayout.LEFT, 8, 0));
        lengthRow.add(new JLabel("Minimum number of characters:"));
        lengthRow.add(minLengthSpinner);

        JPanel rules = new JPanel(new GridLayout(0, 1, 0, 8));
        rules.add(new JLabel("Every new password must follow these rules. Existing passwords are not changed."));
        rules.add(lengthRow);
        rules.add(digitBox);
        rules.add(upperBox);
        rules.add(specialBox);

        JPanel buttons = new JPanel(new FlowLayout(FlowLayout.LEFT, 0, 0));
        buttons.add(saveButton);
        JPanel bottom = new JPanel(new BorderLayout(0, 8));
        bottom.add(buttons, BorderLayout.NORTH);
        bottom.add(messageLabel, BorderLayout.SOUTH);

        // NORTH keeps the rules at their natural height at the top; the rest of the panel stays empty.
        JPanel top = new JPanel(new BorderLayout(0, 12));
        top.add(rules, BorderLayout.NORTH);
        top.add(bottom, BorderLayout.SOUTH);
        add(top, BorderLayout.NORTH);

        saveButton.addActionListener(event -> save());
        load();
    }

    /** Asks the server for the policy in force and shows it. Nothing can be saved until it has arrived. */
    private void load() {
        setBusy(true);
        messageLabel.setText("Loading the policy...");
        BackgroundRequest.send(connection, new Request(RequestType.GET_PASSWORD_POLICY, null), response -> {
            if (response.isSuccess() && response.getData() instanceof PasswordPolicy policy) {
                minLengthSpinner.setValue(policy.minLength());
                digitBox.setSelected(policy.requireDigit());
                upperBox.setSelected(policy.requireUpper());
                specialBox.setSelected(policy.requireSpecial());
                messageLabel.setText(" ");
                setBusy(false);
            } else {
                messageLabel.setText(response.getMessage());
            }
        });
    }

    private void save() {
        PasswordPolicy policy = new PasswordPolicy((Integer) minLengthSpinner.getValue(), digitBox.isSelected(),
                upperBox.isSelected(), specialBox.isSelected());
        setBusy(true);
        messageLabel.setText("Saving...");
        BackgroundRequest.send(connection, new Request(RequestType.SET_PASSWORD_POLICY, policy), this::showAnswer);
    }

    private void showAnswer(Response response) {
        setBusy(false);
        messageLabel.setText(response.getMessage());
    }

    /** While waiting for the server the controls are disabled (no double clicks). */
    private void setBusy(boolean busy) {
        minLengthSpinner.setEnabled(!busy);
        digitBox.setEnabled(!busy);
        upperBox.setEnabled(!busy);
        specialBox.setEnabled(!busy);
        saveButton.setEnabled(!busy);
    }
}
