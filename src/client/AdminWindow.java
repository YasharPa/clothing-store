package client;

import javax.swing.JDialog;
import javax.swing.JTabbedPane;
import java.awt.Window;

/**
 * The admin screen (requirement 3): one window with two tabs,
 * "Employees" ({@link EmployeePanel}) and "Password policy" ({@link PasswordPolicyPanel}).
 * The main window opens it, and only for a user who is allowed to manage employees.
 * The server checks the permission again on every request, so hiding the button is not the protection.
 */
@SuppressWarnings("serial") // dialogs are Serializable, but ours is never sent over the network
final class AdminWindow extends JDialog {

    /**
     * @param owner      the main window (it is blocked while this window is open)
     * @param connection the open connection of the logged-in admin; the main window keeps owning it
     */
    AdminWindow(Window owner, ServerConnection connection) {
        super(owner, "Store Chain - Employees and passwords", ModalityType.APPLICATION_MODAL);
        setDefaultCloseOperation(DISPOSE_ON_CLOSE);

        JTabbedPane tabs = new JTabbedPane();
        tabs.setName("adminTabs");
        tabs.addTab("Employees", new EmployeePanel(connection));
        tabs.addTab("Password policy", new PasswordPolicyPanel(connection));
        setContentPane(tabs);

        pack();
        setLocationRelativeTo(owner);
    }
}
