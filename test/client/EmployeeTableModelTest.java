package client;

import common.Employee;
import common.Role;
import org.junit.jupiter.api.Test;

import java.util.ArrayList;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;

/** Checks the data behind the employee table (no window is opened). */
class EmployeeTableModelTest {

    private final Employee yael = new Employee("yael", Role.SHIFT_MANAGER, "Haifa", 1005,
            "Yael Peretz", "300000005", "0505555555", "100005");

    @Test
    void theModelStartsEmpty() {
        assertEquals(0, new EmployeeTableModel().getRowCount());
    }

    @Test
    void aRowShowsEveryDetailOfRequirementEight() {
        EmployeeTableModel model = new EmployeeTableModel();
        model.setEmployees(List.of(yael));

        List<Object> row = new ArrayList<>();
        for (int column = 0; column < model.getColumnCount(); column++) {
            row.add(model.getValueAt(0, column));
        }

        assertEquals(List.of(1005, "Yael Peretz", "300000005", "0505555555", "100005", "Haifa",
                "Shift manager", "yael"), row);
    }

    @Test
    void theRowGivesBackItsEmployee() {
        EmployeeTableModel model = new EmployeeTableModel();
        model.setEmployees(List.of(yael));

        assertEquals("yael", model.getEmployee(0).getUsername());
    }

    @Test
    void theEmployeeNumberColumnIsANumberSoItSortsAsANumber() {
        EmployeeTableModel model = new EmployeeTableModel();

        assertEquals(Integer.class, model.getColumnClass(0));
        assertEquals(String.class, model.getColumnClass(1));
    }

    @Test
    void roleNamesAreShownAsNormalText() {
        assertEquals("Admin", RoleNames.of(Role.ADMIN));
        assertEquals("Shift manager", RoleNames.of(Role.SHIFT_MANAGER));
    }
}
