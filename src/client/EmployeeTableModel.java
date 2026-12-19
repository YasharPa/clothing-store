package client;

import common.Employee;

import javax.swing.table.AbstractTableModel;
import java.util.ArrayList;
import java.util.List;

/**
 * The data behind the employee table: one row per employee, one column per detail of requirement 8.
 * A JTable asks this model what to draw; the table itself holds no data.
 */
@SuppressWarnings("serial") // table models are Serializable, but ours is never sent over the network
final class EmployeeTableModel extends AbstractTableModel {

    private static final String[] COLUMNS = {"Employee no.", "Full name", "ID number", "Phone",
            "Account number", "Branch", "Role", "Username"};

    private List<Employee> employees = new ArrayList<>();

    /** Replaces all the rows (after the list was loaded from the server) and redraws the table. */
    void setEmployees(List<Employee> employees) {
        this.employees = new ArrayList<>(employees);
        fireTableDataChanged();
    }

    /** The employee shown in the given row. */
    Employee getEmployee(int row) {
        return employees.get(row);
    }

    @Override
    public int getRowCount() {
        return employees.size();
    }

    @Override
    public int getColumnCount() {
        return COLUMNS.length;
    }

    @Override
    public String getColumnName(int column) {
        return COLUMNS[column];
    }

    @Override
    public Object getValueAt(int row, int column) {
        Employee employee = employees.get(row);
        return switch (column) {
            case 0 -> employee.getEmployeeNumber();
            case 1 -> employee.getFullName();
            case 2 -> employee.getIdNumber();
            case 3 -> employee.getPhone();
            case 4 -> employee.getAccountNumber();
            case 5 -> employee.getBranch();
            case 6 -> RoleNames.of(employee.getRole());
            case 7 -> employee.getUsername();
            default -> "";
        };
    }

    /** The first column holds numbers, so sorting by it is 1001, 1002, 1010 and not "1001", "1010", "1002". */
    @Override
    public Class<?> getColumnClass(int column) {
        return column == 0 ? Integer.class : String.class;
    }
}
